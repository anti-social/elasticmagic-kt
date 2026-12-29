package dev.evo.elasticmagic.query

import io.kotest.matchers.maps.shouldContainExactly

import kotlin.test.Test

class TermTests : BaseExpressionTest() {
    @Test
    fun term() {
        Term(MovieDoc.status, 1).compile() shouldContainExactly mapOf(
            "term" to mapOf(
                "status" to 1
            )
        )

        Term(MovieDoc.status, 1, boost = 2.0F).compile() shouldContainExactly mapOf(
            "term" to mapOf(
                "status" to mapOf(
                    "value" to 1,
                    "boost" to 2.0F
                )
            )
        )
    }

    @Test
    fun terms() {
        Terms(MovieDoc.status, listOf(1, 2, 3)).compile() shouldContainExactly mapOf(
            "terms" to mapOf(
                "status" to listOf(1, 2, 3)
            )
        )

        Terms(MovieDoc.status, listOf(1, 2, 3), boost = 0.5F).compile() shouldContainExactly mapOf(
            "terms" to mapOf(
                "status" to listOf(1, 2, 3),
                "boost" to 0.5F
            )
        )
    }

    @Test
    fun prefix() {
        Prefix(MovieDoc.genre, "hor").compile() shouldContainExactly mapOf(
            "prefix" to mapOf(
                "genre" to "hor"
            )
        )

        Prefix(
            MovieDoc.stars.name,
            "bru",
            boost = 2.0F,
            rewrite = Rewrite.TopTerms(10),
            caseInsensitive = true,
        ).compile() shouldContainExactly mapOf(
            "prefix" to mapOf(
                "stars.name" to mapOf(
                    "value" to "bru",
                    "boost" to 2.0F,
                    "rewrite" to "top_terms_10",
                    "case_insensitive" to true
                )
            )
        )

        checkClone(Prefix(MovieDoc.genre, "hor", boost = 2.0F))
    }

    @Test
    fun prefix_rewrite() {
        val rewrites = mapOf(
            Rewrite.ConstantScore to "constant_score",
            Rewrite.ConstantScoreBlended to "constant_score_blended",
            Rewrite.ConstantScoreBoolean to "constant_score_boolean",
            Rewrite.ScoringBoolean to "scoring_boolean",
            Rewrite.TopTermsBlendedFreqs(10) to "top_terms_blended_freqs_10",
            Rewrite.TopTermsBoost(10) to "top_terms_boost_10",
            Rewrite.TopTerms(10) to "top_terms_10",
        )
        for ((rewrite, expected) in rewrites) {
            Prefix(MovieDoc.genre, "hor", rewrite = rewrite).compile() shouldContainExactly mapOf(
                "prefix" to mapOf(
                    "genre" to mapOf(
                        "value" to "hor",
                        "rewrite" to expected
                    )
                )
            )
        }
    }

    @Test
    fun wildcard() {
        Wildcard(MovieDoc.genre, "h?r*").compile() shouldContainExactly mapOf(
            "wildcard" to mapOf(
                "genre" to "h?r*"
            )
        )

        Wildcard(
            MovieDoc.stars.name,
            "h?r*",
            boost = 2.0F,
            rewrite = Rewrite.ConstantScore,
            caseInsensitive = true,
        ).compile() shouldContainExactly mapOf(
            "wildcard" to mapOf(
                "stars.name" to mapOf(
                    "value" to "h?r*",
                    "boost" to 2.0F,
                    "rewrite" to "constant_score",
                    "case_insensitive" to true,
                )
            )
        )

        checkClone(Wildcard(MovieDoc.genre, "h?r*", boost = 2.0F))
    }

    @Test
    fun regexp() {
        Regexp(MovieDoc.genre, "ho.+").compile() shouldContainExactly mapOf(
            "regexp" to mapOf(
                "genre" to "ho.+"
            )
        )

        Regexp(
            MovieDoc.stars.name,
            "ho.+",
            boost = 2.0F,
            rewrite = Rewrite.ConstantScore,
            caseInsensitive = true,
            flags = setOf(Regexp.Flag.INTERVAL, Regexp.Flag.COMPLEMENT),
            maxDeterminizedStates = 20_000,
        ).compile() shouldContainExactly mapOf(
            "regexp" to mapOf(
                "stars.name" to mapOf(
                    "value" to "ho.+",
                    "boost" to 2.0F,
                    "rewrite" to "constant_score",
                    "case_insensitive" to true,
                    "flags" to "INTERVAL|COMPLEMENT",
                    "max_determinized_states" to 20_000,
                )
            )
        )

        checkClone(Regexp(MovieDoc.genre, "ho.+", boost = 2.0F))
    }

    @Test
    fun regexp_emptyFlags() {
        Regexp(MovieDoc.genre, "ho.+", flags = emptySet()).compile() shouldContainExactly mapOf(
            "regexp" to mapOf(
                "genre" to mapOf(
                    "value" to "ho.+",
                    "flags" to "NONE"
                )
            )
        )
    }

    @Test
    fun fuzzy() {
        Fuzzy(MovieDoc.genre, "horor").compile() shouldContainExactly mapOf(
            "fuzzy" to mapOf(
                "genre" to "horor"
            )
        )

        Fuzzy(
            MovieDoc.stars.name,
            "bruse",
            boost = 2.0F,
            rewrite = Rewrite.ConstantScore,
            fuzziness = Fuzziness.Distance(1),
            maxExpansions = 10,
            prefixLength = 2,
            transpositions = false,
        ).compile() shouldContainExactly mapOf(
            "fuzzy" to mapOf(
                "stars.name" to mapOf(
                    "value" to "bruse",
                    "boost" to 2.0F,
                    "rewrite" to "constant_score",
                    "fuzziness" to 1,
                    "max_expansions" to 10,
                    "prefix_length" to 2,
                    "transpositions" to false,
                )
            )
        )

        checkClone(Fuzzy(MovieDoc.genre, "horor", boost = 2.0F))
    }

    @Test
    fun fuzzy_fuzziness() {
        val variants = mapOf(
            Fuzziness.Distance(0) to 0,
            Fuzziness.Distance(2) to 2,
            Fuzziness.Auto() to "AUTO",
            Fuzziness.Auto(3, 6) to "AUTO:3,6",
            Fuzziness.Auto(4, 8) to "AUTO:4,8",
        )
        for ((fuzziness, expected) in variants) {
            Fuzzy(MovieDoc.genre, "horor", fuzziness = fuzziness).compile() shouldContainExactly mapOf(
                "fuzzy" to mapOf(
                    "genre" to mapOf(
                        "value" to "horor",
                        "fuzziness" to expected
                    )
                )
            )
        }
    }

    @Test
    fun exists() {
        Exists(MovieDoc.description).compile() shouldContainExactly mapOf(
            "exists" to mapOf(
                "field" to "description"
            )
        )

        Exists(MovieDoc.description, boost = 1.5F).compile() shouldContainExactly mapOf(
            "exists" to mapOf(
                "field" to "description",
                "boost" to 1.5F
            )
        )
    }

    @Test
    fun ids() {
        Ids(listOf("11", "12")).compile() shouldContainExactly mapOf(
            "ids" to mapOf(
                "values" to listOf("11", "12")
            )
        )

        Ids(listOf("11", "12"), boost = 10.0F).compile() shouldContainExactly mapOf(
            "ids" to mapOf(
                "values" to listOf("11", "12"),
                "boost" to 10.0F
            )
        )
    }

    @Test
    fun range() {
        Range(MovieDoc.rating, gt = 8F).compile() shouldContainExactly mapOf(
            "range" to mapOf(
                "rating" to mapOf(
                    "gt" to 8F
                )
            )
        )

        Range(MovieDoc.rating, gte = 6.5F, lte = 8F, boost = 1.1F).compile() shouldContainExactly mapOf(
            "range" to mapOf(
                "rating" to mapOf(
                    "gte" to 6.5F,
                    "lte" to 8F,
                    "boost" to 1.1F
                )
            )
        )

        Range(
            MovieDoc.stars.rank,
            gt = 6F,
            lt = 9F,
            relation = Range.Relation.CONTAINS
        ).compile() shouldContainExactly mapOf(
            "range" to mapOf(
                "stars.rank" to mapOf(
                    "gt" to 6F,
                    "lt" to 9F,
                    "relation" to "CONTAINS",
                )
            )
        )
    }
}
