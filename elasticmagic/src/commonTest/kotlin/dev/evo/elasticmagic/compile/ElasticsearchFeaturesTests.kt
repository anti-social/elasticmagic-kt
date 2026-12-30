package dev.evo.elasticmagic.compile

import dev.evo.elasticmagic.Version

import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.shouldBe

import kotlin.test.Test

class ElasticsearchFeaturesTests {
    @Test
    fun supportedVersions() {
        ElasticsearchFeatures(Version.Elasticsearch(7, 0, 0)) shouldBe ElasticsearchFeatures.ES_7_0
        ElasticsearchFeatures(Version.Elasticsearch(8, 7, 1)) shouldBe ElasticsearchFeatures.ES_7_0
        ElasticsearchFeatures(Version.Elasticsearch(9, 6, 0)) shouldBe ElasticsearchFeatures.ES_7_0
        ElasticsearchFeatures(Version.Opensearch(1, 3, 0)) shouldBe ElasticsearchFeatures.OS_1_0
        ElasticsearchFeatures(Version.Opensearch(3, 0, 0)) shouldBe ElasticsearchFeatures.OS_2_0
    }

    @Test
    fun unsupportedVersions() {
        shouldThrow<IllegalArgumentException> {
            ElasticsearchFeatures(Version.Elasticsearch(6, 8, 23))
        }
    }
}
