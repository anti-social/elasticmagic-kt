package dev.evo.elasticmagic.serde

import io.kotest.matchers.shouldBe

import kotlin.test.Test

/**
 * Kotlin inlines the functions into a call site, but they are also compiled into regular methods
 * that are available from Java. Only the latter are visible for Jacoco.
 */
class DeserializerInlineTests {
    private val objCtx = Deserializer.ObjectCtx::class.java
    private val arrayCtx = Deserializer.ArrayCtx::class.java

    private fun call(name: String, ctxClass: Class<*>, ctx: Any, blockClass: Class<*>, block: Any) {
        Class.forName("dev.evo.elasticmagic.serde.DeserializerKt")
            .getMethod(name, ctxClass, blockClass)
            .invoke(null, ctx, block)
    }

    private fun callObj(name: String, value: Any?): List<Pair<String, Any?>> {
        val fields = mutableListOf<Pair<String, Any?>>()
        val block = { key: String, v: Any? -> fields.add(key to unwrap(v)); Unit }
        call(name, objCtx, StdDeserializer.ObjectCtx(mapOf("key" to value)), Function2::class.java, block)
        return fields
    }

    private fun callArray(name: String, value: Any?): List<Any?> {
        val values = mutableListOf<Any?>()
        val block = { v: Any? -> values.add(unwrap(v)); Unit }
        call(name, arrayCtx, StdDeserializer.ArrayCtx(listOf(value)), Function1::class.java, block)
        return values
    }

    private fun unwrap(v: Any?): Any? = when (v) {
        is Deserializer.ObjectCtx -> v.toMap()
        is Deserializer.ArrayCtx -> v.toList()
        else -> v
    }

    @Test
    fun obj() {
        callObj("forEach", 1) shouldBe listOf("key" to 1)
        callObj("forEachObj", mapOf("x" to 1)) shouldBe listOf("key" to mapOf("x" to 1))
        callObj("forEachArray", listOf(1)) shouldBe listOf("key" to listOf(1))
    }

    @Test
    fun array() {
        callArray("forEach", 1) shouldBe listOf(1)
        callArray("forEachObj", mapOf("x" to 1)) shouldBe listOf(mapOf("x" to 1))
    }
}
