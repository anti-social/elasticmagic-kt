package dev.evo.elasticmagic.query

import dev.evo.elasticmagic.ToValue

/**
 * Represents variants for `rewrite` parameter of multi-term queries such as
 * [Prefix], [Wildcard], [Regexp] and [Fuzzy].
 *
 * @see <https://www.elastic.co/guide/en/elasticsearch/reference/current/query-dsl-multi-term-rewrite.html>
 */
sealed class Rewrite : ToValue<String> {
    /**
     * Assigns all the matched documents a score equal to the boost.
     */
    data object ConstantScore : Rewrite() {
        override fun toValue() = "constant_score"
    }

    /**
     * The same as [ConstantScore] but skips non-competitive documents more efficiently.
     * Requires a recent version of Elasticsearch 8.x (8.7 does not support it) or Opensearch 3.0+.
     */
    data object ConstantScoreBlended : Rewrite() {
        override fun toValue() = "constant_score_blended"
    }

    /**
     * Assigns a score equal to the boost using a bool query with a clause for every matching term.
     * Fails when there are more terms than the maximum clause count.
     */
    data object ConstantScoreBoolean : Rewrite() {
        override fun toValue() = "constant_score_boolean"
    }

    /**
     * Calculates a relevance score for every matching term.
     * Fails when there are more terms than the maximum clause count.
     */
    data object ScoringBoolean : Rewrite() {
        override fun toValue() = "scoring_boolean"
    }

    /**
     * Calculates a relevance score for the top [size] terms as if all of them had the same frequency.
     */
    data class TopTermsBlendedFreqs(val size: Int) : Rewrite() {
        override fun toValue() = "top_terms_blended_freqs_$size"
    }

    /**
     * Assigns a score equal to the boost, matches only the top [size] terms.
     */
    data class TopTermsBoost(val size: Int) : Rewrite() {
        override fun toValue() = "top_terms_boost_$size"
    }

    /**
     * Calculates a relevance score for the top [size] terms.
     */
    data class TopTerms(val size: Int) : Rewrite() {
        override fun toValue() = "top_terms_$size"
    }
}
