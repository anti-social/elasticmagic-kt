package dev.evo.elasticmagic.query

import dev.evo.elasticmagic.compile.BaseSearchQueryCompiler
import dev.evo.elasticmagic.serde.Serializer

data class DisMax(
    val queries: List<QueryExpression>,
    val tieBreaker: Float? = null,
    override val queryName: String? = null,
) : QueryExpression {
    override val name = "dis_max"

    override fun named(queryName: String) = copy(queryName = queryName)

    override fun clone() = copy()

    override fun children(): Iterator<QueryExpression> = iterator {
        yieldAll(queries)
    }

    override fun rewrite(newNode: QueryExpressionNode<*>): DisMax {
        replaceNodeInExpressions(queries, { it.rewrite(newNode) }) {
            return copy(queries = it)
        }
        return this
    }

    override fun reduce(): QueryExpression? {
        return when {
            // Elasticsearch rejects a dis_max query without clauses, so drop it even if it has a name
            queries.isEmpty() -> null
            queries.size == 1 && queryName == null -> queries[0]
            else -> this
        }
    }

    override fun visit(ctx: Serializer.ObjectCtx, compiler: BaseSearchQueryCompiler) {
        ctx.array("queries") {
            compiler.visit(this, queries)
        }
        ctx.fieldIfNotNull("tie_breaker", tieBreaker)
        ctx.fieldIfNotNull("_name", queryName)
    }
}
