use crate::files;
use anyhow::{Context, Result, bail, ensure};
use flate2::read::MultiGzDecoder;
use reqwest::{
    Url,
    blocking::{Client, Response},
    header::{ACCEPT, ACCEPT_ENCODING},
    redirect::Policy,
};
use serde::{Deserialize, Serialize, de::DeserializeOwned};
use sha2::{Digest, Sha256};
use std::{
    collections::{HashMap, hash_map::Entry},
    env,
    fs::{self, File, OpenOptions},
    io::{self, Read, Seek, Write},
    path::{Path, PathBuf},
    process::Command,
    time::Duration,
};
use tempfile::{NamedTempFile, TempDir};

const SPD_API: &str = "https://api.github.com/repos/00-Evan/shattered-pixel-dungeon/releases";
const SPD_DOWNLOAD: &str = "https://github.com/00-Evan/shattered-pixel-dungeon/releases/download";
// This is the upstream JAR the v4.0.3 loader was built against, not a modded JAR.
const SPD_4_0_3_SHA256: &str = "0976b88673e442e8ec054e00f21d77fff048db271d09a59bb247337695e883be";
const MAX_PAGE: u32 = 1_000;
const MAX_METADATA: u64 = 4 * 1024 * 1024;
const MAX_DOWNLOAD: u64 = 256 * 1024 * 1024;
const MAX_EXPANDED: u64 = 512 * 1024 * 1024;
const MAX_TAR_BYTES: u64 = MAX_EXPANDED + 32 * 1024 * 1024;
const MAX_ENTRIES: usize = 16_384;

#[derive(Debug, Serialize)]
pub struct Release {
    pub version: String,
    pub size: u64,
}

#[derive(Deserialize)]
struct GitHubRelease {
    tag_name: String,
    draft: bool,
    prerelease: bool,
    assets: Vec<GitHubAsset>,
}

#[derive(Deserialize)]
struct GitHubAsset {
    name: String,
    size: u64,
    digest: Option<String>,
    browser_download_url: String,
}

struct Download {
    url: Url,
    size: u64,
    sha256: String,
}

fn validate_download(size: u64, sha256: &str) -> Result<()> {
    ensure!((1..=MAX_DOWNLOAD).contains(&size), "Invalid download size: {size}");
    ensure!(
        sha256.len() == 64 && sha256.bytes().all(|b| b.is_ascii_hexdigit()),
        "Invalid SHA-256 digest"
    );
    Ok(())
}

impl Download {
    fn new(url: Url, size: u64, sha256: &str) -> Result<Self> {
        validate_download(size, sha256)?;
        Ok(Self { url, size, sha256: sha256.to_ascii_lowercase() })
    }
}

fn stable_tag(tag: &str) -> bool {
    let Some(version) = tag.strip_prefix('v') else { return false };
    let mut numbers = version.split('.');
    (0..3).all(|_| {
        numbers.next().is_some_and(|n| {
            !n.is_empty() && n.len() <= 9 && n.bytes().all(|c| c.is_ascii_digit())
                && (n == "0" || !n.starts_with('0'))
        })
    }) && numbers.next().is_none()
}

const JAR_PREFIX: &str = "ShatteredPD-";
const JAR_SUFFIX: &str = "-Java.jar";

fn game_asset(release: &GitHubRelease) -> Result<(&GitHubAsset, &str)> {
    ensure!(
        !release.draft && !release.prerelease && stable_tag(&release.tag_name),
        "Not a stable Shattered Pixel Dungeon release"
    );
    let mut assets = release.assets.iter().filter(|a| {
        a.name.strip_prefix(JAR_PREFIX).and_then(|name| name.strip_suffix(JAR_SUFFIX))
            == Some(release.tag_name.as_str())
    });
    let asset = assets.next().context("No official Java JAR for this release")?;
    ensure!(assets.next().is_none(), "Ambiguous Java JAR assets");
    let digest = asset.digest.as_deref().and_then(|d| d.strip_prefix("sha256:"))
        .context("Official Java JAR has no GitHub SHA-256 digest")?;
    if release.tag_name == "v4.0.3" {
        ensure!(digest.eq_ignore_ascii_case(SPD_4_0_3_SHA256), "v4.0.3 SHA-256 differs from the loader pin");
    }
    let asset_path = asset.browser_download_url.strip_prefix(SPD_DOWNLOAD)
        .and_then(|path| path.strip_prefix('/')).and_then(|path| path.split_once('/'));
    ensure!(asset_path == Some((release.tag_name.as_str(), asset.name.as_str())), "Unexpected GitHub Java JAR URL");
    validate_download(asset.size, digest)?;
    Ok((asset, digest))
}

pub fn releases(page: u32) -> Result<Vec<Release>> {
    ensure!((1..=MAX_PAGE).contains(&page), "Release page must be between 1 and {MAX_PAGE}");
    let client = client()?;
    let entries: Vec<GitHubRelease> = metadata(&client, &format!("{SPD_API}?per_page=30&page={page}"))?;
    Ok(entries.into_iter().filter_map(|entry| {
        let size = game_asset(&entry).ok()?.0.size;
        Some(Release { version: entry.tag_name.strip_prefix('v')?.to_owned(), size })
    }).collect())
}

pub fn game(root: &Path, version: &str) -> Result<PathBuf> {
    let tag = format!("v{version}");
    ensure!(stable_tag(&tag), "Invalid stable SPD version: {version:?}");
    let client = client()?;
    let release: GitHubRelease = metadata(&client, &format!("{SPD_API}/tags/{tag}"))?;
    ensure!(release.tag_name == tag, "GitHub returned a different release tag");
    let (asset, digest) = game_asset(&release).with_context(|| format!("Selecting SPD {tag}"))?;
    let spec = Download { url: Url::parse(&asset.browser_download_url)?, size: asset.size, sha256: digest.to_ascii_lowercase() };
    let path = cache_dir(root, "versions")?.join(&asset.name);
    cached_download(&client, &spec, &path)?;
    Ok(path)
}

fn on_host(url: &Url, host: &str) -> bool {
    url.scheme() == "https" && url.host_str() == Some(host) && url.port().is_none()
        && url.username().is_empty() && url.password().is_none() && url.fragment().is_none()
}

fn release_cdn(url: &Url) -> bool {
    ["release-assets.githubusercontent.com", "objects.githubusercontent.com", "github-releases.githubusercontent.com"]
        .into_iter().any(|host| on_host(url, host))
}

fn client() -> Result<Client> {
    Ok(Client::builder()
        .use_rustls_tls()
        .https_only(true)
        .user_agent("spd-maker-launcher")
        .connect_timeout(Duration::from_secs(10))
        .timeout(Duration::from_secs(180))
        .redirect(Policy::custom(|attempt| {
            // Neither metadata provider needs redirects. Only a GitHub asset request
            // may take a bounded number of hops to GitHub's release CDN.
            if attempt.previous().len() <= 4
                && attempt.previous().first().is_some_and(|url| on_host(url, "github.com"))
                && release_cdn(attempt.url())
            {
                attempt.follow()
            } else {
                attempt.error("unexpected download redirect")
            }
        }))
        .build()?)
}

fn response(client: &Client, url: &Url, accept: &str, limit: u64) -> Result<Response> {
    let res = client.get(url.clone()).header(ACCEPT, accept).header(ACCEPT_ENCODING, "identity")
        .send().map_err(reqwest::Error::without_url)
        .with_context(|| format!("Requesting {}{}", url.host_str().unwrap_or_default(), url.path()))?;
    ensure!(res.status().is_success(), "HTTP {} for {}", res.status(), url.path());
    ensure!(res.content_length().is_none_or(|size| size <= limit), "Response exceeds {limit} bytes");
    Ok(res)
}

fn metadata<T: DeserializeOwned>(client: &Client, url: &str) -> Result<T> {
    let url = Url::parse(url)?;
    let accept = if on_host(&url, "api.github.com") {
        "application/vnd.github+json"
    } else {
        ensure!(on_host(&url, "api.adoptium.net"), "Unexpected metadata host");
        "application/json"
    };
    let bytes = files::read_small(response(client, &url, accept, MAX_METADATA)?, MAX_METADATA)?;
    serde_json::from_slice(&bytes).with_context(|| format!("Invalid metadata from {}", url.path()))
}

fn cache_dir(root: &Path, name: &str) -> Result<PathBuf> {
    let root = std::path::absolute(root)?;
    fs::create_dir_all(&root)?;
    let path = root.join(name);
    files::dir(&path)?;
    Ok(path)
}

// Stream exact-length content, applying the same SHA-256 check to downloads and disk.
fn check_bytes(src: impl Read, mut dest: impl Write, spec: &Download) -> Result<()> {
    let mut src = src.take(spec.size + 1);
    let mut hash = Sha256::new();
    let mut buf = [0; 32 * 1024];
    let mut size = 0;
    loop {
        let n = match src.read(&mut buf) {
            Err(e) if e.kind() == io::ErrorKind::Interrupted => continue,
            result => result?,
        };
        if n == 0 { break; }
        size += n as u64;
        ensure!(size <= spec.size, "Download is longer than its advertised size");
        hash.update(&buf[..n]);
        dest.write_all(&buf[..n])?;
    }
    ensure!(size == spec.size, "Download size mismatch: expected {}, got {size}", spec.size);
    ensure!(format!("{:x}", hash.finalize()) == spec.sha256, "SHA-256 mismatch");
    Ok(())
}

fn verified_file(path: &Path, spec: &Download) -> Result<File> {
    let info = files::ordinary(path)?;
    ensure!(info.is_file() && info.len() == spec.size, "Invalid cached file size or type");
    let mut file = File::open(path)?;
    check_bytes(&mut file, io::sink(), spec)?;
    Ok(file)
}

fn cached_download(client: &Client, spec: &Download, path: &Path) -> Result<File> {
    if let Ok(file) = verified_file(path, spec) {
        return Ok(file);
    }
    ensure!(on_host(&spec.url, "github.com"), "Unexpected download host");
    let res = response(client, &spec.url, "application/octet-stream", spec.size)?;
    ensure!(res.content_length().is_none_or(|size| size == spec.size), "Advertised download size mismatch");
    publish_download(res, spec, path)
}

fn publish_download(source: impl Read, spec: &Download, path: &Path) -> Result<File> {
    let parent = path.parent().context("Missing download directory")?;
    let mut staged = NamedTempFile::new_in(parent)?;
    check_bytes(source, &mut staged, spec).with_context(|| format!("Verifying {}", spec.url.path()))?;
    staged.as_file().sync_all()?;
    staged.persist(path).with_context(|| format!("Publishing {}", path.display()))
}

pub fn clean_java(cmd: &mut Command) -> &mut Command {
    for name in ["JAVA_TOOL_OPTIONS", "JDK_JAVA_OPTIONS", "_JAVA_OPTIONS", "IBM_JAVA_OPTIONS", "OPENJ9_JAVA_OPTIONS", "CLASSPATH"] {
        cmd.env_remove(name);
    }
    cmd
}

fn java_executable() -> &'static str {
    if cfg!(windows) { "java.exe" } else { "java" }
}

fn java_major(output: &str) -> Option<u32> {
    output.lines().find_map(|line| {
        let version = line.trim().strip_prefix("openjdk version \"")
            .or_else(|| line.trim().strip_prefix("java version \""))?
            .split_once('"')?.0;
        version.strip_prefix("1.").unwrap_or(version).split(['.', '-', '+', '_']).next()?.parse().ok()
    })
}

fn probe_java(path: &Path) -> Result<u32> {
    let output = clean_java(&mut Command::new(path)).arg("-version").output()
        .with_context(|| format!("Running {} -version", path.display()))?;
    ensure!(output.status.success(), "{} -version exited with {}", path.display(), output.status);
    java_major(&String::from_utf8_lossy(&output.stderr))
        .or_else(|| java_major(&String::from_utf8_lossy(&output.stdout)))
        .with_context(|| format!("Unrecognized Java version from {}", path.display()))
}

fn system_java() -> Result<PathBuf> {
    let home = env::var_os("JAVA_HOME").filter(|value| !value.is_empty())
        .map(|value| PathBuf::from(value).join("bin"));
    let path = env::var_os("PATH");
    for dir in home.into_iter().chain(path.as_deref().into_iter().flat_map(env::split_paths)) {
        // An empty PATH entry does not opt the launcher into executing from its working directory.
        if dir.as_os_str().is_empty() { continue; }
        let java = std::path::absolute(dir.join(java_executable()))?;
        if java.is_file() && probe_java(&java).is_ok_and(|major| major >= 17) {
            return Ok(java);
        }
    }
    bail!("Java 17 or newer was not found; set JAVA_HOME, update PATH, or select a managed runtime")
}

#[derive(Clone, Copy)]
struct Platform {
    os: &'static str,
    arch: &'static str,
}

impl Platform {
    fn current() -> Result<Self> {
        Self::from_target(env::consts::OS, env::consts::ARCH)
    }

    fn from_target(os: &str, arch: &str) -> Result<Self> {
        let os = match os {
            "linux" => "linux",
            "windows" => "windows",
            "macos" => "mac",
            _ => bail!("No managed Temurin runtime for OS {os}"),
        };
        let arch = match arch {
            "x86_64" => "x64",
            "aarch64" => "aarch64",
            _ => bail!("No managed Temurin runtime for architecture {arch}"),
        };
        Ok(Self { os, arch })
    }

    fn is_zip(self) -> bool { self.os == "windows" }

    fn extension(self) -> &'static str { if self.is_zip() { ".zip" } else { ".tar.gz" } }

    fn launcher(self) -> &'static Path {
        Path::new(match self.os {
            "windows" => "bin/java.exe",
            "mac" => "Contents/Home/bin/java",
            _ => "bin/java",
        })
    }
}

#[derive(Deserialize)]
struct TemurinRelease {
    vendor: String,
    version: TemurinVersion,
    binary: TemurinBinary,
}

#[derive(Deserialize)]
struct TemurinVersion { major: u32 }

#[derive(Deserialize)]
struct TemurinBinary {
    os: String,
    architecture: String,
    image_type: String,
    jvm_impl: String,
    package: Option<TemurinPackage>,
}

#[derive(Deserialize)]
struct TemurinPackage {
    name: String,
    link: String,
    checksum: String,
    size: u64,
}

fn temurin_download(entries: Vec<TemurinRelease>, major: u32, platform: Platform) -> Result<Download> {
    let binary = entries.into_iter().find_map(|entry| {
        let binary = entry.binary;
        (entry.vendor == "eclipse" && entry.version.major == major && binary.os == platform.os
            && binary.architecture == platform.arch && binary.image_type == "jre" && binary.jvm_impl == "hotspot")
            .then_some(binary.package).flatten()
    }).with_context(|| format!("Adoptium has no Temurin {major} JRE for {} {}; choose another Java runtime", platform.os, platform.arch))?;
    let prefix = format!("OpenJDK{major}U-jre_{}_{}_hotspot_", platform.arch, platform.os);
    ensure!(binary.name.starts_with(&prefix) && binary.name.ends_with(platform.extension()), "Unexpected Temurin package name");
    files::component(&binary.name)?;
    let url = Url::parse(&binary.link).context("Invalid Temurin package URL")?;
    let repo = format!("/adoptium/temurin{major}-binaries/releases/download/");
    ensure!(on_host(&url, "github.com") && url.query().is_none()
        && url.path().strip_prefix(&repo).and_then(|path| path.split_once('/'))
            .is_some_and(|(tag, name)| tag.starts_with(&format!("jdk-{major}.")) && name == binary.name),
        "Unexpected Temurin package URL");
    Download::new(url, binary.size, &binary.checksum)
}

pub fn java(root: &Path, java: &str) -> Result<PathBuf> {
    let major = match java {
        "system" => return system_java(),
        "17" => 17,
        "21" => 21,
        _ => bail!("Invalid Java selection: {java:?}"),
    };
    let platform = Platform::current()?;
    let client = client()?;
    // Query the vendor for availability (e.g. Windows ARM64 does not have a native 17 JRE).
    let url = format!("https://api.adoptium.net/v3/assets/latest/{major}/hotspot?architecture={}&image_type=jre&os={}&vendor=eclipse", platform.arch, platform.os);
    let spec = temurin_download(metadata(&client, &url)?, major, platform)?;
    let dir = cache_dir(root, "runtimes")?;
    let stem = format!("temurin-{major}-{}-{}-{}", platform.os, platform.arch, spec.sha256);
    let archive = dir.join(format!("{stem}{}", platform.extension()));
    let image = dir.join(&stem);
    // Serialize archive replacement and image repair, including between launcher processes.
    let lock_path = dir.join(format!("{stem}.lock"));
    let lock = OpenOptions::new().read(true).write(true).create_new(true).open(&lock_path)
        .or_else(|err| {
            if err.kind() != io::ErrorKind::AlreadyExists { return Err(err); }
            let meta = fs::symlink_metadata(&lock_path)?;
            if files::reparse(&meta) || !meta.is_file() {
                return Err(io::Error::new(io::ErrorKind::InvalidData, "Not a regular runtime lock file"));
            }
            OpenOptions::new().read(true).write(true).open(&lock_path)
        })?;
    lock.lock().context("Acquiring the runtime cache lock")?;
    let mut archive = cached_download(&client, &spec, &archive)?;
    if let Ok(executable) = read_image(&mut archive, platform, &image, false) {
        return Ok(image.join(executable));
    }

    let stage = TempDir::new_in(&dir)?;
    let staged = stage.path().join("image");
    fs::create_dir(&staged)?;
    let executable = read_image(&mut archive, platform, &staged, true).context("Extracting verified Temurin JRE")?;
    ensure!(probe_java(&staged.join(&executable))? == major, "Temurin did not report Java {major}");

    // Publish the complete image in a single rename; never extract over an existing tree.
    let old = stage.path().join("old");
    let replaced = match fs::rename(&image, &old) {
        Ok(()) => true,
        Err(e) if e.kind() == io::ErrorKind::NotFound => false,
        Err(e) => return Err(e).context("Moving corrupt runtime aside"),
    };
    if let Err(err) = fs::rename(&staged, &image) {
        if replaced { fs::rename(old, &image).context("Restoring previous runtime after a failed install")?; }
        return Err(err).context("Publishing the Temurin runtime");
    }
    Ok(image.join(executable))
}

#[derive(Clone, Copy)]
struct RuntimeFile { size: u64, mode: u32 }

enum Member {
    Directory,
    File(RuntimeFile),
    Link(PathBuf),
}

struct Image<'a> {
    root: &'a Path,
    install: bool,
    members: HashMap<PathBuf, Member>,
    remaining: u64,
}

fn archive_path(name: &str, directory: bool) -> Result<PathBuf> {
    let name = name.trim_start_matches("./");
    ensure!(!name.starts_with('/'), "Absolute archive path");
    if directory {
        let name = name.strip_suffix('/').unwrap_or(name);
        if name == "." || name.is_empty() { return Ok(PathBuf::new()); }
        files::portable_path(name)
    } else {
        files::portable_path(name)
    }
}

fn sym_target(link: &Path, raw: &str) -> Result<PathBuf> {
    // Interpret POSIX relative link targets without ever asking the filesystem to follow them.
    ensure!(raw.len() <= 480 && raw.split('/').count() <= 12, "Archive link target is too long or deep");
    let mut target = link.parent().context("Missing link parent")?.to_path_buf();
    for part in raw.split('/') {
        match part {
            "." => (),
            ".." => ensure!(target.pop(), "Archive link escapes the runtime"),
            name => { files::component(name)?; target.push(name); }
        }
    }
    Ok(target)
}

impl Image<'_> {
    fn insert(&mut self, path: PathBuf, member: Member) -> Result<()> {
        ensure!(self.members.len() < MAX_ENTRIES, "Too many runtime files/directories");
        match self.members.entry(path) {
            Entry::Vacant(entry) => { entry.insert(member); }
            Entry::Occupied(entry) => bail!("Duplicate or conflicting archive member: {}", entry.key().display()),
        }
        Ok(())
    }

    fn directory(&mut self, path: &Path) -> Result<()> {
        if path.as_os_str().is_empty() { return Ok(()); }
        if let Some(member) = self.members.get(path) {
            ensure!(matches!(member, Member::Directory), "Archive directory conflicts with a file");
            return Ok(());
        }
        self.directory(path.parent().context("Missing directory parent")?)?;
        let local = self.root.join(path);
        if self.install {
            fs::create_dir(&local)?;
        } else {
            ensure!(files::ordinary(&local)?.is_dir(), "Invalid cached runtime directory: {}", local.display());
        }
        self.insert(path.to_path_buf(), Member::Directory)
    }

    fn regular(&mut self, path: PathBuf, info: RuntimeFile, source: impl Read) -> Result<()> {
        self.directory(path.parent().context("Missing file parent")?)?;
        let local = self.root.join(&path);
        self.insert(path, Member::File(info))?;
        Self::file(self.install, &mut self.remaining, &local, info, source)
    }

    fn file(install: bool, remaining: &mut u64, local: &Path, info: RuntimeFile, mut source: impl Read) -> Result<()> {
        *remaining = remaining.checked_sub(info.size).context("Runtime exceeds the extraction size limit")?;
        if install {
            let mut file = OpenOptions::new().write(true).create_new(true).open(local)?;
            ensure!(files::copy_limit(&mut source, &mut file, info.size)? == info.size, "Truncated archive member");
            #[cfg(unix)]
            {
                use std::os::unix::fs::PermissionsExt;
                file.set_permissions(fs::Permissions::from_mode(info.mode))?;
            }
        } else {
            let meta = files::ordinary(local)?;
            ensure!(meta.is_file() && meta.len() == info.size, "Invalid cached runtime file: {}", local.display());
            #[cfg(unix)]
            {
                use std::os::unix::fs::PermissionsExt;
                ensure!(meta.permissions().mode() & 0o7777 == info.mode, "Cached runtime file permissions changed: {}", local.display());
            }
            let mut old = File::open(local)?;
            let (mut a, mut b) = ([0; 16 * 1024], [0; 16 * 1024]);
            let mut left = info.size;
            while left != 0 {
                let n = left.min(a.len() as u64) as usize;
                source.read_exact(&mut a[..n])?;
                old.read_exact(&mut b[..n])?;
                ensure!(a[..n] == b[..n], "Cached runtime file changed: {}", local.display());
                left -= n as u64;
            }
            ensure!(source.read(&mut a[..1])? == 0 && old.read(&mut b[..1])? == 0, "Runtime file size changed");
        }
        Ok(())
    }

    fn link(&mut self, path: PathBuf, target: PathBuf) -> Result<()> {
        self.directory(path.parent().context("Missing link parent")?)?;
        self.insert(path, Member::Link(target))
    }

    fn materialize_links(&mut self) -> Result<()> {
        // Temurin uses links for duplicate notices. Only direct, in-archive regular
        // file targets are allowed; copy them so no links exist in the installed tree.
        for (path, member) in &self.members {
            let Member::Link(target) = member else { continue; };
            let Some(Member::File(info)) = self.members.get(target) else {
                bail!("Runtime link does not target an archive file: {}", path.display());
            };
            Self::file(self.install, &mut self.remaining, &self.root.join(path), *info,
                File::open(self.root.join(target))?)?;
        }
        Ok(())
    }

    fn count_known_files(&self, dir: &Path) -> Result<usize> {
        let mut count = 0;
        for child in fs::read_dir(self.root.join(dir))? {
            let child = child?;
            let path = dir.join(child.file_name());
            count += 1;
            match self.members.get(&path) {
                Some(Member::Directory) => count += self.count_known_files(&path)?,
                Some(Member::File(_) | Member::Link(_)) => (),
                None => bail!("Unexpected file in cached runtime: {}", path.display()),
            }
        }
        Ok(count)
    }
}

fn regular_mode(mode: u32) -> u32 { 0o644 | (mode & 0o111) }

fn read_image(file: &mut File, platform: Platform, root: &Path, install: bool) -> Result<PathBuf> {
    ensure!(files::ordinary(root)?.is_dir(), "Invalid runtime image directory");
    file.rewind()?;
    let mut image = Image { root, install, members: HashMap::new(), remaining: MAX_EXPANDED };
    if platform.is_zip() {
        let mut zip = zip::ZipArchive::new(file)?;
        ensure!(zip.len() <= MAX_ENTRIES, "Too many ZIP members");
        for i in 0..zip.len() {
            let entry = zip.by_index(i)?;
            let mode = entry.unix_mode().unwrap_or(0o644);
            let path = archive_path(entry.name(), entry.is_dir())?;
            if entry.is_dir() && matches!(mode & 0o170000, 0 | 0o040000) {
                ensure!(entry.size() == 0, "ZIP directory contains data");
                image.directory(&path)?;
            } else if entry.is_file() && matches!(mode & 0o170000, 0 | 0o100000) {
                image.regular(path, RuntimeFile { size: entry.size(), mode: regular_mode(mode) }, entry)?;
            } else {
                bail!("Unsupported ZIP member: {:?}", entry.name());
            }
        }
    } else {
        let mut tar = tar::Archive::new(MultiGzDecoder::new(file).take(MAX_TAR_BYTES));
        for (i, entry) in tar.entries()?.enumerate() {
            ensure!(i < MAX_ENTRIES, "Too many TAR members");
            let entry = entry?;
            let kind = entry.header().entry_type();
            let path = archive_path(std::str::from_utf8(&entry.path_bytes())?, kind.is_dir())?;
            if kind.is_dir() {
                ensure!(entry.size() == 0, "TAR directory contains data");
                image.directory(&path)?;
            } else if kind.is_file() {
                let mode = regular_mode(entry.header().mode()?);
                image.regular(path, RuntimeFile { size: entry.size(), mode }, entry)?;
            } else if kind.is_symlink() || kind.is_hard_link() {
                ensure!(entry.size() == 0, "TAR link contains data");
                let raw = entry.link_name_bytes().context("Missing TAR link target")?;
                let raw = std::str::from_utf8(&raw)?;
                let target = if kind.is_symlink() { sym_target(&path, raw)? } else { archive_path(raw, false)? };
                image.link(path, target)?;
            } else {
                bail!("Unsupported TAR member: {}", path.display());
            }
        }
        let mut stream = tar.into_inner();
        io::copy(&mut stream, &mut io::sink())?; // Finish the gzip stream, including its trailer.
        ensure!(stream.limit() != 0, "TAR exceeds the decompression limit");
    }
    image.materialize_links()?;
    // Detect case aliases on case-insensitive filesystems and extra files on a cache hit.
    ensure!(image.count_known_files(Path::new(""))? == image.members.len(), "Archive paths alias on this filesystem");
    let suffix = platform.launcher();
    let mut launchers = image.members.iter().filter_map(|(path, member)| {
        let Member::File(info) = member else { return None };
        if cfg!(unix) && !platform.is_zip() && info.mode & 0o100 == 0 { return None; }
        let mut parts = path.components();
        parts.next();
        (path == suffix || parts.as_path() == suffix).then_some(path)
    });
    let launcher = launchers.next().context("Runtime archive has no executable Java launcher")?;
    ensure!(launchers.next().is_none(), "Runtime archive has multiple Java launchers");
    Ok(launcher.clone())
}

#[cfg(test)]
mod tests {
    use super::*;
    use flate2::{Compression, write::GzEncoder};
    use std::io::Cursor;
    use zip::write::SimpleFileOptions;

    fn github_release(tag: &str, digest: Option<&str>) -> GitHubRelease {
        let name = format!("{JAR_PREFIX}{tag}{JAR_SUFFIX}");
        GitHubRelease {
            tag_name: tag.into(), draft: false, prerelease: false,
            assets: vec![GitHubAsset {
                browser_download_url: format!("{SPD_DOWNLOAD}/{tag}/{name}"),
                name, size: 54_253_547, digest: digest.map(|d| format!("sha256:{d}")),
            }],
        }
    }

    #[test]
    fn uses_only_stable_exact_github_asset_with_digest_and_pin() {
        let mut entry = github_release("v4.0.3", Some(SPD_4_0_3_SHA256));
        assert!(game_asset(&entry).is_ok());
        entry.prerelease = true;
        assert!(game_asset(&entry).is_err());
        entry.prerelease = false;
        entry.draft = true;
        assert!(game_asset(&entry).is_err());
        entry.draft = false;
        entry.assets[0].name.push_str(".backup");
        assert!(game_asset(&entry).is_err());
        entry.assets[0].name = "ShatteredPD-v4.0.3-Java.jar".into();
        entry.assets[0].digest = None;
        assert!(game_asset(&entry).is_err());
        entry.assets[0].digest = Some(format!("sha256:{}", "1".repeat(64)));
        assert!(game_asset(&entry).is_err());
        entry.assets[0].digest = Some(format!("sha256:{SPD_4_0_3_SHA256}"));
        entry.assets[0].browser_download_url = "https://example.com/game.jar".into();
        assert!(game_asset(&entry).is_err());
        for invalid in ["v4.0.3-beta", "v4.0.3/../x", "v4.0.3%2fx", "v4.00.3", "4.0.3"] {
            assert!(!stable_tag(invalid));
        }
    }

    #[test]
    fn download_bounds_and_cached_sha256() -> Result<()> {
        let body = b"verified artifact";
        let spec = Download::new(Url::parse("https://github.com/asset")?, body.len() as u64,
            &format!("{:x}", Sha256::digest(body)))?;
        let mut output = Vec::new();
        check_bytes(&body[..], &mut output, &spec)?;
        assert_eq!(output, body);
        assert!(check_bytes(&body[..4], io::sink(), &spec).is_err());
        assert!(check_bytes(Cursor::new([body.as_slice(), b"!"].concat()), io::sink(), &spec).is_err());
        let tmp = TempDir::new()?;
        let path = tmp.path().join("game.jar");
        fs::write(&path, body)?;
        assert!(verified_file(&path, &spec).is_ok());
        output[0] ^= 1;
        fs::write(&path, &output)?;
        assert!(verified_file(&path, &spec).is_err());
        assert!(publish_download(&output[..], &spec, &path).is_err());
        assert_eq!(fs::read(&path)?, output);
        publish_download(&body[..], &spec, &path)?;
        assert!(verified_file(&path, &spec).is_ok());
        Ok(())
    }

    #[test]
    fn restricts_cdn_to_exact_https_hosts() -> Result<()> {
        assert!(release_cdn(&Url::parse("https://release-assets.githubusercontent.com/a?token=1")?));
        for url in ["http://objects.githubusercontent.com/a", "https://objects.githubusercontent.com.evil.test/a",
            "https://user@objects.githubusercontent.com/a", "https://objects.githubusercontent.com:444/a",
            "https://api.github.com/a"] {
            assert!(!release_cdn(&Url::parse(url)?));
        }
        Ok(())
    }

    #[test]
    fn temurin_uses_vendor_package_checksum_and_architecture() -> Result<()> {
        let windows_arm = Platform::from_target("windows", "aarch64")?;
        assert!(temurin_download(Vec::new(), 17, windows_arm).is_err());
        assert!(Platform::from_target("linux", "x86").is_err());
        assert_eq!(Platform::from_target("macos", "x86_64")?.os, "mac");
        let name = "OpenJDK21U-jre_aarch64_windows_hotspot_21.0.12_1.zip";
        let checksum = "12".repeat(32);
        let assets = |host: &str, checksum: &str| serde_json::from_value(serde_json::json!([{
            "vendor": "eclipse", "version": {"major": 21}, "binary": {
                "os": "windows", "architecture": "aarch64", "image_type": "jre", "jvm_impl": "hotspot",
                "package": {"name": name, "size": 41_000_000, "checksum": checksum,
                    "link": format!("https://{host}/adoptium/temurin21-binaries/releases/download/jdk-21.0.12%2B1/{name}")}
            }
        }]));
        let spec = temurin_download(assets("github.com", &checksum)?, 21, windows_arm)?;
        assert_eq!(spec.sha256, checksum);
        assert!(temurin_download(assets("github.com.evil.test", &checksum)?, 21, windows_arm).is_err());
        assert!(temurin_download(assets("github.com", "not SHA-256")?, 21, windows_arm).is_err());
        Ok(())
    }

    #[test]
    fn parses_java_versions_and_removes_injected_options() {
        for (output, expected) in [("openjdk version \"17.0.13\" 2024-10-15", Some(17)),
            ("java version \"21\"", Some(21)), ("openjdk version \"22-ea\"", Some(22)),
            ("java version \"1.8.0_401\"", Some(8)), ("unrelated \"99\"", None)] {
            assert_eq!(java_major(output), expected);
        }
        let mut command = Command::new("java");
        command.env("JAVA_TOOL_OPTIONS", "-javaagent:bad.jar").env("PATH", "/example/bin");
        clean_java(&mut command);
        let envs: HashMap<_, _> = command.get_envs().collect();
        for key in ["JAVA_TOOL_OPTIONS", "_JAVA_OPTIONS", "JDK_JAVA_OPTIONS", "CLASSPATH"] {
            assert_eq!(envs.get(std::ffi::OsStr::new(key)), Some(&None));
        }
        assert_eq!(envs[std::ffi::OsStr::new("PATH")], Some(std::ffi::OsStr::new("/example/bin")));
    }

    fn zip_with_members(entries: &[(&str, &[u8])]) -> Result<File> {
        let mut zip = zip::ZipWriter::new(tempfile::tempfile()?);
        for (name, bytes) in entries {
            zip.start_file(*name, SimpleFileOptions::default())?;
            zip.write_all(bytes)?;
        }
        Ok(zip.finish()?)
    }

    #[test]
    fn zip_extracts_and_reverifies_the_complete_image() -> Result<()> {
        let platform = Platform::from_target("windows", "x86_64")?;
        let mut zip = zip_with_members(&[("jre/bin/java.exe", b"java"), ("jre/bin/jli.dll", b"lib!")])?;
        let root = TempDir::new()?;
        let java = read_image(&mut zip, platform, root.path(), true)?;
        assert_eq!(java, Path::new("jre/bin/java.exe"));
        assert_eq!(java, read_image(&mut zip, platform, root.path(), false)?);
        let injected = root.path().join("jre/bin/extra.dll");
        fs::write(&injected, b"injected")?;
        assert!(read_image(&mut zip, platform, root.path(), false).is_err());
        fs::remove_file(injected)?;
        fs::write(root.path().join("jre/bin/jli.dll"), b"bad!")?;
        assert!(read_image(&mut zip, platform, root.path(), false).is_err());
        Ok(())
    }

    #[test]
    fn rejects_unsafe_archive_paths_and_conflicting_members() -> Result<()> {
        for name in ["../outside", "/absolute", "C:/absolute", "jre/bin/../escape", "jre\\bad", "jre/bin/CON.txt", "jre/bin/java.exe:bad", "jre/bin/java.exe.", "jre//bin/java.exe"] {
            assert!(archive_path(name, false).is_err(), "accepted {name}");
        }
        assert!(archive_path("/", true).is_err());
        let root = TempDir::new()?;
        let platform = Platform::from_target("windows", "x86_64")?;
        let mut zip = zip_with_members(&[("jre/bin", b"not a directory"), ("jre/bin/java.exe", b"java")])?;
        assert!(read_image(&mut zip, platform, root.path(), true).is_err());
        Ok(())
    }

    fn tar_with_link(target: &str) -> Result<File> {
        let gz = GzEncoder::new(tempfile::tempfile()?, Compression::fast());
        let mut tar = tar::Builder::new(gz);
        let bytes = b"fake launcher";
        let mut header = tar::Header::new_gnu();
        header.set_mode(0o4755);
        header.set_size(bytes.len() as u64);
        tar.append_data(&mut header, "jre/Contents/Home/bin/java", &bytes[..])?;
        let mut header = tar::Header::new_gnu();
        header.set_entry_type(tar::EntryType::Symlink);
        header.set_mode(0o777);
        header.set_size(0);
        tar.append_link(&mut header, "jre/Contents/Home/lib/notice", target)?;
        Ok(tar.into_inner()?.finish()?)
    }

    #[test]
    fn tar_handles_macos_layout_and_contained_links() -> Result<()> {
        let platform = Platform::from_target("macos", "aarch64")?;
        let mut tar = tar_with_link("../bin/java")?;
        let root = TempDir::new()?;
        let java = read_image(&mut tar, platform, root.path(), true)?;
        assert_eq!(java, Path::new("jre/Contents/Home/bin/java"));
        let notice = root.path().join("jre/Contents/Home/lib/notice");
        assert!(!fs::symlink_metadata(&notice)?.file_type().is_symlink());
        assert_eq!(fs::read(notice)?, b"fake launcher");
        #[cfg(unix)]
        {
            use std::os::unix::fs::PermissionsExt;
            assert_eq!(fs::metadata(root.path().join(java))?.permissions().mode() & 0o7777, 0o755);
        }
        read_image(&mut tar, platform, root.path(), false)?;
        for target in ["../../../../../escape", "../bin/missing", "notice"] {
            assert!(read_image(&mut tar_with_link(target)?, platform, TempDir::new()?.path(), true).is_err());
        }
        Ok(())
    }

    #[cfg(unix)]
    #[test]
    fn never_follows_cached_symlinks() -> Result<()> {
        use std::os::unix::fs::symlink;
        let platform = Platform::from_target("windows", "x86_64")?;
        let mut zip = zip_with_members(&[("jre/bin/java.exe", b"java")])?;
        let root = TempDir::new()?;
        let elsewhere = TempDir::new()?;
        let executable = read_image(&mut zip, platform, root.path(), true)?;
        fs::write(elsewhere.path().join("java.exe"), b"java")?;
        fs::remove_file(root.path().join(&executable))?;
        symlink(elsewhere.path().join("java.exe"), root.path().join(executable))?;
        assert!(read_image(&mut zip, platform, root.path(), false).is_err());
        Ok(())
    }
}
