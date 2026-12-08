use crate::{downloads, files, games, instances::{Instance, Mode, Store}, mods::{self, Kind}};
use anyhow::{Context, Result, ensure};
use serde::{Deserialize, Serialize};
use std::{collections::HashMap, fs::{self, File}, io::Write, path::Path, process::{Command, Stdio}};
use zip::{CompressionMethod, ZipWriter, write::SimpleFileOptions};

#[derive(Clone, Copy, Debug, Deserialize, Eq, PartialEq, Serialize)]
#[serde(rename_all = "lowercase")]
pub enum Platform { Pc, Android }

#[derive(Deserialize, Serialize)]
#[serde(deny_unknown_fields)]
struct Manifest { format: u32, platform: Platform, instance: Instance }

#[derive(Default)]
struct Paths(HashMap<String, (String, bool, bool)>);

impl Paths {
    fn add(&mut self, path: &str, directory: bool) -> Result<()> {
        let mut components = path.split('/').peekable();
        let mut full = String::new();
        while let Some(component) = components.next() {
            if !full.is_empty() { full.push('/'); }
            full.push_str(component);
            let explicit = components.peek().is_none();
            let is_dir = !explicit || directory;
            let entry = self.0.entry(full.to_lowercase()).or_insert_with(|| (full.clone(), is_dir, false));
            ensure!(entry.0 == full && entry.1 == is_dir && !(explicit && entry.2), "Duplicate or conflicting archive path: {path}");
            entry.2 |= explicit;
        }
        Ok(())
    }
}

pub fn import(store: &Store, path: &Path, consent: bool) -> Result<Instance> {
    ensure!(consent, "Import only packs whose authors and mods you trust");
    files::require_abs(path)?;
    let meta = files::ordinary(path)?;
    ensure!(meta.is_file() && meta.len() <= files::PACK_LIMIT, "Invalid or oversized .spdpack file");
    let mut zip = files::open_zip(path, PACK_ENTRIES).context("Invalid .spdpack ZIP")?;
    let mut paths = Paths::default();
    let mut manifest = None;
    let mut entries = Vec::new();
    let mut remaining = files::PACK_LIMIT;
    for i in 0..zip.len() {
        let entry = zip.by_index(i)?;
        let dir = entry.is_dir();
        ensure!(!entry.encrypted() && !entry.is_symlink(), "Encrypted or link ZIP members are not allowed");
        if let Some(mode) = entry.unix_mode() {
            let kind = mode & 0o170000;
            ensure!(kind == 0 || kind == if dir { 0o040000 } else { 0o100000 }, "Special ZIP member not allowed");
        }
        let name = std::str::from_utf8(entry.name_raw())?;
        let name = if dir { name.strip_suffix('/').context("Directory ZIP entry is missing its slash")? } else { name };
        let relative = files::mod_path(name, 2)?;
        paths.add(name, dir)?;
        if name == "spdpack.json" && !dir {
            manifest = Some(serde_json::from_slice::<Manifest>(&files::read_small(entry, files::MANIFEST_LIMIT)?)?);
        } else {
            let parts = name.split('/').collect::<Vec<_>>();
            ensure!(parts[0] == "mods" && (dir || (parts.len() == 2 && parts[1].ends_with(".jar")) || parts.len() >= 3),
                "Only mod payloads are allowed in .spdpack: {name}");
            if !dir && parts.len() >= 3 {
                ensure!(mods::lua_resource(&parts[2..].join("/")), "Unsupported Lua resource: {name}");
            }
            let size = entry.size();
            ensure!(size <= files::MOD_LIMIT && size <= remaining && (!dir || size == 0), "Archive exceeds size limits");
            remaining -= size;
            if !dir { entries.push((i, relative, size)); }
        }
    }
    let Manifest { format, platform, instance } = manifest.context("Missing spdpack.json")?;
    ensure!(format == 1 && platform == Platform::Pc, "Only format-1 PC packs can be imported here");
    ensure!(instance.mode == Mode::Modded || entries.is_empty(), "Vanilla packs cannot contain mods");
    let stage = store.stage(&instance)?;
    for (index, relative, size) in entries {
        let target = stage.path().join(relative);
        fs::create_dir_all(target.parent().context("Payload path has no parent")?)?;
        ensure!(files::copy_limit(zip.by_index(index)?, File::create_new(target)?, size)? == size, "ZIP member size mismatch");
    }
    mods::inventory(stage.path())?;
    store.publish(stage, instance)
}

const PACK_ENTRIES: usize = 16_384;
const ANDROID_PACK_LIMIT: u64 = 256 * 1024 * 1024;
const ANDROID_DEX_LIMIT: u64 = 32 * 1024 * 1024;

fn verify_dex_archive(path: &Path) -> Result<()> {
    let meta = files::ordinary(path)?;
    ensure!(meta.is_file() && meta.len() <= ANDROID_DEX_LIMIT, "Converted D8 JAR exceeds the 32 MiB Android limit");
    let mut zip = files::open_zip(path, PACK_ENTRIES)?;
    ensure!(zip.by_name("classes.dex").is_ok_and(|entry| entry.is_file()), "Converted D8 JAR is missing classes.dex");
    let mut total = 0u64;
    let mut paths = Paths::default();
    for index in 0..zip.len() {
        let entry = zip.by_index(index)?;
        let name = entry.name().trim_end_matches('/');
        files::mod_path(name, 0)?;
        ensure!(!entry.encrypted() && !entry.is_symlink() && (!entry.is_dir() || entry.size() == 0),
            "Invalid D8 archive member: {name}");
        paths.add(name, entry.is_dir())?;
        total = total.checked_add(entry.size()).context("Invalid D8 archive size")?;
        ensure!(total <= ANDROID_DEX_LIMIT, "Expanded D8 JAR exceeds the Android limit");
    }
    Ok(())
}

pub fn export(store: &Store, repo: &Path, instance: Instance, source: &Path, output: &Path,
    platform: Platform, java: &str) -> Result<()> {
    files::require_abs(output)?;
    ensure!(output.extension().and_then(|ext| ext.to_str()) == Some("spdpack"), "Choose an output path ending in .spdpack");
    ensure!(!output.exists(), "Choose a new file; existing packs are not overwritten");
    let items: Vec<_> = mods::inventory(source)?.into_iter().filter(|item| item.enabled).collect();
    let mut staged = None;
    if platform == Platform::Android {
        ensure!(instance.mode == Mode::Modded, "Android packs require the audited modded kernel");
        // Validate all mods before the conversion tool or Java is started.
        for item in &items {
            mods::inspect(&item.path, item.name.clone(), true, "android").with_context(|| format!("Checking Android compatibility of {}", item.name))?;
        }
        let stage = tempfile::tempdir()?;
        if items.iter().any(|m| m.kind == Kind::Api) {
            let exe = downloads::java(&store.root, java)?;
            let java_home = exe.parent().and_then(Path::parent).context("Cannot locate JAVA_HOME for D8")?;
            let api = games::loader(repo)?.join("builtin/spd-api.jar");
            let sdk = std::env::var_os("ANDROID_HOME").or_else(|| std::env::var_os("ANDROID_SDK_ROOT"))
                .context("Set ANDROID_HOME to Android SDK Platform 36 and Build Tools 36.0.0")?;
            let sdk = fs::canonicalize(sdk).context("Android SDK path is not usable")?;
            ensure!(sdk.join("build-tools/36.0.0/lib/d8.jar").is_file() && sdk.join("platforms/android-36/android.jar").is_file(),
                "D8 export needs Android SDK Platform 36 and Build Tools 36.0.0");
            for item in items.iter().filter(|m| m.kind == Kind::Api) {
                let target = stage.path().join(&item.name);
                let mut command = Command::new(games::python()?);
                let result = downloads::clean_java(&mut command).env("JAVA_HOME", java_home).env("ANDROID_HOME", &sdk)
                    .arg("-I").arg(games::tool(repo, "package_api_mod.py")?).arg(&item.path).arg(&target).arg("--api").arg(&api)
                    .stdin(Stdio::null()).output().context("Running tools/package_api_mod.py")?;
                ensure!(result.status.success(), "D8 failed for {}:\n{}", item.name,
                    String::from_utf8_lossy(&result.stderr[..result.stderr.len().min(8192)]));
                verify_dex_archive(&target).with_context(|| format!("Checking D8 output for {}", item.name))?;
            }
        }
        staged = Some(stage);
    } else {
        ensure!(instance.mode == Mode::Modded || items.is_empty(), "Vanilla packs cannot contain mods");
    }
    let manifest = serde_json::to_vec_pretty(&Manifest { format: 1, platform, instance })?;
    let output_dir = output.parent().context("Output path has no parent")?;
    let mut temp = tempfile::NamedTempFile::new_in(output_dir)?;
    let mut zip = ZipWriter::new(temp.as_file_mut());
    let options = SimpleFileOptions::default().compression_method(CompressionMethod::Deflated).unix_permissions(0o644);
    zip.start_file("spdpack.json", options)?;
    zip.write_all(&manifest)?;
    let pack_limit = if platform == Platform::Android { ANDROID_PACK_LIMIT } else { files::PACK_LIMIT };
    let mut remaining = pack_limit - manifest.len() as u64;
    let mut count = 1;
    let mut paths = Paths::default();
    let mut payload = |name: String, source: &mut dyn std::io::Read, size: u64, permissions| -> Result<()> {
        files::mod_path(&name, 2)?;
        paths.add(&name, false)?;
        ensure!(count < PACK_ENTRIES && size <= remaining && size <= files::MOD_LIMIT, "Mod pack exceeds size limits");
        count += 1;
        remaining -= size;
        zip.start_file(name, options.unix_permissions(permissions))?;
        ensure!(files::copy_limit(source, &mut zip, size)? == size, "Mod file size changed during export");
        Ok(())
    };
    for item in items {
        if item.kind == Kind::Lua && files::resolved(&item.path)?.is_dir() {
            for (relative, path, size) in mods::lua_files(&item.path)? {
                payload(format!("mods/{}/{relative}", item.name), &mut File::open(path)?, size, 0o644)?;
            }
        } else if item.kind == Kind::Lua && platform == Platform::Android {
            // The Android .spdpack importer expects standalone Lua mods as directories.
            let mut archive = files::open_zip(&item.path, mods::ARCHIVE_ENTRIES)?;
            for index in 0..archive.len() {
                let mut entry = archive.by_index(index)?;
                let relative = std::str::from_utf8(entry.name_raw())?;
                if entry.is_dir() || !mods::lua_resource(relative) { continue; }
                let size = entry.size();
                payload(format!("mods/{}/{relative}", item.id), &mut entry, size, 0o644)?;
            }
        } else {
            let converted = staged.as_ref().filter(|_| item.kind == Kind::Api);
            let path = converted.map_or(item.path, |stage| stage.path().join(&item.name));
            let size = if converted.is_some() { files::ordinary(&path)? } else { files::resolved(&path)? }.len();
            let mode = if converted.is_some() { 0o444 } else { 0o644 };
            payload(format!("mods/{}", item.name), &mut File::open(path)?, size, mode)?;
        }
    }
    zip.finish()?;
    ensure!(temp.as_file().metadata()?.len() <= pack_limit, "Compressed mod pack exceeds size limit");
    temp.as_file().sync_all()?;
    temp.persist_noclobber(output)?;
    Ok(())
}

#[cfg(test)]
mod tests {
    use super::*;
    #[test]
    fn path_aliases_and_traversal() {
        for unsafe_name in ["../x", "mods/../x", "mods/CON.jar", "C:x", "mods/./x", "mods//x", "mods/a\\b"] {
            assert!(files::portable_path(unsafe_name).is_err());
        }
        let mut paths = Paths::default();
        paths.add("mods/demo/spd.mod.json", false).unwrap();
        assert!(paths.add("mods/Demo/main.lua", false).is_err());
        assert!(paths.add("mods/demo", false).is_err());
        assert!(paths.add("mods/demo/spd.mod.json", false).is_err());
        paths.add("mods/demo", true).unwrap();
    }

    #[test]
    fn pc_pack_round_trip_and_consent() {
        let dir = tempfile::tempdir().unwrap();
        let source = Store::open(dir.path().join("source")).unwrap();
        let instance = source.create(Instance { id: "demo".into(), name: "Demo".into(), version: "4.0.3".into(), mode: Mode::Modded }).unwrap();
        let (_, game) = source.get(&instance.id).unwrap();
        let lua = game.join("mods/lua_demo");
        fs::create_dir(&lua).unwrap();
        fs::write(lua.join("spd.mod.json"), br#"{"id":"lua_demo","version":"1.0.0","platform":"universal","environment":"client","lua_entry":"main.lua","depends":{"spd_lua":"=1.0.0"}}"#).unwrap();
        fs::write(lua.join("main.lua"), "return {}").unwrap();
        fs::write(game.join("config/lua-push.properties"), "key=secret").unwrap();
        let pack = dir.path().join("demo.spdpack");
        export(&source, dir.path(), instance, &game, &pack, Platform::Pc, "system").unwrap();
        let target = Store::open(dir.path().join("target")).unwrap();
        assert!(import(&target, &pack, false).is_err());
        assert!(target.list().unwrap().is_empty());
        let entry = import(&target, &pack, true).unwrap();
        let (_, imported) = target.get(&entry.id).unwrap();
        assert_eq!(mods::inventory(&imported).unwrap().len(), 1);
        assert!(!imported.join("config/lua-push.properties").exists());
        assert!(import(&target, &pack, true).is_err());
    }
}
