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
    let value: Value = serde_json::from_slice(&files::read_small(input, files::MANIFEST_LIMIT)?)?;
    ensure!(value.is_object(), "Mod manifest must be a JSON object");
    Ok(value)
}

fn support_contract(meta: &Value, kind: Kind, platform: &str) -> Result<()> {
    let target = string(meta, "platform")?;
    ensure!(target == "universal" || target == platform, "Mod is for {target}, not {platform}");
    ensure!(matches!(string(meta, "environment")?, "both" | "client"), "Mod must support the client environment");
    if let Some(deps) = meta.get("depends") {
        for (id, constraint) in deps.as_object().context("depends must be an object")? {
            ensure!((id == "spd_api" || (kind == Kind::Lua && id == "spd_lua"))
                && matches!(constraint.as_str(), Some("1.0.0" | "=1.0.0" | "*")),
                "Unresolved {kind:?} dependency: {id} {constraint} (runtime supports exact 1.0.0 or *)");
        }
    }
    Ok(())
}

pub fn lua_resource(path: &str) -> bool {
    path == "spd.mod.json" || [".lua", ".properties", ".png", ".wav", ".ogg", ".mp3"].iter().any(|&suffix| path.ends_with(suffix))
}

fn lua_meta(path: &Path, platform: &str) -> Result<Value> {
    let manifest = path.join("spd.mod.json");
    ensure!(files::ordinary(&manifest)?.is_file(), "Expected Lua directory with spd.mod.json");
    let meta = read_meta(File::open(manifest)?)?;
    support_contract(&meta, Kind::Lua, platform)?;
    ensure!(meta.get("entrypoints").is_none() && meta.get("mixins").is_none(), "Lua packs cannot declare JVM entrypoints or Mixins");
    let entry = string(&meta, "lua_entry")?;
    ensure!(entry.ends_with(".lua"), "Lua entry must be a .lua file");
    let mut found = false;
    let entries = files::tree(path, 512, 8 * 1024 * 1024)?;
    let mut resources = 0;
    for (relative, _, size) in entries {
        ensure!(relative.len() <= 240 && relative.split('/').count() <= 9, "Lua resource path is too long/deep: {relative}");
        if matches!(relative.rsplit('.').next(), Some("lua" | "properties")) || relative == "spd.mod.json" {
            ensure!(size <= files::MANIFEST_LIMIT, "Lua text resource exceeds 64 KiB: {relative}");
        }
        if lua_resource(&relative) {
            resources += 1;
        }
        found |= entry == relative;
    }
    ensure!(found && resources <= 256, "Lua pack has a missing entry file or exceeds 256 resources: {entry}");
    if let Some(hooks) = meta.get("lua_hooks") {
        let hooks = hooks.as_object().context("lua_hooks must be an object")?;
        ensure!(platform != "android" || hooks.is_empty(), "Android cannot run Lua bytecode hooks");
        for (name, hook) in hooks {
            ensure!(name.as_bytes().first().is_some_and(u8::is_ascii_lowercase) && name.bytes().all(|b| b.is_ascii_lowercase() || b.is_ascii_digit() || matches!(b, b'_' | b'-' | b'.'))
                && hook.as_object().is_some_and(|data| data.len() == 3), "Invalid Lua hook {name}");
            for key in ["class", "method", "descriptor"] { string(hook, key)?; }
        }
    }
    Ok(meta)
}

fn zip_meta(zip: &mut ZipArchive<File>, name: &str) -> Result<Option<Value>> {
    match zip.by_name(name) {
        Ok(entry) => { ensure!(entry.is_file(), "Invalid {name}"); Ok(Some(read_meta(entry)?)) }
        Err(zip::result::ZipError::FileNotFound) => Ok(None),
        Err(err) => Err(err.into()),
    }
}

fn jar_meta(path: &Path, platform: &str) -> Result<(Kind, Value)> {
    ensure!(files::ordinary(path)?.len() <= files::MOD_LIMIT, "Mod JAR exceeds the size limit");
    let mut zip = files::open_zip(path, 20_000).context("Expected a valid mod JAR")?;
    let mut names = HashSet::new();
    for i in 0..zip.len() {
        let entry = zip.by_index(i)?;
        names.insert(entry.name().to_owned());
        ensure!(!entry.is_symlink() && !entry.encrypted(), "JAR contains a symbolic link or encrypted member");
    }
    if let Some(meta) = zip_meta(&mut zip, "fabric.mod.json")? {
        ensure!(platform == "pc", "Fabric/Mixin JARs are not supported by Android export");
        if let Some(environment) = meta.get("environment") {
            ensure!(matches!(environment.as_str(), Some("*" | "client")), "Fabric mod must support the desktop client");
        }
        return Ok((Kind::Fabric, meta));
    }
    let meta = zip_meta(&mut zip, "spd.mod.json")?.context("JAR has no fabric.mod.json or spd.mod.json")?;
    support_contract(&meta, Kind::Api, platform)?;
    ensure!(meta.get("lua_entry").is_none() && meta.get("mixins").is_none_or(|v| v.as_array().is_some_and(Vec::is_empty)),
        "API JAR cannot declare Lua or Mixins");
    let entrypoints = meta.get("entrypoints").and_then(Value::as_object).context("Expected API entrypoints object")?;
    let api = entrypoints.get("api").and_then(Value::as_array).context("Expected entrypoints.api array")?;
    ensure!(entrypoints.len() == 1 && api.len() == 1, "Expected exactly one Java entrypoints.api class");
    let class = api[0].as_str().context("Expected a Java entrypoint name")?;
    ensure!(regex::Regex::new(r"\A[A-Za-z_$][A-Za-z0-9_$]*(\.[A-Za-z_$][A-Za-z0-9_$]*)+\z")?.is_match(class), "Invalid API entrypoint: {class}");
    ensure!(names.contains(&format!("{}.class", class.replace('.', "/"))), "Missing API entrypoint class: {class}");
    ensure!(!names.iter().any(|n| n.starts_with("classes") && n.ends_with(".dex") && !n.contains('/')), "PC needs the JVM API JAR, not a DEX build");
    if platform == "android" {
        // The converter copies non-class payloads unchanged. Rule out malformed/resource
        // paths and common desktop-only hooks/libraries before handing it the JAR.
        let mut total = 0u64;
        for index in 0..zip.len() {
            let mut entry = zip.by_index(index)?;
            let name = entry.name().trim_end_matches('/');
            files::portable_path(name)?;
            total = total.checked_add(entry.size()).context("Invalid API JAR size")?;
            ensure!(total <= 32 * 1024 * 1024, "API JAR expansion exceeds the Android size limit");
            let lower = name.to_ascii_lowercase();
            ensure!(![".dll", ".dylib", ".so", ".jar", ".jnilib", ".dex", ".mixins.json"].iter().any(|&suffix| lower.ends_with(suffix))
                && !matches!(lower.as_str(), "quilt.mod.json" | "androidmanifest.xml") && !lower.contains("/mixin/"), "Desktop-only resource in API archive: {name}");
            if lower.ends_with(".class") {
                let bytes = files::read_small(&mut entry, 16 * 1024 * 1024)?;
                for forbidden in ["java/awt/", "javax/swing/", "org/lwjgl/", "net/fabricmc/", "org/spongepowered/asm/mixin/"] {
                    ensure!(!bytes.windows(forbidden.len()).any(|part| part == forbidden.as_bytes()),
                        "Android-incompatible class reference {forbidden} in {lower}");
                }
            }
        }
    }
    Ok((Kind::Api, meta))
}

pub fn inspect(path: &Path, name: String, enabled: bool, platform: &str) -> Result<Mod> {
    let (kind, meta) = if files::ordinary(path)?.is_dir() {
        (Kind::Lua, lua_meta(path, platform)?)
    } else {
        ensure!(name.ends_with(".jar"), "Expected a mod .jar or Lua folder");
        jar_meta(path, platform)?
    };
    let id = string(&meta, "id")?.to_owned();
    ensure!(id.len() <= 64 && mod_id(&id), "Invalid mod ID: {id}");
    ensure!(platform != "android" || id != "spd_android_launcher", "Reserved Android mod ID: {id}");
    let version = string(&meta, "version")?.to_owned();
    let aliases = match (kind, meta.get("provides")) {
        (Kind::Fabric, Some(provides)) => provides.as_array().context("Fabric provides must be an array")?.iter()
            .map(|value| value.as_str().filter(|s| mod_id(s)).map(str::to_owned).context("Invalid Fabric alias"))
            .collect::<Result<_>>()?,
        _ => Vec::new(),
    };
    Ok(Mod { name, id, version, kind, enabled, path: path.to_owned(), aliases })
}

pub fn area(root: &Path, enabled: bool) -> PathBuf {
    root.join(if enabled { "mods" } else { "disabled-mods" })
}

pub fn inventory(root: &Path) -> Result<Vec<Mod>> {
    let mut result = Vec::new();
    let mut names = HashSet::new();
    for enabled in [true, false] {
        for entry in fs::read_dir(area(root, enabled))? {
            let entry = entry?;
            let name = entry.file_name().into_string().map_err(|_| anyhow::anyhow!("Invalid mod filename encoding"))?;
            files::component(&name)?;
            ensure!(result.len() < 256 && names.insert(name.to_lowercase()), "Too many or duplicate mod paths");
            let item = inspect(&entry.path(), name.clone(), enabled, "pc").with_context(|| format!("Checking {name}"))?;
            result.push(item);
        }
    }
    check_ids(result.iter().filter(|item| item.enabled))?;
    result.sort_unstable_by(|a,b| a.name.cmp(&b.name));
    Ok(result)
}

fn check_ids<'a>(items: impl Iterator<Item=&'a Mod>) -> Result<()> {
    let mut lua_count = 0;
    let mut protected = HashSet::from(["spd", "java", "fabricloader", "mixinextras", "spd_instance", "spd_pc_host", "spd_api", "spd_bridge", "spd_lua", "spd_multiplayer"]);
    let mut ids = protected.clone();
    let mut fabric_aliases = Vec::new();
    for item in items {
        ensure!(ids.insert(item.id.as_str()), "Duplicate or reserved enabled mod ID: {}", item.id);
        if item.kind == Kind::Lua { lua_count += 1; }
        if item.kind == Kind::Fabric {
            fabric_aliases.extend(item.aliases.iter().map(String::as_str));
        } else {
            protected.insert(&item.id);
        }
    }
    // Fabric itself resolves alias alternatives. Non-Fabric IDs are not providers in its graph.
    ensure!(lua_count <= 16, "At most 16 Lua packs can be enabled");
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
    ensure!(items.len() < 256 && !items.iter().any(|item| item.name.to_lowercase() == name.to_lowercase()), "A mod with that filename already exists, or too many mods");
    let stage = tempfile::tempdir_in(root)?;
    let to = stage.path().join(name);
    if files::ordinary(path)?.is_dir() {
        files::copy_tree(path, &to, 512, 8 * 1024 * 1024)?;
    } else {
        ensure!(name.ends_with(".jar"), "Select a .jar file or a Lua mod directory");
        files::copy_limit(File::open(path)?, File::create_new(&to)?, files::MOD_LIMIT)?;
    }
    let item = inspect(&to, name.into(), true, "pc")?;
    check_ids(items.iter().filter(|item| item.enabled).chain(std::iter::once(&item)))?;
    fs::rename(to, area(root, true).join(name))?;
    Ok(())
}

pub fn toggle(root: &Path, name: &str, enabled: bool) -> Result<()> {
    files::component(name)?;
    let items = inventory(root)?;
    let item = items.iter().find(|item| item.name == name).context("Mod not installed")?;
    if item.enabled != enabled {
        if enabled { check_ids(items.iter().filter(|item| item.enabled).chain(std::iter::once(item)))?; }
        fs::rename(&item.path, area(root, enabled).join(name))?;
    }
    Ok(())
}

#[cfg(test)]
mod tests {
    use super::*;
    use serde_json::json;

    #[test]
    fn api_and_lua_deps_match_their_runtimes() {
        let mut base = json!({"platform":"universal", "environment":"client", "depends":{"spd_api":"=1.0.0"}});
        assert!(support_contract(&base, Kind::Api, "android").is_ok());
        base["depends"]["spd_lua"] = json!("*");
        assert!(support_contract(&base, Kind::Lua, "pc").is_ok());
        assert!(support_contract(&base, Kind::Api, "pc").is_err());
        base["depends"]["spd_lua"] = json!(">=1.0.0");
        assert!(support_contract(&base, Kind::Lua, "pc").is_err());
        base["depends"] = json!({"unrelated_mod":"*"});
        assert!(support_contract(&base, Kind::Lua, "pc").is_err());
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
