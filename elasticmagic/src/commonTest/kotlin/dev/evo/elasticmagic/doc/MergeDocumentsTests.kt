package dev.evo.elasticmagic.doc

import dev.evo.elasticmagic.types.KeywordType
import dev.evo.elasticmagic.types.ObjectType

import io.kotest.assertions.throwables.shouldThrow
import io.kotest.assertions.withClue
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.types.shouldBeSameInstanceAs

import kotlin.test.Test

/**
 * More tests are in the [DocumentTests].
 */
class MergeDocumentsTests {
    class CountSubFields(field: BoundField<Int, Int>) : SubFields<Int>(field) {
        val sort by keyword()
    }

    class OtherCountSubFields(field: BoundField<Int, Int>) : SubFields<Int>(field) {
        val sort by keyword()
    }

    class AddressDoc(field: DocSourceField) : SubDocument(field) {
        val city by keyword()
    }

    class UserDoc(field: DocSourceField) : SubDocument(field) {
        val address by obj(::AddressDoc)
    }

    class StrictUserDoc(field: DocSourceField) : SubDocument(field, dynamic = Dynamic.STRICT)

    private fun shouldNotMerge(first: Document, second: Document, message: String) {
        withClue(message) {
            shouldThrow<IllegalArgumentException> {
                mergeDocuments(first, second)
            }.message.shouldNotBeNull() shouldContain message
        }
    }

    @Test
    fun nothingToMerge() {
        shouldThrow<IllegalArgumentException> {
            mergeDocuments()
        }.message shouldBe "Nothing to merge, document list is empty"
    }

    @Test
    fun singleDocument() {
        val doc = object : Document() {}
        mergeDocuments(doc) shouldBeSameInstanceAs doc
    }

    @Test
    fun nestedSubDocuments() {
        val doc = object : Document() {
            val user by obj(::UserDoc)
        }
        val mergedUser = mergeDocuments(doc, doc)["user"]
            .shouldNotBeNull() as SubDocumentField<*>
        mergedUser.subDocument.getFieldName() shouldBe "user"
        val mergedAddress = mergedUser.subDocument["address"].shouldNotBeNull() as SubDocumentField<*>
        mergedAddress.subDocument["city"].shouldNotBeNull().getQualifiedFieldName() shouldBe "user.address.city"
    }

    @Test
    fun subDocumentOptions() {
        val doc = object : Document() {
            val user by obj(::StrictUserDoc)
        }
        val mergedUser = mergeDocuments(doc, doc)["user"].shouldNotBeNull() as SubDocumentField<*>
        mergedUser.subDocument.options shouldBe MappingOptions(dynamic = Dynamic.STRICT)
    }

    @Test
    fun differentSubDocumentOptions() {
        shouldNotMerge(
            object : Document() {
                val user by obj(::StrictUserDoc)
            },
            object : Document() {
                val user by obj(::UserDoc)
            },
            "'user' sub documents have different mapping options"
        )
    }

    @Test
    fun missingSubDocument() {
        shouldNotMerge(
            object : Document() {
                val user by field(ObjectType<BaseDocSource>())
            },
            object : Document() {
                val user by obj(::UserDoc)
            },
            "user are differ by sub document presence"
        )
    }

    @Test
    fun differentMetaFields() {
        val doc = object : Document() {}
        val docWithTier = object : Document() {
            override val meta = object : MetaFields() {
                val tier by MetaField("_tier", KeywordType)
            }
        }
        shouldNotMerge(docWithTier, doc, "has meta field _tier but")
        shouldNotMerge(doc, docWithTier, "has meta field _tier but")
    }

    @Test
    fun sameTemplates() {
        // References to the same constructor are not equal on JS, so share them between the documents
        val subFieldsFactory = ::CountSubFields
        val subDocFactory = ::UserDoc

        class Doc : Document() {
            val simple by template(mapping = Mapping(index = false))
            val fields by template(mapping = keyword(index = false))
            val runtimeFields by template(runtime = Runtime(keyword()))
            val subFields by template(mapping = int().subFields(subFieldsFactory))
            val subDocs by template(mapping = obj(subDocFactory))
        }
        mergeDocuments(Doc(), Doc()).getAllTemplates().map { it.name } shouldBe
                listOf("simple", "fields", "runtimeFields", "subFields", "subDocs")
    }

    @Test
    fun differentTemplates_matchOptions() {
        shouldNotMerge(
            object : Document() {
                val tmpl by template(mapping = keyword(), match = "a_*")
            },
            object : Document() {
                val tmpl by template(mapping = keyword(), match = "b_*")
            },
            "'tmpl' templates have different match options"
        )
    }

    @Test
    fun differentTemplates_fieldMappings() {
        shouldNotMerge(
            object : Document() {
                val tmpl by template(mapping = keyword())
            },
            object : Document() {
                val tmpl by template(mapping = Mapping())
            },
            "'tmpl' templates have different field mappings"
        )
    }

    @Test
    fun differentTemplates_simple() {
        val doc = object : Document() {
            val tmpl by template(mapping = Mapping())
        }
        shouldNotMerge(
            doc,
            object : Document() {
                val tmpl by template(runtime = Runtime())
            },
            "'tmpl' templates have different mapping kind: RUNTIME != MAPPING"
        )
        shouldNotMerge(
            doc,
            object : Document() {
                val tmpl by template(mapping = Mapping(index = false))
            },
            "'tmpl' templates have different parameters: {index=false} != {}"
        )
    }

    @Test
    fun differentTemplates_fields() {
        val doc = object : Document() {
            val tmpl by template(mapping = keyword())
        }
        shouldNotMerge(
            doc,
            object : Document() {
                val tmpl by template(runtime = Runtime(keyword()))
            },
            "'tmpl' templates have different mapping kind: RUNTIME != MAPPING"
        )
        shouldNotMerge(
            doc,
            object : Document() {
                val tmpl by template(mapping = text())
            },
            "'tmpl' templates have different field types"
        )
        shouldNotMerge(
            doc,
            object : Document() {
                val tmpl by template(mapping = keyword(index = false))
            },
            "'tmpl' templates have different parameters: {index=false} != {}"
        )
    }

    @Test
    fun differentTemplates_subFields() {
        shouldNotMerge(
            object : Document() {
                val tmpl by template(mapping = int().subFields(::CountSubFields))
            },
            object : Document() {
                val tmpl by template(mapping = int().subFields(::OtherCountSubFields))
            },
            "'tmpl' templates have different sub-document factories"
        )
    }

    @Test
    fun differentTemplates_subDocuments() {
        shouldNotMerge(
            object : Document() {
                val tmpl by template(mapping = obj(::UserDoc))
            },
            object : Document() {
                val tmpl by template(mapping = obj(::UserDoc, enabled = false))
            },
            "'tmpl' templates have different parameters"
        )
    }
}
