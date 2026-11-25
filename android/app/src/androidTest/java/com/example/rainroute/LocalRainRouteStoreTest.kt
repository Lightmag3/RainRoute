package com.example.rainroute

import androidx.test.platform.app.InstrumentationRegistry
import com.example.rainroute.data.LocalRainRouteStore
import com.example.rainroute.data.Preferences
import com.example.rainroute.data.RainAvoidance
import com.example.rainroute.data.Route
import com.example.rainroute.data.RouteSegment
import com.example.rainroute.data.SearchRequest
import com.example.rainroute.data.SegmentType
import com.example.rainroute.data.rain.Point
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime

// Accounts, preferences and saved routes kept on the phone (SQLite). Each test uses its own
// in-memory database, so the app's real accounts on the device are never touched.
class LocalRainRouteStoreTest {
    private val store = LocalRainRouteStore(InstrumentationRegistry.getInstrumentation().targetContext, databaseName = null)

    private val request = SearchRequest("집", "학교", LocalDateTime.of(2026, 11, 23, 8, 0), RainAvoidance.HIGH,
        originPoint = Point(37.5089, 126.9636))
    private val route = Route(
        "transit-0", "버스 → 버스", 27, 6, 1200, 1,
        listOf(RouteSegment(SegmentType.WALK, "60m 걷기", 1, 1, listOf(Point(37.5, 127.0), Point(37.5005, 127.0)), peakRainRate = 1.6)),
        peakRainRate = 1.6, rainScore = 4.2, rainSource = "KMA radar data, processed by RainRoute"
    )

    @After
    fun close() = store.close()

    @Test
    fun anAccountOpensOnlyWithItsOwnPassword() {
        assertTrue(store.register("mina", "pw"))
        assertFalse(store.register("mina", "other")) // the name is taken
        store.logout()
        assertFalse(store.login("mina", "wrong"))
        assertFalse(store.login("nobody", "pw"))
        assertTrue(store.login("mina", "pw"))
        // Blank names and passwords are refused.
        assertFalse(store.register(" ", "pw"))
        assertFalse(store.register("jun", ""))
    }

    @Test
    fun passwordsAreKeptOnlyAsSaltedHashes() {
        store.register("a", "same password")
        store.register("b", "same password")
        val rows = store.readableDatabase.rawQuery("SELECT salt, password_hash FROM account ORDER BY username", null).use { c ->
            buildList { while (c.moveToNext()) add(c.getBlob(0) to c.getBlob(1)) }
        }
        assertEquals(2, rows.size)
        // A salt of its own for each account, so the same password gives different hashes.
        assertFalse(rows[0].first.contentEquals(rows[1].first))
        assertFalse(rows[0].second.contentEquals(rows[1].second))
        val password = "same password".toByteArray()
        rows.forEach { (_, hash) -> assertNotEquals(String(password), String(hash)) }
    }

    @Test
    fun preferencesAndSavedRoutesBelongToTheAccountThatIsLoggedIn() {
        store.register("a", "pw")
        store.savePreferences("a", Preferences(RainAvoidance.VERY_HIGH))
        store.saveRoute("a", "출근길", request, route)
        assertEquals(RainAvoidance.VERY_HIGH, store.getPreferences("a").rainAvoidance)
        assertEquals(listOf("출근길"), store.getSavedRoutes("a").map { it.name })

        // Another account sees nothing of it and cannot change it.
        store.register("b", "pw")
        assertEquals(emptyList<Any>(), store.getSavedRoutes("b"))
        assertEquals(emptyList<Any>(), store.getSavedRoutes("a"))
        assertEquals(RainAvoidance.MEDIUM, store.getPreferences("a").rainAvoidance)
        val id = store.readableDatabase.rawQuery("SELECT id FROM saved_route", null).use { it.moveToFirst(); it.getInt(0) }
        store.renameSavedRoute("a", id, "바뀐 이름")
        store.deleteSavedRoute("a", id)

        store.logout()
        store.login("a", "pw")
        assertEquals(listOf("출근길"), store.getSavedRoutes("a").map { it.name })
        assertEquals(RainAvoidance.VERY_HIGH, store.getPreferences("a").rainAvoidance)
    }

    @Test
    fun aSavedRouteComesBackWholeAndCanBeRenamedAndDeleted() {
        store.register("a", "pw")
        store.saveRoute("a", "출근길", request, route)
        val saved = store.getSavedRoutes("a").single()
        assertNotNull(saved.savedOn)
        assertEquals(request, saved.request)
        assertEquals(route, saved.route)

        store.renameSavedRoute("a", saved.id, "비 오는 날 출근길")
        assertEquals("비 오는 날 출근길", store.getSavedRoutes("a").single().name)
        assertEquals(saved.savedOn, store.getSavedRoutes("a").single().savedOn)
        store.deleteSavedRoute("a", saved.id)
        assertEquals(emptyList<Any>(), store.getSavedRoutes("a"))
    }
}
