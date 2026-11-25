use crate::{downloads, files, instances::{Instance, Mode}, mods::{self, Kind}};
use anyhow::{Context, Result, bail, ensure};
use serde::Serialize;
use std::{collections::{HashMap, VecDeque}, fs::{self, File}, io::{self, BufRead, BufReader, Read, Seek, SeekFrom, Write}, net::IpAddr, path::{Path, PathBuf}, process::{Command, Stdio}, sync::{Arc, Mutex}, thread};
use zeroize::Zeroizing;

const MAX_LINES: usize = 1500;
const LOG_LIMIT: u64 = 16 * 1024 * 1024;
const LINE_LIMIT: u64 = 4096;

pub fn repository() -> Result<PathBuf> {
    if let Some(path) = std::env::var_os("SPD_MAKER_REPO") {
        return fs::canonicalize(path).context("SPD_MAKER_REPO is not a readable repository path");
    }
    let source = Path::new(env!("CARGO_MANIFEST_DIR")).join("../..");
    // Installed binaries can be pointed at a different trusted checkout via SPD_MAKER_REPO.
    Ok(fs::canonicalize(source).unwrap_or_else(|_| PathBuf::from(env!("CARGO_MANIFEST_DIR")).join("../..")))
}

pub fn tool(repo: &Path, name: &str) -> Result<PathBuf> {
    let path = repo.join("tools").join(name);
    ensure!(path.is_file(), "Tool not found: {}. Set SPD_MAKER_REPO to the trusted checkout.", path.display());
    Ok(path)
}

pub fn python() -> Result<PathBuf> {
    which::which("python3").or_else(|_| which::which("python")).context("Python 3 is required for the launcher’s Android tools")
}

pub fn loader(repo: &Path) -> Result<PathBuf> {
    let path = repo.join("loader-pc/build/install/spd-pc");
    ensure!(path.join("lib/loader-pc.jar").is_file()
        && path.join("lib/fabric-loader-0.18.4.jar").is_file()
        && ["spd-api.jar", "instance-mod.jar", "api-host.jar", "mod-lua.jar", "mod-multiplayer.jar", "spd-game-bridge.jar"]
            .iter().all(|jar| path.join("builtin").join(jar).is_file())
        && path.join(if cfg!(windows) { "bin/spd-pc.bat" } else { "bin/spd-pc" }).is_file(),
        "SPD Loader installation is missing or incompatible. Run ./gradlew :loader-pc:installDist in the trusted checkout (or set SPD_MAKER_REPO).");
    Ok(path)
}

pub fn command(repo: &Path, instance: &Instance, path: &Path, exe: &Path, jar: &Path,
    lua_dev: bool, audit: bool) -> Result<Command> {
    ensure!(!lua_dev || instance.mode == Mode::Modded, "Lua development mode requires a modded instance");
    let mut command = Command::new(exe);
    downloads::clean_java(&mut command).env_remove("SPD_LUA_PUSH_KEY").current_dir(path).stdin(Stdio::null());
    if cfg!(target_os = "macos") { command.arg("-XstartOnFirstThread"); }
    match instance.mode {
        Mode::Vanilla => {
            let home = path.join("vanilla-home");
            command.arg(property("user.home", &home)).env("XDG_DATA_HOME", &home).arg("-jar").arg(jar);
        }
        Mode::Modded => {
            let dist = loader(repo)?;
            // Fabric's fabric.addMods and the JVM class path both interpret the platform separator.
            let classpath = std::env::join_paths(std::iter::once(dist.join("lib/*")))
                .context("The loader checkout path contains a Java classpath separator")?;
            std::env::join_paths(std::iter::once(dist.join("builtin")))
                .context("The loader checkout path contains a Fabric path separator")?;
            command.arg(property("spd.gameJar", jar)).arg(property("spd.gamedir", path))
                .arg(property("spd.builtinDir", &dist.join("builtin")));
            if lua_dev { command.arg("-Dspd.lua.dev=true"); }
            if audit { command.args(["-Dspd.audit=true", "-Djava.awt.headless=true"]); }
            command.arg("-cp").arg(classpath).arg("dev.spdmaker.launcher.PcBootstrap");
        }
    }
    Ok(command)
}

fn property(name: &str, path: &Path) -> std::ffi::OsString {
    let mut value = std::ffi::OsString::from(format!("-D{name}="));
    value.push(path);
    value
}

fn log_file(path: &Path, name: &str) -> Result<File> {
    let logs = path.join("logs");
    files::dir(&logs)?;
    // Replace the old log rather than truncating a potential hard link.
    let file = tempfile::NamedTempFile::new_in(&logs)?;
    Ok(file.persist(logs.join(name))?)
}

pub fn validate(repo: &Path, instance: &Instance, path: &Path, exe: &Path, jar: &Path) -> Result<()> {
    let installed = mods::inventory(path)?;
    ensure!(instance.mode == Mode::Modded || installed.is_empty(), "Vanilla instance cannot load user mods");
    if instance.mode == Mode::Vanilla { return Ok(()); }
    let mut cmd = command(repo, instance, path, exe, jar, false, true)?;
    let log = Arc::new(Mutex::new(DiskLog { file: log_file(path, "launcher-audit.log")?, left: LOG_LIMIT }));
    let mut child = cmd.stdout(Stdio::piped()).stderr(Stdio::piped()).spawn().context("Starting Fabric validation JVM")?;
    let stdout = pipe(child.stdout.take().context("Missing audit stdout")?, false, Arc::clone(&log), None);
    let stderr = pipe(child.stderr.take().context("Missing audit stderr")?, true, Arc::clone(&log), None);
    let exit = child.wait().context("Waiting for Fabric validation")?;
    let _ = stdout.join();
    let _ = stderr.join();
    if !exit.success() {
        let mut disk = log.lock().unwrap_or_else(|e| e.into_inner());
        disk.file.flush()?;
        let len = disk.file.metadata()?.len();
        disk.file.seek(SeekFrom::Start(len.saturating_sub(12_000)))?;
        let mut tail = Vec::new();
        disk.file.read_to_end(&mut tail)?;
        bail!("Fabric dependency/Mixin validation failed ({exit}):\n{}", String::from_utf8_lossy(&tail));
    }
    Ok(())
}

#[derive(Clone, Serialize)]
pub struct Line { seq: u64, level: &'static str, text: String }

#[derive(Serialize)]
pub struct Output { running: bool, lines: Vec<Line> }

#[derive(Default)]
struct Running { running: bool, seq: u64, lines: VecDeque<Line> }

impl Running {
    fn append(&mut self, level: &'static str, text: String) {
        self.seq += 1;
        if self.lines.len() >= MAX_LINES { self.lines.pop_front(); }
        self.lines.push_back(Line { seq: self.seq, level, text });
    }
}

struct DiskLog { file: File, left: u64 }

fn pipe(reader: impl Read + Send + 'static, error: bool, log: Arc<Mutex<DiskLog>>, state: Option<Arc<Mutex<Running>>>) -> thread::JoinHandle<()> {
    thread::spawn(move || {
        let mut reader = BufReader::new(reader);
        let mut line = Vec::new();
        loop {
            line.clear();
            // Don't allocate an unbounded line; report long output in chunks.
            match reader.by_ref().take(LINE_LIMIT).read_until(b'\n', &mut line) {
                Ok(0) => break,
                Ok(_) => {},
                Err(err) => {
                    if let Some(state) = &state {
                        state.lock().unwrap_or_else(|e| e.into_inner()).append("error", format!("Cannot read game output: {err}"));
                    }
                    break;
                }
            }
            {
                let mut disk = log.lock().unwrap_or_else(|e| e.into_inner());
                let n = disk.left.min(line.len() as u64) as usize;
                if let Err(err) = disk.file.write_all(&line[..n]) {
                    if disk.left > 0 {
                        if let Some(state) = &state {
                            state.lock().unwrap_or_else(|e| e.into_inner()).append("error", format!("Cannot write launcher log: {err}"));
                        }
                    }
                    disk.left = 0;
                } else { disk.left -= n as u64; }
            }
            if let Some(state) = &state {
                let text = String::from_utf8_lossy(&line).trim_end_matches(['\r', '\n']).to_owned();
                let level = if error || text.contains("/ERROR]") || text.contains("Exception") || text.contains("/FATAL]") || text.trim_start().starts_with("at ") { "error" } else { "info" };
                state.lock().unwrap_or_else(|e| e.into_inner()).append(level, text);
            }
        }
    })
}

#[derive(Default)]
pub struct Games(Mutex<HashMap<String, Arc<Mutex<Running>>>>);

impl Games {
    pub fn output(&self, id: &str, after: u64) -> Result<Output> {
        files::identifier(id)?;
        let state = self.0.lock().unwrap_or_else(|e| e.into_inner()).get(id).cloned();
        Ok(match state {
            None => Output { running: false, lines: Vec::new() },
            Some(state) => {
                let state = state.lock().unwrap_or_else(|e| e.into_inner());
                Output { running: state.running, lines: state.lines.iter().filter(|l| l.seq > after).cloned().collect() }
            }
        })
    }

    pub fn idle(&self, id: &str) -> Result<()> {
        let state = self.0.lock().unwrap_or_else(|e| e.into_inner()).get(id).cloned();
        ensure!(!state.is_some_and(|s| s.lock().unwrap_or_else(|e| e.into_inner()).running), "Close the game before changing this instance");
        Ok(())
    }

    pub fn any_running(&self) -> bool {
        self.0.lock().unwrap_or_else(|e| e.into_inner()).values().any(|s| s.lock().unwrap_or_else(|e| e.into_inner()).running)
    }

    pub fn start(&self, instance: &Instance, path: &Path, mut command: Command) -> Result<()> {
        self.idle(&instance.id)?;
        let log = Arc::new(Mutex::new(DiskLog { file: log_file(path, "launcher-game.log")?, left: LOG_LIMIT }));
        let state = self.0.lock().unwrap_or_else(|e| e.into_inner()).entry(instance.id.clone()).or_default().clone();
        let mut child = match command.stdout(Stdio::piped()).stderr(Stdio::piped()).spawn() {
            Ok(child) => child,
            Err(err) => {
                state.lock().unwrap_or_else(|e| e.into_inner()).append("error", format!("Cannot start Java: {err}"));
                return Err(err).context("Cannot start the SPD JVM");
            }
        };
        {
            let mut state = state.lock().unwrap_or_else(|e| e.into_inner());
            state.running = true;
            state.append("info", format!("Started SPD v{} (PID {})", instance.version, child.id()));
        }
        let stdout = pipe(child.stdout.take().context("Missing game stdout")?, false, Arc::clone(&log), Some(Arc::clone(&state)));
        let stderr = pipe(child.stderr.take().context("Missing game stderr")?, true, log, Some(Arc::clone(&state)));
        thread::spawn(move || {
            let status = child.wait();
            let _ = stdout.join();
            let _ = stderr.join();
            let mut state = state.lock().unwrap_or_else(|e| e.into_inner());
            state.running = false;
            match status {
                Ok(exit) if exit.success() => state.append("info", format!("SPD exited ({exit})")),
                Ok(exit) => state.append("error", format!("SPD exited unsuccessfully ({exit}); inspect the preceding console and instance logs")),
                Err(err) => state.append("error", format!("Cannot wait for SPD: {err}")),
            }
        });
        Ok(())
    }
}

pub fn push(repo: &Path, path: &Path, name: &str, address: &str, port: u16,
    key: Zeroizing<String>, consent: bool) -> Result<()> {
    ensure!(consent, "Explicitly confirm sending this mod to the selected device");
    let categories = key.bytes().fold(0u8, |mask, byte| mask | match byte {
        b'A'..=b'Z' => 1,
        b'a'..=b'z' => 2,
        b'0'..=b'9' => 4,
        _ => 8,
    });
    ensure!(key.len() >= 16 && key.bytes().all(|b| (b' '..=b'~').contains(&b)) && categories.count_ones() >= 2,
        "Use 16+ printable ASCII characters from at least two categories");
    ensure!(port != 0, "Port must be between 1 and 65535");
    let ip: IpAddr = address.parse().context("Enter a literal private LAN IP or 127.0.0.1 with adb forward")?;
    let allowed = match ip {
        IpAddr::V4(ip) => ip.is_private() || ip.is_link_local() || ip.is_loopback(),
        IpAddr::V6(ip) => ip.is_unique_local() || ip.is_loopback(),
    };
    ensure!(allowed, "Lua dev push only permits private or loopback destinations");
    files::component(name)?;
    let item = mods::inventory(path)?.into_iter().find(|m| m.name == name && m.kind == Kind::Lua && m.enabled)
        .context("Select an installed, enabled Lua folder")?;
    ensure!(files::resolved(&item.path)?.is_dir(), "Select an installed, enabled Lua folder");
    let snapshot = tempfile::tempdir()?;
    mods::copy_package(&item.path, snapshot.path(), &item.name)?;
    mods::inspect(snapshot.path(), item.name, true, "android")?;
    // The Python helper reads this one child-private environment entry, never argv.
    let result = Command::new(python()?).arg("-I").arg(tool(repo, "spd_debug.py")?)
        .arg("--host").arg(ip.to_string()).arg("--port").arg(port.to_string()).arg("push").arg(snapshot.path())
        .env("SPD_DEBUG_PASSWORD", key.as_str()).stdin(Stdio::null()).output()
        .context("Could not start the Lua push helper")?;
    if !result.status.success() {
        let diagnostic = String::from_utf8_lossy(&result.stderr).replace(key.as_str(), "[redacted]");
        let detail: String = diagnostic.lines().skip_while(|line| !line.starts_with("SPDDBG2:"))
            .collect::<Vec<_>>().join("\n").chars().take(4096).collect();
        ensure!(!detail.is_empty(), "Lua push failed. Check the target address and the remote debug listener.");
        bail!("{detail}");
    }
    Ok(())
}
