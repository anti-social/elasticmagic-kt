package dev.evo.elasticmagic

import dev.evo.elasticmagic.compile.AnyField
import dev.evo.elasticmagic.doc.BoundField
import dev.evo.elasticmagic.doc.DynDocSource
import dev.evo.elasticmagic.doc.RootFieldSet
import dev.evo.elasticmagic.types.IntType
import dev.evo.elasticmagic.types.ValueDeserializationException

import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.booleans.shouldBeFalse
import io.kotest.matchers.booleans.shouldBeTrue
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.shouldBe

import kotlin.test.Test

class AnyIntField(name: String) : BoundField<Int, Int>(
    name,
    IntType,
    Params(),
    RootFieldSet
)

class SearchHitTests : BaseTest() {
    private fun parseHit(vararg fields: Pair<String, Any?>): SearchHit<DynDocSource> {
        val rawHit = deserializer.wrapObj(mapOf("_index" to "test", "_id" to "1", *fields))
        return SearchHit(rawHit) { DynDocSource() }
    }

    @Test
    fun matchedQueries_empty() {
        parseHit().matchedQueries shouldBe SearchHit.MatchedQueries(emptyMap())
        parseHit("matched_queries" to emptyList<String>()).matchedQueries.names.shouldBeEmpty()
    }

    @Test
    fun matchedQueries() {
        val matchedQueries = parseHit("matched_queries" to listOf("first", "second")).matchedQueries

        matchedQueries shouldBe SearchHit.MatchedQueries(mapOf("first" to null, "second" to null))
        matchedQueries.names shouldBe setOf("first", "second")
        ("first" in matchedQueries).shouldBeTrue()
        ("third" in matchedQueries).shouldBeFalse()
        matchedQueries.score("first").shouldBeNull()
        matchedQueries.score("third").shouldBeNull()
    }

    @Test
    fun matchedQueries_withScores() {
        val matchedQueries = parseHit("matched_queries" to mapOf("first" to 1.5, "second" to 0.0)).matchedQueries

        matchedQueries shouldBe SearchHit.MatchedQueries(mapOf("first" to 1.5F, "second" to 0.0F))
        matchedQueries.names shouldBe setOf("first", "second")
        ("second" in matchedQueries).shouldBeTrue()
        matchedQueries.score("first") shouldBe 1.5F
        matchedQueries.score("second") shouldBe 0.0F
        matchedQueries.score("third").shouldBeNull()
    }

    @Test
    fun fields() {
        SearchHit.Fields(mapOf()).let { fields ->
            ("id" !in fields).shouldBeTrue()
            shouldThrow<NoSuchElementException> {
                fields["id"]
            }
        }

        SearchHit.Fields(mapOf("tags" to listOf("access point", "wifi"))).let { fields ->
            (AnyIntField("tags") in fields).shouldBeTrue()
            shouldThrow<ValueDeserializationException> {
                fields[AnyIntField("tags")]
            }
        }

        SearchHit.Fields(mapOf("tags" to listOf(3, 2, 1))).let { fields ->
            fields["tags"] shouldContainExactly listOf(3, 2, 1)
            fields[AnyField("tags")] shouldContainExactly listOf(3, 2, 1)
        }
    }
}
