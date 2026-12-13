package io.github.artcraftandroid.procraftpocket

import android.content.SharedPreferences
import io.github.artcraftandroid.procraft.canvas.Once
import io.github.artcraftandroid.procraft.canvas.readKeptValues
import io.github.artcraftandroid.procraft.core.CanvasSessionInterface
import io.github.artcraftandroid.procraft.core.NoHandle
import io.github.artcraftandroid.procraft.core.PluginInfo
import io.github.artcraftandroid.procraft.core.PluginOffer
import io.github.artcraftandroid.procraft.core.PluginPlace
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
    private class Store(var cards: List<PluginInfo>) : Plugins(NoHandle) {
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
        override fun reach(id: String, lacksHooks: List<String>, lacksPlaces: List<PluginPlace>) = PluginReach.NOTHING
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
    fun theCardSaysHowMuchOfAPluginThisInterfaceHas() {
        val pocket = PocketPlugins(Store(listOf(info("layout"))), Prefs()) {}
        assertEquals(PluginReach.NOTHING, pocket.reach(pocket.list.single()))
        assertEquals("Needs the Full interface.", reachLine(PluginReach.NOTHING))
        assertEquals("Some of it needs the Full interface.", reachLine(PluginReach.PART))
        assertEquals("Works in Pocket.", reachLine(PluginReach.ALL))
        // the tablet's layout, keys and pen buttons are what the phone lacks
        assertTrue(POCKET_LACKS_HOOKS.containsAll(listOf("floating_panels", "panel_layout", "key_shortcut", "interface_part_scale")))
        assertEquals(listOf(PluginPlace.PEN), POCKET_LACKS_PLACES)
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
}
