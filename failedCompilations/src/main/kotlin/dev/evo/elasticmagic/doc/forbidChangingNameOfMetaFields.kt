// EXPECTED_ERROR: Type of 'source' is not a subtype of overridden property
package dev.evo.elasticmagic.doc

import dev.evo.elasticmagic.types.KeywordType

val userDoc = object : Document() {
    override val meta = object : MetaFields() {
        override val source by MetaField("source", KeywordType, emptyMap())
    }
}
