package dev.evo.elasticmagic.query

import dev.evo.elasticmagic.Params
import dev.evo.elasticmagic.ToValue
import dev.evo.elasticmagic.compile.BaseSearchQueryCompiler
import dev.evo.elasticmagic.serde.Serializer

/**
 * Returns documents that contains exact @param[term] in a @param[field].
 *
 * @see <https://www.elastic.co/guide/en/elasticsearch/reference/7.15/query-dsl-term-query.html>
 */
data class Term<T>(
    val field: FieldOperations<T>,
    val term: T & Any,
    val boost: Float? = null,
    override val queryName: String? = null,
) : QueryExpression {
    override val name = "term"

    override fun named(queryName: String) = copy(queryName = queryName)

    override fun clone() = copy()

    override fun visit(
        ctx: Serializer.ObjectCtx,
        compiler: BaseSearchQueryCompiler
    ) {
        if (boost != null || queryName != null) {
            ctx.obj(field.getQualifiedFieldName()) {
                field("value", field.serializeTerm(term))
                fieldIfNotNull("boost", boost)
                fieldIfNotNull("_name", queryName)
            }
        } else {
            ctx.field(field.getQualifiedFieldName(), field.serializeTerm(term))
        }
    }
}

/**
 * Returns documents that contains one or more exact @param[terms] in a @param[field].
 *
 * @see <https://www.elastic.co/guide/en/elasticsearch/reference/7.15/query-dsl-terms-query.html>
 */
data class Terms<T>(
    val field: FieldOperations<T>,
    val terms: List<T & Any>,
    val boost: Float? = null,
    override val queryName: String? = null,
) : QueryExpression {
    override val name = "terms"

    override fun named(queryName: String) = copy(queryName = queryName)

    override fun clone() = copy()

    override fun visit(
        ctx: Serializer.ObjectCtx,
        compiler: BaseSearchQueryCompiler
    ) {
        ctx.array(field.getQualifiedFieldName()) {
            for (term in terms) {
                value(field.serializeTerm(term))
            }
        }
        if (boost != null) {
            ctx.field("boost", boost)
        }
        ctx.fieldIfNotNull("_name", queryName)
    }
}

/**
 * Returns documents that contain terms starting with @param[value] in a @param[field].
 *
 * The [value] is not analyzed, so for text fields it is compared with the indexed terms as is.
 *
 * @param rewrite a method used to rewrite the query, see [Rewrite].
 * @param caseInsensitive allows ASCII case insensitive matching. Requires Elasticsearch 7.10+ or Opensearch.
 *
 * @see <https://www.elastic.co/guide/en/elasticsearch/reference/7.15/query-dsl-prefix-query.html>
 */
data class Prefix(
    val field: FieldOperations<String>,
    val value: String,
    val boost: Float? = null,
    val rewrite: Rewrite? = null,
    val caseInsensitive: Boolean? = null,
    override val queryName: String? = null,
) : QueryExpression {
    override val name = "prefix"

    override fun named(queryName: String) = copy(queryName = queryName)

    override fun clone() = copy()

    override fun visit(
        ctx: Serializer.ObjectCtx,
        compiler: BaseSearchQueryCompiler
    ) {
        val params = Params(
            "boost" to boost,
            "rewrite" to rewrite,
            "case_insensitive" to caseInsensitive,
            "_name" to queryName,
        )
        visitMultiTerm(ctx, compiler, field, value, params)
    }
}

/**
 * Returns documents that contain terms matching a wildcard pattern @param[value] in a @param[field].
 *
 * Supported wildcards are `?` that matches any single character and `*` that matches zero or more characters.
 * Avoid patterns that begin with a wildcard, they can be slow.
 *
 * @param rewrite a method used to rewrite the query, see [Rewrite].
 * @param caseInsensitive allows ASCII case insensitive matching. Requires Elasticsearch 7.10+ or Opensearch.
 *
 * @see <https://www.elastic.co/guide/en/elasticsearch/reference/7.15/query-dsl-wildcard-query.html>
 */
data class Wildcard(
    val field: FieldOperations<String>,
    val value: String,
    val boost: Float? = null,
    val rewrite: Rewrite? = null,
    val caseInsensitive: Boolean? = null,
    override val queryName: String? = null,
) : QueryExpression {
    override val name = "wildcard"

    override fun named(queryName: String) = copy(queryName = queryName)

    override fun clone() = copy()

    override fun visit(
        ctx: Serializer.ObjectCtx,
        compiler: BaseSearchQueryCompiler
    ) {
        val params = Params(
            "boost" to boost,
            "rewrite" to rewrite,
            "case_insensitive" to caseInsensitive,
            "_name" to queryName,
        )
        visitMultiTerm(ctx, compiler, field, value, params)
    }
}

/**
 * Returns documents that contain terms matching a regular expression @param[value] in a @param[field].
 *
 * The expression must match an entire term, not a part of it.
 *
 * @param rewrite a method used to rewrite the query, see [Rewrite].
 * @param caseInsensitive allows ASCII case insensitive matching. Requires Elasticsearch 7.10+ or Opensearch.
 * @param flags enables optional operators of the regular expression engine. All of them are enabled by default,
 *   an empty set disables them.
 * @param maxDeterminizedStates a maximum number of automaton states required for the query.
 *
 * @see <https://www.elastic.co/guide/en/elasticsearch/reference/7.15/query-dsl-regexp-query.html>
 */
data class Regexp(
    val field: FieldOperations<String>,
    val value: String,
    val boost: Float? = null,
    val rewrite: Rewrite? = null,
    val caseInsensitive: Boolean? = null,
    val flags: Set<Flag>? = null,
    val maxDeterminizedStates: Int? = null,
    override val queryName: String? = null,
) : QueryExpression {
    override val name = "regexp"

    /**
     * Optional operators of the regular expression engine.
     *
     * @see <https://www.elastic.co/guide/en/elasticsearch/reference/7.15/regexp-syntax.html#regexp-optional-operators>
     */
    enum class Flag : ToValue<String> {
        /**
         * Enables `~` operator that negates the shortest following pattern.
         * Opensearch 3.0 accepts the flag but does not support the operator.
         */
        COMPLEMENT,
        /** Enables `#` operator that does not match any string. */
        EMPTY,
        /** Enables `<>` operators that match a numeric range. */
        INTERVAL,
        /** Enables `&` operator that requires both of the patterns to match. */
        INTERSECTION,
        /** Enables `@` operator that matches any entire string. */
        ANYSTRING;

        override fun toValue(): String = name
    }

    override fun named(queryName: String) = copy(queryName = queryName)

    override fun clone() = copy()

    override fun visit(
        ctx: Serializer.ObjectCtx,
        compiler: BaseSearchQueryCompiler
    ) {
        val params = Params(
            "boost" to boost,
            "rewrite" to rewrite,
            "case_insensitive" to caseInsensitive,
            "flags" to flags?.let { flags ->
                // An empty string enables all the operators
                if (flags.isEmpty()) "NONE" else flags.joinToString("|", transform = Flag::toValue)
            },
            "max_determinized_states" to maxDeterminizedStates,
            "_name" to queryName,
        )
        visitMultiTerm(ctx, compiler, field, value, params)
    }
}

/**
 * Returns documents that contain terms similar to @param[value] in a @param[field].
 * Similarity is measured by an edit distance.
 *
 * The [value] is not analyzed, so for text fields it is compared with the indexed terms as is.
 *
 * @param rewrite a method used to rewrite the query, see [Rewrite].
 * @param fuzziness a maximum edit distance, see [Fuzziness]. By default, it depends on a length of the value.
 * @param maxExpansions a maximum number of terms the query can match.
 * @param prefixLength a number of leading characters that must match exactly.
 * @param transpositions whether a swap of two adjacent characters is a single edit.
 *   Enabled by default except for Elasticsearch 6.x.
 *
 * @see <https://www.elastic.co/guide/en/elasticsearch/reference/7.15/query-dsl-fuzzy-query.html>
 */
data class Fuzzy(
    val field: FieldOperations<String>,
    val value: String,
    val boost: Float? = null,
    val rewrite: Rewrite? = null,
    val fuzziness: Fuzziness? = null,
    val maxExpansions: Int? = null,
    val prefixLength: Int? = null,
    val transpositions: Boolean? = null,
    override val queryName: String? = null,
) : QueryExpression {
    override val name = "fuzzy"

    override fun named(queryName: String) = copy(queryName = queryName)

    override fun clone() = copy()

    override fun visit(
        ctx: Serializer.ObjectCtx,
        compiler: BaseSearchQueryCompiler
    ) {
        val params = Params(
            "boost" to boost,
            "rewrite" to rewrite,
            "fuzziness" to fuzziness,
            "max_expansions" to maxExpansions,
            "prefix_length" to prefixLength,
            "transpositions" to transpositions,
            "_name" to queryName,
        )
        visitMultiTerm(ctx, compiler, field, value, params)
    }
}

private fun visitMultiTerm(
    ctx: Serializer.ObjectCtx,
    compiler: BaseSearchQueryCompiler,
    field: FieldOperations<String>,
    value: String,
    params: Params,
) {
    if (params.isEmpty()) {
        ctx.field(field.getQualifiedFieldName(), value)
    } else {
        ctx.obj(field.getQualifiedFieldName()) {
            field("value", value)
            compiler.visit(this, params)
        }
    }
}

/**
 * Returns documents which ID is in @param[values].
 *
 * @see <https://www.elastic.co/guide/en/elasticsearch/reference/7.15/query-dsl-ids-query.html>
 */
data class Ids(
    val values: List<String>,
    val boost: Float? = null,
    override val queryName: String? = null,
) : QueryExpression {
    override val name = "ids"

    override fun named(queryName: String) = copy(queryName = queryName)

    override fun clone() = copy()

    override fun visit(ctx: Serializer.ObjectCtx, compiler: BaseSearchQueryCompiler) {
        ctx.array("values") {
            compiler.visit(this, values)
        }
        ctx.fieldIfNotNull("boost", boost)
        ctx.fieldIfNotNull("_name", queryName)
    }
}

/**
 * Returns documents which have a value for a @param[field].
 *
 * @see <https://www.elastic.co/guide/en/elasticsearch/reference/7.15/query-dsl-exists-query.html>
 */
data class Exists(
    val field: FieldRef,
    val boost: Float? = null,
    override val queryName: String? = null,
) : QueryExpression {
    override val name = "exists"

    override fun named(queryName: String) = copy(queryName = queryName)

    override fun clone() = copy()

    override fun visit(
        ctx: Serializer.ObjectCtx,
        compiler: BaseSearchQueryCompiler,
    ) {
        ctx.field("field", field.getQualifiedFieldName())
        ctx.fieldIfNotNull("boost", boost)
        ctx.fieldIfNotNull("_name", queryName)
    }
}
/**
 * Returns documents that contain @param[field] values within a range specified by
 * parameters: @param[gt], @param[gte], @param[lt], @param[lte].
 *
 * @see <https://www.elastic.co/guide/en/elasticsearch/reference/7.15/query-dsl-range-query.html>
 */

data class Range<T>(
    val field: FieldOperations<T>,
    val gt: T? = null,
    val gte: T? = null,
    val lt: T? = null,
    val lte: T? = null,
    val relation: Relation? = null,
    val boost: Float? = null,
    override val queryName: String? = null,
) : QueryExpression {
    override val name = "range"

    enum class Relation : ToValue<String> {
        INTERSECTS, CONTAINS, WITHIN;

        override fun toValue(): String = name
    }

    override fun named(queryName: String) = copy(queryName = queryName)

    override fun clone() = copy()

    override fun visit(
        ctx: Serializer.ObjectCtx,
        compiler: BaseSearchQueryCompiler
    ) {
        ctx.obj(field.getQualifiedFieldName()) {
            if (gt != null) {
                field("gt", field.serializeTerm(gt))
            }
            if (gte != null) {
                field("gte", field.serializeTerm(gte))
            }
            if (lt != null) {
                field("lt", field.serializeTerm(lt))
            }
            if (lte != null) {
                field("lte", field.serializeTerm(lte))
            }
            fieldIfNotNull("relation", relation?.toValue())
            fieldIfNotNull("boost", boost)
            fieldIfNotNull("_name", queryName)
        }
    }
}
