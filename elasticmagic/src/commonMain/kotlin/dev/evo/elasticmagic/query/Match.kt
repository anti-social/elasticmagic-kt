package dev.evo.elasticmagic.query

import dev.evo.elasticmagic.Params
import dev.evo.elasticmagic.ToValue
import dev.evo.elasticmagic.compile.BaseSearchQueryCompiler
import dev.evo.elasticmagic.serde.Serializer

/**
 * Represents variants for `minimum_should_match` parameter.
 *
 * @see <https://www.elastic.co/guide/en/elasticsearch/reference/current/query-dsl-minimum-should-match.html>
 */
sealed class MinimumShouldMatch : ToValue<Any> {
    @Suppress("UnnecessaryAbstractClass")
    abstract class Simple : MinimumShouldMatch()

    /**
     * A fixed number of matched clauses. Can be negative that means a number of optional clauses.
     */
    data class Count(val count: Int) : Simple() {
        override fun toValue(): Int = count
    }

    /**
     * A percentage of the total number of clauses should be necessary.
     */
    data class Percent(val percent: Int) : Simple() {
        override fun toValue(): String = "$percent%"
    }

    /**
     * A list of pairs where the first value is a positive integer. If the number of
     * matched clauses is greater than it then a specification from the second value is applied.
     */
    data class Combinations(val combinations: List<Pair<Int, Simple>>) : MinimumShouldMatch() {
        constructor(vararg combinations: Pair<Int, Simple>) : this(combinations.toList())

        override fun toValue(): String {
            return combinations.joinToString(" ") { (count, spec) ->
                "$count<${spec.toValue()}"
            }
        }
    }
}

data class Match(
    val field: FieldOperations<String>,
    val query: String,
    val boost: Float? = null,
    val analyzer: String? = null,
    val minimumShouldMatch: MinimumShouldMatch? = null,
    val params: Params? = null,
    override val queryName: String? = null,
) : QueryExpression {
    override val name = "match"

    override fun named(queryName: String) = copy(queryName = queryName)

    override fun clone() = copy()

    override fun visit(
        ctx: Serializer.ObjectCtx,
        compiler: BaseSearchQueryCompiler
    ) {
        val params = Params(
            Params(
                "boost" to boost,
                "analyzer" to analyzer,
                "minimum_should_match" to minimumShouldMatch,
                "_name" to queryName,
            ),
            params,
        )
        if (params.isEmpty()) {
            ctx.field(field.getQualifiedFieldName(), query)
        } else {
            ctx.obj(field.getQualifiedFieldName()) {
                field("query", query)
                compiler.visit(this, params)
            }
        }
    }
}

data class MatchPhrase(
    val field: FieldOperations<String>,
    val query: String,
    val slop: Int? = null,
    val boost: Float? = null,
    val analyzer: String? = null,
    val params: Params? = null,
    override val queryName: String? = null,
) : QueryExpression {
    override val name = "match_phrase"

    override fun named(queryName: String) = copy(queryName = queryName)

    override fun clone() = copy()

    override fun visit(
        ctx: Serializer.ObjectCtx,
        compiler: BaseSearchQueryCompiler
    ) {
        val params = Params(
            Params(
                "slop" to slop,
                "boost" to boost,
                "analyzer" to analyzer,
                "_name" to queryName,
            ),
            params,
        )
        if (params.isEmpty()) {
            ctx.field(field.getQualifiedFieldName(), query)
        } else {
            ctx.obj(field.getQualifiedFieldName()) {
                field("query", query)
                compiler.visit(this, params)
            }
        }
    }
}

/**
 * Returns documents that contain the words of a @param[query] in the same order.
 * The last word is treated as a prefix.
 *
 * @param slop a maximum number of positions allowed between matching words.
 * @param maxExpansions a maximum number of terms the last word can be expanded to.
 *
 * @see <https://www.elastic.co/guide/en/elasticsearch/reference/7.15/query-dsl-match-query-phrase-prefix.html>
 */
data class MatchPhrasePrefix(
    val field: FieldOperations<String>,
    val query: String,
    val slop: Int? = null,
    val maxExpansions: Int? = null,
    val boost: Float? = null,
    val analyzer: String? = null,
    val params: Params? = null,
    override val queryName: String? = null,
) : QueryExpression {
    override val name = "match_phrase_prefix"

    override fun named(queryName: String) = copy(queryName = queryName)

    override fun clone() = copy()

    override fun visit(
        ctx: Serializer.ObjectCtx,
        compiler: BaseSearchQueryCompiler
    ) {
        val params = Params(
            Params(
                "slop" to slop,
                "max_expansions" to maxExpansions,
                "boost" to boost,
                "analyzer" to analyzer,
                "_name" to queryName,
            ),
            params,
        )
        if (params.isEmpty()) {
            ctx.field(field.getQualifiedFieldName(), query)
        } else {
            ctx.obj(field.getQualifiedFieldName()) {
                field("query", query)
                compiler.visit(this, params)
            }
        }
    }
}

abstract class MatchAllQuery : QueryExpression {
    abstract val boost: Float?
    abstract val params: Params?

    override val name = "match_all"

    override fun named(queryName: String) = MatchAll(boost = boost, params = params, queryName = queryName)

    override fun clone() = this

    override fun visit(
        ctx: Serializer.ObjectCtx,
        compiler: BaseSearchQueryCompiler
    ) {
        val params = Params(
            Params(
                "boost" to boost,
                "_name" to queryName,
            ),
            params,
        )
        if (params.isNotEmpty()) {
            compiler.visit(ctx, params)
        }
    }
}

data class MatchAll(
    override val boost: Float? = null,
    override val params: Params? = null,
    override val queryName: String? = null,
) : MatchAllQuery() {

    // For backward compatibility at source code level.
    // Previously match all query was defined as:
    // object MatchAll : QueryExpression { ... }
    companion object : MatchAllQuery() {
        override val boost = null
        override val params = null
        override val queryName = null
    }
}


/**
 * Represents a multi match query that allows to search in several fields at once.
 *
 * @see <https://www.elastic.co/guide/en/elasticsearch/reference/current/query-dsl-multi-match-query.html>
 */
data class MultiMatch(
    val query: String,
    val fields: List<BoostedField>,
    val type: Type? = null,
    val boost: Float? = null,
    val params: Params? = null,
    override val queryName: String? = null,
) : QueryExpression {
    override val name = "multi_match"

    enum class Type : ToValue<String> {
        BEST_FIELDS, MOST_FIELDS, CROSS_FIELDS, PHRASE, PHRASE_PREFIX;

        override fun toValue() = name.lowercase()
    }

    override fun named(queryName: String) = copy(queryName = queryName)

    override fun clone() = copy()

    override fun visit(
        ctx: Serializer.ObjectCtx,
        compiler: BaseSearchQueryCompiler
    ) {
        ctx.field("query", query)
        ctx.array("fields") {
            compiler.visit(this, fields.map(BoostedField::toValue))
        }
        ctx.fieldIfNotNull("type", type?.toValue())
        ctx.fieldIfNotNull("boost", boost)
        ctx.fieldIfNotNull("_name", queryName)
        if (!params.isNullOrEmpty()) {
            compiler.visit(ctx, params)
        }
    }
}
