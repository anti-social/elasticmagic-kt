// EXPECTED_ERROR: Unresolved reference 'eq'
package dev.evo.elasticmagic.doc

private class OpinionDoc(field: BoundField<BaseDocSource, Nothing>) : SubDocument(field) {
    val stars by float()
}

private object ProductDoc : Document() {
    val opinion by obj(::OpinionDoc)
}

private fun query() {
    ProductDoc.opinion.eq(null)
}
