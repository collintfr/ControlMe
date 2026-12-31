package app.controlme.core

/**
 * A long list of websites, kept small in memory: each name is a 64-bit number, in order, so a search takes about 20 steps.
 * Two names sharing a number is so rare that it won't happen in practice.
 */
class SiteList private constructor(private val hashes: LongArray) {
    val size: Int get() = hashes.size

    /** True if [host] or a site it belongs to is on the list. */
    operator fun contains(host: String): Boolean = Sites.parents(host).any { hashes.binarySearch(hash(it)) >= 0 }

    companion object {
        val EMPTY = SiteList(LongArray(0))

        /** Reads one name per line. Skips notes, which start with "#", and lines that aren't websites. */
        fun parse(lines: Sequence<String>): SiteList {
            var out = LongArray(1024)
            var n = 0
            for (raw in lines) {
                val line = raw.trim().removePrefix("*.").lowercase()
                if (line.isEmpty() || line[0] == '#' || '.' !in line || !line.all { it in 'a'..'z' || it in '0'..'9' || it in ".-_" }) continue
                if (n == out.size) out = out.copyOf(n * 2)
                out[n++] = hash(line)
            }
            return SiteList(out.copyOf(n).apply { sort() })
        }

        /** FNV-1a. */
        private fun hash(s: String): Long {
            var h = -3750763034362895579L
            for (c in s) h = (h xor c.code.toLong()) * 1099511628211L
            return h
        }

        /** A new list that lost more than half its names is probably a broken download, so ControlMe keeps the old one. */
        fun looksRight(old: Int, new: Int): Boolean = new > 0 && new >= old / 2
    }
}
