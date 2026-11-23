mod downloads;
mod files;
mod games;
mod instances;
mod mods;
mod packs;

#[cfg(feature = "desktop")]
mod desktop;
#[cfg(feature = "desktop")]
pub use desktop::run;
