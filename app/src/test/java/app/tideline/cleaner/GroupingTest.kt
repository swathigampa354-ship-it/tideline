package app.tideline.cleaner

import app.tideline.cleaner.data.duplicates.Grouping
import app.tideline.cleaner.data.duplicates.HashRecord
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class GroupingTest {

    private fun record(
        id: Long,
        hash: String? = null,
        pHash: Long = 0L,
        size: Long = 1_000,
        width: Int = 4000,
        height: Int = 3000,
        taken: Long = 0L,
    ) = HashRecord(id, size, hash, pHash, width, height, taken)

    @Test
    fun `exact duplicates group by full hash`() {
        val records = listOf(
            record(1, "aaaa"),
            record(2, "aaaa"),
            record(3, "bbbb"),
            record(4, "bbbb"),
            record(5, "cccc"),
        )
        val groups = Grouping.groupExact(records)
        assertEquals(2, groups.size)
        assertTrue(groups.all { it.members.size == 2 })
        assertTrue(groups.all { it.exact })
    }

    @Test
    fun `files without a hash are never grouped`() {
        val records = listOf(record(1), record(2), record(3))
        assertTrue(Grouping.groupExact(records).isEmpty())
    }

    @Test
    fun `recommended copy is the highest resolution`() {
        val records = listOf(
            record(1, "same", size = 900_000, width = 1080, height = 1080),
            record(2, "same", size = 4_000_000, width = 4032, height = 3024),
            record(3, "same", size = 100_000, width = 640, height = 480),
        )
        val group = Grouping.groupExact(records).single()
        assertEquals(2L, group.recommendedKeepId)
        assertEquals(records.sumOf { it.sizeBytes } - 4_000_000, group.reclaimableBytes)
    }

    @Test
    fun `identical size and date prefers the original capture`() {
        val records = listOf(
            record(1, "same", size = 1000, width = 10, height = 10, taken = 2_000),
            record(2, "same", size = 1000, width = 10, height = 10, taken = 1_000),
        )
        assertEquals(2L, Grouping.groupExact(records).single().recommendedKeepId)
    }

    @Test
    fun `similar photos are detected with a small hamming distance`() {
        val base = 0b1010101010101010_1010101010101010_1010101010101010_1010101010101010UL.toLong()
        val records = listOf(
            record(1, null, pHash = base, size = 500_000, width = 4000, height = 3000),
            record(2, null, pHash = base xor 0b1L, size = 200_000, width = 1000, height = 800),
            record(3, null, pHash = base.inv(), size = 500_000, width = 4000, height = 3000),
        )
        val groups = Grouping.groupSimilar(records)
        assertEquals(1, groups.size)
        assertEquals(2, groups.single().members.size)
        assertNotEquals(3L, groups.single().recommendedKeepId)
    }

    @Test
    fun `exact hash matches always merge into one similar group`() {
        val records = listOf(
            record(1, "dup", pHash = 0L, width = 100, height = 100),
            record(2, "dup", pHash = Long.MAX_VALUE, width = 100, height = 100),
        )
        val groups = Grouping.groupSimilar(records)
        assertEquals(1, groups.size)
    }

    @Test
    fun `similar scan handles a large library quickly`() {
        val random = Random(42)
        val records = (1..20_000L).map { id ->
            record(id, null, pHash = random.nextLong(), size = random.nextLong(1_000, 9_000_000))
        }
        val started = System.currentTimeMillis()
        val groups = Grouping.groupSimilar(records)
        val elapsed = System.currentTimeMillis() - started
        assertTrue("grouping took ${elapsed}ms", elapsed < 6_000)
        assertTrue(groups.size < records.size)
    }

    @Test
    fun `empty and single item libraries are safe`() {
        assertTrue(Grouping.groupExact(emptyList()).isEmpty())
        assertTrue(Grouping.groupSimilar(emptyList()).isEmpty())
        assertTrue(Grouping.groupSimilar(listOf(record(1, "x"))).isEmpty())
    }

    @Test
    fun `ties are deterministic regardless of input order`() {
        val a = listOf(record(7, "h", width = 100, height = 100), record(9, "h", width = 100, height = 100))
        val b = a.reversed()
        assertEquals(
            Grouping.groupExact(a).single().recommendedKeepId,
            Grouping.groupExact(b).single().recommendedKeepId,
        )
    }
}
