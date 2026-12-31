package dev.evo.elasticmagic.bulk

import dev.evo.elasticmagic.Params
import dev.evo.elasticmagic.compile.ActionCompiler
import dev.evo.elasticmagic.compile.BaseCompilerTest
import dev.evo.elasticmagic.compile.CompilerSet
import dev.evo.elasticmagic.doc.DocSource
import dev.evo.elasticmagic.doc.Document
import dev.evo.elasticmagic.query.Script
import dev.evo.elasticmagic.serde.Serializer

import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeInstanceOf
import io.kotest.matchers.types.shouldBeSameInstanceAs

import kotlin.test.Test

class ActionsTests : BaseCompilerTest<ActionCompiler>({ features -> CompilerSet(features).actionCompiler }) {
    private object ProductDoc : Document() {
        val name by text()
        val price by float()
    }

    private class ProductDocSource : DocSource() {
        var name by ProductDoc.name
        var price by ProductDoc.price
    }

    private val doc = ProductDocSource().apply {
        name = "Lamp"
        price = 9.5F
    }
    private val docSource = mapOf("name" to "Lamp", "price" to 9.5F)

    private val upsertDoc = ProductDocSource().apply {
        name = "New lamp"
    }
    private val upsertDocSource = mapOf("name" to "New lamp")

    private val script = Script.Source(
        "ctx._source.price += params.inc",
        params = Params("inc" to 1),
    )
    private val scriptSource = mapOf(
        "source" to "ctx._source.price += params.inc",
        "params" to mapOf("inc" to 1),
    )

    private fun Serializer.ObjectCtx.toMap(): Map<String, Any?> {
        return shouldBeInstanceOf<TestSerializer.ObjectCtx>().toMap()
    }

    private fun ActionCompiler.shouldCompile(
        action: Action<*>,
        header: Map<String, Any?>,
        source: Map<String, Any?>?,
    ) {
        val compiled = compile(serializer, action)
        compiled.toList().map { it.toMap() } shouldBe listOfNotNull(header, source)
    }

    private fun checkMeta(
        meta: ActionMeta,
        id: String? = null,
        routing: String? = null,
        version: Long? = null,
        seqNo: Long? = null,
        primaryTerm: Long? = null,
    ) {
        meta.id shouldBe id
        meta.routing shouldBe routing
        meta.version shouldBe version
        meta.seqNo shouldBe seqNo
        meta.primaryTerm shouldBe primaryTerm
    }

    @Test
    fun concurrencyControl() {
        ConcurrencyControl.entries.associateWith { it.toValue() } shouldBe mapOf(
            ConcurrencyControl.VERSION to "external",
            ConcurrencyControl.VERSION_GTE to "external_gte",
            ConcurrencyControl.SEQ_NO to "seq_no",
        )
    }

    @Test
    fun actionMeta() {
        checkMeta(ActionMeta())
        checkMeta(
            ActionMeta(id = "1", routing = "r", version = 2L, seqNo = 3L, primaryTerm = 4L),
            id = "1", routing = "r", version = 2L, seqNo = 3L, primaryTerm = 4L,
        )
    }

    @Test
    fun idActionMeta() {
        checkMeta(IdActionMeta("1"), id = "1")
        checkMeta(
            IdActionMeta("1", routing = "r", version = 2L, seqNo = 3L, primaryTerm = 4L),
            id = "1", routing = "r", version = 2L, seqNo = 3L, primaryTerm = 4L,
        )
    }

    @Test
    fun withActionMeta() {
        val docAndMeta = doc.withActionMeta()
        docAndMeta.doc shouldBeSameInstanceAs doc
        checkMeta(docAndMeta.meta)

        checkMeta(
            doc.withActionMeta(routing = "r", version = 2L, seqNo = 3L, primaryTerm = 4L).meta,
            routing = "r", version = 2L, seqNo = 3L, primaryTerm = 4L,
        )
    }

    @Test
    fun withActionMeta_id() {
        val docAndMeta = doc.withActionMeta("1")
        docAndMeta.doc shouldBeSameInstanceAs doc
        checkMeta(docAndMeta.meta, id = "1")

        checkMeta(
            doc.withActionMeta("1", routing = "r", version = 2L, seqNo = 3L, primaryTerm = 4L).meta,
            id = "1", routing = "r", version = 2L, seqNo = 3L, primaryTerm = 4L,
        )
    }

    @Test
    fun index() = testWithCompiler {
        shouldCompile(
            IndexAction(ActionMeta(), doc),
            header = mapOf("index" to emptyMap<String, Any?>()),
            source = docSource,
        )
        shouldCompile(
            // The version should be ignored without a concurrency control
            IndexAction(ActionMeta(id = "1", routing = "r", version = 2L), doc),
            header = mapOf("index" to mapOf("_id" to "1", "routing" to "r")),
            source = docSource,
        )
    }

    @Test
    fun index_concurrencyControl() = testWithCompiler {
        val meta = ActionMeta(id = "1", version = 2L, seqNo = 3L, primaryTerm = 4L)
        shouldCompile(
            IndexAction(meta, doc, concurrencyControl = ConcurrencyControl.VERSION),
            header = mapOf(
                "index" to mapOf("_id" to "1", "version_type" to "external", "version" to 2L)
            ),
            source = docSource,
        )
        shouldCompile(
            IndexAction(meta, doc, concurrencyControl = ConcurrencyControl.VERSION_GTE),
            header = mapOf(
                "index" to mapOf("_id" to "1", "version_type" to "external_gte", "version" to 2L)
            ),
            source = docSource,
        )
        shouldCompile(
            IndexAction(meta, doc, concurrencyControl = ConcurrencyControl.SEQ_NO),
            header = mapOf(
                "index" to mapOf("_id" to "1", "if_seq_no" to 3L, "if_primary_term" to 4L)
            ),
            source = docSource,
        )
    }

    @Test
    fun create() = testWithCompiler {
        shouldCompile(
            CreateAction(ActionMeta(id = "1", routing = "r"), doc),
            header = mapOf("create" to mapOf("_id" to "1", "routing" to "r")),
            source = docSource,
        )
        shouldCompile(
            CreateAction(
                ActionMeta(id = "1", version = 2L),
                doc,
                concurrencyControl = ConcurrencyControl.VERSION,
            ),
            header = mapOf(
                "create" to mapOf("_id" to "1", "version_type" to "external", "version" to 2L)
            ),
            source = docSource,
        )
    }

    @Test
    fun pipeline() = testWithCompiler {
        shouldCompile(
            IndexAction(ActionMeta(id = "1"), doc, pipeline = "test"),
            header = mapOf("index" to mapOf("_id" to "1", "pipeline" to "test")),
            source = docSource,
        )
        shouldCompile(
            CreateAction(ActionMeta(id = "1"), doc, pipeline = "test"),
            header = mapOf("create" to mapOf("_id" to "1", "pipeline" to "test")),
            source = docSource,
        )
    }

    @Test
    fun delete() = testWithCompiler {
        val action = DeleteAction(IdActionMeta("1", routing = "r"))
        action.source.shouldBeNull()
        shouldCompile(
            action,
            header = mapOf("delete" to mapOf("_id" to "1", "routing" to "r")),
            source = null,
        )
        shouldCompile(
            DeleteAction(
                IdActionMeta("1", seqNo = 3L, primaryTerm = 4L),
                concurrencyControl = ConcurrencyControl.SEQ_NO,
            ),
            header = mapOf(
                "delete" to mapOf("_id" to "1", "if_seq_no" to 3L, "if_primary_term" to 4L)
            ),
            source = null,
        )
    }

    @Test
    fun update_withDoc() = testWithCompiler {
        shouldCompile(
            UpdateAction(IdActionMeta("1", routing = "r"), UpdateSource.WithDoc(doc)),
            header = mapOf("update" to mapOf("_id" to "1", "routing" to "r")),
            source = mapOf("doc" to docSource),
        )
        shouldCompile(
            UpdateAction(
                IdActionMeta("1", seqNo = 3L, primaryTerm = 4L),
                UpdateSource.WithDoc(doc, docAsUpsert = true, detectNoop = false),
                concurrencyControl = ConcurrencyControl.SEQ_NO,
            ),
            header = mapOf(
                "update" to mapOf("_id" to "1", "if_seq_no" to 3L, "if_primary_term" to 4L)
            ),
            source = mapOf(
                "doc" to docSource,
                "doc_as_upsert" to true,
                "detect_noop" to false,
            ),
        )
        shouldCompile(
            UpdateAction(IdActionMeta("1"), UpdateSource.WithDoc(doc, upsert = upsertDoc)),
            header = mapOf("update" to mapOf("_id" to "1")),
            source = mapOf(
                "doc" to docSource,
                "upsert" to upsertDocSource,
            ),
        )
    }

    @Test
    fun update_retryOnConflict() = testWithCompiler {
        shouldCompile(
            UpdateAction(IdActionMeta("1"), UpdateSource.WithDoc(doc), retryOnConflict = 3),
            header = mapOf("update" to mapOf("_id" to "1", "retry_on_conflict" to 3)),
            source = mapOf("doc" to docSource),
        )
    }

    @Test
    fun update_withScript() = testWithCompiler {
        shouldCompile(
            UpdateAction(IdActionMeta("1"), UpdateSource.WithScript<ProductDocSource>(script)),
            header = mapOf("update" to mapOf("_id" to "1")),
            source = mapOf("script" to scriptSource),
        )
        shouldCompile(
            UpdateAction(
                IdActionMeta("1"),
                UpdateSource.WithScript(script, upsert = upsertDoc, detectNoop = false),
            ),
            header = mapOf("update" to mapOf("_id" to "1")),
            source = mapOf(
                "script" to scriptSource,
                "upsert" to upsertDocSource,
                "detect_noop" to false,
            ),
        )
        shouldCompile(
            UpdateAction(
                IdActionMeta("1"),
                UpdateSource.WithScript(script, scriptedUpsert = true, upsert = upsertDoc),
            ),
            header = mapOf("update" to mapOf("_id" to "1")),
            source = mapOf(
                "script" to scriptSource,
                "scripted_upsert" to true,
                "upsert" to upsertDocSource,
            ),
        )
    }
}
