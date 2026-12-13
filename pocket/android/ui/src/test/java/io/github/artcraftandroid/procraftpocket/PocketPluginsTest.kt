package io.github.artcraftandroid.procraftpocket

import java.io.File
import io.github.artcraftandroid.procraft.canvas.partWords
import io.github.artcraftandroid.procraft.canvas.reachWords
import android.content.SharedPreferences
import io.github.artcraftandroid.procraft.canvas.Once
import io.github.artcraftandroid.procraft.canvas.readKeptValues
import io.github.artcraftandroid.procraft.core.CanvasSessionInterface
import io.github.artcraftandroid.procraft.core.NoHandle
import io.github.artcraftandroid.procraft.core.PluginInfo
import io.github.artcraftandroid.procraft.core.PluginOffer
import io.github.artcraftandroid.procraft.core.Adjustment
import io.github.artcraftandroid.procraft.core.PluginAction
import io.github.artcraftandroid.procraft.core.PluginKind
import io.github.artcraftandroid.procraft.core.PluginLayerFilter
import io.github.artcraftandroid.procraft.core.PluginControl
import io.github.artcraftandroid.procraft.core.PluginSlider
import io.github.artcraftandroid.procraft.core.PluginSwitch
import io.github.artcraftandroid.procraft.core.PluginPlace
import io.github.artcraftandroid.procraft.core.ArtworkStore
import io.github.artcraftandroid.procraft.core.FolderBroughtIn
import io.github.artcraftandroid.procraft.core.PluginFit
import io.github.artcraftandroid.procraft.core.PluginInterface
import io.github.artcraftandroid.procraft.core.PluginReach
import io.github.artcraftandroid.procraft.core.PluginSource
import io.github.artcraftandroid.procraft.core.Plugins
import io.github.artcraftandroid.procraft.core.SafeModeOffer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import java.lang.reflect.Proxy

/** Pocket's side of the one plugin store: the list, on and off kept for the Full interface, the canvas going by it, refused files logged. */
class PocketPluginsTest {
    /** The interface settings, in memory. */
    private class Prefs : SharedPreferences {
        val values = linkedMapOf<String, Any?>()
        override fun getAll(): Map<String, *> = values
        override fun getString(key: String, defValue: String?) = values[key] as? String ?: defValue
        override fun getStringSet(key: String, defValues: Set<String>?) = defValues
        override fun getInt(key: String, defValue: Int) = values[key] as? Int ?: defValue
        override fun getLong(key: String, defValue: Long) = values[key] as? Long ?: defValue
        override fun getFloat(key: String, defValue: Float) = values[key] as? Float ?: defValue
        override fun getBoolean(key: String, defValue: Boolean) = values[key] as? Boolean ?: defValue
        override fun contains(key: String) = key in values
        override fun registerOnSharedPreferenceChangeListener(l: SharedPreferences.OnSharedPreferenceChangeListener?) = Unit
        override fun unregisterOnSharedPreferenceChangeListener(l: SharedPreferences.OnSharedPreferenceChangeListener?) = Unit
        override fun edit(): SharedPreferences.Editor = object : SharedPreferences.Editor {
            override fun putString(key: String, value: String?) = also { values[key] = value }
            override fun putStringSet(key: String, values: Set<String>?) = this
            override fun putInt(key: String, value: Int) = also { values[key] = value }
            override fun putLong(key: String, value: Long) = also { values[key] = value }
            override fun putFloat(key: String, value: Float) = also { values[key] = value }
            override fun putBoolean(key: String, value: Boolean) = also { values[key] = value }
            override fun remove(key: String) = also { values.remove(key) }
            override fun clear() = also { values.clear() }
            override fun commit() = true
            override fun apply() = Unit
        }
    }

    private fun info(id: String, on: Boolean = false) = PluginInfo(
        id = id, name = id, description = "", source = PluginSource.FILE, holds = emptyList(), version = "1.0.0",
        publisher = "", experimental = false, on = on, onKey = "$id.on", problem = null, controls = emptyList(),
        brushControls = emptyList(), actions = emptyList(), kinds = emptyList(), layerKinds = emptyList(),
        permissions = emptyList(), features = emptyList(), top = emptyList(), api = 0u,
    )

    /** A store with [cards], keeping what it was told. */
    private open class Store(var cards: List<PluginInfo>) : Plugins(NoHandle) {
        val kept = mutableListOf<Pair<String, String>>()
        var refuses: String? = null
        override fun plugins() = cards
        override fun restricted() = true
        override fun safeModeOffer(): SafeModeOffer? = null
        override fun setOn(id: String, on: Boolean): Boolean {
            cards = cards.map { if (it.id == id) it.copy(on = on) else it }
            return true
        }
        override fun readKept(key: String, value: String) {
            kept += key to value
            cards = cards.map { if (it.onKey == key) it.copy(on = value == "true") else it }
        }
        override fun inspect(bytes: ByteArray) = PluginOffer(name = "Thing", message = "It can change brushes.", refused = refuses)
        override fun reach(id: String, here: PluginInterface, lacksHooks: List<String>, lacksPlaces: List<PluginPlace>, lacksParts: List<String>) =
            PluginFit(PluginReach.NOTHING, listOf("floating_panels", "pen"), emptyList())
        var interfaceSaid: PluginInterface? = null
        override fun setInterface(showing: PluginInterface) {
            interfaceSaid = showing
        }
        var bringIns = 0
        override fun galleryOpened(store: ArtworkStore): FolderBroughtIn {
            bringIns++
            return FolderBroughtIn(added = 1u, updated = 0u, copies = 0u, notice = null)
        }
        val videos = mutableListOf<Pair<String, String>>()
        override fun videoExported(path: String, name: String): Boolean {
            videos += path to name
            return true
        }
    }

    @Test
    fun theListIsTheOneStoreBothInterfacesAreGiven() {
        val store = Store(listOf(info("a"), info("b", on = true)))
        val once = Once<Plugins>()
        val full = once.get { store }
        val pocket = once.get { error("a second store was made for the other interface") }
        assertSame(full, pocket)
        assertEquals(listOf("a", "b"), PocketPlugins(pocket, Prefs()) {}.list.map { it.id })
    }

    @Test
    fun aPluginTurnedOnInPocketIsOnInFull() {
        val prefs = Prefs()
        val pocket = PocketPlugins(Store(listOf(info("a"))), prefs) {}
        pocket.setOn(pocket.list.single(), true)
        assertTrue(pocket.list.single().on)
        // the Full interface's store, read from the same settings as it starts
        val full = Store(listOf(info("a")))
        readKeptValues(full, prefs.all)
        assertEquals(listOf("a.on" to "true"), full.kept)
        assertTrue(full.plugins().single().on)
    }

    @Test
    fun theCanvasGoesByThePluginsAndAgainAfterEachChange() {
        val store = Store(listOf(info("brushes")))
        val given = mutableListOf<Any?>()
        val session = Proxy.newProxyInstance(CanvasSessionInterface::class.java.classLoader, arrayOf(CanvasSessionInterface::class.java)) { _, m, args ->
            if (m.name == "usePlugins") given += args?.get(0)
            null
        } as CanvasSessionInterface
        val pocket = PocketPlugins(store, Prefs()) {}
        pocket.changed = { pocket.apply(session) }
        pocket.apply(session)
        assertEquals(1, given.size)
        assertSame(store, given.single())
        // a brush engine turned on reaches the open canvas at once: its strokes draw through it
        pocket.setOn(pocket.list.single(), true)
        assertEquals(2, given.size)
        assertSame(store, given.last())
    }

    @Test
    fun aRefusedFileIsLoggedInOneLineAndAnUnreadOneToo() {
        val store = Store(emptyList()).apply { refuses = "This isn't a plugin file." }
        val log = mutableListOf<String>()
        val pocket = PocketPlugins(store, Prefs()) { log += it }
        val said = pocket.offerFile(byteArrayOf(1, 2, 3), "another app's Share") { why -> refusedLine("another app's Share", "x.zip", 3, byteArrayOf(1, 2, 3), why) }
        assertEquals("This isn't a plugin file.", said)
        assertNull(pocket.offer)
        assertEquals(1, log.size)
        assertTrue(log.single(), log.single().contains("another app's Share") && log.single().contains("plugins") && log.single().contains("This isn't a plugin file."))
        assertEquals("This file can't be read.", pocket.offerFile(null, "the Plugins page's Import (picker)") { why -> "refused: $why" })
        assertEquals("refused: it can't be read", log.last())
        // one that can come in waits on its question, nothing logged
        store.refuses = null
        assertNull(pocket.offerFile(byteArrayOf(1), "the Plugins page's Import (picker)") { error("logged") })
        assertEquals("Thing", pocket.offer?.name)
        assertEquals(2, log.size)
    }

    @Test
    fun theCardSaysHowMuchOfAPluginThisInterfaceHasAndWhatItLacks() {
        val pocket = PocketPlugins(Store(listOf(info("layout"))), Prefs()) {}
        val fit = pocket.reach(pocket.list.single())
        assertEquals(PluginReach.NOTHING, fit.reach)
        val pocketSide = PluginInterface.POCKET
        assertEquals("Needs the Full interface: floating panels, pen buttons.", reachWords(fit, pocketSide))
        assertEquals(
            "Some of it needs the Full interface: keyboard shortcuts.",
            reachWords(PluginFit(PluginReach.PART, listOf("key_shortcut"), emptyList()), pocketSide),
        )
        assertEquals("Works in Pocket.", reachWords(PluginFit(PluginReach.ALL, emptyList(), emptyList()), pocketSide))
        // made for one interface alone, the other's card says so
        val fullOnly = PluginFit(PluginReach.NOTHING, emptyList(), listOf(PluginInterface.FULL))
        assertEquals("Made for the Full interface.", reachWords(fullOnly, pocketSide))
        val pocketOnly = PluginFit(PluginReach.NOTHING, emptyList(), listOf(PluginInterface.POCKET))
        assertEquals("Made for the Pocket interface.", reachWords(pocketOnly, PluginInterface.FULL))
        // the Full interface says nothing of a plugin it has all of
        assertNull(reachWords(PluginFit(PluginReach.ALL, emptyList(), listOf(PluginInterface.FULL, PluginInterface.POCKET)), PluginInterface.FULL))
        // a part without words of its own still reads as words
        assertEquals("some new part", partWords("some_new_part"))
        assertEquals(listOf(PluginPlace.PEN, PluginPlace.FRAME), POCKET_LACKS_PLACES)
    }

    @Test
    fun adjustmentsShowThePluginsFiltersAndActionsInAGroupOfTheirOwn() {
        val store = object : Store(emptyList()) {
            override fun filters() = listOf(info("blur").copy(name = "Soft Blur"))
            override fun actionsIn(place: PluginPlace) =
                if (place == PluginPlace.ADJUSTMENTS) listOf(PluginAction("tone.flatten", "Flatten Tones", place)) else emptyList()
        }
        assertEquals(
            listOf(AdjustPluginRow.Filter("blur", "Soft Blur"), AdjustPluginRow.Action("tone.flatten", "Flatten Tones")),
            adjustPluginRows(store),
        )
        // none offered, no group
        assertEquals(emptyList<AdjustPluginRow>(), adjustPluginRows(Store(emptyList())))
        // a filter's card: HSB's header and foot, a row for each slider and switch, none for a file
        val slider = PluginControl.Slider(PluginSlider("r", "Radius", 0f, 10f, 1f, 2f, 2f, 1f, "", null, emptyList(), true))
        val switch = PluginControl.Switch(PluginSwitch("w", "Wrap", false, false))
        val hsb = adjustCard(Adjustment.HSB)!!
        assertEquals(hsb.height.value, pluginFilterCard(List(3) { slider }).height.value, 0.01f)
        assertEquals(listOf(GuideSize.RowPitch, AdjustSize.SwitchRow), pluginFilterRows(listOf(slider, switch)))
        assertEquals(hsb.height.value - GuideSize.RowPitch.value * 3, pluginFilterCard(emptyList()).height.value, 0.01f)
        // Pocket no longer says it lacks them, and the sheet and its filter card go by them
        assertTrue("filters" !in POCKET_LACKS_PARTS && PluginPlace.ADJUSTMENTS !in POCKET_LACKS_PLACES)
        val tools = File("src/main/java/io/github/artcraftandroid/procraftpocket/PocketTools.kt").readText()
        assertTrue(tools.contains("adjustPluginRows(vm.plugins.plugins)") && tools.contains("session.pluginFilterStart(vm.plugins.plugins, id, dir)"))
        val adjust = File("src/main/java/io/github/artcraftandroid/procraftpocket/PocketAdjust.kt").readText()
        assertTrue(adjust.contains("Adjustment.PLUGIN -> {") && adjust.contains("session.pluginFilterSwitch(s.key, it)"))
    }

    @Test
    fun layersPlusOffersThePluginsKindsAndFilterLayersAndTheirActionsJoinTheLayerMenus() {
        val store = object : Store(emptyList()) {
            override fun layerKinds() = listOf(PluginKind("panel", "Comic Panel", null, emptyList()))
            override fun layerFilters() = listOf(PluginLayerFilter("blur", "Soft Blur", "Blurs"), PluginLayerFilter("ink", "Ink Lines", "Lines"), PluginLayerFilter("glow", "Glow", "Blurs"))
        }
        assertEquals(listOf(NewLayerRow.Plain, NewLayerRow.Kind("panel", "Comic Panel"), NewLayerRow.Filter), newLayerRows(store))
        assertEquals(listOf("Layer", "Comic Panel", "Filter Layer"), newLayerRows(store).map { it.label })
        // the filters a section for each group, in the order they came
        assertEquals(listOf(listOf("blur" to "Soft Blur", "glow" to "Glow"), listOf("ink" to "Ink Lines")), filterLayerSections(store))
        // a kind alone: no Filter Layer; neither: + adds a layer at once
        val kindOnly = object : Store(emptyList()) {
            override fun layerKinds() = listOf(PluginKind("panel", "Comic Panel", null, emptyList()))
        }
        assertEquals(listOf(NewLayerRow.Plain, NewLayerRow.Kind("panel", "Comic Panel")), newLayerRows(kindOnly))
        assertEquals(emptyList<NewLayerRow>(), newLayerRows(Store(emptyList())))
        // Pocket no longer says it lacks them, and the sheet goes by them
        assertTrue("layer_kinds" !in POCKET_LACKS_PARTS && PluginPlace.LAYER !in POCKET_LACKS_PLACES && PluginPlace.LAYERS !in POCKET_LACKS_PLACES)
        val layers = File("src/main/java/io/github/artcraftandroid/procraftpocket/PocketLayers.kt").readText()
        assertTrue(layers.contains("newLayerRows(vm.plugins.plugins)") && layers.contains("session.addPluginLayer(row.key)") && layers.contains("session.addFilterLayer(id)"))
        assertTrue(layers.contains("pluginMenuItems(vm, PluginPlace.LAYER)") && layers.contains("pluginMenuItems(vm, PluginPlace.LAYERS)"))
    }

    @Test
    fun everyHookTheCoreKnowsReachesPocketOrIsListedAsLacking() {
        val core = File("../../../crates/core/src/plugin_run.rs").readText()
        val names = core.substringAfter("pub(crate) const HOOK_NAMES").substringBefore("];")
            .let { Regex("\"([a-z_]+)\"").findAll(it).map { m -> m.groupValues[1] }.toList() }
        assertTrue(names.size >= 42)
        for (name in names) assertTrue("$name: neither reaching Pocket nor lacking", name in POCKET_HOOKS || name in POCKET_LACKS_HOOKS)
        assertTrue((POCKET_HOOKS intersect POCKET_LACKS_HOOKS.toSet()).isEmpty())
        assertEquals(names.toSet(), (POCKET_HOOKS + POCKET_LACKS_HOOKS).toSet())
        // the folder plugins' hooks reach Pocket
        assertTrue(POCKET_HOOKS.containsAll(listOf("artwork_saved", "gallery_opened", "video_exported")))
    }

    @Test
    fun theGalleryBringsInWhatPluginsKeepInTheirFoldersAndTimeLapsesGoThere() {
        val store = Store(listOf(info("folder", on = true)))
        val pocket = PocketPlugins(store, Prefs()) {}
        assertEquals(PluginInterface.POCKET, store.interfaceSaid)
        assertEquals(1u, pocket.bringIn(ArtworkStore(NoHandle))?.added)
        assertEquals(1, store.bringIns)
        pocket.videoExported("/x/lapse.mp4", "Cat")
        assertEquals(listOf("/x/lapse.mp4" to "Cat"), store.videos)
        // the gallery runs it as the app starts, comes back to the front on it, and a canvas closes
        val vm = File("src/main/java/io/github/artcraftandroid/procraftpocket/PocketViewModel.kt").readText()
        assertEquals(3, Regex("\\bgalleryShown\\(\\)").findAll(vm).count() - 1)
        assertTrue(vm.contains("plugins.bringIn(store)"))
        assertTrue(vm.contains("exports.timeLapseMade = { path, name -> plugins.videoExported(path, name) }"))
        assertTrue(File("src/main/java/io/github/artcraftandroid/procraftpocket/PocketExport.kt").readText().contains("timeLapseMade(it.path, s.name())"))
    }

    @Test
    fun aFingerPaintsOnA3dModelOnlyWhilePrefsSaysSo() {
        assertEquals(false, pocketTouchSettings(PocketDelays()).modelFingerPaint)
        assertEquals(true, pocketTouchSettings(PocketDelays(), modelFinger = true).modelFingerPaint)
    }

    @Test
    fun aPanelSliderLandsOnItsStepsAndAChoiceGoesRound() {
        assertEquals(0.5f, sliderFraction(0f, 10f, 5f))
        assertEquals(4f, sliderValueAt(0f, 10f, 2f, 0.45f))
        assertEquals(0, nextChoice(2, 3))
        assertEquals(1, nextChoice(0, 3))
    }

    @Test
    fun aBrushAPluginDrawsOpensThatPluginsOwnStudio() {
        val dir = "src/main/java/io/github/artcraftandroid/procraftpocket"
        val open = File("$dir/PocketViewModel.kt").readText().substringAfter("fun openStudio() {").substringBefore("\n    }\n")
        // the plugin's studio is asked for first, and only a brush no plugin draws opens the app's own
        val asked = open.indexOf("session?.brushStudioAction()?.let {")
        assertTrue(asked >= 0 && asked < open.indexOf("open(Panel.Studio)"))
        assertTrue(open.contains("runPluginAction(it)\n            return"))
        // the current brush's tap goes that way; nothing opens the studio past it
        val brushes = File("$dir/PocketBrushes.kt").readText()
        assertTrue(brushes.contains("if (on) vm.openStudio() else vm.selectBrush(b.set, b.index)"))
        val elsewhere = File(dir).listFiles()!!.filter { it.name.endsWith(".kt") }.sumOf { Regex("open\\(Panel\\.Studio\\)").findAll(it.readText()).count() }
        assertEquals(1, elsewhere)
    }

    @Test
    fun theStudioShowsRandomiseWhileAPluginSetsBrushesAtRandom() {
        val store = object : Store(emptyList()) {
            var answer: Boolean? = true
            override fun randomisesBrushes() = answer ?: error("the plugin stopped")
        }
        assertEquals(true, studioRandomises(store))
        store.answer = false
        assertEquals(false, studioRandomises(store))
        store.answer = null
        assertEquals(false, studioRandomises(store))
        assertTrue("randomise_brush" in POCKET_HOOKS)
        // the button stands beside Cancel only then, and what it sets redraws the pages and the pad
        val studio = File("src/main/java/io/github/artcraftandroid/procraftpocket/PocketBrushes.kt").readText()
            .substringAfter("fun BrushStudio(").substringBefore("\n}\n")
        assertTrue(studio.contains("val randomises = remember { studioRandomises(vm.plugins.plugins) }"))
        assertTrue(studio.contains("if (randomises) {"))
        assertTrue(studio.contains(".clickable { if (session.studioRandomise()) tick++ }"))
        assertTrue(studio.contains("val values = remember(tick) {"))
    }

    @Test
    fun theLibrariesPlusOffersImportFromFiles() {
        var made = 0
        var imported = 0
        val menu = librariesAddMenu(create = { made++ }, import = { imported++ })
        assertEquals(listOf(listOf("Create new library", "Import from Files")), menu.map { s -> s.map { it.label } })
        menu[0][1].act()
        assertEquals(0 to 1, made to imported)
        menu[0][0].act()
        assertEquals(1 to 1, made to imported)
        // the half sheet's + opens it; the picked file is taken as brushes, joined at once to the open canvas's library
        val dir = "src/main/java/io/github/artcraftandroid/procraftpocket"
        val sheet = File("$dir/PocketBrushes.kt").readText().substringAfter("fun BrushLibrarySheet(").substringBefore("\n}\n")
        assertTrue(sheet.contains("uri -> uri?.let { vm.importBrushFile(it) }") && sheet.contains("import = { runCatching { files.launch(arrayOf(\"*/*\")) } },"))
        val import = File("$dir/PocketViewModel.kt").readText().substringAfter("fun importBrushFile(").substringBefore("\n    }\n")
        assertTrue(import.contains("keepBrushFile(f, providedName(context, uri))") && import.contains("else if (session != null) addPendingBrushes()"))
    }

    @Test
    fun brushFilesGoByThePluginsBrushEnginesBeforeJoiningTheLibrary() {
        val pending = File("src/main/java/io/github/artcraftandroid/procraftpocket/PocketViewModel.kt").readText()
            .substringAfter("private fun addPendingBrushes() {").substringBefore("\n    }\n")
        val engines = pending.indexOf("runCatching { s.makeEngineBrushes(read, null) }")
        assertTrue(engines >= 0 && engines < pending.indexOf("s.addBrushesRead(read, 0u)"))
    }
}
