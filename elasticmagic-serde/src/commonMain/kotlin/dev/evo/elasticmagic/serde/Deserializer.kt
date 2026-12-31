package dev.evo.elasticmagic.serde

class DeserializationException(message: String, cause: Exception? = null) : Exception(message, cause)

interface Deserializer {
    companion object {
        fun err(message: String): Nothing {
            throw DeserializationException(message)
        }
    }

    interface ObjectCtx {
        fun iterator(): ObjectIterator
        fun anyOrNull(name: String): Any?
        fun any(name: String): Any {
            return anyOrNull(name) ?: throw DeserializationException("no such key: [$name]")
        }
        fun intOrNull(name: String): Int?
        fun int(name: String): Int {
            return intOrNull(name) ?: throw DeserializationException("not an integer: [$name]")
        }
        fun longOrNull(name: String): Long?
        fun long(name: String): Long {
            return longOrNull(name) ?: throw DeserializationException("not a long: [$name]")
        }
        fun floatOrNull(name: String): Float?
        fun float(name: String): Float {
            return floatOrNull(name) ?: throw DeserializationException("not a float: [$name]")
        }
        fun doubleOrNull(name: String): Double?
        fun double(name: String): Double {
            return doubleOrNull(name) ?: throw DeserializationException("not a double: [$name]")
        }
        fun booleanOrNull(name: String): Boolean?
        fun boolean(name: String): Boolean {
            return booleanOrNull(name) ?: throw DeserializationException("not a boolean: [$name]")
        }
        fun stringOrNull(name: String): String?
        fun string(name: String): String {
            return stringOrNull(name) ?: throw DeserializationException("not a string: [$name]")
        }
        fun objOrNull(name: String): ObjectCtx?
        fun obj(name: String): ObjectCtx {
            return objOrNull(name) ?: throw DeserializationException("not an object: [$name]")
        }
        fun arrayOrNull(name: String): ArrayCtx?
        fun array(name: String): ArrayCtx {
            return arrayOrNull(name) ?: throw DeserializationException("not an array: [$name]")
        }
    }

    interface ObjectIterator {
        fun hasNext(): Boolean
        fun key(): String
        fun anyOrNull(): Any?
        fun any(): Any {
            return anyOrNull() ?: throw DeserializationException("null is not expected")
        }
        fun intOrNull(): Int?
        fun int(): Int {
            return intOrNull() ?: throw DeserializationException("not an integer")
        }
        fun longOrNull(): Long?
        fun long(): Long {
            return longOrNull() ?: throw DeserializationException("not a long")
        }
        fun floatOrNull(): Float?
        fun float(): Float {
            return floatOrNull() ?: throw DeserializationException("not a float")
        }
        fun doubleOrNull(): Double?
        fun double(): Double {
            return doubleOrNull() ?: throw DeserializationException("not a double")
        }
        fun booleanOrNull(): Boolean?
        fun boolean(): Boolean {
            return booleanOrNull() ?: throw DeserializationException("not a boolean")
        }
        fun stringOrNull(): String?
        fun string(): String {
            return stringOrNull() ?: throw DeserializationException("not a string")
        }
        fun objOrNull(): ObjectCtx?
        fun obj(): ObjectCtx {
            return objOrNull() ?: throw DeserializationException("not an object")
        }
        fun arrayOrNull(): ArrayCtx?
        fun array(): ArrayCtx {
            return arrayOrNull() ?: throw DeserializationException("not an array")
        }
    }

    interface ArrayCtx {
        fun iterator(): ArrayIterator
    }

    interface ArrayIterator {
        fun hasNext(): Boolean
        fun anyOrNull(): Any?
        fun any(): Any {
            return anyOrNull() ?: throw DeserializationException("missing value")
        }
        fun intOrNull(): Int?
        fun int(): Int {
            return intOrNull() ?: throw DeserializationException("not an integer")
        }
        fun longOrNull(): Long?
        fun long(): Long {
            return longOrNull() ?: throw DeserializationException("not a long")
        }
        fun floatOrNull(): Float?
        fun float(): Float {
            return floatOrNull() ?: throw DeserializationException("not a float")
        }
        fun doubleOrNull(): Double?
        fun double(): Double {
            return doubleOrNull() ?: throw DeserializationException("not a double")
        }
        fun booleanOrNull(): Boolean?
        fun boolean(): Boolean {
            return booleanOrNull() ?: throw DeserializationException("not a boolean")
        }
        fun stringOrNull(): String?
        fun string(): String {
            return stringOrNull() ?: throw DeserializationException("not a string")
        }
        fun objOrNull(): ObjectCtx?
        fun obj(): ObjectCtx {
            return objOrNull() ?: throw DeserializationException("not an object")
        }
        fun arrayOrNull(): ArrayCtx?
        fun array(): ArrayCtx {
            return arrayOrNull() ?: throw DeserializationException("not an array")
        }
    }

    fun objFromStringOrNull(data: String): ObjectCtx?
    fun objFromString(data: String): ObjectCtx {
        return objFromStringOrNull(data) ?: throw DeserializationException("not an object")
    }
}

inline fun Deserializer.ObjectCtx.forEach(block: (String, Any) -> Unit) {
    val iter = iterator()
    while (iter.hasNext()) {
        block(iter.key(), iter.any())
    }
}

inline fun Deserializer.ObjectCtx.forEachObj(block: (String, Deserializer.ObjectCtx) -> Unit) {
    val iter = iterator()
    while (iter.hasNext()) {
        block(iter.key(), iter.obj())
    }
}

inline fun Deserializer.ObjectCtx.forEachArray(block: (String, Deserializer.ArrayCtx) -> Unit) {
    val iter = iterator()
    while (iter.hasNext()) {
        block(iter.key(), iter.array())
    }
}

fun Deserializer.ObjectCtx.toMap(): Map<String, Any?> {
    val iter = iterator()
    val map = mutableMapOf<String, Any?>()
    while (iter.hasNext()) {
        val value = when (val v = iter.anyOrNull()) {
            is Deserializer.ObjectCtx -> v.toMap()
            is Deserializer.ArrayCtx -> v.toList()
            else -> v
        }
        map[iter.key()] = value
    }
    return map
}

inline fun Deserializer.ArrayCtx.forEach(block: (Any?) -> Unit) {
    val iter = iterator()
    while (iter.hasNext()) {
        block(iter.anyOrNull())
    }
}

inline fun Deserializer.ArrayCtx.forEachObj(block: (Deserializer.ObjectCtx) -> Unit) {
    val iter = iterator()
    while (iter.hasNext()) {
        block(iter.obj())
    }
}

fun Deserializer.ArrayCtx.toList(): List<Any?> {
    val list = mutableListOf<Any?>()
    val iter = iterator()
    while (iter.hasNext()) {
        val value = when (val v = iter.anyOrNull()) {
            is Deserializer.ObjectCtx -> v.toMap()
            is Deserializer.ArrayCtx -> v.toList()
            else -> v
        }
        list.add(value)
    }
    return list
}
