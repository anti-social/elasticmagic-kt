package dev.evo.elasticmagic.query

import io.kotest.matchers.maps.shouldContainExactly

import kotlin.test.Test

class FieldOperationsTests : BaseExpressionTest() {
    @Test
    fun eq() {
        (MovieDoc.genre eq "horror").compile() shouldContainExactly mapOf(
            "term" to mapOf(
                "genre" to "horror"
            )
        )

        (MovieDoc.releaseDate eq null).compile() shouldContainExactly mapOf(
            "bool" to mapOf(
                "must_not" to listOf(
                    mapOf(
                        "exists" to mapOf(
                            "field" to "release_date"
                        )
                    )
                )
            )
        )
    }

    @Test
    fun ne() {
        (MovieDoc.genre ne "comedy").compile() shouldContainExactly mapOf(
            "bool" to mapOf(
                "must_not" to listOf(
                    mapOf(
                        "term" to mapOf(
                            "genre" to "comedy"
                        )
                    )
                )
            )
        )

        (MovieDoc.releaseDate ne null).compile() shouldContainExactly mapOf(
            "exists" to mapOf(
                "field" to "release_date"
            )
        )
    }

    @Test
    fun oneOf() {
        (MovieDoc.stars.name oneOf listOf("Bruce", "Eddy")).compile() shouldContainExactly mapOf(
            "terms" to mapOf(
                "stars.name" to listOf("Bruce", "Eddy")
            )
        )
    }

    @Test
    fun gt() {
        (MovieDoc.rating gt 5.9f).compile() shouldContainExactly mapOf(
            "range" to mapOf(
                "rating" to mapOf(
                    "gt" to 5.9f
                )
            )
        )
    }

    @Test
    fun gte() {
        (MovieDoc.rating gte 6f).compile() shouldContainExactly mapOf(
            "range" to mapOf(
                "rating" to mapOf(
                    "gte" to 6f
                )
            )
        )
    }

    @Test
    fun lt() {
        (MovieDoc.rating lt 2.5f).compile() shouldContainExactly mapOf(
            "range" to mapOf(
                "rating" to mapOf(
                    "lt" to 2.5f
                )
            )
        )
    }

    @Test
    fun lte() {
        (MovieDoc.rating lte 2.5f).compile() shouldContainExactly mapOf(
            "range" to mapOf(
                "rating" to mapOf(
                    "lte" to 2.5f
                )
            )
        )
    }

    @Test
    fun prefix() {
        MovieDoc.genre.prefix("hor").compile() shouldContainExactly mapOf(
            "prefix" to mapOf(
                "genre" to "hor"
            )
        )

        MovieDoc.genre.prefix("hor", boost = 1.5F).compile() shouldContainExactly mapOf(
            "prefix" to mapOf(
                "genre" to mapOf(
                    "value" to "hor",
                    "boost" to 1.5F
                )
            )
        )
    }

    @Test
    fun wildcard() {
        MovieDoc.genre.wildcard("h?r*").compile() shouldContainExactly mapOf(
            "wildcard" to mapOf(
                "genre" to "h?r*"
            )
        )

        MovieDoc.genre.wildcard("h?r*", boost = 1.5F).compile() shouldContainExactly mapOf(
            "wildcard" to mapOf(
                "genre" to mapOf(
                    "value" to "h?r*",
                    "boost" to 1.5F
                )
            )
        )
    }

    @Test
    fun regexp() {
        MovieDoc.genre.regexp("ho.+").compile() shouldContainExactly mapOf(
            "regexp" to mapOf(
                "genre" to "ho.+"
            )
        )

        MovieDoc.genre.regexp("ho.+", boost = 1.5F).compile() shouldContainExactly mapOf(
            "regexp" to mapOf(
                "genre" to mapOf(
                    "value" to "ho.+",
                    "boost" to 1.5F
                )
            )
        )
    }

    @Test
    fun fuzzy() {
        MovieDoc.genre.fuzzy("horor").compile() shouldContainExactly mapOf(
            "fuzzy" to mapOf(
                "genre" to "horor"
            )
        )

        MovieDoc.genre.fuzzy("horor", Fuzziness.Distance(1), boost = 1.5F).compile() shouldContainExactly mapOf(
            "fuzzy" to mapOf(
                "genre" to mapOf(
                    "value" to "horor",
                    "fuzziness" to 1,
                    "boost" to 1.5F
                )
            )
        )
    }

    @Test
    fun exists() {
        MovieDoc.genre.exists().compile() shouldContainExactly mapOf(
            "exists" to mapOf(
                "field" to "genre"
            )
        )
    }

    @Test
    fun exists_subDocument() {
        MovieDoc.stars.exists().compile() shouldContainExactly mapOf(
            "exists" to mapOf(
                "field" to "stars"
            )
        )

        MovieDoc.stars.exists(boost = 1.5F).compile() shouldContainExactly mapOf(
            "exists" to mapOf(
                "field" to "stars",
                "boost" to 1.5F
            )
        )
    }
}
