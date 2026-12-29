package dev.evo.elasticmagic.query

import io.kotest.matchers.maps.shouldContainExactly
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.shouldBe

import kotlin.test.Test

class BoolTests : BaseExpressionTest() {
    private val isHorror = MovieDoc.genre.eq("horror")
    private val isGood = MovieDoc.rating.gt(7.0F)

    private val compiledIsHorror = mapOf("term" to mapOf("genre" to "horror"))
    private val compiledIsGood = mapOf("range" to mapOf("rating" to mapOf("gt" to 7.0F)))

    @Test
    fun withoutQueryName() {
        Bool.filter(isHorror).compile() shouldContainExactly mapOf(
            "bool" to mapOf(
                "filter" to listOf(compiledIsHorror)
            )
        )
    }

    @Test
    fun queryName() {
        Bool(
            should = listOf(isHorror, isGood),
            minimumShouldMatch = MinimumShouldMatch.Count(1),
            queryName = "horror_or_good",
        ).compile() shouldContainExactly mapOf(
            "bool" to mapOf(
                "minimum_should_match" to 1,
                "should" to listOf(compiledIsHorror, compiledIsGood),
                "_name" to "horror_or_good",
            )
        )
    }

    @Test
    fun named() {
        val query = Bool(
            filter = listOf(isHorror),
            should = listOf(isGood),
            minimumShouldMatch = MinimumShouldMatch.Count(1),
            boost = 2.0F,
        )

        query.named("horror") shouldBe query.copy(queryName = "horror")
        query.queryName.shouldBeNull()

        query.named("horror").named("good_horror").queryName shouldBe "good_horror"
    }

    @Test
    fun queryName_clone() {
        checkClone(Bool(filter = listOf(isHorror), queryName = "horror"))
    }

    @Test
    fun queryName_reduce() {
        Bool(
            must = listOf(isHorror, isGood),
            queryName = "good_horror",
        ).reduce().shouldNotBeNull().compile() shouldContainExactly mapOf(
            "bool" to mapOf(
                "must" to listOf(compiledIsHorror, compiledIsGood),
                "_name" to "good_horror",
            )
        )
    }

    @Test
    fun reduce_unwrapsSingleClause() {
        Bool.should(isHorror).reduce().shouldNotBeNull().compile() shouldContainExactly compiledIsHorror
        Bool.must(isHorror).reduce().shouldNotBeNull().compile() shouldContainExactly compiledIsHorror
    }

    /**
     * A named query must not be unwrapped, otherwise its name will be lost.
     */
    @Test
    fun queryName_reduceSingleShould() {
        Bool(
            should = listOf(isHorror),
            queryName = "horror",
        ).reduce().shouldNotBeNull().compile() shouldContainExactly mapOf(
            "bool" to mapOf(
                "should" to listOf(compiledIsHorror),
                "_name" to "horror",
            )
        )
    }

    @Test
    fun queryName_reduceSingleMust() {
        Bool(
            must = listOf(isHorror),
            queryName = "horror",
        ).reduce().shouldNotBeNull().compile() shouldContainExactly mapOf(
            "bool" to mapOf(
                "must" to listOf(compiledIsHorror),
                "_name" to "horror",
            )
        )
    }

    @Test
    fun reduce_empty() {
        Bool().reduce().shouldBeNull()
    }

    /**
     * An empty named query is kept, so its name is always present in matched queries.
     * Note that an empty bool query matches all documents.
     */
    @Test
    fun queryName_reduceEmpty() {
        Bool(queryName = "empty").reduce().shouldNotBeNull().compile() shouldContainExactly mapOf(
            "bool" to mapOf(
                "_name" to "empty",
            )
        )
    }

    @Test
    fun boost() {
        Bool(must = listOf(isHorror), boost = 2.0F).compile() shouldContainExactly mapOf(
            "bool" to mapOf(
                "must" to listOf(compiledIsHorror),
                "boost" to 2.0F,
            )
        )
    }

    @Test
    fun boost_reduce() {
        Bool(
            must = listOf(isHorror, isGood),
            boost = 2.0F,
        ).reduce().shouldNotBeNull().compile() shouldContainExactly mapOf(
            "bool" to mapOf(
                "must" to listOf(compiledIsHorror, compiledIsGood),
                "boost" to 2.0F,
            )
        )
    }

    /**
     * A boosted query must not be unwrapped, otherwise its boost will be lost.
     */
    @Test
    fun boost_reduceSingleClause() {
        Bool(
            should = listOf(isHorror),
            boost = 2.0F,
        ).reduce().shouldNotBeNull().compile() shouldContainExactly mapOf(
            "bool" to mapOf(
                "should" to listOf(compiledIsHorror),
                "boost" to 2.0F,
            )
        )

        Bool(
            must = listOf(isHorror),
            boost = 2.0F,
        ).reduce().shouldNotBeNull().compile() shouldContainExactly mapOf(
            "bool" to mapOf(
                "must" to listOf(compiledIsHorror),
                "boost" to 2.0F,
            )
        )
    }

    @Test
    fun boost_reduceEmpty() {
        Bool(boost = 2.0F).reduce().shouldBeNull()
    }

    @Test
    fun queryName_rewrite() {
        val handle = NodeHandle<Bool>()
        Bool(
            filter = listOf(QueryExpressionNode(handle, Bool.must(isHorror))),
            queryName = "outer",
        )
            .rewrite(QueryExpressionNode(handle, Bool.must(isGood)))
            .compile() shouldContainExactly mapOf(
                "bool" to mapOf(
                    "filter" to listOf(
                        mapOf("bool" to mapOf("must" to listOf(compiledIsGood)))
                    ),
                    "_name" to "outer",
                )
            )
    }
}
