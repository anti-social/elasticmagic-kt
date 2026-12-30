package dev.evo.elasticmagic.query

import dev.evo.elasticmagic.Params
import dev.evo.elasticmagic.doc.Document
import dev.evo.elasticmagic.ext.elasticsearch.DenseVector
import dev.evo.elasticmagic.ext.opensearch.KnnVector
import io.kotest.assertions.withClue
import io.kotest.matchers.maps.shouldContainExactly
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeInstanceOf

import kotlin.test.Test

import dev.evo.elasticmagic.ext.elasticsearch.Knn as ElasticsearchKnn
import dev.evo.elasticmagic.ext.opensearch.Knn as OpensearchKnn

class NamedQueriesTests : BaseExpressionTest() {
    private object VectorDoc : Document() {
        val dense by Field(DenseVector(dims = 2))
        val knn by Field(KnnVector(dimension = 2))
    }

    private val isHorror = MovieDoc.genre.eq("horror")
    private val isGood = MovieDoc.rating.gt(7.0F)

    private val compiledIsHorror = mapOf("term" to mapOf("genre" to "horror"))
    private val compiledMatchAll = mapOf("match_all" to emptyMap<String, Any?>())

    private fun checkNamed(query: QueryExpression, expected: Map<String, Any?>) {
        withClue(query.toString()) {
            query.queryName.shouldBeNull()

            val named = query.named("test")
            named.queryName shouldBe "test"
            named.compile() shouldContainExactly expected
            named.clone().compile() shouldContainExactly expected
            named.reduce().shouldNotBeNull().compile() shouldContainExactly expected

            // An origin must not be changed
            query.queryName.shouldBeNull()
            named.named("other").queryName shouldBe "other"
        }
    }

    @Test
    fun nameInsideField() {
        checkNamed(
            Term(MovieDoc.status, 1),
            mapOf("term" to mapOf("status" to mapOf("value" to 1, "_name" to "test")))
        )
        checkNamed(
            Term(MovieDoc.status, 1, boost = 2.0F),
            mapOf("term" to mapOf("status" to mapOf("value" to 1, "boost" to 2.0F, "_name" to "test")))
        )
        checkNamed(
            Prefix(MovieDoc.genre, "hor"),
            mapOf("prefix" to mapOf("genre" to mapOf("value" to "hor", "_name" to "test")))
        )
        checkNamed(
            Wildcard(MovieDoc.genre, "h?r*"),
            mapOf("wildcard" to mapOf("genre" to mapOf("value" to "h?r*", "_name" to "test")))
        )
        checkNamed(
            Regexp(MovieDoc.genre, "ho.+"),
            mapOf("regexp" to mapOf("genre" to mapOf("value" to "ho.+", "_name" to "test")))
        )
        checkNamed(
            Fuzzy(MovieDoc.genre, "horor"),
            mapOf("fuzzy" to mapOf("genre" to mapOf("value" to "horor", "_name" to "test")))
        )
        checkNamed(
            Match(MovieDoc.name, "alien"),
            mapOf("match" to mapOf("name" to mapOf("query" to "alien", "_name" to "test")))
        )
        checkNamed(
            MatchPhrase(MovieDoc.name, "alien"),
            mapOf("match_phrase" to mapOf("name" to mapOf("query" to "alien", "_name" to "test")))
        )
        checkNamed(
            MatchPhrasePrefix(MovieDoc.name, "ali"),
            mapOf("match_phrase_prefix" to mapOf("name" to mapOf("query" to "ali", "_name" to "test")))
        )
        checkNamed(
            Range(MovieDoc.rating, gt = 7.0F),
            mapOf("range" to mapOf("rating" to mapOf("gt" to 7.0F, "_name" to "test")))
        )
        checkNamed(
            OpensearchKnn(VectorDoc.knn, listOf(1.1F, 1.2F), k = 3),
            mapOf("knn" to mapOf("knn" to mapOf("vector" to listOf(1.1F, 1.2F), "k" to 3, "_name" to "test")))
        )
    }

    @Test
    fun nameInsideQuery() {
        checkNamed(
            Terms(MovieDoc.status, listOf(1, 2)),
            mapOf("terms" to mapOf("status" to listOf(1, 2), "_name" to "test"))
        )
        checkNamed(
            Ids(listOf("1")),
            mapOf("ids" to mapOf("values" to listOf("1"), "_name" to "test"))
        )
        checkNamed(
            Exists(MovieDoc.stars),
            mapOf("exists" to mapOf("field" to "stars", "_name" to "test"))
        )
        checkNamed(
            MultiMatch("alien", listOf(MovieDoc.name)),
            mapOf("multi_match" to mapOf("query" to "alien", "fields" to listOf("name"), "_name" to "test"))
        )
        checkNamed(
            Bool.filter(isHorror),
            mapOf("bool" to mapOf("filter" to listOf(compiledIsHorror), "_name" to "test"))
        )
        checkNamed(
            Nested(MovieDoc.stars, isHorror),
            mapOf("nested" to mapOf("path" to "stars", "query" to compiledIsHorror, "_name" to "test"))
        )
        checkNamed(
            HasChild(MatchAll, "movie"),
            mapOf("has_child" to mapOf("type" to "movie", "query" to compiledMatchAll, "_name" to "test"))
        )
        checkNamed(
            HasParent(MatchAll, "year"),
            mapOf("has_parent" to mapOf("parent_type" to "year", "query" to compiledMatchAll, "_name" to "test"))
        )
        checkNamed(
            ElasticsearchKnn(VectorDoc.dense, listOf(1.1F, 1.2F), k = 3),
            mapOf(
                "knn" to mapOf("field" to "dense", "query_vector" to listOf(1.1F, 1.2F), "k" to 3, "_name" to "test")
            )
        )
    }

    @Test
    fun matchAll() {
        checkNamed(MatchAll, mapOf("match_all" to mapOf("_name" to "test")))
        checkNamed(
            MatchAll(boost = 2.0F, params = Params("param" to 1)),
            mapOf("match_all" to mapOf("param" to 1, "boost" to 2.0F, "_name" to "test"))
        )
    }

    /**
     * Custom params have precedence over all the other settings including a name.
     */
    @Test
    fun paramsOverrideName() {
        val params = Params("boost" to 3.0F, "_name" to "from_params")

        val compiledMatch = mapOf(
            "name" to mapOf("query" to "alien", "boost" to 3.0F, "_name" to "from_params")
        )

        Match(MovieDoc.name, "alien", boost = 2.0F, params = params)
            .named("test")
            .compile() shouldContainExactly mapOf("match" to compiledMatch)

        MatchPhrase(MovieDoc.name, "alien", boost = 2.0F, params = params)
            .named("test")
            .compile() shouldContainExactly mapOf("match_phrase" to compiledMatch)

        MatchPhrasePrefix(MovieDoc.name, "alien", boost = 2.0F, params = params)
            .named("test")
            .compile() shouldContainExactly mapOf("match_phrase_prefix" to compiledMatch)

        MatchAll(boost = 2.0F, params = params)
            .named("test")
            .compile() shouldContainExactly mapOf(
                "match_all" to mapOf("boost" to 3.0F, "_name" to "from_params")
            )

        MultiMatch("alien", listOf(MovieDoc.name), boost = 2.0F, params = params)
            .named("test")
            .compile() shouldContainExactly mapOf(
                "multi_match" to mapOf(
                    "query" to "alien",
                    "fields" to listOf("name"),
                    "boost" to 3.0F,
                    "_name" to "from_params",
                )
            )

        ElasticsearchKnn(VectorDoc.dense, listOf(1.1F, 1.2F), boost = 2.0F, params = params)
            .named("test")
            .compile() shouldContainExactly mapOf(
                "knn" to mapOf(
                    "field" to "dense",
                    "query_vector" to listOf(1.1F, 1.2F),
                    "boost" to 3.0F,
                    "_name" to "from_params",
                )
            )

        OpensearchKnn(VectorDoc.knn, listOf(1.1F, 1.2F), k = 3, params = params + mapOf("k" to 5))
            .named("test")
            .compile() shouldContainExactly mapOf(
                "knn" to mapOf(
                    "knn" to mapOf(
                        "vector" to listOf(1.1F, 1.2F),
                        "k" to 5,
                        "boost" to 3.0F,
                        "_name" to "from_params",
                    )
                )
            )
    }

    @Test
    fun disMax_reduce() {
        DisMax(listOf(isHorror)).reduce() shouldBe isHorror

        checkNamed(
            DisMax(listOf(isHorror)),
            mapOf("dis_max" to mapOf("queries" to listOf(compiledIsHorror), "_name" to "test"))
        )

        DisMax(emptyList()).named("test").reduce().shouldBeNull()
    }

    @Test
    fun functionScore_reduce() {
        FunctionScore(isHorror, functions = emptyList()).reduce() shouldBe isHorror

        checkNamed(
            FunctionScore(isHorror, functions = emptyList()),
            mapOf(
                "function_score" to mapOf(
                    "query" to compiledIsHorror,
                    "functions" to emptyList<Any>(),
                    "_name" to "test",
                )
            )
        )

        checkNamed(
            FunctionScore(isHorror, functions = listOf(FunctionScore.Weight(2.0F))),
            mapOf(
                "function_score" to mapOf(
                    "query" to compiledIsHorror,
                    "functions" to listOf(mapOf("weight" to 2.0F)),
                    "_name" to "test",
                )
            )
        )
    }

    @Test
    fun fieldOperations() {
        MovieDoc.genre.eq("horror").named("test") shouldBe Term(MovieDoc.genre, "horror", queryName = "test")
        MovieDoc.name.match("alien").named("test") shouldBe Match(MovieDoc.name, "alien", queryName = "test")
        MovieDoc.genre.ne("horror").named("test") shouldBe Bool.mustNot(isHorror).named("test")
    }

    @Test
    fun queryExpressionNode_keepsHandle() {
        val handle = NodeHandle<Bool>()
        val named = QueryExpressionNode(handle, Bool.must(isHorror)).named("test")

        named.shouldBeInstanceOf<QueryExpressionNode<Bool>>()
        named.handle shouldBe handle
        named.queryName shouldBe "test"
        named.compile() shouldContainExactly mapOf(
            "bool" to mapOf("must" to listOf(compiledIsHorror), "_name" to "test")
        )

        // It should be possible to replace a node after it was named
        val newNode = QueryExpressionNode(handle, Bool.must(isGood))
        Bool.filter(named).rewrite(newNode) shouldBe Bool.filter(newNode)
    }
}
