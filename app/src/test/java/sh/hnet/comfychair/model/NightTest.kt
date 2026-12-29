package sh.hnet.comfychair.model

import java.time.LocalDateTime
import java.time.ZoneId
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class NightTest {
    private val london = ZoneId.of("Europe/London")
    private fun at(text: String) = LocalDateTime.parse(text).atZone(london).toInstant().toEpochMilli()

    @Test
    fun itBeginsTheNextTimeItsThatLate() {
        val night = Night(listOf("a"), 1, 30)
        assertEquals(at("2026-12-30T01:30"), night.set(at("2026-12-29T22:00"), london).at)
        assertEquals(at("2026-12-29T01:30"), night.set(at("2026-12-29T00:10"), london).at)
        assertEquals(at("2026-12-30T01:30"), night.set(at("2026-12-29T01:30"), london).at)
        // 01:30 doesn't exist the night the clocks go forward
        assertEquals(at("2027-03-28T02:30"), night.set(at("2027-03-27T22:00"), london).at)
    }

    @Test
    fun storiesAreMadeInTheirOrder() {
        val night = Night().with("a").with("b").with("c").with("a")
        assertEquals(listOf("a", "b", "c"), night.stories)
        assertEquals(listOf("b", "a", "c"), night.moved("a", 1).stories)
        assertEquals(listOf("a", "c", "b"), night.moved("c", -1).stories)
        assertEquals(night, night.moved("c", 1))
        assertEquals(night, night.moved("x", 1))
        assertEquals(listOf("a", "c"), night.without("b").stories)
    }

    @Test
    fun itLooksAgain() {
        val now = at("2026-12-29T22:00")
        val set = Night(listOf("a")).set(now, london)
        assertEquals(set.at, set.next(now))
        // The phone was off when it should have begun
        assertTrue(set.next(set.at + 60_000)!! > set.at + 60_000)
        assertEquals(now + Night.LOOK_MS, set.copy(phase = Night.Phase.MAKING).next(now))
        assertNull(set.copy(phase = Night.Phase.OVER).next(now))
        assertTrue(!set.isLost(set.at + 3600_000) && set.isLost(set.at + 4 * 3600_000))
        assertTrue(!set.copy(phase = Night.Phase.MAKING).isLost(set.at + 9 * 3600_000))
    }

    @Test
    fun itsKept() {
        val night = Night(listOf("a", "b"), 23, 5, Night.Phase.MAKING, 123, true, Night.Trouble.NO_SERVER)
        assertEquals(night, Night.fromJson(JSONObject(night.toJson().toString())))
        assertEquals(Night(), Night.fromJson(JSONObject()))
    }
}
