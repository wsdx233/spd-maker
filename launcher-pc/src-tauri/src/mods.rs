use crate::files;
use anyhow::{Context, Result, bail, ensure};
use serde::Serialize;
use serde_json::Value;
use std::{collections::HashSet, fs::{self, File}, path::{Path, PathBuf}};
use zip::ZipArchive;

#[derive(Clone, Copy, Debug, Eq, PartialEq, Serialize)]
#[serde(rename_all = "lowercase")]
pub enum Kind { Fabric, Lua, Api }

#[derive(Clone, Debug, Serialize)]
pub struct Mod {
    pub name: String,
    pub id: String,
    pub version: String,
    pub kind: Kind,
    pub enabled: bool,
    #[serde(skip)]
    pub path: PathBuf,
    #[serde(skip)]
    aliases: Vec<String>,
}

fn string<'a>(meta: &'a Value, key: &str) -> Result<&'a str> {
    meta.get(key).and_then(Value::as_str).filter(|s| !s.trim().is_empty())
        .with_context(|| format!("Mod metadata needs a nonempty {key} string"))
}

fn mod_id(id: &str) -> bool {
    id.as_bytes().first().is_some_and(u8::is_ascii_lowercase)
        && id.bytes().all(|ch| ch.is_ascii_lowercase() || ch.is_ascii_digit() || matches!(ch, b'_' | b'-'))
}

fn read_meta(input: impl std::io::Read) -> Result<Value> {
    let value: Value = serde_json::from_slice(&files::read_small(input, files::TEXT_LIMIT)?)?;
    ensure!(value.is_object(), "Mod manifest must be a JSON object");
    Ok(value)
}

fn support_contract(meta: &Value, platform: &str) -> Result<()> {
    let target = string(meta, "platform")?;
    ensure!(target == "universal" || target == platform, "Mod is for {target}, not {platform}");
    ensure!(matches!(string(meta, "environment")?, "both" | "client"), "Mod must support the client environment");
    if let Some(deps) = meta.get("depends") {
        // Match Java's ModDependencies syntax; resolution belongs to the runtime.
        static RANGE: std::sync::LazyLock<regex::Regex> = std::sync::LazyLock::new(||
            regex::Regex::new(r"\A(?:\*|=?[A-Za-z0-9][A-Za-z0-9._+-]*(?:\.\*)?)\z").unwrap());
        for (id, constraint) in deps.as_object().context("depends must be an object")? {
            ensure!(mod_id(id), "Invalid dependency mod ID: {id}");
            ensure!(constraint.as_str().is_some_and(|value| RANGE.is_match(value)), "Invalid dependency range for {id}");
        }
    }
    Ok(())
}

pub fn lua_resource(path: &str) -> bool {
    !path.split('/').any(|part| part.starts_with('.'))
        && !path.rsplit_once('.').is_some_and(|(_, extension)| ["class", "dex", "so", "dll", "dylib", "jnilib"]
            .iter().any(|kind| extension.eq_ignore_ascii_case(kind)))
}

fn lua_resource_size(path: &str, size: u64) -> Result<()> {
    if path.ends_with(".lua") {
        ensure!(size <= files::LUA_LIMIT, "Lua source exceeds 16 MiB: {path}");
    } else if [".properties", ".json", ".txt", ".md", ".glsl", ".vert", ".frag", ".xml", ".cfg"]
            .iter().any(|&suffix| path.ends_with(suffix)) {
        ensure!(size <= files::TEXT_LIMIT, "Text resource exceeds 8 MiB: {path}");
    }
    Ok(())
}

fn lua_entry(meta: &Value) -> Result<&str> {
    let entry = string(meta, "lua_entry")?;
    ensure!(entry.ends_with(".lua"), "Lua entry must be a .lua file");
    files::mod_path(entry, 0)?;
    Ok(entry)
}

fn check_hooks(meta: &Value, platform: &str) -> Result<()> {
    if let Some(hooks) = meta.get("lua_hooks") {
        let hooks = hooks.as_object().context("lua_hooks must be an object")?;
        ensure!(platform != "android" || hooks.is_empty(), "Android cannot run Lua bytecode hooks");
        for (name, hook) in hooks {
            ensure!(name.as_bytes().first().is_some_and(u8::is_ascii_lowercase) && name.bytes().all(|b| b.is_ascii_lowercase() || b.is_ascii_digit() || matches!(b, b'_' | b'-' | b'.'))
                && hook.as_object().is_some_and(|data| data.len() == 3), "Invalid Lua hook {name}");
            for key in ["class", "method", "descriptor"] { string(hook, key)?; }
        }
    }
    Ok(())
}

pub fn lua_files(path: &Path) -> Result<Vec<(String, PathBuf, u64)>> {
    let mut entries = files::mod_tree(path)?;
    entries.retain(|(relative, _, _)| lua_resource(relative));
    for (relative, _, size) in &entries { lua_resource_size(relative, *size)?; }
    Ok(entries)
}

fn lua_meta(path: &Path, platform: &str) -> Result<Value> {
    let entries = lua_files(path)?;
    let (_, manifest, _) = entries.iter().find(|(relative, _, _)| relative == "spd.mod.json")
        .context("Expected Lua directory with spd.mod.json")?;
    let meta = read_meta(File::open(manifest)?)?;
    support_contract(&meta, platform)?;
    let entry = lua_entry(&meta)?;
    ensure!(entries.iter().any(|(relative, _, _)| relative == entry), "Missing Lua entry file: {entry}");
    check_hooks(&meta, platform)?;
    Ok(meta)
}

fn zip_meta(zip: &mut ZipArchive<File>, name: &str) -> Result<Option<Value>> {
    match zip.by_name(name) {
        Ok(entry) => { ensure!(entry.is_file(), "Invalid {name}"); Ok(Some(read_meta(entry)?)) }
        Err(zip::result::ZipError::FileNotFound) => Ok(None),
        Err(err) => Err(err.into()),
    }
}

pub const ARCHIVE_ENTRIES: usize = 20_000;

fn fabric_aliases(meta: &Value) -> Result<Vec<String>> {
    let Some(provides) = meta.get("provides") else { return Ok(Vec::new()); };
    provides.as_array().context("Fabric provides must be an array")?.iter()
        .map(|value| value.as_str().filter(|s| mod_id(s)).map(str::to_owned).context("Invalid Fabric alias"))
        .collect()
}

fn jar_meta(path: &Path, platform: &str) -> Result<(Kind, Value)> {
    ensure!(files::resolved(path)?.len() <= files::MOD_LIMIT, "Mod JAR exceeds the size limit");
    let mut zip = files::open_zip(path, ARCHIVE_ENTRIES).context("Expected a valid mod JAR")?;
    let fabric = zip_meta(&mut zip, "fabric.mod.json")?;
    let spd = zip_meta(&mut zip, "spd.mod.json")?;
    let tier_three = zip_meta(&mut zip, "spd.mixin.json")?;
    if let Some(meta) = &fabric {
        ensure!(platform == "pc", "Fabric/Mixin JARs are not supported by Android export");
        if let Some(environment) = meta.get("environment") {
            ensure!(matches!(environment.as_str(), Some("*" | "client")), "Fabric mod must support the desktop client");
        }
    }
    let lua = spd.as_ref().filter(|meta| meta.get("lua_entry").is_some()).map(lua_entry).transpose()?;
    ensure!(lua.is_none() || zip.len() <= 2 * files::MAX_ENTRIES, "Too many entries in Lua archive");
    let mut names = HashSet::new();
    let mut total = 0u64;
    let mut lua_count = 0;
    for i in 0..zip.len() {
        let entry = zip.by_index(i)?;
        let dir = entry.is_dir();
        ensure!(!entry.is_symlink() && !entry.encrypted(), "JAR contains a symbolic link or encrypted member");
        if let Some(mode) = entry.unix_mode() {
            let kind = mode & 0o170000;
            ensure!(kind == 0 || kind == if dir { 0o040000 } else { 0o100000 }, "Special JAR member not allowed");
        }
        let name = std::str::from_utf8(entry.name_raw())?;
        let name = if dir { name.strip_suffix('/').context("Directory JAR entry is missing its slash")? } else { name };
        total = total.checked_add(entry.size()).context("Invalid JAR size")?;
        ensure!(total <= files::MOD_LIMIT && (!dir || entry.size() == 0), "JAR expansion exceeds its size limit");
        ensure!(!(name.starts_with("classes") && name.ends_with(".dex") && !name.contains('/')),
            "PC needs the JVM mod JAR, not a DEX build");
        if lua.is_some() && lua_resource(name) {
            files::mod_path(name, 0)?;
            if !dir {
                lua_count += 1;
                ensure!(lua_count <= files::MAX_ENTRIES, "Lua archive has too many resources");
                lua_resource_size(name, entry.size())?;
            }
        }
        if platform == "android" {
            // D8 copies resources through to the resulting archive. Check their paths and
            // reject incompatible container types, not strings that happen to occur in classes.
            files::mod_path(name, 0)?;
            let lower = name.to_ascii_lowercase();
            ensure!(![".dll", ".dylib", ".so", ".jar", ".jnilib", ".dex", ".mixins.json"].iter().any(|&suffix| lower.ends_with(suffix))
                && !matches!(lower.as_str(), "quilt.mod.json" | "androidmanifest.xml"), "Incompatible Android archive resource: {name}");
        }
        if !dir { names.insert(name.to_owned()); }
    }
    let Some(meta) = spd.as_ref() else {
        return Ok((Kind::Fabric, fabric.context("JAR has no fabric.mod.json or spd.mod.json")?));
    };
    support_contract(meta, platform)?;
    check_hooks(meta, platform)?;
    if let Some(entry) = lua {
        ensure!(names.contains(entry), "Missing Lua entry file: {entry}");
    }
    let api = meta.get("entrypoints").map(|value| value.as_object().context("Expected entrypoints object")).transpose()?
        .and_then(|points| points.get("api"));
    if let Some(api) = api {
        let api = api.as_array().context("Expected entrypoints.api array")?;
        ensure!(api.len() == 1, "Expected exactly one Java entrypoints.api class");
        let class = api[0].as_str().context("Expected a Java entrypoint name")?;
        ensure!(regex::Regex::new(r"\A[A-Za-z_$][A-Za-z0-9_$]*(\.[A-Za-z_$][A-Za-z0-9_$]*)+\z")?.is_match(class), "Invalid API entrypoint: {class}");
        ensure!(names.contains(&format!("{}.class", class.replace('.', "/"))), "Missing API entrypoint class: {class}");
    }
    if let Some(fabric) = fabric {
        if lua.is_some() || api.is_some() {
            let id = string(meta, "id")?;
            ensure!(id == string(&fabric, "id")? || fabric_aliases(&fabric)?.iter().any(|alias| alias == id),
                "Mixed SPD and Fabric metadata must share a mod ID");
        }
        return Ok((Kind::Fabric, fabric));
    }
    ensure!(api.is_some() || lua.is_some(), "Expected entrypoints.api or lua_entry in spd.mod.json");
    if platform == "android" {
        ensure!(tier_three.is_none() && meta.get("mixins").is_none_or(|value| value.as_array().is_some_and(Vec::is_empty)),
            "Mixin JARs are not supported by Android export");
    }
    let kind = if api.is_some() { Kind::Api } else { Kind::Lua };
    Ok((kind, spd.unwrap()))
}

pub fn inspect(path: &Path, name: String, enabled: bool, platform: &str) -> Result<Mod> {
    let (kind, meta) = if files::resolved(path)?.is_dir() {
        (Kind::Lua, lua_meta(path, platform)?)
    } else {
        ensure!(name.ends_with(".jar"), "Expected a mod .jar or Lua folder");
        jar_meta(path, platform)?
    };
    let id = string(&meta, "id")?.to_owned();
    ensure!(id.len() <= 64 && mod_id(&id), "Invalid mod ID: {id}");
    ensure!(platform != "android" || id != "spd_android_launcher", "Reserved Android mod ID: {id}");
    let version = string(&meta, "version")?.to_owned();
    let aliases = if kind == Kind::Fabric { fabric_aliases(&meta)? } else { Vec::new() };
    Ok(Mod { name, id, version, kind, enabled, path: path.to_owned(), aliases })
}

pub fn area(root: &Path, enabled: bool) -> PathBuf {
    root.join(if enabled { "mods" } else { "disabled-mods" })
}

pub fn inventory(root: &Path) -> Result<Vec<Mod>> {
    let mut result = Vec::new();
    let mut names = HashSet::new();
    for enabled in [true, false] {
        let dir = area(root, enabled);
        ensure!(files::ordinary(&dir)?.is_dir(), "Invalid mod area: {}", dir.display());
        for entry in fs::read_dir(dir)? {
            let entry = entry?;
            let name = entry.file_name().into_string().map_err(|_| anyhow::anyhow!("Invalid mod filename encoding"))?;
            if name.starts_with('.') { continue; }
            files::component(&name)?;
            ensure!(names.insert(name.to_lowercase()), "Duplicate mod path: {name}");
            let item = inspect(&entry.path(), name.clone(), enabled, "pc").with_context(|| format!("Checking {name}"))?;
            result.push(item);
        }
    }
    check_ids(result.iter().filter(|item| item.enabled))?;
    result.sort_unstable_by(|a,b| a.name.cmp(&b.name));
    Ok(result)
}

fn check_ids<'a>(items: impl Iterator<Item=&'a Mod>) -> Result<()> {
    let mut protected = HashSet::from(["vanilla", "spd", "java", "fabricloader", "mixinextras", "spd_instance", "spd_pc_host", "spd_api", "spd_bridge", "spd_lua", "spd_multiplayer"]);
    let mut ids = protected.clone();
    let mut fabric_aliases = Vec::new();
    for item in items {
        ensure!(ids.insert(item.id.as_str()), "Duplicate or reserved enabled mod ID: {}", item.id);
        if item.kind == Kind::Fabric {
            fabric_aliases.extend(item.aliases.iter().map(String::as_str));
        } else {
            protected.insert(&item.id);
        }
    }
    // Fabric itself resolves alias alternatives. Non-Fabric IDs are not providers in its graph.
    for id in fabric_aliases {
        if protected.contains(id) {
            bail!("Fabric alias collides with an enabled Lua/API mod or built-in mod: {id}");
        }
    }
    Ok(())
}

pub fn install(root: &Path, path: &Path) -> Result<()> {
    files::require_abs(path)?;
    let name = path.file_name().and_then(|n| n.to_str()).context("Select a named mod file or directory")?;
    files::component(name)?;
    let items = inventory(root)?;
    ensure!(!items.iter().any(|item| item.name.to_lowercase() == name.to_lowercase()), "A mod with that filename already exists");
    let stage = tempfile::tempdir_in(root)?;
    let to = stage.path().join(name);
    copy_package(path, &to, name)?;
    let item = inspect(&to, name.into(), true, "pc")?;
    check_ids(items.iter().filter(|item| item.enabled).chain(std::iter::once(&item)))?;
    fs::rename(to, area(root, true).join(name))?;
    Ok(())
}

pub fn copy_package(from: &Path, to: &Path, name: &str) -> Result<()> {
    if files::resolved(from)?.is_dir() {
        files::dir(to)?;
        for (relative, from, size) in lua_files(from)? {
            let dest = to.join(files::mod_path(&relative, 0)?);
            fs::create_dir_all(dest.parent().context("Invalid Lua resource path")?)?;
            ensure!(files::copy_limit(File::open(from)?, File::create_new(dest)?, size)? == size,
                "Lua resource changed size while copying: {relative}");
        }
    } else {
        ensure!(name.ends_with(".jar"), "Select a .jar file or a Lua mod directory");
        files::copy_limit(File::open(from)?, File::create_new(to)?, files::MOD_LIMIT)?;
    }
    Ok(())
}

pub fn toggle(root: &Path, name: &str, enabled: bool) -> Result<()> {
    files::component(name)?;
    let items = inventory(root)?;
    let item = items.iter().find(|item| item.name == name).context("Mod not installed")?;
    if item.enabled != enabled {
        if enabled { check_ids(items.iter().filter(|item| item.enabled).chain(std::iter::once(item)))?; }
        files::move_mod(&item.path, &area(root, enabled).join(name))?;
    }
    Ok(())
}

#[cfg(test)]
mod tests {
    use super::*;
    use serde_json::json;

    #[test]
    fn dependency_ranges_match_runtime_syntax() {
        let mut meta = json!({"platform":"universal", "environment":"client", "depends":{"my_lib":"1.2.*", "spd_api":"=1.0.0", "spd_lua":"*"}});
        assert!(support_contract(&meta, "android").is_ok());
        assert!(support_contract(&meta, "pc").is_ok());
        meta["depends"]["my_lib"] = json!([]);
        assert!(support_contract(&meta, "pc").is_err());
    }

    #[test]
    fn inspects_mixed_jars_and_keeps_platform_guards() -> Result<()> {
        use std::io::Write;
        use zip::{ZipWriter, write::SimpleFileOptions};

        let temp = tempfile::tempdir()?;
        let path = temp.path().join("mixed.jar");
        let mut meta = json!({"id":"mixed","version":"1","platform":"universal","environment":"both",
            "entrypoints":{"api":["fixtures.Mod"],"other":["fixtures.Other"]},"lua_entry":"init.lua"});
        let write_jar = |meta: &Value, mixin: bool, dex: bool| -> Result<()> {
            let mut zip = ZipWriter::new(File::create(&path)?);
            let options = SimpleFileOptions::default();
            zip.start_file("spd.mod.json", options)?;
            serde_json::to_writer(&mut zip, meta)?;
            zip.start_file("fixtures/Mod.class", options)?;
            // A minimal JVM class with an unused constant that resembles a desktop reference.
            zip.write_all(b"\xca\xfe\xba\xbe\x00\x00\x00\x37\x00\x06\x01\x00\x0cfixtures/Mod\x07\x00\x01\x01\x00\x10java/lang/Object\x07\x00\x03\x01\x00\x10net/fabricmc/foo\x00\x21\x00\x02\x00\x04\x00\x00\x00\x00\x00\x00\x00\x00")?;
            zip.start_file("init.lua", options)?;
            zip.write_all(b"return {}")?;
            if mixin {
                zip.start_file("spd.mixin.json", options)?;
                zip.write_all(br#"{"format":1,"id":"mixed","version":"4.0.3","configs":["mixed.mixins.json"]}"#)?;
            }
            if dex { zip.start_file("classes.dex", options)?; }
            zip.finish()?;
            Ok(())
        };
        write_jar(&meta, false, false)?;
        assert_eq!(jar_meta(&path, "android")?.0, Kind::Api);
        write_jar(&meta, true, false)?;
        assert_eq!(jar_meta(&path, "pc")?.0, Kind::Api);
        assert!(jar_meta(&path, "android").is_err());
        write_jar(&meta, false, true)?;
        assert!(jar_meta(&path, "pc").is_err());
        meta["lua_hooks"] = json!({"example":{"class":"com.shatteredpixel.shatteredpixeldungeon.Dungeon",
            "method":"depth","descriptor":"()I"}});
        write_jar(&meta, false, false)?;
        assert!(jar_meta(&path, "pc").is_ok());
        assert!(jar_meta(&path, "android").is_err());
        Ok(())
    }

    #[test]
    fn accepts_general_resources_and_enforces_text_and_script_limits() -> Result<()> {
        let temp = tempfile::tempdir()?;
        let deep = (1..files::MAX_DEPTH).map(|_| "d").collect::<Vec<_>>().join("/");
        fs::create_dir_all(temp.path().join(&deep))?;
        let asset = format!("{deep}/data.json");
        let text = File::create(temp.path().join(&asset))?;
        let script = File::create(temp.path().join("init.lua"))?;
        text.set_len(files::TEXT_LIMIT)?;
        script.set_len(files::LUA_LIMIT)?;
        for name in ["font.ttf", "cover.webp", "shader.frag", "map.bin"] {
            fs::write(temp.path().join(name), b"")?;
        }
        let entries = lua_files(temp.path())?;
        assert!(entries.iter().any(|(name, _, _)| *name == asset));
        assert_eq!(entries.len(), 6);
        text.set_len(files::TEXT_LIMIT + 1)?;
        assert!(lua_files(temp.path()).is_err());
        text.set_len(files::TEXT_LIMIT)?;
        script.set_len(files::LUA_LIMIT + 1)?;
        assert!(lua_files(temp.path()).is_err());
        Ok(())
    }

    #[cfg(unix)]
    #[test]
    fn snapshots_local_symlinks_but_rejects_ancestor_cycles() -> Result<()> {
        use std::os::unix::fs::symlink;

        let temp = tempfile::tempdir()?;
        let root = temp.path();
        for enabled in [true, false] { fs::create_dir(area(root, enabled))?; }
        let checkout = area(root, true).join(".checkout");
        let assets = root.join("assets");
        fs::create_dir(&checkout)?;
        fs::create_dir(&assets)?;
        fs::write(checkout.join("spd.mod.json"), br#"{"id":"demo","version":"1","platform":"universal","environment":"both","lua_entry":"init.lua"}"#)?;
        fs::write(assets.join("entry.lua"), "return {}")?;
        symlink(".checkout", area(root, true).join("demo"))?;
        symlink(assets.join("entry.lua"), checkout.join("init.lua"))?;
        symlink(&assets, checkout.join("first"))?;
        symlink(&assets, checkout.join("second"))?;
        assert_eq!(inventory(root)?.len(), 1);
        toggle(root, "demo", false)?;
        assert_eq!(fs::canonicalize(area(root, false).join("demo"))?, fs::canonicalize(&checkout)?);
        toggle(root, "demo", true)?;
        let snapshot = root.join("snapshot");
        copy_package(&area(root, true).join("demo"), &snapshot, "demo")?;
        assert!(!fs::symlink_metadata(snapshot.join("init.lua"))?.file_type().is_symlink());
        symlink(&checkout, assets.join("loop"))?;
        assert!(inventory(root).is_err());
        Ok(())
    }

    #[test]
    fn toggle_moves_mod_outside_discovery_path() -> Result<()> {
        let stage = tempfile::tempdir()?;
        let root = stage.path().join("instance");
        fs::create_dir(&root)?;
        for enabled in [true, false] { fs::create_dir(area(&root, enabled))?; }
        let input = stage.path().join("shards");
        fs::create_dir(&input)?;
        fs::write(input.join("spd.mod.json"), br#"{"id":"shards","version":"1","platform":"universal","environment":"both","lua_entry":"init.lua","depends":{"spd_api":"1.0.0"}}"#)?;
        fs::write(input.join("init.lua"), "return {}")?;
        install(&root, &input)?;
        assert!(inventory(&root)?[0].enabled);
        assert!(install(&root, &input).is_err());
        toggle(&root, "shards", false)?;
        assert!(!inventory(&root)?[0].enabled);
        assert!(!area(&root, true).join("shards").exists());
        toggle(&root, "shards", true)?;
        assert!(inventory(&root)?[0].enabled);
        Ok(())
    }
}
