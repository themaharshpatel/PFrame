package dev.maharshpatel.pframe.core.model

import kotlinx.serialization.Serializable

/**
 * A `major.minor.patch` version, as returned by Immich's `GET /server/version`.
 * Ordered by major, then minor, then patch.
 *
 * @property major major version.
 * @property minor minor version.
 * @property patch patch version.
 */
@Serializable
data class SemVer(val major: Int, val minor: Int, val patch: Int) : Comparable<SemVer> {

    /** Compares by [major], then [minor], then [patch]. */
    override fun compareTo(other: SemVer): Int = COMPARATOR.compare(this, other)

    /** `major.minor.patch`, for example `3.4.2`. */
    override fun toString(): String = "$major.$minor.$patch"

    /** Companion with the minimum supported Immich version and a parser. */
    companion object {
        private val COMPARATOR = compareBy<SemVer>({ it.major }, { it.minor }, { it.patch })

        /** Lowest Immich version PFrame supports (NFR-11, F02 section 5). */
        val MIN_IMMICH = SemVer(3, 4, 0)

        /**
         * Parses `3.4.2`, `v3.4.2` or `3.4` (missing parts are 0). Anything after a `-` or `+`
         * is ignored. Returns null when the text is not a version.
         */
        fun parse(text: String): SemVer? {
            val core = text.trim().removePrefix("v").removePrefix("V")
                .substringBefore('-').substringBefore('+')
            val parts = core.split('.')
            if (parts.size > 3) return null
            val numbers = parts.map { part -> part.toIntOrNull()?.takeIf { it >= 0 } ?: return null }
            return SemVer(numbers[0], numbers.getOrElse(1) { 0 }, numbers.getOrElse(2) { 0 })
        }
    }
}
