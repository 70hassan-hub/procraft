package io.github.artcraftandroid.procraft.canvas

import android.content.Context
import android.content.SharedPreferences
import io.github.artcraftandroid.procraft.core.Plugins
import io.github.artcraftandroid.procraft.core.PluginsInterface
import java.io.File

/** The plugins kept in the app's folder, those the app comes with added there first if it never added them, each value as kept in [prefs], the interface settings: a key nothing has is passed over. */
fun keptPlugins(context: Context, prefs: SharedPreferences): Plugins =
    Plugins.withBundled(File(context.filesDir, "plugins").path).also { plugins -> readKeptValues(plugins, prefs.all) }

/** Each of the [kept] values (the interface settings) told to [plugins]: a key no plugin has is passed over. */
fun readKeptValues(plugins: PluginsInterface, kept: Map<String, *>) {
    kept.forEach { (key, value) -> plugins.readKept(key, value.toString()) }
}

/**
 * The one plugin store both interfaces use, the full one and the phone's: the plugins in the app's
 * folder (`filesDir/plugins`), their on or off and their values kept in the interface settings
 * ([PREFS]), the folders picked for them reached through the system's document trees. One for the
 * process, so a switch between the interfaces keeps the plugins, whether each is on, and their
 * settings as they were.
 */
object PluginStore {
    /** The settings file the plugins' values are kept in, both interfaces'. */
    const val PREFS = "interface"

    private val once = Once<Plugins>()

    fun prefs(context: Context): SharedPreferences = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    /** The store, made the first time either interface asks. */
    fun plugins(context: Context): Plugins = once.get {
        val app = context.applicationContext
        keptPlugins(app, prefs(app)).also { it.useFolderAccess(SystemFolders(app), File(app.cacheDir, "folders").path) }
    }
}

/** A thing made once, the first time it is asked for, then the same one every time. */
class Once<T : Any> {
    @Volatile private var made: T? = null

    fun get(make: () -> T): T = made ?: synchronized(this) { made ?: make().also { made = it } }
}

/** A plugin's values as both interfaces keep them in the interface settings, so each reads what the other kept. */
object PluginValues {
    fun keepOn(prefs: SharedPreferences, onKey: String, on: Boolean) = prefs.edit().putBoolean(onKey, on).apply()

    fun keepSwitch(prefs: SharedPreferences, key: String, on: Boolean) = prefs.edit().putBoolean(key, on).apply()

    /** A slider's value as it landed: a count kept as a whole number. */
    fun keepSlider(prefs: SharedPreferences, slider: io.github.artcraftandroid.procraft.core.PluginSlider, landed: Float) {
        val edit = prefs.edit()
        if (io.github.artcraftandroid.procraft.core.pluginSliderWhole(slider)) edit.putInt(slider.key, kotlin.math.round(landed).toInt()) else edit.putFloat(slider.key, landed)
        edit.apply()
    }

    /** Controls [changed] other than on their cards (a menu's choice, a plugin's own code), kept as the card keeps them. */
    fun keepControls(prefs: SharedPreferences, changed: List<io.github.artcraftandroid.procraft.core.PluginControl>) {
        if (changed.isEmpty()) return
        val edit = prefs.edit()
        for (c in changed) {
            when (c) {
                is io.github.artcraftandroid.procraft.core.PluginControl.Switch -> edit.putBoolean(c.control.key, c.control.on)
                is io.github.artcraftandroid.procraft.core.PluginControl.Slider ->
                    if (io.github.artcraftandroid.procraft.core.pluginSliderWhole(c.control)) edit.putInt(c.control.key, kotlin.math.round(c.control.value).toInt()) else edit.putFloat(c.control.key, c.control.value)
                is io.github.artcraftandroid.procraft.core.PluginControl.Texture -> edit.putInt(c.control.key, c.control.value)
                is io.github.artcraftandroid.procraft.core.PluginControl.File, is io.github.artcraftandroid.procraft.core.PluginControl.Folder -> Unit
            }
        }
        edit.apply()
    }

    /** What a removed plugin kept, forgotten. */
    fun forget(prefs: SharedPreferences, keys: List<String>) {
        val edit = prefs.edit()
        keys.forEach(edit::remove)
        edit.apply()
    }

    /** The plugins safe mode switched off, kept off. */
    fun keepOff(prefs: SharedPreferences, keys: List<String>) {
        if (keys.isNotEmpty()) prefs.edit().apply { keys.forEach { putBoolean(it, false) } }.apply()
    }
}

/** The plain words for a part of a plugin an interface lacks, by the name [Plugins.reach] gives it. */
fun partWords(name: String): String = PART_WORDS[name] ?: name.replace('_', ' ')

private val PART_WORDS = mapOf(
    "floating_panels" to "floating panels", "pin_panels" to "panels that stay open", "panel_layout" to "panel layout",
    "key_shortcut" to "keyboard shortcuts", "interface_scale" to "interface size", "interface_part_scale" to "part sizes",
    "keep_clear" to "room for the status bar", "slider_look" to "slider look", "picker" to "the Classic picker",
    "colour_triangle" to "the colour triangle", "colour_panel" to "colour panel steps",
    "floating_picker_only" to "the floating colour window", "randomise_brush" to "Randomise", "stroke_sound" to "brush sounds",
    "inbetween" to "In-between frames", "brush_preview_colour" to "brush preview colours", "layer_label" to "layer labels",
    "reference_windows" to "several Reference windows", "hide_notices" to "hiding notices", "hide_undo_notice" to "hiding undo notices",
    "pen" to "pen buttons", "adjustments" to "the Adjustments menu", "layer" to "layer options", "layers" to "Layers panel rows",
    "frame" to "frame options", "canvas" to "the Canvas tab", "filters" to "filters", "layer_kinds" to "kinds of layer",
    "kinds" to "kinds of artwork", "brush_controls" to "brush studio rows", "menu" to "its menu", "keys" to "keys",
)

/**
 * The line a plugin's card shows for how much of it interface [here] has ([fit], from
 * [Plugins.reach]): what it lacks named in plain words; none when the Full interface has all of it.
 */
fun reachWords(fit: io.github.artcraftandroid.procraft.core.PluginFit, here: io.github.artcraftandroid.procraft.core.PluginInterface): String? {
    val pocket = here == io.github.artcraftandroid.procraft.core.PluginInterface.POCKET
    val other = if (pocket) "Full" else "Pocket"
    if (fit.madeFor.isNotEmpty() && here !in fit.madeFor) return "Made for the $other interface."
    val lacking = fit.lacking.joinToString(", ") { partWords(it) }
    return when (fit.reach) {
        io.github.artcraftandroid.procraft.core.PluginReach.ALL -> if (pocket) "Works in Pocket." else null
        io.github.artcraftandroid.procraft.core.PluginReach.PART -> "Some of it needs the $other interface: $lacking."
        io.github.artcraftandroid.procraft.core.PluginReach.NOTHING ->
            if (lacking.isEmpty()) "Needs the $other interface." else "Needs the $other interface: $lacking."
    }
}
