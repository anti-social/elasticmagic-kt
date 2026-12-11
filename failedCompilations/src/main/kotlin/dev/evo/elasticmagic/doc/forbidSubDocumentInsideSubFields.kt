// EXPECTED_ERROR: cannot serve as a delegate
package dev.evo.elasticmagic.doc

class OpinionDoc(field: BoundField<BaseDocSource, Nothing>) : SubDocument(field) {
    val stars by float()
}

class NameFields(field: BoundField<String, String>) : SubFields<String>(field) {
    val opinion by ProductDoc.obj(::OpinionDoc)
}

object ProductDoc : Document()
