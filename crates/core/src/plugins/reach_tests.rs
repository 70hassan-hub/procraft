//! How much of a plugin an interface lacking some of the app's parts has (`Plugins::reach`): the
//! phone interface lacks the tablet's layout parts, its sizes and slider look, hardware keys and
//! pen buttons.

use super::*;
use crate::plugin_migrate_tests::bundled_id;

/// The hooks the phone interface lacks, as its Plugins page passes them.
const PHONE_LACKS: [&str; 8] =
    ["floating_panels", "pin_panels", "panel_layout", "key_shortcut", "interface_scale", "interface_part_scale", "keep_clear", "slider_look"];

fn store(name: &str) -> String {
    let dir = std::env::temp_dir().join(format!("procraft-reach-{name}-{}", std::process::id()));
    let _ = std::fs::remove_dir_all(&dir);
    dir.to_string_lossy().into_owned()
}

fn phone_reach(plugins: &Plugins, name: &str) -> PluginReach {
    plugins.reach(bundled_id(name), PHONE_LACKS.iter().map(|h| h.to_string()).collect(), vec![PluginPlace::Pen])
}

#[test]
fn the_phone_has_none_of_the_layout_and_keys_plugins_some_of_the_look_and_all_of_the_rest() {
    let dir = store("bundled");
    let plugins = Plugins::with_bundled(dir.clone());
    assert_eq!(phone_reach(&plugins, "edit-layout.procraft-plugin"), PluginReach::Nothing);
    assert_eq!(phone_reach(&plugins, "keyboard-shortcuts.procraft-plugin"), PluginReach::Nothing);
    // a ring opened only by a pen button
    assert_eq!(phone_reach(&plugins, "pop-up-palette.procraft-plugin"), PluginReach::Nothing);
    assert_eq!(phone_reach(&plugins, "interface-look.procraft-plugin"), PluginReach::Part);
    for name in [
        "brush-extras.procraft-plugin",
        "colour-tools.procraft-plugin",
        "ibis-brushes.craft-plugin",
        "krita-brushes.craft-plugin",
        "infinite-plugins.procraft-plugin",
        "layer-toolbox.procraft-plugin",
        "radial-segments.procraft-plugin",
        "storage-folder.craft-plugin",
        "tweening.procraft-plugin",
        "vector-layers.procraft-plugin",
        "view-tools.procraft-plugin",
    ] {
        assert_eq!(phone_reach(&plugins, name), PluginReach::All, "{name}");
    }
    // lacking nothing (the full interface), everything reaches; an id not imported too
    assert_eq!(plugins.reach(bundled_id("edit-layout.procraft-plugin"), vec![], vec![]), PluginReach::All);
    assert_eq!(plugins.reach("org.example.none".into(), PHONE_LACKS.iter().map(|h| h.to_string()).collect(), vec![]), PluginReach::All);
    let _ = std::fs::remove_dir_all(&dir);
}

#[test]
fn the_rule_reads_hooks_first_then_places() {
    use crate::plugin_run::Hook;
    let lacking = [Hook::InterfaceScale, Hook::KeepClear];
    assert_eq!(plugin_reach(&[Hook::InterfaceScale], &lacking, &[], &[]), PluginReach::Nothing);
    assert_eq!(plugin_reach(&[Hook::InterfaceScale, Hook::Position], &lacking, &[], &[]), PluginReach::Part);
    assert_eq!(plugin_reach(&[Hook::Position], &lacking, &[PluginPlace::Pen], &[PluginPlace::Pen]), PluginReach::All);
    assert_eq!(plugin_reach(&[], &lacking, &[PluginPlace::Pen], &[PluginPlace::Pen]), PluginReach::Nothing);
    assert_eq!(plugin_reach(&[], &lacking, &[PluginPlace::Pen, PluginPlace::Card], &[PluginPlace::Pen]), PluginReach::All);
    assert_eq!(plugin_reach(&[], &lacking, &[], &[PluginPlace::Pen]), PluginReach::All);
}
