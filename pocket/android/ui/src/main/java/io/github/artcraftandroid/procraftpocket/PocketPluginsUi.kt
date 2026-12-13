package io.github.artcraftandroid.procraftpocket

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.artcraftandroid.procraft.core.PanelRow
import io.github.artcraftandroid.procraft.core.PluginControl
import io.github.artcraftandroid.procraft.core.PluginInfo
import io.github.artcraftandroid.procraft.core.PluginPanel
import io.github.artcraftandroid.procraft.core.PluginPlace
import io.github.artcraftandroid.procraft.core.PluginSlider
import io.github.artcraftandroid.procraft.core.Plugins

/** The plugins' rows for [place] in an Actions tab: their actions, and their switches there, while they are on. */
fun pluginRows(vm: PocketViewModel, place: PluginPlace): List<ActionRow> {
    // read with the list, so the rows follow a plugin turned on or off
    vm.plugins.list
    val p = vm.plugins.plugins
    val actions = runCatching { p.actionsIn(place) }.getOrDefault(emptyList()).map { a -> ActionRow.Plain(a.label) { vm.runPluginAction(a.key) } }
    val switches = runCatching { p.controlsIn(place) }.getOrDefault(emptyList()).mapNotNull { c ->
        (c as? PluginControl.Switch)?.control?.let { s -> ActionRow.Switch(s.label, s.on) { on -> vm.plugins.setSwitch(s.key, on) } }
    }
    return switches + actions
}

/** The plugins' actions shown at [place] (a layer's options, Layer Actions), while they are on, as menu rows that run them. */
fun pluginMenuItems(vm: PocketViewModel, place: PluginPlace): List<MenuItem> =
    runCatching { vm.plugins.plugins.actionsIn(place) }.getOrDefault(emptyList()).map { a -> MenuItem(a.label) { vm.runPluginAction(a.key) } }

/** A row of the menu Layers' + opens once plugins add kinds of layer or filter layers. */
sealed interface NewLayerRow {
    val label: String

    /** A layer of the app's own. */
    data object Plain : NewLayerRow {
        override val label = "Layer"
    }

    /** A layer of a plugin's kind [key]. */
    data class Kind(val key: String, override val label: String) : NewLayerRow

    /** A filter layer: which filter is picked next. */
    data object Filter : NewLayerRow {
        override val label = "Filter Layer"
    }
}

/** What Layers' + offers: a layer, then each plugin kind, then Filter Layer while any filter can be one; none (+ adds a layer at once) while plugins add neither. */
fun newLayerRows(p: Plugins): List<NewLayerRow> {
    val kinds = runCatching { p.layerKinds() }.getOrDefault(emptyList())
    val filters = runCatching { p.layerFilters() }.getOrDefault(emptyList())
    if (kinds.isEmpty() && filters.isEmpty()) return emptyList()
    return listOf(NewLayerRow.Plain) + kinds.map { NewLayerRow.Kind(it.key, it.label) } + listOfNotNull(NewLayerRow.Filter.takeIf { filters.isNotEmpty() })
}

/** The filter layers on offer, a section for each of their groups. */
fun filterLayerSections(p: Plugins): List<List<Pair<String, String>>> =
    runCatching { p.layerFilters() }.getOrDefault(emptyList()).groupBy { it.group }.values.map { g -> g.map { it.id to it.label } }

/** A row of the plugins' group in Adjustments:a filter, by its plugin's id, or an action shown there, by its key. */
sealed interface AdjustPluginRow {
    val label: String

    data class Filter(val id: String, override val label: String) : AdjustPluginRow

    data class Action(val key: String, override val label: String) : AdjustPluginRow
}

/** The group Adjustments shows under its own four while plugins offer any: their filters, then their actions there. */
fun adjustPluginRows(p: Plugins): List<AdjustPluginRow> =
    runCatching { p.filters() }.getOrDefault(emptyList()).map { AdjustPluginRow.Filter(it.id, it.name) } +
        runCatching { p.actionsIn(PluginPlace.ADJUSTMENTS) }.getOrDefault(emptyList()).map { AdjustPluginRow.Action(it.key, it.label) }

/** Where a plugin slider's [value] sits along its track, 0..1. */
fun sliderFraction(least: Float, most: Float, value: Float): Float = if (most > least) ((value - least) / (most - least)).coerceIn(0f, 1f) else 0f

/** A plugin slider's value at [fraction] along its track, on its steps. */
fun sliderValueAt(least: Float, most: Float, step: Float, fraction: Float): Float {
    val v = least + (most - least) * fraction.coerceIn(0f, 1f)
    return if (step > 0f) (least + Math.round((v - least) / step) * step).coerceIn(least, most) else v
}

internal fun sliderText(value: Float, step: Float): String = if (step >= 1f) Math.round(value).toString() else String.format(java.util.Locale.ROOT, "%.2f", value)

/** Asks before Restricted mode goes off: plugins from outside the app then run. */
private fun askRestrictedOff(vm: PocketViewModel) {
    val warning = runCatching { vm.plugins.plugins.fullAccessWarning() }.getOrDefault("Plugins from outside the app will run.")
    vm.alert = AlertShown("Turn off Restricted mode?", warning, "Turn off") { vm.plugins.changeRestricted(false, sure = true) }
}

/** Asks before a plugin is removed, with its folder and its settings. */
private fun askRemove(vm: PocketViewModel, info: PluginInfo) {
    vm.alert = AlertShown("Remove ${info.name}?", "Its settings go with it.", "Remove") { vm.plugins.remove(info)?.let(vm::tell) }
}

/**
 * Actions › Prefs › Plugins: Import (the system's picker), Restricted mode, then each plugin's
 * card: its name and switch, its words, how much of it this interface has, why it does nothing,
 * and while it is on its settings, its actions and Remove.
 */
@Composable
fun PluginsSheet(vm: PocketViewModel) {
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> uri?.let { vm.offerPlugin(it) } }
    PocketSheet(Detent.Full, {}, { vm.pluginsOpen = false }, detents = listOf(Detent.Full)) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState())) {
            RowGroup {
                GroupRow("Import", onClick = { runCatching { picker.launch(arrayOf("*/*")) } }) {}
                GroupRow("Restricted mode") {
                    PocketSwitch(vm.plugins.restricted) { on -> if (on) vm.plugins.changeRestricted(true) else askRestrictedOff(vm) }
                }
            }
            for (info in vm.plugins.list) PluginCard(vm, info)
        }
    }
}

@Composable
private fun PluginCard(vm: PocketViewModel, info: PluginInfo) {
    val c = LocalPocketColors.current
    RowGroup {
        GroupRow(info.name) { PocketSwitch(info.on) { on -> vm.plugins.setOn(info, on) } }
        val words = listOfNotNull(info.description.ifBlank { null }, io.github.artcraftandroid.procraft.canvas.reachWords(vm.plugins.reach(info), io.github.artcraftandroid.procraft.core.PluginInterface.POCKET), info.problem)
        for (w in words) Text(w, Modifier.padding(horizontal = 16.dp).padding(bottom = 8.dp), color = c.secondaryText, fontSize = 13.sp)
        if (info.on) {
            for (control in info.top + info.controls + info.features.flatMap { f -> listOf(PluginControl.Switch(f.control)) + if (f.control.on) f.controls else emptyList() }) {
                ControlRow(vm, control)
            }
            for (a in info.actions.filter { it.place == PluginPlace.CARD } + info.features.filter { it.control.on }.flatMap { it.actions }.filter { it.place == PluginPlace.CARD }) {
                GroupRow(a.label, onClick = { vm.runPluginAction(a.key) }) {}
            }
        }
        GroupRow("Remove", onClick = { askRemove(vm, info) }) {}
    }
}

@Composable
private fun ControlRow(vm: PocketViewModel, control: PluginControl) {
    when (control) {
        is PluginControl.Switch -> GroupRow(control.control.label) { PocketSwitch(control.control.on) { on -> vm.plugins.setSwitch(control.control.key, on) } }
        is PluginControl.Slider -> PluginSliderRow(control.control) { vm.plugins.setSlider(control.control, it) }
        // files, folders and textures are picked on the Full interface's page for now
        else -> Unit
    }
}

@Composable
private fun PluginSliderRow(s: PluginSlider, set: (Float) -> Unit) {
    Box(Modifier.padding(horizontal = 16.dp, vertical = 3.dp)) {
        SliderRow(s.label, sliderFraction(s.least, s.most, s.value), text = sliderText(s.value, s.step), width = Dp.Unspecified) { f ->
            set(sliderValueAt(s.least, s.most, s.step, f))
        }
    }
}

/** The panel a plugin's action shows, as a sheet: its title and its rows, each touch told to the plugin; dragged away, it closes. */
@Composable
fun PluginPanelSheet(vm: PocketViewModel, panel: PluginPanel) {
    val c = LocalPocketColors.current
    PocketSheet(Detent.Half, {}, { vm.plugins.closePanel() }, detents = listOf(Detent.Half, Detent.Full)) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState())) {
            Text(panel.title, Modifier.padding(horizontal = 20.dp, vertical = 8.dp), color = c.title, fontSize = 17.sp, fontWeight = FontWeight.Bold)
            RowGroup {
                panel.rows.forEachIndexed { i, row ->
                    when (row) {
                        is PanelRow.Text -> Text(row.text, Modifier.padding(16.dp), color = c.secondaryText, fontSize = 15.sp)
                        is PanelRow.Slider -> Box(Modifier.padding(horizontal = 16.dp, vertical = 3.dp)) {
                            SliderRow(row.label, sliderFraction(row.least, row.most, row.value), text = sliderText(row.value, row.step) + row.unit, width = Dp.Unspecified) { f ->
                                vm.touchPluginPanel(i, sliderValueAt(row.least, row.most, row.step, f))
                            }
                        }
                        is PanelRow.Switch -> GroupRow(row.label) { PocketSwitch(row.on) { on -> vm.touchPluginPanel(i, if (on) 1f else 0f) } }
                        is PanelRow.Choice -> GroupRow(row.label, onClick = { vm.touchPluginPanel(i, nextChoice(row.chosen.toInt(), row.options.size).toFloat()) }) {
                            Text(row.options.getOrElse(row.chosen.toInt()) { "" }, color = c.accent, fontSize = 17.sp)
                        }
                        is PanelRow.Button -> GroupRow(row.label, onClick = { vm.touchPluginPanel(i, 1f) }) {}
                        is PanelRow.Colours -> GroupRow(row.label) {}
                        is PanelRow.Brushes -> GroupRow(row.label) {}
                        is PanelRow.Keys -> GroupRow(row.label) {}
                        is PanelRow.Control -> Unit
                    }
                }
            }
            GroupRow("Done", onClick = { vm.plugins.closePanel() }) {}
        }
    }
}

/** The choice after [chosen] of [count], round to the first. */
fun nextChoice(chosen: Int, count: Int): Int = if (count <= 0) 0 else (chosen + 1) % count
