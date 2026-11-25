use anyhow::{Context, Result, bail, ensure};
use std::{collections::HashSet, fs::{self, File, Metadata}, io::{self, Read, Seek, SeekFrom, Write}, path::{Path, PathBuf}};

pub const TEXT_LIMIT: u64 = 8 * 1024 * 1024;
pub const LUA_LIMIT: u64 = 16 * 1024 * 1024;
pub const MANIFEST_LIMIT: u64 = 64 * 1024;
pub const MOD_LIMIT: u64 = 128 * 1024 * 1024;
pub const PACK_LIMIT: u64 = 512 * 1024 * 1024;
pub const MAX_ENTRIES: usize = 4096;
pub const MAX_DEPTH: usize = 32;

/// zip's name index coalesces exact duplicate entries. Count central records on
/// the same open file before any extraction, so two readers can't select different payloads.
pub fn open_zip(path: &Path, max: usize) -> Result<zip::ZipArchive<File>> {
    let file = File::open(path)?;
    let zip = zip::ZipArchive::new(file.try_clone()?)?;
    ensure!(zip.len() <= max, "Archive has too many entries");
    let start = zip.central_directory_start();
    let mut file = file;
    file.seek(SeekFrom::Start(start))?;
    let mut count = 0;
    loop {
        let mut signature = [0; 4];
        file.read_exact(&mut signature)?;
        if signature != *b"PK\x01\x02" {
            ensure!(matches!(&signature, b"PK\x05\x06" | b"PK\x06\x06"), "Invalid ZIP central directory");
            break;
        }
        count += 1;
        ensure!(count <= max && count <= zip.len(), "ZIP has duplicate or excessive members");
        let mut rest = [0; 42];
        file.read_exact(&mut rest)?;
        let extra: i64 = [24, 26, 28].into_iter().map(|i| u16::from_le_bytes([rest[i], rest[i+1]]) as i64).sum();
        file.seek(SeekFrom::Current(extra))?;
    }
    ensure!(count == zip.len(), "Invalid ZIP central directory entry count");
    Ok(zip)
}

pub fn identifier(s: &str) -> Result<()> {
    let mut bytes = s.bytes();
    ensure!(s.len() <= 64 && bytes.next().is_some_and(|c| c.is_ascii_alphanumeric())
        && bytes.all(|c| c.is_ascii_alphanumeric() || matches!(c, b'_' | b'-')), "Invalid instance identifier");
    component(s)
}

pub fn component(s: &str) -> Result<()> {
    let stem = s.split('.').next().unwrap_or_default().to_ascii_uppercase();
    let device = matches!(stem.as_str(), "CON" | "PRN" | "AUX" | "NUL" | "CONIN$" | "CONOUT$")
        || ["COM", "LPT"].iter().any(|prefix| stem.strip_prefix(prefix).is_some_and(|n|
            matches!(n, "0" | "1" | "2" | "3" | "4" | "5" | "6" | "7" | "8" | "9" | "¹" | "²" | "³")));
    ensure!(!s.is_empty() && s.len() <= 180 && !s.starts_with('.') && !s.ends_with(['.', ' '])
        && !s.chars().any(|c| c.is_control() || "<>:\"/\\|?*".contains(c)) && !device,
        "Unsafe file name: {s:?}");
    Ok(())
}

pub fn portable_path(s: &str) -> Result<PathBuf> {
    ensure!(s.len() <= 480 && s.split('/').count() <= 12, "Archive path too long or deep");
    path_components(s)
}

pub fn mod_path(s: &str, wrapper: usize) -> Result<PathBuf> {
    ensure!(s.encode_utf16().count() <= 1024 && s.split('/').count() <= MAX_DEPTH + wrapper,
        "Mod path too long or deep: {s}");
    path_components(s)
}

fn path_components(s: &str) -> Result<PathBuf> {
    let mut path = PathBuf::new();
    for part in s.split('/') {
        component(part)?;
        path.push(part);
    }
    Ok(path)
}

pub fn reparse(meta: &Metadata) -> bool {
    #[cfg(windows)]
    {
        use std::os::windows::fs::MetadataExt;
        meta.file_attributes() & 0x400 != 0
    }
    #[cfg(not(windows))]
    meta.file_type().is_symlink()
}

pub fn ordinary(path: &Path) -> Result<Metadata> {
    let meta = fs::symlink_metadata(path).with_context(|| format!("Reading {}", path.display()))?;
    ensure!(!reparse(&meta) && (meta.is_dir() || meta.is_file()), "Not a regular file/directory: {}", path.display());
    Ok(meta)
}

/// Resolve a local developer path while retaining the regular-file/directory check.
/// Archive and runtime paths continue to use `ordinary`, which deliberately rejects
/// reparses; mod source trees use this helper so directory/file symlinks are usable.
pub fn resolved(path: &Path) -> Result<Metadata> {
    let meta = fs::metadata(path).with_context(|| format!("Reading {}", path.display()))?;
    ensure!(meta.is_dir() || meta.is_file(), "Not a regular file/directory: {}", path.display());
    Ok(meta)
}

/// Move a mod entry without changing the target of a relative developer link.
pub fn move_mod(from: &Path, to: &Path) -> Result<()> {
    if fs::symlink_metadata(from)?.file_type().is_symlink() {
        let target = fs::read_link(from)?;
        if target.is_relative() {
            let real = fs::canonicalize(from)?;
            let moved = to.parent().context("Missing mod area")?.join(target);
            if fs::canonicalize(moved).ok().as_ref() != Some(&real) {
                #[cfg(unix)]
                let remove = {
                    std::os::unix::fs::symlink(&real, to)?;
                    |path: &Path| fs::remove_file(path)
                };
                #[cfg(windows)]
                let remove = {
                    let directory = resolved(&real)?.is_dir();
                    if directory { std::os::windows::fs::symlink_dir(&real, to)?; }
                    else { std::os::windows::fs::symlink_file(&real, to)?; }
                    move |path: &Path| if directory { fs::remove_dir(path) } else { fs::remove_file(path) }
                };
                if let Err(error) = remove(from) {
                    let _ = remove(to);
                    return Err(error.into());
                }
                return Ok(());
            }
        }
    }
    fs::rename(from, to)?;
    Ok(())
}

pub fn dir(path: &Path) -> Result<()> {
    match fs::create_dir(path) {
        Ok(()) => Ok(()),
        Err(err) if err.kind() == io::ErrorKind::AlreadyExists => {
            ensure!(ordinary(path)?.is_dir(), "Not a directory: {}", path.display());
            Ok(())
        }
        Err(err) => Err(err.into()),
    }
}

pub fn read_small(mut source: impl Read, limit: u64) -> Result<Vec<u8>> {
    let mut bytes = Vec::new();
    source.by_ref().take(limit + 1).read_to_end(&mut bytes)?;
    ensure!(bytes.len() as u64 <= limit, "File exceeds {limit} bytes");
    Ok(bytes)
}

pub fn copy_limit(source: impl Read, mut dest: impl Write, limit: u64) -> Result<u64> {
    let bytes = io::copy(&mut source.take(limit + 1), &mut dest)?;
    ensure!(bytes <= limit, "File or archive exceeds its size limit");
    Ok(bytes)
}

type TreeFile = (String, PathBuf, u64);

struct Tree {
    links: bool,
    count: usize,
    left: u64,
    seen: HashSet<String>,
    ancestors: HashSet<PathBuf>,
    files: Vec<TreeFile>,
}

impl Tree {
    fn walk(&mut self, root: &Path, prefix: &str) -> Result<()> {
        // Use actual ancestry, not a global visited set: two resource names can
        // intentionally point to the same developer directory.
        let canonical;
        let dir = if self.links {
            canonical = fs::canonicalize(root).with_context(|| format!("Resolving {}", root.display()))?;
            ensure!(self.ancestors.insert(canonical.clone()), "Cyclic directory symlink: {}", root.display());
            &canonical
        } else {
            ensure!(ordinary(root)?.is_dir(), "Expected directory: {}", root.display());
            root
        };
        for item in fs::read_dir(dir)? {
            let item = item?;
            let name = item.file_name();
            if self.links && name.as_encoded_bytes().starts_with(b".") { continue; }
            let part = name.into_string().map_err(|_| anyhow::anyhow!("Path is not UTF-8"))?;
            let relative = if prefix.is_empty() { part } else { format!("{prefix}/{part}") };
            let path = item.path();
            let meta = if self.links {
                mod_path(&relative, 0)?;
                ensure!(self.seen.len() < self.count * MAX_DEPTH, "Too many mod paths: {relative}");
                resolved(&path)?
            } else {
                portable_path(&relative)?;
                ensure!(self.seen.len() < self.count, "Too many paths: {relative}");
                ordinary(&path)?
            };
            ensure!(self.seen.insert(relative.to_lowercase()), "Duplicate paths: {relative}");
            if meta.is_dir() {
                self.walk(&path, &relative)?;
            } else {
                ensure!(self.files.len() < self.count && meta.len() <= self.left, "File tree exceeds its size or file count limit");
                self.left -= meta.len();
                self.files.push((relative, if self.links { fs::canonicalize(path)? } else { path }, meta.len()));
            }
        }
        if self.links { self.ancestors.remove(dir); }
        Ok(())
    }
}

fn snapshot(root: &Path, count: usize, budget: u64, links: bool) -> Result<Vec<TreeFile>> {
    let mut tree = Tree { links, count, left: budget, seen: HashSet::new(), ancestors: HashSet::new(), files: Vec::new() };
    tree.walk(root, "")?;
    tree.files.sort_unstable_by(|a,b| a.0.cmp(&b.0));
    Ok(tree.files)
}

pub fn tree(root: &Path, count: usize, budget: u64) -> Result<Vec<TreeFile>> {
    snapshot(root, count, budget, false)
}

pub fn mod_tree(root: &Path) -> Result<Vec<TreeFile>> {
    snapshot(root, MAX_ENTRIES, MOD_LIMIT, true)
}

pub fn copy_tree(source: &Path, dest: &Path, count: usize, budget: u64) -> Result<()> {
    dir(dest)?;
    for (relative, path, size) in tree(source, count, budget)? {
        let to = dest.join(portable_path(&relative)?);
        fs::create_dir_all(to.parent().context("Destination parent missing")?)?;
        copy_limit(File::open(path)?, File::create_new(to)?, size)?;
    }
    Ok(())
}

pub fn require_abs(path: &Path) -> Result<()> {
    if !path.is_absolute() { bail!("Select an absolute local file path"); }
    Ok(())
}
