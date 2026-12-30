package dev.evo.elasticmagic

import dev.evo.elasticmagic.aggs.CalendarInterval
import dev.evo.elasticmagic.aggs.DateHistogramAgg
import dev.evo.elasticmagic.aggs.DateHistogramAggResult
import dev.evo.elasticmagic.aggs.HistogramAgg
import dev.evo.elasticmagic.aggs.HistogramAggResult
import dev.evo.elasticmagic.aggs.NestedAgg
import dev.evo.elasticmagic.aggs.SingleBucketAggResult
import dev.evo.elasticmagic.aggs.TermsAgg
import dev.evo.elasticmagic.aggs.TermsAggResult
import dev.evo.elasticmagic.aggs.TopHitsAgg
import dev.evo.elasticmagic.aggs.TopHitsAggResult
import dev.evo.elasticmagic.bulk.DocSourceAndMeta
import dev.evo.elasticmagic.bulk.withActionMeta
import dev.evo.elasticmagic.doc.BaseDocSource
import dev.evo.elasticmagic.doc.BoundField
import dev.evo.elasticmagic.doc.DocSource
import dev.evo.elasticmagic.doc.Document
import dev.evo.elasticmagic.doc.DynDocSource
import dev.evo.elasticmagic.doc.SubDocument
import dev.evo.elasticmagic.doc.enum
import dev.evo.elasticmagic.doc.instant
import dev.evo.elasticmagic.query.Bool
import dev.evo.elasticmagic.query.DisMax
import dev.evo.elasticmagic.query.Exists
import dev.evo.elasticmagic.query.FunctionScore
import dev.evo.elasticmagic.query.Fuzziness
import dev.evo.elasticmagic.query.Fuzzy
import dev.evo.elasticmagic.query.Ids
import dev.evo.elasticmagic.query.Match
import dev.evo.elasticmagic.query.MatchAll
import dev.evo.elasticmagic.query.MatchPhrase
import dev.evo.elasticmagic.query.MatchPhrasePrefix
import dev.evo.elasticmagic.query.MultiMatch
import dev.evo.elasticmagic.query.Nested
import dev.evo.elasticmagic.query.Prefix
import dev.evo.elasticmagic.query.Range
import dev.evo.elasticmagic.query.Regexp
import dev.evo.elasticmagic.query.Rewrite
import dev.evo.elasticmagic.query.Script
import dev.evo.elasticmagic.query.Sort
import dev.evo.elasticmagic.query.StoredField
import dev.evo.elasticmagic.query.Term
import dev.evo.elasticmagic.query.Terms
import dev.evo.elasticmagic.query.Wildcard
import dev.evo.elasticmagic.query.fuzzy
import dev.evo.elasticmagic.query.match
import dev.evo.elasticmagic.query.prefix
import dev.evo.elasticmagic.query.regexp
import dev.evo.elasticmagic.query.wildcard
import dev.evo.elasticmagic.transport.ElasticsearchException
import dev.evo.elasticmagic.types.KeywordType
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.assertions.withClue
import io.kotest.matchers.booleans.shouldBeFalse
import io.kotest.matchers.booleans.shouldBeTrue
import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.floats.shouldBeGreaterThan
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldHaveMinLength
import io.kotest.matchers.types.shouldBeInstanceOf
import kotlinx.datetime.Instant
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.atStartOfDayIn
import kotlinx.datetime.toInstant
import kotlin.test.Test

enum class OrderStatus(val id: Int) : ToValue<Int> {
    NEW(0), ACCEPTED(1), SHIPPED(2), DELIVERED(3), CANCELLED(4);

    override fun toValue() = id
}

object OrderDoc : Document() {
    class User(field: BoundField<BaseDocSource, Nothing>) : SubDocument(field) {
        val id by int()
        val name by text()
        val phone by keyword()
        val rating by float()
    }

    class CartItem(field: BoundField<BaseDocSource, Nothing>) : SubDocument(field) {
        val productId by long("product_id")
        val productName by text("product_name")
        val productPrice by float("product_price")
        val quantity by int()
    }

    val user by obj(::User)
    val items by nested(::CartItem)
    val status by int().enum(OrderStatus::id)
    val comment by text(store = true)
    val dateCreated by instant()
}

class OrderDocSource : DocSource() {
    class User : DocSource() {
        var id by OrderDoc.user.id.required()
        var name by OrderDoc.user.name.required()
        var phone by OrderDoc.user.phone.required()
        var rating by OrderDoc.user.rating
    }

    class CartItem : DocSource() {
        var productId by OrderDoc.items.productId.required()
        var productName by OrderDoc.items.productName.required()
        var productPrice by OrderDoc.items.productPrice.required()
        var quantity by OrderDoc.items.quantity.required()
    }

    var user by OrderDoc.user.source(::User).required()
    var items by OrderDoc.items.source(::CartItem).required().list().required()
    var status by OrderDoc.status.required()
    var comment by OrderDoc.comment
    var dateCreated by OrderDoc.dateCreated.required()
}

class SearchQueryTests : ElasticsearchTestBase() {
    override val indexName = "search-query"

    private val docSources = mutableMapOf<String, DocSourceAndMeta<*>>()

    private val karlsson = OrderDocSource.User().apply {
        id = 1
        name = "Karlson"
        phone = "223-322"
    }
    private val karlssonsJam = OrderDocSource().apply {
        user = karlsson
        items = mutableListOf(
            OrderDocSource.CartItem().apply {
                productId = 1
                productName = "Jam"
                productPrice = 5.0F
                quantity = 3
            }
        )
        status = OrderStatus.NEW
        comment = "Call me later"
        dateCreated = LocalDateTime(2019, 4, 30, 12, 29, 35).toInstant(TimeZone.UTC)
    }
        .withActionMeta(id = "101")
        .also { docSources[it.meta.id] = it }
    private val karlssonsBestDonuts = OrderDocSource().apply {
        user = karlsson
        items = mutableListOf(
            OrderDocSource.CartItem().apply {
                productId = 2
                productName = "Genuine Miss Bock's donut"
                productPrice = 0.2F
                quantity = 100
            }
        )
        status = OrderStatus.NEW
        dateCreated = LocalDateTime(2020, 12, 23, 8, 47, 8).toInstant(TimeZone.UTC)
    }
        .withActionMeta(id = "102")
        .also { docSources[it.meta.id] = it }
    private val karlssonsJustDonuts = OrderDocSource().apply {
        user = karlsson
        items = mutableListOf(
            OrderDocSource.CartItem().apply {
                productId = 3
                productName = "Shop donut"
                productPrice = 0.1F
                quantity = 10
            }
        )
        status = OrderStatus.ACCEPTED
        dateCreated = LocalDateTime(2020, 12, 31, 23, 59, 59).toInstant(TimeZone.UTC)
    }
        .withActionMeta(id = "103")
        .also { docSources[it.meta.id] = it }
    private val karlssonsJustAnotherDonuts = OrderDocSource().apply {
        user = karlsson
        items = mutableListOf(
            OrderDocSource.CartItem().apply {
                productId = 3
                productName = "Shop donut"
                productPrice = 0.1F
                quantity = 10
            }
        )
        status = OrderStatus.ACCEPTED
        dateCreated = LocalDateTime(2020, 12, 31, 0, 0, 0).toInstant(TimeZone.UTC)
    }
        .withActionMeta(id = "104")
        .also { docSources[it.meta.id] = it }
    private val littleBrother = OrderDocSource.User().apply {
        id = 2
        name = "Svante"
        phone = "123-321"
    }
    private val littleBrotherDogStuff = OrderDocSource().apply {
        user = littleBrother
        items = mutableListOf(
            OrderDocSource.CartItem().apply {
                productId = 4
                productName = "Collar"
                productPrice = 10F
                quantity = 2
            },
            OrderDocSource.CartItem().apply {
                productId = 5
                productName = "Dog food"
                productPrice = 1.99F
                quantity = 9
            },
            OrderDocSource.CartItem().apply {
                productId = 2
                productName = "Genuine Miss Bock's donut"
                productPrice = 0.2F
                quantity = 2
            }
        )
        status = OrderStatus.NEW
        dateCreated = LocalDateTime(2021, 10, 9, 15, 31, 45).toInstant(TimeZone.UTC)
    }
        .withActionMeta(id = "105")
        .also { docSources[it.meta.id] = it }

    private fun TestScope.checkOrderHits(hits: List<SearchHit<OrderDocSource>>, expectedIds: Set<String>) {
        hits.size shouldBe expectedIds.size
        for (hit in hits) {
            hit.index shouldBe index.name
            hit.type shouldBe "_doc"
            hit.version shouldBe null
            hit.seqNo shouldBe null
            hit.primaryTerm shouldBe null
            val doc = hit.source.shouldNotBeNull()
            doc shouldBe docSources[hit.id]?.doc
        }
    }

    private fun TestScope.checkOrderHitsSorted(hits: List<SearchHit<OrderDocSource>>, expectedIds: List<String>) {
        hits.size shouldBe expectedIds.size
        for ((hit, orderId) in hits.zip(expectedIds)) {
            hit.index shouldBe index.name
            hit.type shouldBe "_doc"
            hit.id shouldBe orderId
            hit.version shouldBe null
            hit.seqNo shouldBe null
            hit.primaryTerm shouldBe null
            val doc = hit.source.shouldNotBeNull()
            doc shouldBe docSources[hit.id]?.doc
        }
    }

    @Test
    fun badRequest() = runTestWithSerdes {
        withFixtures(OrderDoc, listOf(karlssonsBestDonuts)) {
            shouldThrow<ElasticsearchException.BadRequest> {
                SearchQuery(::OrderDocSource)
                    .sort(
                        Sort(
                            Script.Source("doc['_id'].value"),
                            scriptType = "unknown",
                        )
                    )
                    .search(index)
            }
        }

        withFixtures(OrderDoc, listOf(karlssonsBestDonuts)) {
            val query = SearchQuery(::OrderDocSource)
                .sort(
                    Sort(
                        Script.Source("doc['unknown'].value"),
                        scriptType = "number"
                    )
                )
            shouldThrow<ElasticsearchException.BadRequest> {
                query.search(index)
            }
        }
    }

    @Test
    fun emptyQuery() = runTestWithSerdes {
        withFixtures(OrderDoc, listOf(
            karlssonsJam, karlssonsBestDonuts, karlssonsJustDonuts, littleBrotherDogStuff
        )) {
            val searchResult = SearchQuery(::OrderDocSource)
                .search(index)

            searchResult.totalHits shouldBe 4
            searchResult.maxScore shouldBe 1.0F

            checkOrderHits(searchResult.hits, setOf("101", "102", "103", "104"))
        }
    }

    @Test
    fun source() = runTestWithSerdes {
        withFixtures(OrderDoc, listOf(karlssonsJam)) {
            val searchResult = SearchQuery(::OrderDocSource)
                .source(excludes=listOf(OrderDoc.comment))
                .search(index)

            searchResult.totalHits shouldBe 1
            searchResult.maxScore shouldBe 1.0F

            searchResult.hits[0].shouldNotBeNull().let { hit ->
                val doc = hit.source.shouldNotBeNull()
                doc.status shouldBe OrderStatus.NEW
                doc.dateCreated shouldBe LocalDateTime(2019, 4, 30, 12, 29, 35).toInstant(TimeZone.UTC)
                doc.comment.shouldBeNull()
            }
        }
    }

    @Test
    fun source_subDocument() = runTestWithSerdes {
        withFixtures(OrderDoc, listOf(karlssonsJam)) {
            val searchResult = SearchQuery()
                .source(includes = listOf(OrderDoc.user), excludes = listOf(OrderDoc.user.phone))
                .search(index)

            searchResult.totalHits shouldBe 1

            val doc = searchResult.hits[0].source.shouldNotBeNull()
            doc[OrderDoc.user.id] shouldBe 1
            doc[OrderDoc.user.name] shouldBe "Karlson"
            doc[OrderDoc.user.phone].shouldBeNull()
            doc[OrderDoc.status].shouldBeNull()
        }
    }

    @Test
    fun source_disabled() = runTestWithSerdes {
        withFixtures(OrderDoc, listOf(karlssonsJam)) {
            val searchResult = SearchQuery(::OrderDocSource)
                .source(false)
                .search(index)

            searchResult.totalHits shouldBe 1
            searchResult.maxScore shouldBe 1.0F

            searchResult.hits[0].shouldNotBeNull().let { hit ->
                hit.source.shouldBeNull()
            }
        }
    }

    @Test
    fun source_missingRequiredField() = runTestWithSerdes {
        withFixtures(OrderDoc, listOf(karlssonsJam)) {
            val exc = shouldThrow<IllegalStateException> {
                SearchQuery(::OrderDocSource)
                    .source(OrderDoc.comment)
                    .search(index)
            }
            exc.message shouldBe "Field [user] is required"
        }
    }

    @Test
    fun docvalueFields() = runTestWithSerdes {
        withFixtures(OrderDoc, listOf(karlssonsJam)) {
            val searchResult = SearchQuery(::OrderDocSource)
                .docvalueFields(OrderDoc.status, OrderDoc.dateCreated.format("YYYY"))
                .search(index)

            searchResult.totalHits shouldBe 1
            searchResult.maxScore shouldBe 1.0F

            searchResult.hits[0].shouldNotBeNull().let { hit ->
                val fields = hit.fields
                fields[OrderDoc.status] shouldBe listOf(OrderStatus.NEW)
                fields["status"] shouldBe listOf(0L)
                fields[OrderDoc.dateCreated] shouldBe listOf(LocalDateTime(2019, 1, 1, 0, 0).toInstant(TimeZone.UTC))
                fields["dateCreated"] shouldBe listOf("2019")
            }
        }
    }

    @Test
    fun storedFields() = runTestWithSerdes {
        withFixtures(OrderDoc, listOf(karlssonsJam)) {
            var searchResult = SearchQuery(::OrderDocSource)
                .storedFields(OrderDoc.comment)
                .search(index)

            searchResult.totalHits shouldBe 1
            searchResult.maxScore shouldBe 1.0F

            searchResult.hits[0].shouldNotBeNull().let { hit ->
                hit.id shouldBe "101"
                hit.fields["comment"] shouldBe listOf("Call me later")
            }

            searchResult = SearchQuery(::OrderDocSource)
                .storedFields(StoredField.None)
                .search(index)

            searchResult.totalHits shouldBe 1
            searchResult.maxScore shouldBe 1.0F

            searchResult.hits[0].shouldNotBeNull().let { hit ->
                hit.id.shouldBeNull()
            }
        }
    }

    @Test
    fun simpleTermQuery() = runTestWithSerdes {
        withFixtures(OrderDoc, listOf(karlssonsJam, littleBrotherDogStuff)) {
            val searchResult = SearchQuery(
                ::OrderDocSource,
                OrderDoc.user.id.eq(1)
            )
                .search(index)

            searchResult.totalHits shouldBe 1
            searchResult.maxScore shouldBe 1.0F

            checkOrderHits(searchResult.hits, setOf("101"))
        }
    }

    @Test
    fun simpleNestedQuery() = runTestWithSerdes {
        withFixtures(OrderDoc, listOf(karlssonsJam, karlssonsBestDonuts, karlssonsJustDonuts)) {
            val searchResult = index.search(
                SearchQuery(
                    ::OrderDocSource,
                    Nested(
                        OrderDoc.items,
                        OrderDoc.items.productName.match("donut")
                    )
                ).prepareSearch()
            )

            searchResult.totalHits shouldBe 2
            searchResult.maxScore.shouldNotBeNull() shouldBeGreaterThan 0.0F

            checkOrderHits(searchResult.hits, setOf("103", "102"))
        }
    }

    @Test
    fun boolQueryName() = runTestWithSerdes {
        withFixtures(OrderDoc, listOf(karlssonsJam, karlssonsJustDonuts, littleBrotherDogStuff)) {
            SearchQuery(
                Bool.should(
                    Bool(
                        filter = listOf(
                            OrderDoc.user.id.eq(1),
                            OrderDoc.status.eq(OrderStatus.NEW),
                        ),
                        queryName = "karlssons_new",
                    ),
                    Bool(
                        mustNot = listOf(OrderDoc.status.eq(OrderStatus.ACCEPTED)),
                        queryName = "not_accepted",
                    ),
                    OrderDoc.user.id.eq(1),
                )
            )
                .search(index)
                .matchedQueriesById() shouldBe mapOf(
                "101" to setOf("karlssons_new", "not_accepted"),
                "103" to emptySet(),
                "105" to setOf("not_accepted"),
            )
        }
    }

    @Test
    fun boolQueryName_singleClause() = runTestWithSerdes {
        withFixtures(OrderDoc, listOf(karlssonsJam, littleBrotherDogStuff)) {
            SearchQuery(
                Bool.should(
                    Bool(must = listOf(OrderDoc.user.id.eq(1)), queryName = "karlsson"),
                    Bool(should = listOf(OrderDoc.user.id.eq(2)), queryName = "little_brother"),
                )
            )
                .search(index)
                .matchedQueriesById() shouldBe mapOf(
                "101" to setOf("karlsson"),
                "105" to setOf("little_brother"),
            )
        }
    }

    @Test
    fun namedQueries() = runTestWithSerdes {
        val isKarlsson = OrderDoc.user.id.eq(1)
        val queries = listOf(
            Term(OrderDoc.user.id, 1),
            Terms(OrderDoc.user.id, listOf(1, 3)),
            Prefix(OrderDoc.user.phone, "223"),
            Wildcard(OrderDoc.user.phone, "22?-*"),
            Regexp(OrderDoc.user.phone, "2+3-.*"),
            Fuzzy(OrderDoc.user.phone, "223-333"),
            Ids(listOf("101")),
            Exists(OrderDoc.comment),
            Range(OrderDoc.user.id, lt = 2),
            Match(OrderDoc.user.name, "karlson"),
            MatchPhrase(OrderDoc.user.name, "karlson"),
            MatchPhrasePrefix(OrderDoc.user.name, "karl"),
            MultiMatch("karlson", listOf(OrderDoc.user.name, OrderDoc.comment)),
            Bool.must(isKarlsson),
            DisMax(listOf(isKarlsson)),
            FunctionScore(isKarlsson, functions = emptyList()),
            FunctionScore(isKarlsson, functions = listOf(FunctionScore.Weight(2.0F))),
            Nested(OrderDoc.items, OrderDoc.items.productName.match("jam")),
        )

        withFixtures(OrderDoc, listOf(karlssonsJam, littleBrotherDogStuff)) {
            for (query in queries) {
                withClue(query.toString()) {
                    // Match all query ensures that all the documents are found
                    SearchQuery(Bool.should(query.named("test"), MatchAll))
                        .search(index)
                        .matchedQueriesById() shouldBe mapOf(
                        "101" to setOf("test"),
                        "105" to emptySet(),
                    )
                }
            }

            SearchQuery(MatchAll.named("test")).search(index).matchedQueriesById() shouldBe mapOf(
                "101" to setOf("test"),
                "105" to setOf("test"),
            )
        }
    }

    @Test
    fun namedQueries_includeScore() = runTestWithSerdes {
        when (val version = cluster.getVersion()) {
            is Version.Elasticsearch -> if (version < Version.Elasticsearch(8, 8, 0)) {
                return@runTestWithSerdes
            }
            is Version.Opensearch -> if (version < Version.Opensearch(2, 13, 0)) {
                return@runTestWithSerdes
            }
        }

        withFixtures(OrderDoc, listOf(karlssonsJam, littleBrotherDogStuff)) {
            val searchResult = SearchQuery(
                Bool.should(
                    OrderDoc.user.id.eq(1, boost = 2.0F).named("karlsson"),
                    MatchAll.named("all"),
                )
            )
                .search(index, Params("include_named_queries_score" to true))

            searchResult.hits.associate { it.id to it.matchedQueries } shouldBe mapOf(
                "101" to SearchHit.MatchedQueries(mapOf("karlsson" to 2.0F, "all" to 1.0F)),
                "105" to SearchHit.MatchedQueries(mapOf("all" to 1.0F)),
            )
        }
    }

    @Test
    fun boolBoost() = runTestWithSerdes {
        withFixtures(OrderDoc, listOf(karlssonsJam, littleBrotherDogStuff)) {
            val searchResult = SearchQuery(
                ::OrderDocSource,
                Bool(must = listOf(OrderDoc.user.id.eq(1)), boost = 2.0F)
            )
                .search(index)

            searchResult.totalHits shouldBe 1
            searchResult.maxScore shouldBe 2.0F

            checkOrderHits(searchResult.hits, setOf("101"))
        }
    }

    @Test
    fun subDocumentExists() = runTestWithSerdes {
        val anonymousOrder = DynDocSource {
            it[OrderDoc.status] = OrderStatus.NEW
        }
            .withActionMeta(id = "201")

        withFixtures(OrderDoc, listOf(karlssonsJam, anonymousOrder)) {
            SearchQuery()
                .filter(OrderDoc.user.exists())
                .search(index)
                .hits.map { it.id } shouldBe listOf("101")

            SearchQuery()
                .filter(Bool.mustNot(OrderDoc.user.exists()))
                .search(index)
                .hits.map { it.id } shouldBe listOf("201")
        }
    }

    @Test
    fun simpleFiltering() = runTestWithSerdes {
        withFixtures(OrderDoc, listOf(
            karlssonsJam, karlssonsBestDonuts, karlssonsJustDonuts, littleBrotherDogStuff
        )) {
            val searchResult = SearchQuery(::OrderDocSource)
                .filter(OrderDoc.status.eq(OrderStatus.NEW))
                .search(index)

            searchResult.totalHits shouldBe 3
            searchResult.maxScore.shouldNotBeNull() shouldBe 0.0F

            checkOrderHits(searchResult.hits, setOf("101", "102", "104"))
        }
    }

    @Test
    fun prefixQuery() = runTestWithSerdes {
        withFixtures(OrderDoc, listOf(karlssonsJam, littleBrotherDogStuff)) {
            val searchResult = SearchQuery(::OrderDocSource, OrderDoc.user.phone.prefix("223", boost = 2.0F))
                .search(index)

            searchResult.totalHits shouldBe 1
            searchResult.maxScore shouldBe 2.0F
            checkOrderHits(searchResult.hits, setOf("101"))
        }
    }

    @Test
    fun multiTermQueries_rewrite() = runTestWithSerdes {
        val supportsBlended = when (val version = cluster.getVersion()) {
            is Version.Elasticsearch -> version >= Version.Elasticsearch(8, 17, 0)
            is Version.Opensearch -> version >= Version.Opensearch(3, 0, 0)
        }
        val rewrites = buildList {
            add(Rewrite.ConstantScore)
            if (supportsBlended) {
                add(Rewrite.ConstantScoreBlended)
            }
            add(Rewrite.ConstantScoreBoolean)
            add(Rewrite.ScoringBoolean)
            add(Rewrite.TopTermsBlendedFreqs(10))
            add(Rewrite.TopTermsBoost(10))
            add(Rewrite.TopTerms(10))
        }

        withFixtures(OrderDoc, listOf(karlssonsJam, littleBrotherDogStuff)) {
            for (rewrite in rewrites) {
                val queries = listOf(
                    Prefix(OrderDoc.user.name, "karl", rewrite = rewrite),
                    Wildcard(OrderDoc.user.name, "k?rl*", rewrite = rewrite),
                    Regexp(OrderDoc.user.name, "karl.+", rewrite = rewrite),
                    Fuzzy(OrderDoc.user.name, "karlsson", rewrite = rewrite),
                )
                for (query in queries) {
                    withClue(query.toString()) {
                        SearchQuery(query)
                            .search(index)
                            .hits.map { it.id } shouldBe listOf("101")
                    }
                }
            }
        }
    }

    @Test
    fun multiTermQueries_caseInsensitive() = runTestWithSerdes {
        val version = cluster.getVersion()
        if (version is Version.Elasticsearch && version < Version.Elasticsearch(7, 10, 0)) {
            return@runTestWithSerdes
        }

        val orderWithLetters = DynDocSource {
            it[OrderDoc.user.phone] = "a-123"
        }
            .withActionMeta(id = "201")

        withFixtures(OrderDoc, listOf(orderWithLetters, littleBrotherDogStuff)) {
            val queries = listOf(
                Prefix(OrderDoc.user.phone, "A-", caseInsensitive = true),
                Wildcard(OrderDoc.user.phone, "A-*", caseInsensitive = true),
                Regexp(OrderDoc.user.phone, "A-.+", caseInsensitive = true),
            )
            for (query in queries) {
                withClue(query.toString()) {
                    SearchQuery(query)
                        .search(index)
                        .hits.map { it.id } shouldBe listOf("201")
                }
            }
        }
    }

    @Test
    fun wildcardQuery() = runTestWithSerdes {
        withFixtures(OrderDoc, listOf(karlssonsJam, littleBrotherDogStuff)) {
            val searchResult = SearchQuery(::OrderDocSource, OrderDoc.user.phone.wildcard("2?3-*", boost = 2.0F))
                .search(index)

            searchResult.totalHits shouldBe 1
            searchResult.maxScore shouldBe 2.0F
            checkOrderHits(searchResult.hits, setOf("101"))

            SearchQuery(OrderDoc.user.phone.wildcard("2?-*"))
                .search(index)
                .totalHits shouldBe 0
        }
    }

    @Test
    fun regexpQuery() = runTestWithSerdes {
        withFixtures(OrderDoc, listOf(karlssonsJam, littleBrotherDogStuff)) {
            val searchResult = SearchQuery(::OrderDocSource, OrderDoc.user.phone.regexp("2+3-[0-9]+", boost = 2.0F))
                .search(index)

            searchResult.totalHits shouldBe 1
            searchResult.maxScore shouldBe 2.0F
            checkOrderHits(searchResult.hits, setOf("101"))

            // An expression must match the entire term
            SearchQuery(OrderDoc.user.phone.regexp("2+3"))
                .search(index)
                .totalHits shouldBe 0
        }
    }

    @Test
    fun regexpQuery_flags() = runTestWithSerdes {
        withFixtures(OrderDoc, listOf(karlssonsJam, littleBrotherDogStuff)) {
            val interval = Regexp(OrderDoc.user.phone, "<200-300>-322", maxDeterminizedStates = 20_000)
            val expectedIds = mapOf(
                interval to listOf("101"),
                interval.copy(flags = setOf(Regexp.Flag.INTERVAL)) to listOf("101"),
                interval.copy(flags = Regexp.Flag.entries.toSet()) to listOf("101"),
                interval.copy(flags = setOf(Regexp.Flag.INTERSECTION)) to emptyList(),
                interval.copy(flags = emptySet()) to emptyList(),
            )
            for ((query, ids) in expectedIds) {
                withClue(query.toString()) {
                    SearchQuery(query).search(index).hits.map { it.id } shouldBe ids
                }
            }
        }
    }

    @Test
    fun regexpQuery_operators() = runTestWithSerdes {
        val version = cluster.getVersion()
        val operators = buildMap {
            // Opensearch 3.0 silently ignores the flag
            if (version !is Version.Opensearch || version < Version.Opensearch(3, 0, 0)) {
                put(Regexp.Flag.COMPLEMENT, "~(123-321)")
            }
            put(Regexp.Flag.INTERVAL, "<200-300>-322")
            put(Regexp.Flag.INTERSECTION, "2.+&.+322")
            put(Regexp.Flag.ANYSTRING, "@322")
        }

        withFixtures(OrderDoc, listOf(karlssonsJam, littleBrotherDogStuff)) {
            for ((flag, value) in operators) {
                withClue("$flag: $value") {
                    val query = Regexp(OrderDoc.user.phone, value, flags = setOf(flag))
                    SearchQuery(query)
                        .search(index)
                        .hits.map { it.id } shouldBe listOf("101")

                    // An operator is an ordinary character when it is not enabled
                    SearchQuery(query.copy(flags = Regexp.Flag.entries.toSet() - flag))
                        .search(index)
                        .totalHits shouldBe 0
                }
            }
        }
    }

    @Test
    fun regexpQuery_maxDeterminizedStates() = runTestWithSerdes {
        withFixtures(OrderDoc, listOf(karlssonsJam, littleBrotherDogStuff)) {
            val query = Regexp(OrderDoc.user.phone, ".*2.{6}")

            SearchQuery(query.copy(maxDeterminizedStates = 20_000))
                .search(index)
                .hits.map { it.id } shouldBe listOf("101")

            shouldThrow<ElasticsearchException> {
                SearchQuery(query.copy(maxDeterminizedStates = 1)).search(index)
            }
        }
    }

    @Test
    fun multiTermQueries_textField() = runTestWithSerdes {
        withFixtures(OrderDoc, listOf(karlssonsJam, littleBrotherDogStuff)) {
            // Values are not analyzed but indexed terms are in lower case
            val expectedIds = mapOf(
                OrderDoc.user.name.prefix("karl") to listOf("101"),
                OrderDoc.user.name.prefix("Karl") to emptyList(),
                OrderDoc.user.name.wildcard("k*son") to listOf("101"),
                OrderDoc.user.name.wildcard("K*son") to emptyList(),
                OrderDoc.user.name.regexp("k.+son") to listOf("101"),
                OrderDoc.user.name.regexp("K.+son") to emptyList(),
                OrderDoc.user.name.fuzzy("karlsson", Fuzziness.Distance(1)) to listOf("101"),
                OrderDoc.user.name.fuzzy("Karlsson", Fuzziness.Distance(1)) to emptyList(),
            )
            for ((query, ids) in expectedIds) {
                withClue(query.toString()) {
                    SearchQuery(query).search(index).hits.map { it.id } shouldBe ids
                }
            }
        }
    }

    @Test
    fun multiTermQueries_nested() = runTestWithSerdes {
        withFixtures(OrderDoc, listOf(karlssonsJam, littleBrotherDogStuff)) {
            val queries = listOf(
                OrderDoc.items.productName.prefix("coll"),
                OrderDoc.items.productName.wildcard("c?ll*"),
                OrderDoc.items.productName.regexp("col+ar"),
                OrderDoc.items.productName.fuzzy("colar"),
            )
            for (query in queries) {
                withClue(query.toString()) {
                    SearchQuery()
                        .filter(Nested(OrderDoc.items, query))
                        .search(index)
                        .hits.map { it.id } shouldBe listOf("105")
                }
            }
        }
    }

    @Test
    fun fuzzyQuery() = runTestWithSerdes {
        withFixtures(OrderDoc, listOf(karlssonsJam, littleBrotherDogStuff)) {
            val phone = OrderDoc.user.phone
            // The indexed phones are 223-322 and 123-321
            val expectedIds = mapOf(
                phone.fuzzy("223-333") to setOf("101"),
                // One edit from the first phone and two edits from the second one
                phone.fuzzy("223-323") to setOf("101", "105"),
                phone.fuzzy("223-333", Fuzziness.Distance(0)) to emptySet(),
                phone.fuzzy("223-333", Fuzziness.Distance(1)) to emptySet(),
                phone.fuzzy("223-333", Fuzziness.Distance(2)) to setOf("101"),
                phone.fuzzy("223-333", Fuzziness.Auto()) to setOf("101"),
                phone.fuzzy("223-333", Fuzziness.Auto(3, 10)) to emptySet(),
                phone.fuzzy("223-323", Fuzziness.Auto(8, 10)) to emptySet(),
                phone.fuzzy("223-323", Fuzziness.Auto(3, 10)) to setOf("101"),
                // The first character differs
                Fuzzy(phone, "323-322", fuzziness = Fuzziness.Distance(1)) to setOf("101"),
                Fuzzy(phone, "323-322", fuzziness = Fuzziness.Distance(1), prefixLength = 1) to emptySet(),
                // Two adjacent characters are swapped
                Fuzzy(phone, "232-322", fuzziness = Fuzziness.Distance(1), transpositions = true) to setOf("101"),
                Fuzzy(phone, "232-322", fuzziness = Fuzziness.Distance(1), transpositions = false) to emptySet(),
                // Only the closest term is left
                Fuzzy(phone, "223-323", maxExpansions = 1) to setOf("101"),
            )
            for ((query, ids) in expectedIds) {
                withClue(query.toString()) {
                    SearchQuery(query).search(index).hits.map { it.id }.toSet() shouldBe ids
                }
            }
        }
    }

    @Test
    fun matchPhrasePrefixQuery() = runTestWithSerdes {
        withFixtures(OrderDoc, listOf(karlssonsJam, littleBrotherDogStuff)) {
            // The indexed comment is "Call me later"
            val comment = OrderDoc.comment
            val expectedIds = mapOf(
                MatchPhrasePrefix(comment, "call me la") to listOf("101"),
                MatchPhrasePrefix(comment, "call me later") to listOf("101"),
                // Only the last word is a prefix
                MatchPhrasePrefix(comment, "ca me later") to emptyList(),
                MatchPhrasePrefix(comment, "me call") to emptyList(),
                MatchPhrasePrefix(comment, "call la") to emptyList(),
                MatchPhrasePrefix(comment, "call la", slop = 1) to listOf("101"),
                MatchPhrasePrefix(comment, "call me la", maxExpansions = 1) to listOf("101"),
            )
            for ((query, ids) in expectedIds) {
                withClue(query.toString()) {
                    SearchQuery(query).search(index).hits.map { it.id } shouldBe ids
                }
            }
        }
    }

    @Test
    fun rangeDateFiltering() = runTestWithSerdes {
        withFixtures(OrderDoc, listOf(
            karlssonsJam, karlssonsBestDonuts, karlssonsJustDonuts, littleBrotherDogStuff
        )) {
            val searchResult = SearchQuery(::OrderDocSource)
                .filter(OrderDoc.dateCreated.lt(LocalDate(2020, 1, 1).atStartOfDayIn(TimeZone.UTC)))
                .search(index)

            searchResult.totalHits shouldBe 1
            searchResult.maxScore.shouldNotBeNull() shouldBe 0.0F

            checkOrderHits(searchResult.hits, setOf("101"))
            val hit = searchResult.hits[0]
            val order = hit.source.shouldNotBeNull()
            order.status shouldBe OrderStatus.NEW
            order.user.name shouldBe "Karlson"
            order.items.size shouldBe 1
            order.dateCreated shouldBe LocalDateTime(2019, 4, 30, 12, 29, 35).toInstant(TimeZone.UTC)
        }
    }

    @Test
    fun idsFiltering() = runTestWithSerdes {
        withFixtures(OrderDoc, listOf(
            karlssonsJam, karlssonsBestDonuts, karlssonsJustDonuts, littleBrotherDogStuff
        )) {
            val searchResult = SearchQuery(::OrderDocSource)
                .filter(Ids(listOf("105", "102")))
                .search(index)

            searchResult.totalHits shouldBe 2
            searchResult.maxScore shouldBe 0.0F

            checkOrderHits(searchResult.hits, setOf("102", "105"))
        }
    }

    @Test
    fun sortScript() = runTestWithSerdes {
        withFixtures(OrderDoc, listOf(
            karlssonsJam, karlssonsBestDonuts, karlssonsJustDonuts, littleBrotherDogStuff
        )) {
            val searchResult = SearchQuery(::OrderDocSource)
                .sort(
                    Sort(
                        Script.Source(
                            "doc[params.date_field].value.toInstant().toEpochMilli()",
                            params = Params(
                                "date_field" to OrderDoc.dateCreated
                            )
                        ),
                        scriptType = "number",
                        order = Sort.Order.DESC,
                    )
                )
                .search(index)

            searchResult.totalHits shouldBe 4
            searchResult.maxScore shouldBe null

            val hits = searchResult.hits
            checkOrderHitsSorted(hits, listOf("105", "103", "102", "101"))
            hits[0].sort shouldBe listOf(1.633793505E12)
            hits[1].sort shouldBe listOf(1.609459199E12)
            hits[2].sort shouldBe listOf(1.608713228E12)
            hits[3].sort shouldBe listOf(1.556627375E12)
        }
    }

    @Test
    fun sortNested() = runTestWithSerdes {
        withFixtures(OrderDoc, listOf(
            karlssonsJam, karlssonsBestDonuts, karlssonsJustDonuts, littleBrotherDogStuff
        )) {
            val searchResult = SearchQuery(::OrderDocSource)
                .sort(
                    Sort(
                        OrderDoc.items.quantity,
                        order = Sort.Order.DESC,
                        mode = Sort.Mode.SUM,
                        nested = Sort.Nested(OrderDoc.items)
                    )
                )
                .search(index)

            searchResult.totalHits shouldBe 4
            searchResult.maxScore shouldBe null

            val hits = searchResult.hits
            checkOrderHitsSorted(hits, listOf("102", "105", "103", "101"))
            hits[0].sort shouldBe listOf(100)
            hits[1].sort shouldBe listOf(13)
            hits[2].sort shouldBe listOf(10)
            hits[3].sort shouldBe listOf(3)
        }
    }

    @Test
    fun aggTerms() = runTestWithSerdes {
        withFixtures(OrderDoc, listOf(
            karlssonsJam, karlssonsBestDonuts, karlssonsJustDonuts, littleBrotherDogStuff
        )) {
            val searchResult = SearchQuery(::OrderDocSource)
                .aggs(
                    "statuses" to TermsAgg(
                        OrderDoc.status
                    ),
                )
                .size(0)
                .search(index)

            searchResult.totalHits shouldBe 4
            searchResult.maxScore.shouldBeNull()
            searchResult.hits.size shouldBe 0

            val statusesAgg = searchResult.agg<TermsAggResult<OrderStatus>>("statuses")
            statusesAgg.buckets.size shouldBe 2
            statusesAgg.buckets[0].key shouldBe OrderStatus.NEW
            statusesAgg.buckets[0].docCount shouldBe 3
            statusesAgg.buckets[1].key shouldBe OrderStatus.ACCEPTED
            statusesAgg.buckets[1].docCount shouldBe 1
        }
    }

    @Test
    fun topHitsAgg() = runTestWithSerdes {
        withFixtures(OrderDoc, listOf(
            karlssonsJam, karlssonsBestDonuts, karlssonsJustDonuts, littleBrotherDogStuff
        )) {
            val searchResult = SearchQuery(::OrderDocSource)
                .aggs(
                    "statuses" to TermsAgg(
                        OrderDoc.status,
                        aggs = mapOf(
                            "top_orders" to TopHitsAgg(
                                docvalueFields = listOf(OrderDoc.dateCreated),
                            )
                        )
                    ),
                )
                .size(0)
                .search(index)

            val statusesAgg = searchResult.agg<TermsAggResult<OrderStatus>>("statuses")
            statusesAgg.buckets.size shouldBe 2
            statusesAgg.buckets[0].key shouldBe OrderStatus.NEW
            statusesAgg.buckets[0].docCount shouldBe 3
            statusesAgg.buckets[0].agg<TopHitsAggResult<OrderDocSource>>("top_orders").let { topOrders ->
                topOrders.totalHits shouldBe 3
                topOrders.maxScore shouldBe 1.0F
                topOrders.hits[0].id shouldBe "101"
                topOrders.hits[0].source shouldBe karlssonsJam.doc
                topOrders.hits[0].fields[OrderDoc.dateCreated] shouldBe listOf(
                    LocalDateTime(2019, 4, 30, 12, 29, 35).toInstant(TimeZone.UTC)
                )
                topOrders.hits[1].id shouldBe "102"
                topOrders.hits[1].source shouldBe karlssonsBestDonuts.doc
                topOrders.hits[1].fields[OrderDoc.dateCreated] shouldBe listOf(
                    LocalDateTime(2020, 12, 23, 8, 47, 8).toInstant(TimeZone.UTC)
                )
                topOrders.hits[2].id shouldBe "105"
                topOrders.hits[2].source shouldBe littleBrotherDogStuff.doc
                topOrders.hits[2].fields[OrderDoc.dateCreated] shouldBe listOf(
                    LocalDateTime(2021, 10, 9, 15, 31, 45).toInstant(TimeZone.UTC)
                )
            }
            statusesAgg.buckets[1].key shouldBe OrderStatus.ACCEPTED
            statusesAgg.buckets[1].docCount shouldBe 1
            statusesAgg.buckets[1].agg<TopHitsAggResult<OrderDocSource>>("top_orders").let { topOrders ->
                topOrders.totalHits shouldBe 1
                topOrders.maxScore shouldBe 1.0F
                topOrders.hits[0].id shouldBe "103"
                topOrders.hits[0].source shouldBe karlssonsJustDonuts.doc
                topOrders.hits[0].fields[OrderDoc.dateCreated] shouldBe listOf(
                    LocalDateTime(2020, 12, 31, 23, 59, 59).toInstant(TimeZone.UTC)
                )
            }
        }
    }

    @Test
    fun agg_dateHistogram() = runTestWithSerdes {
        withFixtures(OrderDoc, listOf(
            karlssonsJam, karlssonsBestDonuts, karlssonsJustDonuts, littleBrotherDogStuff
        )) {
            val searchResult = SearchQuery(::OrderDocSource)
                .aggs(
                    "orders_by_year" to DateHistogramAgg(
                        OrderDoc.dateCreated,
                        interval = DateHistogramAgg.Interval.Calendar(CalendarInterval.YEAR),
                    ),
                )
                .size(0)
                .search(index)

            val ordersByYear = searchResult.agg<DateHistogramAggResult<Instant>>("orders_by_year")
            ordersByYear.buckets.shouldHaveSize(3)
            ordersByYear.buckets[0].key shouldBe 1546300800000L
            ordersByYear.buckets[0].keyAsString shouldBe "2019-01-01T00:00:00.000Z"
            ordersByYear.buckets[0].keyAsDatetime shouldBe LocalDate(2019, 1, 1).atStartOfDayIn(TimeZone.UTC)
            ordersByYear.buckets[0].docCount shouldBe 1
            ordersByYear.buckets[1].key shouldBe 1577836800000L
            ordersByYear.buckets[1].keyAsString shouldBe "2020-01-01T00:00:00.000Z"
            ordersByYear.buckets[1].keyAsDatetime shouldBe LocalDate(2020, 1, 1).atStartOfDayIn(TimeZone.UTC)
            ordersByYear.buckets[1].docCount shouldBe 2
            ordersByYear.buckets[2].key shouldBe 1609459200000L
            ordersByYear.buckets[2].keyAsString shouldBe "2021-01-01T00:00:00.000Z"
            ordersByYear.buckets[2].keyAsDatetime shouldBe LocalDate(2021, 1, 1).atStartOfDayIn(TimeZone.UTC)
            ordersByYear.buckets[2].docCount shouldBe 1
        }
    }

    @Test
    fun aggNested() = runTestWithSerdes {
        withFixtures(OrderDoc, listOf(
            karlssonsJam, karlssonsBestDonuts, karlssonsJustDonuts, littleBrotherDogStuff
        )) {
            val searchResult = SearchQuery(::OrderDocSource)
                .aggs(
                    "cart_items" to NestedAgg(
                        OrderDoc.items,
                        aggs = mapOf(
                            "item_price_hist" to HistogramAgg(
                                OrderDoc.items.productPrice,
                                interval = 1.0F,
                                minDocCount = 1,
                            )
                        )
                    )
                )
                .size(0)
                .search(index)

            searchResult.totalHits shouldBe 4
            searchResult.maxScore.shouldBeNull()
            searchResult.hits.size shouldBe 0

            val cartItemsAgg = searchResult.agg<SingleBucketAggResult>("cart_items")
            cartItemsAgg.docCount shouldBe 6
            val priceHistAgg = cartItemsAgg.agg<HistogramAggResult>("item_price_hist")
            priceHistAgg.buckets.size shouldBe 4
            priceHistAgg.buckets[0].key shouldBe 0.0
            priceHistAgg.buckets[0].docCount shouldBe 3
            priceHistAgg.buckets[1].key shouldBe 1.0
            priceHistAgg.buckets[1].docCount shouldBe 1
            priceHistAgg.buckets[2].key shouldBe 5.0
            priceHistAgg.buckets[2].docCount shouldBe 1
            priceHistAgg.buckets[3].key shouldBe 10.0
            priceHistAgg.buckets[3].docCount shouldBe 1
        }
    }

    @Test
    fun runtimeMappings() = runTestWithSerdes {
        withFixtures(
            OrderDoc,
            listOf(karlssonsJam, karlssonsBestDonuts, karlssonsJustDonuts, karlssonsJustAnotherDonuts)
        ) {
            val version = cluster.getVersion()
            if (version is Version.Opensearch && version < Version.Opensearch(2, 15, 0)) {
                return@withFixtures
            }
            if (version is Version.Elasticsearch && version < Version.Elasticsearch(7, 11, 0)) {
                return@withFixtures
            }

            val statusStrField = OrderDoc.runtimeField(
                "status_str",
                KeywordType,
                Script.Source("emit(doc['status'].value.toString())")
            )
            val dayOfWeekField = OrderDoc.runtimeField(
                "day_of_week",
                KeywordType,
                Script.Source(
                    """
                    emit(
                        doc[params.timestampField].value
                            .dayOfWeekEnum
                            .getDisplayName(TextStyle.FULL, Locale.ROOT)
                    )""".trimIndent(),
                    params = Params(
                        "timestampField" to OrderDoc.dateCreated
                    )
                )
            )
            val searchResult = SearchQuery()
                .runtimeMappings(dayOfWeekField, statusStrField)
                .aggs("days_of_week" to TermsAgg(dayOfWeekField))
                .fields(dayOfWeekField, statusStrField)
                .sort(dayOfWeekField)
                .search(index)

            searchResult.hits.size shouldBe 4
            if (version is Version.Opensearch) {
                // Opensearch does not support sorting for derived (runtime) fields
                val expectedDaysOfWeek = if (version >= Version.Opensearch(3, 0, 0)) {
                    setOf("Thu", "Tue", "Wed")
                } else {
                    setOf("Thursday", "Tuesday", "Wednesday")
                }
                searchResult.hits
                    .flatMap { hit -> hit.fields[dayOfWeekField] }
                    .toSet() shouldBe expectedDaysOfWeek
                searchResult.hits.flatMap(SearchHit<*>::sort) shouldBe listOf(
                    null, null, null, null
                )
            } else {
                searchResult.hits.flatMap { hit -> hit.fields[dayOfWeekField] } shouldBe listOf(
                    "Thursday", "Thursday", "Tuesday", "Wednesday"
                )
                searchResult.hits.flatMap(SearchHit<*>::sort) shouldBe listOf(
                    "Thursday", "Thursday", "Tuesday", "Wednesday"
                )
                searchResult.hits.flatMap { hit -> hit.fields[statusStrField] } shouldBe listOf(
                    "1", "1", "0", "0"
                )
            }
            val daysOfWeekAgg = searchResult.agg<TermsAggResult<String>>("days_of_week")
            daysOfWeekAgg.buckets.size shouldBe 3
            if (version is Version.Opensearch && version >= Version.Opensearch(3, 0, 0)) {
                daysOfWeekAgg.buckets[0].key shouldBe "Thu"
                daysOfWeekAgg.buckets[1].key shouldBe "Tue"
                daysOfWeekAgg.buckets[2].key shouldBe "Wed"
            } else {
                daysOfWeekAgg.buckets[0].key shouldBe "Thursday"
                daysOfWeekAgg.buckets[1].key shouldBe "Tuesday"
                daysOfWeekAgg.buckets[2].key shouldBe "Wednesday"
            }
            daysOfWeekAgg.buckets[0].docCount shouldBe 2
            daysOfWeekAgg.buckets[1].docCount shouldBe 1
            daysOfWeekAgg.buckets[2].docCount shouldBe 1
        }
    }

    @Test
    fun multiSearch() = runTestWithSerdes {
        withFixtures(
            OrderDoc,
            listOf(
                karlssonsJam, karlssonsBestDonuts, karlssonsJustDonuts, littleBrotherDogStuff
            ),
        ) {
            val newOrdersQuery = SearchQuery(::OrderDocSource)
                .filter(OrderDoc.status eq OrderStatus.NEW)
                .sort(OrderDoc.dateCreated)
            val acceptedOrdersQuery = SearchQuery()
                .filter(OrderDoc.status eq OrderStatus.ACCEPTED)
                .sort(OrderDoc.dateCreated)
            val searchResult = index.multiSearch(listOf(
                newOrdersQuery.prepareSearch(), acceptedOrdersQuery.prepareSearch()
            ))

            searchResult.responses.size shouldBe 2

            val newOrdersResult = searchResult.responses[0]
            newOrdersResult.totalHits shouldBe 3
            newOrdersResult.hits[0].source.shouldBeInstanceOf<OrderDocSource>()
            newOrdersResult.hits[0].id shouldBe "101"
            newOrdersResult.hits[1].id shouldBe "102"
            newOrdersResult.hits[2].id shouldBe "105"

            val acceptedOrdersResult = searchResult.responses[1]
            acceptedOrdersResult.totalHits shouldBe 1
            acceptedOrdersResult.hits[0].source.shouldBeInstanceOf<DynDocSource>()
            acceptedOrdersResult.hits[0].id shouldBe "103"
        }
    }

    @Test
    fun count() = runTestWithSerdes {
        withFixtures(OrderDoc, listOf(
            karlssonsJam, karlssonsBestDonuts, karlssonsJustDonuts, littleBrotherDogStuff
        )) {
            SearchQuery()
                .count(index).let { res ->
                    res.count shouldBe 4
                }

            SearchQuery()
                .filter(OrderDoc.status eq OrderStatus.NEW)
                .docvalueFields(OrderDoc.status)
                .count(index).let { res ->
                    res.count shouldBe 3
                }
        }
    }

    @Test
    fun updateByQuery() = runTestWithSerdes {
        withFixtures(OrderDoc, listOf(
            karlssonsJam, karlssonsBestDonuts, karlssonsJustDonuts, littleBrotherDogStuff
        )) {
            SearchQuery()
                .filter(OrderDoc.status eq OrderStatus.ACCEPTED)
                .count(index).let { res ->
                    res.count shouldBe 1
                }

            SearchQuery()
                .filter(OrderDoc.status eq OrderStatus.NEW)
                .update(
                    index,
                    Script.Source(
                        "ctx._source.status = params.new_status",
                        params = Params(
                            "new_status" to OrderStatus.ACCEPTED
                        )
                    ),
                    refresh = Refresh.TRUE
                ).let { res ->
                    res.updated shouldBe 3
                }

            SearchQuery()
                .filter(OrderDoc.status eq OrderStatus.NEW)
                .count(index).let { res ->
                    res.count shouldBe 0
                }

            SearchQuery()
                .filter(OrderDoc.status eq OrderStatus.ACCEPTED)
                .count(index).let { res ->
                    res.count shouldBe 4
                }
        }
    }

    @Test
    fun updateByQuery_conflict() = runTestWithSerdes() {
        withFixtures(OrderDoc, listOf(
            karlssonsJam, karlssonsBestDonuts, karlssonsJustDonuts, littleBrotherDogStuff
        )) {
            SearchQuery()
                .filter(OrderDoc.status eq OrderStatus.ACCEPTED)
                .count(index).let { res ->
                    res.count shouldBe 1
                }

            shouldThrow<ElasticsearchException.BadRequest> {
                SearchQuery()
                    .filter(OrderDoc.status eq OrderStatus.NEW)
                    .update(
                        index,
                        Script.Source(
                            "ctx._source.status = 'accepted'",
                        ),
                        refresh = Refresh.TRUE
                    )
            }
        }
    }

    @Test
    fun updateByQueryAsync() = runTestWithSerdes {
        withFixtures(OrderDoc, listOf(
            karlssonsJam, karlssonsBestDonuts, karlssonsJustDonuts, littleBrotherDogStuff
        )) {
            SearchQuery()
                .filter(OrderDoc.status eq OrderStatus.ACCEPTED)
                .count(index)
                .count shouldBe 1
            SearchQuery()
                .filter(OrderDoc.status eq OrderStatus.NEW)
                .count(index)
                .count shouldBe 3

            val asyncResult = SearchQuery()
                .updateAsync(
                    index,
                    Script.Source(
                        """
                            if (ctx._source.user.id == 2) {
                                ctx.op = "noop";
                            } else {
                                ctx._source.status = params.new_status;
                            }
                        """.trimIndent(),
                        params = Params(
                            "new_status" to OrderStatus.CANCELLED
                        )
                    ),
                    refresh = Refresh.TRUE
                )

            asyncResult.task shouldHaveMinLength 1

            val taskCheck = asyncResult.check(cluster)
            if (taskCheck.completed) {
                taskCheck.response.shouldNotBeNull()
            } else {
                taskCheck.response.shouldBeNull()
            }

            val taskResult = asyncResult.wait(cluster)
            taskResult.completed.shouldBeTrue()
            taskResult.task.action shouldBe "indices:data/write/update/byquery"
            val partialResp = taskResult.task.status
            partialResp.total shouldBe 4
            partialResp.updated shouldBe 3
            partialResp.deleted shouldBe 0
            partialResp.noops shouldBe 1
            partialResp.versionConflicts shouldBe 0
            val resp = taskResult.response
            resp.timedOut.shouldBeFalse()
            resp.total shouldBe 4
            resp.updated shouldBe 3
            resp.deleted shouldBe 0
            resp.noops shouldBe 1
            resp.versionConflicts shouldBe 0
        }
    }

    @Test
    fun deleteByQuery() = runTestWithSerdes {
        withFixtures(OrderDoc, listOf(
            karlssonsJam, karlssonsBestDonuts, karlssonsJustDonuts, littleBrotherDogStuff
        )) {
            SearchQuery()
                .filter(OrderDoc.status eq OrderStatus.NEW)
                .docvalueFields(OrderDoc.status)
                .delete(index, refresh = Refresh.TRUE).let { res ->
                    res.deleted shouldBe 3
                }

            SearchQuery()
                .count(index).let { res ->
                    res.count shouldBe 1
                }
        }
    }

    @Test
    fun deleteByQueryAsync() = runTestWithSerdes {
        withFixtures(OrderDoc, listOf(
            karlssonsJam, karlssonsBestDonuts, karlssonsJustDonuts, littleBrotherDogStuff
        )) {
            val asyncResult = SearchQuery()
                .filter(OrderDoc.status eq OrderStatus.NEW)
                .docvalueFields(OrderDoc.status)
                .deleteAsync(index, refresh = Refresh.TRUE)

            asyncResult.task shouldHaveMinLength 1

            val taskCheck = asyncResult.check(cluster)
            if (taskCheck.completed) {
                taskCheck.response.shouldNotBeNull()
            } else {
                taskCheck.response.shouldBeNull()
            }

            val taskResult = asyncResult.wait(cluster)
            taskResult.completed.shouldBeTrue()
            taskResult.task.action shouldBe "indices:data/write/delete/byquery"
            val partialResp = taskResult.task.status
            partialResp.total shouldBe 3
            partialResp.deleted shouldBe 3
            partialResp.noops shouldBe 0
            partialResp.versionConflicts shouldBe 0
            val resp = taskResult.response
            resp.timedOut.shouldBeFalse()
            resp.total shouldBe 3
            resp.deleted shouldBe 3
            resp.noops shouldBe 0
            resp.versionConflicts shouldBe 0
        }
    }
}
