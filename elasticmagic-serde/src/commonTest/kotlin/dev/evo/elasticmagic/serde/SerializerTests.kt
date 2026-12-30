package dev.evo.elasticmagic.serde

import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldStartWith

import kotlin.test.Test

class SerializerTests {
    private object TestSerializer : StdSerializer(::ObjectCtx, ::ArrayCtx) {
        class ObjectCtx : StdSerializer.ObjectCtx(LinkedHashMap()) {
            override fun serialize() = map.toString()
        }

        class ArrayCtx : StdSerializer.ArrayCtx(ArrayList()) {
            override fun serialize() = array.toString()
        }
    }

    private fun obj(block: Serializer.ObjectCtx.() -> Unit): Map<String, Any?> {
        return (TestSerializer.obj(block) as TestSerializer.ObjectCtx).build()
    }

    private fun array(block: Serializer.ArrayCtx.() -> Unit): List<Any?> {
        return (TestSerializer.array(block) as TestSerializer.ArrayCtx).build()
    }

    // Values are upcasted to choose an overload that accepts any value
    private val anyValues = listOf<Any?>(1, 2L, 1.5F, 2.5, true, "test", null)

    @Test
    fun obj_anyField() {
        obj {
            anyValues.forEachIndexed { ix, value -> field("$ix", value) }
        } shouldBe mapOf(
            "0" to 1, "1" to 2L, "2" to 1.5F, "3" to 2.5, "4" to true, "5" to "test", "6" to null
        )
    }

    @Test
    fun obj_unsupportedFieldType() {
        val value: Any = listOf(1)
        shouldThrow<IllegalStateException> {
            obj { field("test", value) }
        }.message.shouldNotBeNull() shouldStartWith "Unsupported value type: "

        val number: Number = 1.toShort()
        // There is a single number type on JS
        if (platform != Platform.JS) {
            shouldThrow<IllegalStateException> {
                obj { fieldIfNotNull("test", number) }
            }.message.shouldNotBeNull() shouldStartWith "Unsupported value type: "
        }
    }

    @Test
    fun obj_fieldIfNotNull() {
        val number: Number = 1
        val long: Long = 2L
        val float: Float = 1.5F
        val double: Double = 2.5
        val boolean: Boolean = false
        val string: String = ""
        val any: Any = "any"
        obj {
            fieldIfNotNull("number", number)
            fieldIfNotNull("long", long)
            fieldIfNotNull("float", float)
            fieldIfNotNull("double", double)
            fieldIfNotNull("boolean", boolean)
            fieldIfNotNull("string", string)
            fieldIfNotNull("any", any)
        } shouldBe mapOf(
            "number" to 1,
            "long" to 2L,
            "float" to 1.5F,
            "double" to 2.5,
            "boolean" to false,
            "string" to "",
            "any" to "any",
        )
    }

    @Test
    fun obj_fieldIfNotNull_skipsNulls() {
        obj {
            fieldIfNotNull("number", null as Number?)
            fieldIfNotNull("long", null as Long?)
            fieldIfNotNull("float", null as Float?)
            fieldIfNotNull("double", null as Double?)
            fieldIfNotNull("boolean", null as Boolean?)
            fieldIfNotNull("string", null as String?)
            fieldIfNotNull("any", null as Any?)
        } shouldBe emptyMap()
    }

    @Test
    fun obj_array() {
        obj {
            array("values", anyValues)
            array("empty", emptyList())
            arrayIfNotNull("not_null", listOf(1, null))
            arrayIfNotNull("null", null)
        } shouldBe mapOf(
            "values" to listOf(1, 2L, 1.5F, 2.5, true, "test", null),
            "empty" to emptyList<Any?>(),
            "not_null" to listOf(1, null),
        )
    }

    @Test
    fun array_anyValue() {
        array {
            anyValues.forEach { value -> value(value) }
        } shouldBe listOf(1, 2L, 1.5F, 2.5, true, "test", null)
    }

    @Test
    fun array_unsupportedValueType() {
        val value: Any = mapOf("test" to 1)
        shouldThrow<IllegalStateException> {
            array { value(value) }
        }.message.shouldNotBeNull() shouldStartWith "Unsupported value type: "
    }

    @Test
    fun array_valueIfNotNull() {
        val int: Int = 1
        val long: Long = 2L
        val float: Float = 1.5F
        val double: Double = 2.5
        val boolean: Boolean = false
        val string: String = ""
        val any: Any = "any"
        array {
            valueIfNotNull(int)
            valueIfNotNull(long)
            valueIfNotNull(float)
            valueIfNotNull(double)
            valueIfNotNull(boolean)
            valueIfNotNull(string)
            valueIfNotNull(any)
        } shouldBe listOf(1, 2L, 1.5F, 2.5, false, "", "any")
    }

    @Test
    fun array_valueIfNotNull_skipsNulls() {
        array {
            valueIfNotNull(null as Int?)
            valueIfNotNull(null as Long?)
            valueIfNotNull(null as Float?)
            valueIfNotNull(null as Double?)
            valueIfNotNull(null as Boolean?)
            valueIfNotNull(null as String?)
            valueIfNotNull(null as Any?)
        } shouldBe emptyList()
    }

    @Test
    fun nested() {
        obj {
            obj("obj") {
                array("array") {
                    array { value(1) }
                    obj { field("name", "test") }
                }
            }
        } shouldBe mapOf(
            "obj" to mapOf(
                "array" to listOf(listOf(1), mapOf("name" to "test"))
            )
        )
    }
}
