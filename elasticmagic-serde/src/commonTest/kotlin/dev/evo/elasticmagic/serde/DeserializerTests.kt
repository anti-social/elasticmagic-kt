package dev.evo.elasticmagic.serde

import io.kotest.assertions.throwables.shouldThrow
import io.kotest.assertions.withClue
import io.kotest.matchers.shouldBe

import kotlin.test.Test

class DeserializerTests {
    private object TestDeserializer : StdDeserializer() {
        override fun objFromStringOrNull(data: String): Deserializer.ObjectCtx? {
            return if (data == "{}") ObjectCtx(emptyMap<String, Any?>()) else null
        }
    }

    private fun obj(vararg fields: Pair<String, Any?>): Deserializer.ObjectCtx {
        return StdDeserializer.ObjectCtx(mapOf(*fields))
    }

    private fun array(vararg values: Any?): Deserializer.ArrayCtx {
        return StdDeserializer.ArrayCtx(values.toList())
    }

    /**
     * Returns an iterator that is positioned at the [value].
     */
    private fun objIterator(value: Any?): Deserializer.ObjectIterator {
        return obj("key" to value).iterator().also { it.hasNext() shouldBe true }
    }

    private fun arrayIterator(value: Any?): Deserializer.ArrayIterator {
        return array(value).iterator().also { it.hasNext() shouldBe true }
    }

    private fun shouldFail(message: String, block: () -> Unit) {
        withClue(message) {
            shouldThrow<DeserializationException>(block).message shouldBe message
        }
    }

    @Test
    fun objFromString() {
        TestDeserializer.objFromString("{}").toMap() shouldBe emptyMap()
        shouldFail("not an object") { TestDeserializer.objFromString("[]") }
    }

    @Test
    fun err() {
        shouldFail("test") { Deserializer.err("test") }
    }

    @Test
    fun obj_values() {
        val ctx = obj(
            "int" to 1,
            "long" to 2L,
            "float" to 1.5F,
            "double" to 2.5,
            "boolean" to false,
            "string" to "test",
            "obj" to mapOf("name" to "nested"),
            "array" to listOf(1, 2),
        )
        ctx.any("string") shouldBe "test"
        ctx.int("int") shouldBe 1
        ctx.long("long") shouldBe 2L
        ctx.float("float") shouldBe 1.5F
        ctx.double("double") shouldBe 2.5
        ctx.boolean("boolean") shouldBe false
        ctx.string("string") shouldBe "test"
        ctx.obj("obj").toMap() shouldBe mapOf("name" to "nested")
        ctx.array("array").toList() shouldBe listOf(1, 2)
    }

    @Test
    fun obj_wrongValues() {
        val ctx = obj("string" to "test", "int" to 1, "null" to null)
        // A null value, a missing key and a value of another type are all the errors
        shouldFail("no such key: [null]") { ctx.any("null") }
        shouldFail("no such key: [missing]") { ctx.any("missing") }
        for (name in listOf("null", "missing", "string")) {
            shouldFail("not an integer: [$name]") { ctx.int(name) }
            shouldFail("not a long: [$name]") { ctx.long(name) }
            shouldFail("not a float: [$name]") { ctx.float(name) }
            shouldFail("not a double: [$name]") { ctx.double(name) }
            shouldFail("not a boolean: [$name]") { ctx.boolean(name) }
            shouldFail("not an object: [$name]") { ctx.obj(name) }
            shouldFail("not an array: [$name]") { ctx.array(name) }
        }
        for (name in listOf("null", "missing", "int")) {
            shouldFail("not a string: [$name]") { ctx.string(name) }
        }
    }

    @Test
    fun objIterator_values() {
        objIterator("test").key() shouldBe "key"
        objIterator("test").any() shouldBe "test"
        objIterator(1).int() shouldBe 1
        objIterator(2L).long() shouldBe 2L
        objIterator(1.5F).float() shouldBe 1.5F
        objIterator(2.5).double() shouldBe 2.5
        objIterator(false).boolean() shouldBe false
        objIterator("test").string() shouldBe "test"
        objIterator(mapOf("name" to "nested")).obj().toMap() shouldBe mapOf("name" to "nested")
        objIterator(listOf(1, 2)).array().toList() shouldBe listOf(1, 2)
    }

    @Test
    fun objIterator_wrongValues() {
        shouldFail("null is not expected") { objIterator(null).any() }
        for (value in listOf(null, "test")) {
            val iter = objIterator(value)
            shouldFail("not an integer") { iter.int() }
            shouldFail("not a long") { iter.long() }
            shouldFail("not a float") { iter.float() }
            shouldFail("not a double") { iter.double() }
            shouldFail("not a boolean") { iter.boolean() }
            shouldFail("not an object") { iter.obj() }
            shouldFail("not an array") { iter.array() }
        }
        for (value in listOf(null, 1)) {
            shouldFail("not a string") { objIterator(value).string() }
        }
    }

    @Test
    fun arrayIterator_values() {
        arrayIterator("test").any() shouldBe "test"
        arrayIterator(1).int() shouldBe 1
        arrayIterator(2L).long() shouldBe 2L
        arrayIterator(1.5F).float() shouldBe 1.5F
        arrayIterator(2.5).double() shouldBe 2.5
        arrayIterator(false).boolean() shouldBe false
        arrayIterator("test").string() shouldBe "test"
        arrayIterator(mapOf("name" to "nested")).obj().toMap() shouldBe mapOf("name" to "nested")
        arrayIterator(listOf(1, 2)).array().toList() shouldBe listOf(1, 2)
    }

    @Test
    fun arrayIterator_wrongValues() {
        shouldFail("missing value") { arrayIterator(null).any() }
        for (value in listOf(null, "test")) {
            val iter = arrayIterator(value)
            shouldFail("not an integer") { iter.int() }
            shouldFail("not a long") { iter.long() }
            shouldFail("not a float") { iter.float() }
            shouldFail("not a double") { iter.double() }
            shouldFail("not a boolean") { iter.boolean() }
            shouldFail("not an object") { iter.obj() }
            shouldFail("not an array") { iter.array() }
        }
        for (value in listOf(null, 1)) {
            shouldFail("not a string") { arrayIterator(value).string() }
        }
    }

    @Test
    fun obj_forEach() {
        val fields = mutableListOf<Pair<String, Any>>()
        obj("a" to 1, "b" to "test").forEach { name, value -> fields.add(name to value) }
        fields shouldBe listOf("a" to 1, "b" to "test")

        obj().forEach { name, _ -> error("Unexpected field: $name") }
        shouldFail("null is not expected") { obj("a" to null).forEach { _, _ -> } }
    }

    @Test
    fun obj_forEachObj() {
        val fields = mutableListOf<Pair<String, Map<String, Any?>>>()
        obj("a" to mapOf("x" to 1), "b" to emptyMap<String, Any?>())
            .forEachObj { name, value -> fields.add(name to value.toMap()) }
        fields shouldBe listOf("a" to mapOf("x" to 1), "b" to emptyMap())

        shouldFail("not an object") { obj("a" to 1).forEachObj { _, _ -> } }
    }

    @Test
    fun obj_forEachArray() {
        val fields = mutableListOf<Pair<String, List<Any?>>>()
        obj("a" to listOf(1, null), "b" to emptyList<Any?>())
            .forEachArray { name, value -> fields.add(name to value.toList()) }
        fields shouldBe listOf("a" to listOf(1, null), "b" to emptyList())

        shouldFail("not an array") { obj("a" to 1).forEachArray { _, _ -> } }
    }

    @Test
    fun array_forEach() {
        val values = mutableListOf<Any?>()
        array(1, null, "test").forEach { value -> values.add(value) }
        values shouldBe listOf(1, null, "test")
    }

    @Test
    fun array_forEachObj() {
        val values = mutableListOf<Map<String, Any?>>()
        array(mapOf("x" to 1), emptyMap<String, Any?>()).forEachObj { value -> values.add(value.toMap()) }
        values shouldBe listOf(mapOf("x" to 1), emptyMap())

        shouldFail("not an object") { array(1).forEachObj { } }
    }

    @Test
    fun toMap_nested() {
        val fields = mapOf(
            "null" to null,
            "int" to 1,
            "obj" to mapOf("array" to listOf(1, null)),
            "array" to listOf(mapOf("name" to "test"), listOf("nested"), null),
        )
        obj(*fields.toList().toTypedArray()).toMap() shouldBe fields
    }

    @Test
    fun toList_nested() {
        val values = listOf(null, 1, mapOf("array" to listOf(1, null)), listOf(listOf("nested")))
        array(*values.toTypedArray()).toList() shouldBe values
    }
}
