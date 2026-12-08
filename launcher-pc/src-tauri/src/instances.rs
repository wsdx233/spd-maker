use crate::{files, mods};
use anyhow::{Context, Result, bail, ensure};
use serde::{Deserialize, Serialize};
use std::{fs::{self, File, OpenOptions}, path::{Path, PathBuf}};

pub const AUDITED_VERSION: &str = "4.0.3";
const AREAS: &[&str] = &["mods", "disabled-mods", "saves", "config", "logs"];

#[derive(Clone, Copy, Debug, Deserialize, Eq, PartialEq, Serialize)]
#[serde(rename_all = "lowercase")]
pub enum Mode { Vanilla, Modded }

#[derive(Clone, Debug, Deserialize, Serialize)]
#[serde(deny_unknown_fields)]
pub struct Instance {
    pub id: String,
    pub name: String,
    pub version: String,
    pub mode: Mode,
}

impl Instance {
    pub fn check(&self) -> Result<()> {
        files::identifier(&self.id)?;
        ensure!(!self.name.trim().is_empty() && self.name.encode_utf16().count() <= 100 && !self.name.chars().any(char::is_control),
            "Instance name must contain 1–100 printable characters");
        ensure!(self.version.split('.').count() == 3 && self.version.split('.').all(|part| {
            !part.is_empty() && part.len() <= 9 && part.bytes().all(|c| c.is_ascii_digit())
                && (part == "0" || !part.starts_with('0'))
        }),
            "Choose a stable SPD version such as 4.0.3");
        ensure!(self.mode == Mode::Vanilla || self.version == AUDITED_VERSION,
            "Modded mode requires the audited SPD v{AUDITED_VERSION}");
        Ok(())
    }
}

pub struct Store {
    pub root: PathBuf,
    _lock: File,
}

impl Store {
    pub fn open(root: PathBuf) -> Result<Self> {
        fs::create_dir_all(&root)?;
        let root = fs::canonicalize(root)?;
        let lock_path = root.join("launcher.lock");
        match fs::symlink_metadata(&lock_path) {
            Ok(_) => { ensure!(files::ordinary(&lock_path)?.is_file(), "Invalid launcher lock file"); }
            Err(e) if e.kind() == std::io::ErrorKind::NotFound => {},
            Err(e) => return Err(e.into()),
        }
        let lock = OpenOptions::new().read(true).write(true).create(true).truncate(false).open(lock_path)?;
        fs2::FileExt::try_lock_exclusive(&lock).context("Another launcher is using this data directory")?;
        for area in ["runtimes", "versions", "loaders", "libraries", "instances"] {
            files::dir(&root.join(area))?;
        }
        Ok(Self { root, _lock: lock })
    }

    pub fn list(&self) -> Result<Vec<Instance>> {
        let mut result = Vec::new();
        for entry in fs::read_dir(self.root.join("instances"))? {
            let entry = entry?;
            let Some(id) = entry.file_name().into_string().ok() else { continue; };
            if files::identifier(&id).is_ok() && entry.file_type()?.is_dir() {
                result.push(self.get(&id)?.0);
            }
        }
        result.sort_by(|a,b| a.id.cmp(&b.id));
        Ok(result)
    }

    pub fn get(&self, id: &str) -> Result<(Instance, PathBuf)> {
        files::identifier(id)?;
        let path = self.root.join("instances").join(id);
        ensure!(files::ordinary(&path)?.is_dir(), "Instance does not exist: {id}");
        let manifest = path.join("instance.json");
        ensure!(files::ordinary(&manifest)?.is_file(), "Invalid instance manifest");
        let item: Instance = serde_json::from_slice(&files::read_small(File::open(manifest)?, files::MANIFEST_LIMIT)?)?;
        item.check()?;
        ensure!(item.id == id, "Instance ID does not match the directory");
        for area in AREAS { files::dir(&path.join(area))?; }
        if item.mode == Mode::Vanilla { files::dir(&path.join("vanilla-home"))?; }
        Ok((item, path))
    }

    pub fn stage(&self, instance: &Instance) -> Result<tempfile::TempDir> {
        instance.check()?;
        let parent = self.root.join("instances");
        for entry in fs::read_dir(&parent)? {
            if entry?.file_name().to_string_lossy().eq_ignore_ascii_case(&instance.id) {
                bail!("An instance named {} already exists", instance.id);
            }
        }
        let stage = tempfile::Builder::new().prefix(".staging-").tempdir_in(parent)?;
        serde_json::to_writer_pretty(File::create_new(stage.path().join("instance.json"))?, instance)?;
        for area in AREAS { files::dir(&stage.path().join(area))?; }
        if instance.mode == Mode::Vanilla { files::dir(&stage.path().join("vanilla-home"))?; }
        Ok(stage)
    }

    pub fn publish(&self, stage: tempfile::TempDir, instance: Instance) -> Result<Instance> {
        fs::rename(stage.path(), self.root.join("instances").join(&instance.id))?;
        Ok(instance)
    }

    pub fn create(&self, instance: Instance) -> Result<Instance> {
        self.publish(self.stage(&instance)?, instance)
    }

    pub fn clone_instance(&self, id: &str, new_id: String, name: String) -> Result<Instance> {
        let (mut instance, source) = self.get(id)?;
        instance.id = new_id;
        instance.name = name;
        let stage = self.stage(&instance)?;
        let areas: &[&str] = match instance.mode {
            Mode::Vanilla => &["vanilla-home"],
            // Mod packages are cloned separately below, following developer links.
            Mode::Modded => &["saves", "config"],
        };
        for area in areas {
            // Clone vanilla's native data root as-is; SPD's vendor directory is hidden.
            let from = source.join(area);
            let to = stage.path().join(area);
            if *area == "vanilla-home" {
                for child in fs::read_dir(&from)? {
                    let child = child?;
                    let name = child.file_name().into_string().map_err(|_| anyhow::anyhow!("Unexpected vanilla directory name"))?;
                    files::component(name.strip_prefix('.').unwrap_or(&name))?;
                    files::copy_tree(&child.path(), &to.join(&name), files::MAX_ENTRIES, files::PACK_LIMIT)?;
                }
            } else if *area == "config" {
                for (relative, path, size) in files::tree(&from, files::MAX_ENTRIES, files::PACK_LIMIT)? {
                    if relative.eq_ignore_ascii_case("lua-push.properties") { continue; }
                    let output = to.join(files::portable_path(&relative)?);
                    fs::create_dir_all(output.parent().context("Missing config parent")?)?;
                    files::copy_limit(File::open(path)?, File::create_new(output)?, size)?;
                }
            } else {
                files::copy_tree(&from, &to, files::MAX_ENTRIES, files::PACK_LIMIT)?;
            }
        }
        if instance.mode == Mode::Modded {
            for item in mods::inventory(&source)? {
                let to = mods::area(stage.path(), item.enabled).join(&item.name);
                mods::copy_package(&item.path, &to, &item.name)?;
            }
        }
        mods::inventory(stage.path())?;
        self.publish(stage, instance)
    }
}
