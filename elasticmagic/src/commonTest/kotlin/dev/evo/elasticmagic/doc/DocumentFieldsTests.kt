package dev.evo.elasticmagic.doc

import dev.evo.elasticmagic.Params
import dev.evo.elasticmagic.query.Script
import dev.evo.elasticmagic.types.DoubleType
import dev.evo.elasticmagic.types.IntType
import dev.evo.elasticmagic.types.KeywordType
import dev.evo.elasticmagic.types.NestedType
import dev.evo.elasticmagic.types.ObjectType
import dev.evo.elasticmagic.types.ShortType

import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import io.kotest.matchers.types.shouldBeInstanceOf

import kotlin.test.Test

class DocumentFieldsTests {
    class CountSubFields(field: BoundField<Int, Int>) : SubFields<Int>(field) {
        val sort by keyword()
    }

    class UserDoc(field: DocSourceField) : SubDocument(field) {
        val name by keyword()
    }

    @Test
    fun boundField_equality() {
        fun field(name: String = "count", params: Params = Params()) =
            BoundField(name, IntType, params, RootFieldSet)

        field() shouldBe field()
        field().hashCode() shouldBe field().hashCode()

        field() shouldNotBe field(name = "id")
        field() shouldNotBe field(params = Params("index" to false))
        field() shouldNotBe BoundField("count", KeywordType, Params(), RootFieldSet)
        field().equals("count") shouldBe false
    }

    @Test
    fun rootFieldSet_emptyName() {
        RootFieldSet.getFieldName() shouldBe ""
        RootFieldSet.getQualifiedFieldName() shouldBe ""
    }

    @Test
    fun numericFields() {
        val doc = object : Document() {
            val rank by short()
            val price by double("price_uah", docValues = false, index = false, store = true)
            val weight by double()
            val age by short("user_age", docValues = false, index = false, store = true)
        }

        doc.rank.getFieldName() shouldBe "rank"
        doc.rank.getFieldType() shouldBe ShortType
        doc.rank.getMappingParams() shouldBe Params()
        doc.weight.getFieldName() shouldBe "weight"
        doc.weight.getFieldType() shouldBe DoubleType
        doc.weight.getMappingParams() shouldBe Params()

        val params = Params("doc_values" to false, "index" to false, "store" to true)
        doc.price.getFieldName() shouldBe "price_uah"
        doc.price.getMappingParams() shouldBe params
        doc.age.getFieldName() shouldBe "user_age"
        doc.age.getMappingParams() shouldBe params
    }

    enum class Status { NEW, DONE }

    @Test
    fun enumField_keepsParams() {
        val doc = object : Document() {
            val status by keyword(index = false).enum<Status>()
            val statusId by int("status_id", store = true).enum(Status::ordinal)
            val plain by keyword().enum<Status>()
        }
        doc.status.getMappingParams() shouldBe Params("index" to false)
        doc.statusId.getMappingParams() shouldBe Params("store" to true)
        doc.plain.getMappingParams() shouldBe Params()
    }

    @Test
    fun fieldWithoutParams() {
        val doc = object : Document() {
            val id by FieldSet.Field("doc_id", IntType)
        }
        doc.id.getFieldName() shouldBe "doc_id"
        doc.id.getMappingParams() shouldBe Params()
    }

    @Test
    fun joinField() {
        val doc = object : Document() {
            val relation by join(relations = mapOf("question" to listOf("answer")))
            val named by join("other_relation", relations = mapOf("order" to listOf("item")))
        }

        doc.relation.getFieldName() shouldBe "relation"
        val questionField = doc.relation.parent("question")
        questionField.getFieldType() shouldBe KeywordType
        questionField.getFieldName() shouldBe "question"
        questionField.getQualifiedFieldName() shouldBe "relation#question"

        doc.named.parent("order").getQualifiedFieldName() shouldBe "other_relation#order"

        shouldThrow<IllegalArgumentException> {
            doc.relation.parent("answer")
        }.message shouldBe "Unknown parent relation: answer, possible relations: [question]"
    }

    @Test
    fun subFields_qualifiedName() {
        val doc = object : Document() {
            val count by int().subFields(::CountSubFields)
        }
        doc["count"].shouldNotBeNull().getQualifiedFieldName() shouldBe "count"
    }

    @Test
    fun subFields_preventDoubleInitialization() {
        shouldThrow<IllegalStateException> {
            object : Document() {
                val count by int().subFields(::CountSubFields)
                val total by int().subFields { count }
            }
        }.message shouldBe "Field [total] has already been initialized as [count]"
    }

    @Test
    fun subDocuments() {
        val doc = object : Document() {
            val user by `object`(::UserDoc)
            val author by `object`("doc_author", ::UserDoc)
            val editor by obj("doc_editor", ::UserDoc, enabled = false, dynamic = Dynamic.FALSE)
            val owner by obj("doc_owner", ::UserDoc)
            val readers by nested("doc_readers", ::UserDoc)
            val writers by nested(::UserDoc, dynamic = Dynamic.STRICT)
        }

        doc.user.getFieldType().shouldBeInstanceOf<ObjectType<*>>()
        doc.user.name.getQualifiedFieldName() shouldBe "user.name"
        doc.author.name.getQualifiedFieldName() shouldBe "doc_author.name"
        doc.author.getBoundField().getMappingParams() shouldBe Params()
        doc.editor.name.getQualifiedFieldName() shouldBe "doc_editor.name"
        doc.editor.getBoundField().getMappingParams() shouldBe
                Params("enabled" to false, "dynamic" to Dynamic.FALSE)
        doc.owner.name.getQualifiedFieldName() shouldBe "doc_owner.name"
        doc.readers.getFieldType().shouldBeInstanceOf<NestedType<*>>()
        doc.readers.name.getQualifiedFieldName() shouldBe "doc_readers.name"
        doc.readers.getBoundField().getMappingParams() shouldBe Params()
        doc.writers.getBoundField().getMappingParams() shouldBe Params("dynamic" to Dynamic.STRICT)
    }

    @Test
    fun runtimeField() {
        val script = Script.Source("emit(1)")
        val doc = object : Document() {}
        val field = doc.runtimeField("rank", IntType, script)
        field.getQualifiedFieldName() shouldBe "rank"
        field.getFieldType() shouldBe IntType
        field.script shouldBe script
        // The field is not a part of the mapping
        doc["rank"] shouldBe null
    }

    @Test
    fun customMetaField() {
        class TierField : MetaFields.BaseMetaField<String, BoundField<String, String>>(
            "_tier", KeywordType,
            boundFieldFactory = { name, params, parent -> BoundField(name, KeywordType, params, parent) }
        )

        val meta = object : MetaFields() {
            val tier by TierField()
        }
        meta.tier.getFieldName() shouldBe "_tier"
        meta.tier.getMappingParams() shouldBe Params()
    }

    @Test
    fun mappingOptions() {
        object : Document(numericDetection = true) {}.options shouldBe MappingOptions(numericDetection = true)
        object : Document(dynamic = Dynamic.STRICT) {}.options shouldBe MappingOptions(dynamic = Dynamic.STRICT)
    }

    @Test
    fun dynamicToValue() {
        Dynamic.entries.map(Dynamic::toValue) shouldBe listOf(true, false, "strict", "runtime")
    }
}
