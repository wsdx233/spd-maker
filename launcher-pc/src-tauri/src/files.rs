use anyhow::{Context, Result, bail, ensure};
use std::{collections::HashSet, fs::{self, File, Metadata}, io::{self, Read, Seek, SeekFrom, Write}, path::{Path, PathBuf}};

pub const MANIFEST_LIMIT: u64 = 64 * 1024;
pub const MOD_LIMIT: u64 = 128 * 1024 * 1024;
pub const PACK_LIMIT: u64 = 512 * 1024 * 1024;
pub const MAX_ENTRIES: usize = 4096;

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

/// A bounded tree snapshot of portable regular files. Empty directories are not payloads.
pub fn tree(root: &Path, count: usize, budget: u64) -> Result<Vec<(String, PathBuf, u64)>> {
    fn walk(root: &Path, prefix: &str, entries: &mut usize, count: usize, left: &mut u64,
        seen: &mut HashSet<String>, files: &mut Vec<(String, PathBuf, u64)>) -> Result<()> {
        ensure!(ordinary(root)?.is_dir(), "Expected directory: {}", root.display());
        for item in fs::read_dir(root)? {
            let item = item?;
            let part = item.file_name().into_string().map_err(|_| anyhow::anyhow!("Path is not UTF-8"))?;
            component(&part)?;
            let relative = if prefix.is_empty() { part } else { format!("{prefix}/{part}") };
            portable_path(&relative)?;
            ensure!(*entries < count && seen.insert(relative.to_lowercase()), "Too many or duplicate paths: {relative}");
            *entries += 1;
            let path = item.path();
            let meta = ordinary(&path)?;
            if meta.is_dir() {
                walk(&path, &relative, entries, count, left, seen, files)?;
            } else {
                ensure!(meta.len() <= *left, "File tree exceeds its size limit");
                *left -= meta.len();
                files.push((relative, path, meta.len()));
            }
        }
        Ok(())
    }
    let mut files = Vec::new();
    walk(root, "", &mut 0, count, &mut {budget}, &mut HashSet::new(), &mut files)?;
    files.sort_unstable_by(|a,b| a.0.cmp(&b.0));
    Ok(files)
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
