package eu.clearsubs.app.cloud

import java.time.Duration
import java.time.Instant
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BackupNamesTest {
    private val own = "7f3a9c21"
    private val other = "00000000"
    private val noon = Instant.parse("2027-01-15T12:00:00Z")

    private fun file(name: String) = CloudFile("key-$name", name)
    private fun backups(times: List<Instant>, device: String = own) =
        backupsIn(times.map { file(backupName("clearsubs", it, device)) }, "clearsubs", own)

    @Test fun `names carry time and device`() = assertEquals(
        "clearsubs-20270115T140500Z-7f3a9c21.csbackup",
        backupName("clearsubs", Instant.parse("2027-01-15T14:05:00Z"), own),
    )

    @Test fun `the list is newest first and knows the own device`() {
        val list = backupsIn(
            listOf(
                file(backupName("clearsubs", noon.minusSeconds(60), other)),
                file(backupName("clearsubs", noon, own)),
            ),
            "clearsubs",
            own,
        )
        assertEquals(listOf(noon, noon.minusSeconds(60)), list.map { it.savedAt })
        assertEquals(listOf(true, false), list.map { it.own })
    }

    @Test fun `foreign files are ignored`() {
        val files = listOf(
            "notes.txt",
            "clearsubs-20270115T140500Z-7f3a9c21 (1).csbackup",
            "clearsubs-20271315T140500Z-7f3a9c21.csbackup",
            "clearsubs-dev-20270115T140500Z-7f3a9c21.csbackup",
        ).map(::file)
        assertTrue(backupsIn(files, "clearsubs", own).isEmpty())
        assertTrue(backupsIn(listOf(file(backupName("clearsubs", noon, own))), "clearsubs-dev", own).isEmpty())
    }

    @Test fun `the ten newest and the last of ten days are kept`() {
        val today = (0L until 12).map { noon.minusSeconds(it * 60) }
        val earlier = (1L..11).flatMap { day ->
            val evening = noon.minus(Duration.ofDays(day))
            listOf(evening, evening.minusSeconds(3600))
        }
        val all = backups(today + earlier)
        val kept = all - outdated(all, all.first().file.name).toSet()
        val expected = today.take(10) + (1L..9).map { noon.minus(Duration.ofDays(it)) }
        assertEquals(expected, kept.map { it.savedAt })
    }

    @Test fun `other devices are left alone`() {
        val foreign = backups((0L until 30).map { noon.minus(Duration.ofDays(it)) }, other)
        assertTrue(outdated(foreign, "x").isEmpty())
    }

    @Test fun `the backup just saved stays even with a clock set back`() {
        val all = backups((0L until 30).map { noon.minus(Duration.ofDays(it)) })
        val oldest = all.last()
        assertFalse(oldest in outdated(all, oldest.file.name))
    }
}
