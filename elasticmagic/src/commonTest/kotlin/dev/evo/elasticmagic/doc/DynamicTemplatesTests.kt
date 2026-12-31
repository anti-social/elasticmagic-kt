package dev.evo.elasticmagic.doc

import dev.evo.elasticmagic.Params
import dev.evo.elasticmagic.types.AnyFieldType
import dev.evo.elasticmagic.types.BooleanType
import dev.evo.elasticmagic.types.DoubleType
import dev.evo.elasticmagic.types.FieldType
import dev.evo.elasticmagic.types.IntType
import dev.evo.elasticmagic.types.KeywordType
import dev.evo.elasticmagic.types.LongType
import dev.evo.elasticmagic.types.ObjectType
import dev.evo.elasticmagic.types.TextType

import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.shouldBe

import kotlin.test.Test

class DynamicTemplatesTests {
    private fun matches(options: DynamicTemplates.MatchOptions, vararg fieldPaths: String): List<Boolean> {
        return fieldPaths.map(options::matches)
    }

    @Test
    fun matchOptions_empty() {
        matches(DynamicTemplates.MatchOptions(), "id", "user.id") shouldBe listOf(true, true)
    }

    @Test
    fun matchOptions_match() {
        for (pattern in listOf(null, DynamicTemplates.MatchPattern.SIMPLE)) {
            matches(
                DynamicTemplates.MatchOptions(match = "*_id", unmatch = "tmp_*", matchPattern = pattern),
                "user_id", "user.company_id", "id", "tmp_id", "user.tmp_id"
            ) shouldBe listOf(true, true, false, false, false)
        }
    }

    @Test
    fun matchOptions_matchRegex() {
        matches(
            DynamicTemplates.MatchOptions(
                match = "attr_\\d+",
                unmatch = ".*0",
                matchPattern = DynamicTemplates.MatchPattern.REGEX
            ),
            "attr_1", "attr_x", "attr_10"
        ) shouldBe listOf(true, false, false)
    }

    @Test
    fun matchOptions_path() {
        matches(
            DynamicTemplates.MatchOptions(pathMatch = "user.*", pathUnmatch = "*.middle"),
            "user.name", "user.company.name", "name", "users", "company.name", "user.middle"
        ) shouldBe listOf(true, true, false, false, false, false)
    }

    @Test
    fun runtimeTemplates() {
        val doc = object : Document() {
            val any by template(runtime = Runtime(), match = "any_*")
            val longs by template(
                runtime = Runtime(Params("script" to "test")),
                matchMappingType = MatchMappingType.LONG,
                match = "long_*",
            )
            val anyLongs by template(
                runtime = Runtime(),
                matchMappingType = MatchMappingType.LONG,
            )
            val keywords by template(runtime = Runtime(keyword()))
        }

        doc.any.field("any_field").getFieldType() shouldBe AnyFieldType
        doc.longs.field("long_field").getFieldType() shouldBe LongType
        doc.longs.field("long_field").getMappingParams() shouldBe Params("script" to "test")
        doc.anyLongs.field("count").getFieldType() shouldBe LongType
        doc.keywords.field("name").getFieldType() shouldBe KeywordType

        shouldThrow<IllegalArgumentException> {
            doc.longs.field("count")
        }
    }

    @Test
    fun mappingTemplates_withoutMatch() {
        val doc = object : Document() {
            val any by template(mapping = Mapping())
            val counts by template(mapping = int().subFields(DocumentFieldsTests::CountSubFields))
        }
        doc.any.field("name").getFieldType() shouldBe AnyFieldType
        doc.counts.field("count").sort.getQualifiedFieldName() shouldBe "count.sort"
    }

    @Test
    fun mappingTemplate_name() {
        val doc = object : Document() {
            val ids by template(name = "all_ids", mapping = long(), match = "*_id")
        }
        doc.ids.name shouldBe "all_ids"
        doc.getTemplate("all_ids") shouldBe doc.ids
        doc.getTemplate("ids") shouldBe null
    }

    @Test
    fun mappingTemplate_withoutName() {
        val doc = object : Document() {
            val ids by DynamicTemplates.MappingTemplate(
                mapping = DynamicTemplates.DynamicField.FromField(
                    DynamicTemplates.MappingKind.MAPPING, FieldSet.Field(LongType)
                ),
                matchOptions = DynamicTemplates.MatchOptions(),
            )
        }
        doc.ids.name shouldBe "ids"
        doc.ids.field("id").getFieldType() shouldBe LongType
    }

    @Test
    fun instantiateField_withoutParams() {
        val field = DynamicTemplates.instantiateField("user.stat.count", IntType)
        field.getFieldName() shouldBe "count"
        field.getQualifiedFieldName() shouldBe "user.stat.count"
        field.getMappingParams() shouldBe Params()
        field.getParent().getFieldName() shouldBe "user.stat"
    }

    @Test
    fun matchMappingTypes() {
        val dateType = DynamicTemplates.MatchMappingType.Date(KeywordType)
        // ObjectType does not have a term type, so it does not fit without the cast
        @Suppress("UNCHECKED_CAST")
        val objectType = DynamicTemplates.MatchMappingType.Object(
            ObjectType<BaseDocSource>() as FieldType<BaseDocSource, BaseDocSource>
        )
        listOf(
            DynamicTemplates.MatchMappingType.ANY to (AnyFieldType to "*"),
            DynamicTemplates.MatchMappingType.BOOLEAN to (BooleanType to "boolean"),
            DynamicTemplates.MatchMappingType.LONG to (LongType to "long"),
            DynamicTemplates.MatchMappingType.DOUBLE to (DoubleType to "double"),
            DynamicTemplates.MatchMappingType.STRING to (TextType to "string"),
        ).forEach { (mappingType, expected) ->
            (mappingType.fieldType to mappingType.toValue()) shouldBe expected
        }
        dateType.fieldType shouldBe KeywordType
        objectType.toValue() shouldBe "object"
    }

    @Test
    fun enumsToValue() {
        DynamicTemplates.MatchPattern.entries.map { it.toValue() } shouldBe listOf("simple", "regex")
        DynamicTemplates.MappingKind.entries.map { it.toValue() } shouldBe listOf("mapping", "runtime")
    }
}
