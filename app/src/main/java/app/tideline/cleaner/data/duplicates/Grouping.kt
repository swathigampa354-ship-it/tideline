package app.tideline.cleaner.data.duplicates

import app.tideline.cleaner.core.Hashing
import app.tideline.cleaner.core.SIMILAR_HAMMING_THRESHOLD

/** Minimum information the grouper needs; keeps it unit-testable without Android. */
data class HashRecord(
    val mediaId: Long,
    val sizeBytes: Long,
    val fullHash: String?,
    val perceptualHash: Long,
    val width: Int,
    val height: Int,
    val dateTakenMs: Long = 0L,
)

data class DuplicateGroup(
    val groupId: String,
    val members: List<HashRecord>,
    /** The copy we suggest keeping (never deleted automatically). */
    val recommendedKeepId: Long,
    val reclaimableBytes: Long,
    val exact: Boolean,
)

/**
 * Pure grouping logic, deliberately free of Android types so it can be tested on
 * the JVM with thousands of synthetic records.
 */
object Grouping {

    /** Exact duplicates: identical content hash, never across different sizes. */
    fun exactGroups(records: List<HashRecord>): List<HashRecord> =
        records.filter { it.fullHash != null }

    fun groupExact(records: List<HashRecord>): List<DuplicateGroup> {
        val byHash = HashMap<String, MutableList<HashRecord>>()
        for (r in records) {
            val hash = r.fullHash ?: continue
            byHash.getOrPut(hash) { mutableListOf() } += r
        }
        return byHash.entries
            .filter { it.value.size > 1 }
            .map { (hash, members) ->
                val sorted = members.sortedWith(bestFirst)
                DuplicateGroup(
                    groupId = "exact:$hash",
                    members = sorted,
                    recommendedKeepId = sorted.first().mediaId,
                    reclaimableBytes = sorted.drop(1).sumOf { it.sizeBytes },
                    exact = true,
                )
            }
            .sortedByDescending { it.reclaimableBytes }
    }

    /**
     * Near duplicates via 64-bit dHash with 4-band LSH then union-find merge of
     * confirmed pairs (hamming distance <= [threshold]).
     */
    fun groupSimilar(
        records: List<HashRecord>,
        threshold: Int = SIMILAR_HAMMING_THRESHOLD,
        excludeIds: Set<Long> = emptySet(),
    ): List<DuplicateGroup> {
        val candidates = records.filter { it.mediaId !in excludeIds }
        if (candidates.size < 2) return emptyList()

        val parent = HashMap<Long, Long>(candidates.size)
        candidates.forEach { parent[it.mediaId] = it.mediaId }

        fun find(x: Long): Long {
            var root = x
            while (parent[root] != null && parent[root] != root) root = parent[root]!!
            var cur = x
            while (parent[cur] != null && parent[cur] != cur) {
                val next = parent[cur]!!
                parent[cur] = root
                cur = next
            }
            return root
        }

        fun union(a: Long, b: Long) {
            val ra = find(a)
            val rb = find(b)
            if (ra != rb) parent[rb] = ra
        }

        // Two identical full hashes are certainly similar; merge them first.
        val byFull = candidates.filter { it.fullHash != null }.groupBy { it.fullHash!! }
        byFull.values.filter { it.size > 1 }.forEach { group ->
            val first = group.first().mediaId
            group.drop(1).forEach { union(first, it.mediaId) }
        }

        // Banded LSH: 4 x 16-bit bands keeps this near-linear for big libraries.
        val bands = Array(4) { HashMap<Int, MutableList<HashRecord>>() }
        for (r in candidates) {
            for (b in 0 until 4) {
                val key = ((r.perceptualHash ushr (b * 16)) and 0xFFFF).toInt()
                bands[b].getOrPut(key) { mutableListOf() } += r
            }
        }
        val compared = HashSet<Long>()
        for (band in bands) {
            for (bucket in band.values) {
                if (bucket.size < 2 || bucket.size > 400) continue // skip absurd buckets
                for (i in bucket.indices) {
                    for (j in i + 1 until bucket.size) {
                        val a = bucket[i]
                        val b = bucket[j]
                        val pairKey = if (a.mediaId < b.mediaId) {
                            a.mediaId * 1_000_003L + b.mediaId
                        } else {
                            b.mediaId * 1_000_003L + a.mediaId
                        }
                        if (!compared.add(pairKey)) continue
                        if (Hashing.hammingDistance(a.perceptualHash, b.perceptualHash) <= threshold) {
                            union(a.mediaId, b.mediaId)
                        }
                    }
                }
            }
        }

        val clusters = candidates.groupBy { find(it.mediaId) }
        return clusters.values
            .filter { it.size > 1 }
            .map { members ->
                val sorted = members.sortedWith(bestFirst)
                DuplicateGroup(
                    groupId = "similar:${sorted.first().mediaId}",
                    members = sorted,
                    recommendedKeepId = sorted.first().mediaId,
                    reclaimableBytes = sorted.drop(1).sumOf { it.sizeBytes },
                    exact = false,
                )
            }
            .sortedByDescending { it.reclaimableBytes }
    }

    /**
     * Highest resolution wins, then biggest file, then the oldest capture (the
     * original rather than a re-share).
     */
    val bestFirst: Comparator<HashRecord> = compareByDescending<HashRecord> { it.width.toLong() * it.height }
        .thenByDescending { it.sizeBytes }
        .thenBy { if (it.dateTakenMs > 0) it.dateTakenMs else Long.MAX_VALUE }
        // Final tie-break on id keeps group ordering stable across rescans and
        // across devices, so the "suggested keep" never flip-flops.
        .thenBy { it.mediaId }

}
