package pl.mzych.dysonextended

import org.junit.Assume.assumeTrue
import org.junit.Test
import pl.mzych.dysonextended.data.Reading
import pl.mzych.dysonextended.data.TankNotes
import pl.mzych.dysonextended.data.predictMaintenance
import java.io.File

/**
 * Prints the maintenance predictions for a rows file exported from env.csv, to compare by eye
 * with the dashboard's numbers. Skipped unless ROWS_FILE=/path/rows.csv is set.
 */
class PredictionsParityTest {
    @Test
    fun printPredictions() {
        val path = System.getenv("ROWS_FILE")
        assumeTrue(path != null)
        val rows = File(path!!).readLines().mapNotNull { line ->
            val p = line.split(',')
            if (p.size < 16) return@mapNotNull null
            fun d(i: Int) = p[i].toDoubleOrNull()
            Reading(
                t = p[0].toLong(), pm25 = null, pm10 = null, voc = null, nox = null, hcho = null,
                tempC = null, humidityPct = null, misting = p[8] == "1", powerOn = p[9] == "1",
                wacd = p[10], hflr = d(11), cltr = d(12), wath = d(13), cdrr = d(14), clsc = p[15],
            )
        }
        // Optional: NOTES_FILE = "refill <epoch>" / "tank_empty <epoch>" lines.
        val notes = System.getenv("NOTES_FILE")?.let { File(it).readLines() }.orEmpty().map { it.split(' ') }
        val m = predictMaintenance(rows, TankNotes(
            refills = notes.filter { it[0] == "refill" }.map { it[1].toLong() },
            empties = notes.filter { it[0] == "tank_empty" }.map { it[1].toLong() },
        ))!!
        println("PRED filter=${m.filter}")
        println("PRED water=${m.water}")
        println("PRED clean=${m.deepClean}")
    }
}
