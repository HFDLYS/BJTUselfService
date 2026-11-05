package team.bjtuss.bjtuselfservice.web

import java.time.Instant
import org.junit.Assert.*
import org.junit.Test

class ClassroomWeekParserTest {
    private val fetched = Instant.parse("2026-11-02T00:00:00Z").toEpochMilli()
    private val colors =
        listOf("#fff", "#e46868", "#9e6868", "#394ed6", "#77bf6d", "#d8cc56", "#123456")

    private fun row(name: String, statuses: List<Int>) =
        "<tr><td>$name</td>" +
            statuses.joinToString("") { "<td style='background-color:${colors[it]}'></td>" } +
            "</tr>"

    private fun table(vararg rows: String) =
        "<table><tr><th>week</th></tr><tr><th>periods</th></tr>${rows.joinToString("")}</table>"

    @Test
    fun parsesAllSevenDaysRatherThanRepeatingTodaysData() {
        val values = List(49) { (it / 7 + it % 7) % 7 }
        val week =
            MisDataManager.parseClassroomWeek(
                table(row("SX101 204人", values)),
                9,
                "2026-11-02",
                fetched,
            )
        assertEquals(values.map { if (it == 6) -1 else it }, week.rooms["SX101"])
        assertEquals(49, week.rooms["SX101"]!!.size)
    }

    @Test
    fun ambiguousDuplicateNamesCannotBeRecommendedAsFree() {
        val a = List(49) { 0 }
        val b = a.toMutableList().apply { this[14] = 1 }
        val values =
            MisDataManager.parseClassroomWeek(
                    table(row("A", a), row("A", b)),
                    9,
                    "2026-11-02",
                    fetched,
                )
                .rooms["A"]!!
        assertEquals(-1, values[14])
        assertEquals(0, values[15])
    }

    @Test
    fun loginPagesPartialTablesAndUnknownFormatsAreRejected() {
        for (html in
            listOf(
                "<form>login</form>",
                table(row("A", List(7) { 0 })),
                table(row("A", List(49) { 6 })),
            )) {
            try {
                MisDataManager.parseClassroomWeek(html, 9, "2026-11-02", fetched)
                fail()
            } catch (_: IllegalArgumentException) {}
        }
    }
}
