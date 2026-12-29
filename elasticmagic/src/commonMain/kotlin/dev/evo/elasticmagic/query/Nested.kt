package dev.evo.elasticmagic.query

import dev.evo.elasticmagic.ToValue
import dev.evo.elasticmagic.compile.BaseSearchQueryCompiler
import dev.evo.elasticmagic.serde.Serializer

data class Nested(
    val path: FieldRef,
    val query: QueryExpression,
    val scoreMode: ScoreMode? = null,
    val ignoreUnmapped: Boolean? = null,
    override val queryName: String? = null,
) : QueryExpression {
    override val name = "nested"

    enum class ScoreMode : ToValue<String> {
        AVG, MAX, MIN, NONE, SUM;

        override fun toValue() = name.lowercase()
    }

    override fun named(queryName: String) = copy(queryName = queryName)

    override fun clone() = copy()

    override fun visit(ctx: Serializer.ObjectCtx, compiler: BaseSearchQueryCompiler) {
        ctx.field("path", path.getQualifiedFieldName())
        ctx.obj("query") {
            compiler.visit(this, query)
        }
        ctx.fieldIfNotNull("score_mode", scoreMode?.toValue())
        ctx.fieldIfNotNull("ignore_unmapped", ignoreUnmapped)
        ctx.fieldIfNotNull("_name", queryName)
    }
}
