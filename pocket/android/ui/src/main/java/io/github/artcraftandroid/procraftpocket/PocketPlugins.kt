package io.github.artcraftandroid.procraftpocket

import android.content.SharedPreferences
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import io.github.artcraftandroid.procraft.canvas.PluginValues
import io.github.artcraftandroid.procraft.core.CanvasSessionInterface
import io.github.artcraftandroid.procraft.core.PluginControl
import io.github.artcraftandroid.procraft.core.PluginInfo
import io.github.artcraftandroid.procraft.core.PluginOffer
import io.github.artcraftandroid.procraft.core.PluginPanel
import io.github.artcraftandroid.procraft.core.PluginPlace
import io.github.artcraftandroid.procraft.core.PluginReach
import io.github.artcraftandroid.procraft.core.PluginSlider
import io.github.artcraftandroid.procraft.core.Plugins

/**
 * The hooks this interface has no part for, as manifests name them: the tablet's floating and
 * pinned panels and its layout, its hardware keys, its size and part sizes, keeping clear of the
 * status bar and its slider look. A plugin made only of these is the Full interface's.
 */
val POCKET_LACKS_HOOKS = listOf(
    "floating_panels", "pin_panels", "panel_layout", "key_shortcut",
    "interface_scale", "interface_part_scale", "keep_clear", "slider_look",
)

/** The places this interface shows no plugin action in: the phone has no pen buttons. */
val POCKET_LACKS_PLACES = listOf(PluginPlace.PEN)

/** The plain line a plugin's card shows for how much of it this interface has. */
fun reachLine(reach: PluginReach): String = when (reach) {
    PluginReach.ALL -> "Works in Pocket."
    PluginReach.PART -> "Some of it needs the Full interface."
    PluginReach.NOTHING -> "Needs the Full interface."
}

/**
 * Pocket's side of the one plugin store both interfaces use ([plugins], its values kept in
 * [prefs], the interface settings the Full interface keeps them in): what Prefs › Plugins lists and
 * changes, the files offered to it, Restricted mode, safe mode, and the panel a plugin's action
 * shows. Lines about files it refused go to [log]. [changed] hears every change, so the open
 * canvas goes by the plugins again.
 */
class PocketPlugins(
    val plugins: Plugins,
    private val prefs: SharedPreferences,
    private val log: (String) -> Unit,
) {
    var changed: () -> Unit = {}

    /** The plugins, as their page shows them. */
    var list by mutableStateOf(plugins.plugins())
        private set

    /** Restricted mode: while it's on, plugins from outside the app don't run. */
    var restricted by mutableStateOf(plugins.restricted())
        private set

    /** Restricted mode being turned off, while its warning asks first. */
    var askingRestrictedOff by mutableStateOf(false)
        private set

    /** What to ask on this start, if the app last ended in front with plugins running: whether to start with them off. */
    var safeModeOffer by mutableStateOf(plugins.safeModeOffer())
        private set

    /** A plugin file waiting on its question, and what it holds. */
    var offer by mutableStateOf<PluginOffer?>(null)
        private set
    private var offered: ByteArray? = null

    /** The panel a plugin's action showed, while it is open. */
    var panel by mutableStateOf<PluginPanel?>(null)
        private set

    private val reaches = HashMap<String, PluginReach>()

    /** How much of [info] this interface has (asked once for each version). */
    fun reach(info: PluginInfo): PluginReach = reaches.getOrPut("${info.id} ${info.version}") {
        runCatching { plugins.reach(info.id, POCKET_LACKS_HOOKS, POCKET_LACKS_PLACES) }.getOrDefault(PluginReach.ALL)
    }

    /** The list read again: a plugin may have stopped on a stroke since. */
    fun read() {
        list = plugins.plugins()
    }

    private fun after() {
        read()
        changed()
    }

    /** [s] goes by the plugins that reach a canvas: their brush engines, layer kinds, filters and hooks. */
    fun apply(s: CanvasSessionInterface) = s.usePlugins(plugins)

    fun setOn(info: PluginInfo, on: Boolean) {
        if (!plugins.setOn(info.id, on)) return
        PluginValues.keepOn(prefs, info.onKey, on)
        after()
    }

    fun setSwitch(key: String, on: Boolean) {
        if (!plugins.setSwitch(key, on)) return
        PluginValues.keepSwitch(prefs, key, on)
        after()
    }

    fun setSlider(slider: PluginSlider, value: Float) {
        val landed = plugins.setSlider(slider.key, value) ?: return
        PluginValues.keepSlider(prefs, slider, landed)
        after()
    }

    /** A choice picked from a plugin's menu: the controls it set kept as the card keeps them. */
    fun choose(key: String) = keep(plugins.choose(key))

    /** Controls a plugin set itself, kept as the card keeps them. */
    fun keep(changed: List<PluginControl>) {
        if (changed.isEmpty()) return
        PluginValues.keepControls(prefs, changed)
        after()
    }

    /**
     * A plugin file's [bytes] (none: it couldn't be read) offered from [from]: nothing in it runs
     * and nothing is kept until it is accepted. One that can't come in logs one line ([refused]
     * makes it from why) and answers what to say.
     */
    fun offerFile(bytes: ByteArray?, from: String, refused: (why: String) -> String): String? {
        if (bytes == null) {
            log(refused("it can't be read"))
            return "This file can't be read."
        }
        val o = plugins.inspect(bytes)
        o.refused?.let { why ->
            log(refused(why))
            return why
        }
        offered = bytes
        offer = o
        return null
    }

    fun decline() {
        offered = null
        offer = null
    }

    /** Imports the file asked about; it shows at once. What to say, if anything. */
    fun accept(): String? {
        val bytes = offered
        decline()
        val said = bytes?.let(plugins::install)
        after()
        return said
    }

    /** Removes an imported plugin, its folder and its values; what to say if it couldn't be. */
    fun remove(info: PluginInfo): String? {
        val forget = plugins.remove(info.id) ?: return "This plugin couldn't be removed."
        PluginValues.forget(prefs, forget)
        after()
        return null
    }

    /** Restricted mode turned [on] or off; off asks first unless [sure]. */
    fun changeRestricted(on: Boolean, sure: Boolean = false) {
        if (!on && !sure) {
            askingRestrictedOff = true
            return
        }
        askingRestrictedOff = false
        plugins.setRestricted(on)
        restricted = plugins.restricted()
        after()
    }

    fun cancelRestrictedOff() {
        askingRestrictedOff = false
    }

    /** The answer to [safeModeOffer]: [turnOff] switches those plugins off, kept off. */
    fun answerSafeMode(turnOff: Boolean) {
        PluginValues.keepOff(prefs, plugins.answerSafeMode(turnOff))
        safeModeOffer = null
        after()
    }

    /** After a plugin ran (an action, a panel's row, its own thread): its panel, the controls it set, the list. */
    fun ran() {
        panel = plugins.panel()
        keep(plugins.takeControlsSet())
        read()
    }

    fun closePanel() {
        plugins.closePanel()
        panel = null
    }
}

/** The log's one line for a plugin file not taken, from [from]: the core's, or a plain one where it can't say. */
fun refusedLine(from: String, name: String?, size: Long?, head: ByteArray, why: String): String =
    runCatching { io.github.artcraftandroid.procraft.core.importRefusedLine(from, name, size?.toULong(), head, listOf("plugins"), why, null) }
        .getOrElse { "import refused, from $from: \"$name\"; tried plugins; $why" }
