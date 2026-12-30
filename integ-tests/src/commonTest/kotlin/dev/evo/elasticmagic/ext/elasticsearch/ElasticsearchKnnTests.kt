package dev.evo.elasticmagic.ext.elasticsearch

import dev.evo.elasticmagic.ElasticsearchTestBase
import dev.evo.elasticmagic.SearchHit
import dev.evo.elasticmagic.SearchQuery
import dev.evo.elasticmagic.Version
import dev.evo.elasticmagic.bulk.withActionMeta
import dev.evo.elasticmagic.doc.Document
import dev.evo.elasticmagic.doc.DocSource
import io.kotest.matchers.shouldBe
import io.kotest.matchers.nulls.shouldNotBeNull
import kotlin.test.Test
import kotlinx.coroutines.delay

object HotelDoc : Document() {
    val location by Field(
        DenseVector(dims = 2, similarity = VectorSimilarity.L2_NORM, index = true),
    )
}

class HotelDocSource : DocSource() {
    var location by HotelDoc.location.required()
}

class ElasticsearchKnnTests : ElasticsearchTestBase() {
    override val indexName = "elasticsearch-knn"

    private val docSources = listOf(
        HotelDocSource().apply {
            location = listOf(5.2F, 4.4F)
        }.withActionMeta(id = "1"),
        HotelDocSource().apply {
            location = listOf(5.2F, 3.9F)
        }.withActionMeta(id = "2"),
        HotelDocSource().apply {
            location = listOf(4.9F, 3.4F)
        }.withActionMeta(id = "3"),
        HotelDocSource().apply {
            location = listOf(4.2F, 4.6F)
        }.withActionMeta(id = "4"),
        HotelDocSource().apply {
            location = listOf(3.3F, 4.5F)
        }.withActionMeta(id = "5"),
    )

    @Test
    fun knnQuery() = runTestWithSerdes {
        val clusterVersion = cluster.getVersion()
        if (clusterVersion !is Version.Elasticsearch) {
            return@runTestWithSerdes
        }
        if (clusterVersion.major < 8) {
            return@runTestWithSerdes
        }

        withFixtures(HotelDoc, docSources) {
            index.forceMerge()
            // FIXME: It looks like forcemerge is not enough to make vector data
            // available for search. Find a right way to do that
            delay(5_000)

            val searchResult = SearchQuery(::HotelDocSource)
                .knn(
                    Knn(
                        HotelDoc.location,
                        queryVector = listOf(5F, 4F),
                        k = 3,
                        numCandidates = 10,
                    )
                )
                // Elasticsearch 9.2+ excludes vectors from a source by default
                .source(HotelDoc.location)
                .search(index)
            searchResult.totalHits shouldBe 3
            val hits = searchResult.hits
            hits.map(SearchHit<*>::id) shouldBe listOf("2", "1", "3")
            hits[0].source.shouldNotBeNull().location shouldBe listOf(5.2F, 3.9F)
            hits[1].source.shouldNotBeNull().location shouldBe listOf(5.2F, 4.4F)
            hits[2].source.shouldNotBeNull().location shouldBe listOf(4.9F, 3.4F)

            // knn query was introduced in Elasticsearch 8.12
            if (clusterVersion >= Version.Elasticsearch(8, 12, 0)) {
                SearchQuery(
                    Knn(HotelDoc.location, queryVector = listOf(5F, 4F), numCandidates = 3).named("knn")
                )
                    .search(index)
                    .matchedQueriesById().values.toSet() shouldBe setOf(setOf("knn"))
            }
        }
    }
}
