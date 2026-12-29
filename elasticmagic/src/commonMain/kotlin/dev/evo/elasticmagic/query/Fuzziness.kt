package dev.evo.elasticmagic.query

import dev.evo.elasticmagic.ToValue

/**
 * Represents variants for `fuzziness` parameter: a maximum allowed edit distance between terms.
 *
 * @see <https://www.elastic.co/guide/en/elasticsearch/reference/current/common-options.html#fuzziness>
 */
sealed class Fuzziness : ToValue<Any> {
    /**
     * A fixed edit distance. Can be 0, 1 or 2.
     */
    data class Distance(val distance: Int) : Fuzziness() {
        override fun toValue(): Int = distance
    }

    /**
     * An edit distance depends on a length of a term. The [thresholds] are a pair of low and high lengths:
     * - terms shorter than the low threshold must match exactly
     * - terms shorter than the high threshold allow one edit
     * - longer terms allow two edits
     *
     * Without the [thresholds] the server uses its defaults: 3 and 6.
     */
    data class Auto(val thresholds: Pair<Int, Int>?) : Fuzziness() {
        constructor() : this(null)

        constructor(low: Int, high: Int) : this(low to high)

        override fun toValue(): String {
            if (thresholds == null) {
                return "AUTO"
            }
            val (low, high) = thresholds
            return "AUTO:$low,$high"
        }
    }
}
