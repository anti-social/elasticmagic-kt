package dev.evo.elasticmagic.doc

import dev.evo.elasticmagic.serde.Deserializer
import dev.evo.elasticmagic.types.AnyFieldType
import dev.evo.elasticmagic.types.DynDocSourceFieldType
import dev.evo.elasticmagic.types.FieldType
import dev.evo.elasticmagic.types.JoinType
import dev.evo.elasticmagic.types.OptionalListType
import dev.evo.elasticmagic.types.RequiredListType
import dev.evo.elasticmagic.types.SourceType

import kotlin.properties.ReadWriteProperty
import kotlin.reflect.KProperty

typealias RawSource = Map<*, *>

fun emptySource(): Map<Nothing, Nothing> = emptyMap()

@Suppress("UnnecessaryAbstractClass")
abstract class BaseDocSource {
    abstract fun toSource(): Map<String, Any?>

    abstract fun fromSource(rawSource: RawSource)
}

object DocSourceFactory {
    fun byJoin(
        vararg sourceFactories: Pair<String, () -> DocSource>
    ): (Deserializer.ObjectCtx) -> DocSource {
        val sourceFactoriesMap = sourceFactories.toMap()
        val joinFieldName = sourceFactories
            .map { (_, sourceFactory) ->
                sourceFactory().getJoinFieldName()
                    ?: throw IllegalArgumentException("Missing join field")
            }
            .reduceOrNull { curJoinFieldName, joinFieldName ->
                require(curJoinFieldName == joinFieldName) {
                    "Document sources have different join fields: " +
                            "'$curJoinFieldName' and '$joinFieldName'"
                }
                curJoinFieldName
            }
        require(joinFieldName != null) {
            "Missing join field"
        }

        return { obj ->
            val sourceObj = obj.obj("_source")
            val joinName = sourceObj.objOrNull(joinFieldName)?.string("name")
                ?: sourceObj.string(joinFieldName)
            sourceFactoriesMap[joinName]?.invoke()
                ?: throw IllegalStateException("No source factory for '$joinName' type")
        }
    }
}

open class DocSource : BaseDocSource() {
    private val fieldProps: ArrayList<FieldValueProperty<*>> = arrayListOf()
    private val fieldPropsByName: HashMap<String, FieldValueProperty<*>> = hashMapOf()
    private var joinFieldProperty: FieldValueProperty<*>? = null

    fun getJoinFieldName(): String? {
        return joinFieldProperty?.name
    }

    private fun bindProperty(fieldProperty: FieldValueProperty<*>) {
        val fieldName = fieldProperty.name
        if (fieldName in fieldPropsByName) {
            throw IllegalStateException(
                "Field [$fieldName] has already been bound to this document source"
            )
        }
        fieldProps.add(fieldProperty)
        fieldPropsByName[fieldName] = fieldProperty
        if (fieldProperty.type is JoinType) {
            val joinFieldName = joinFieldProperty?.name
            if (joinFieldName != null) {
                throw IllegalStateException(
                    "Join field has already been bound to this document source as [$joinFieldName] field"
                )
            }
            joinFieldProperty = fieldProperty
        }
    }

    override fun toSource(): Map<String, Any?> {
        val source = mutableMapOf<String, Any?>()
        for (fieldProperty in fieldProps) {
            fieldProperty.checkRequired()
            if (fieldProperty.isInitialized) {
                source[fieldProperty.name] = fieldProperty.serialize()
            }
        }
        return source
    }

    override fun fromSource(rawSource: RawSource) {
        clearSource()
        for ((fieldName, rawValue) in rawSource) {
            setFieldValue(fieldName as String, rawValue)
        }
        fieldProps.forEach(FieldValueProperty<*>::checkRequired)
    }

    private fun clearSource() {
        fieldProps.map(FieldValueProperty<*>::clear)
    }

    private fun setFieldValue(name: String, value: Any?) {
        val fieldProperty = fieldPropsByName[name] ?: return
        fieldProperty.deserialize(value)
    }

    override fun equals(other: Any?): Boolean {
        if (other == null) {
            return false
        }
        if (other !is DocSource) {
            return false
        }
        if (other::class != this::class) {
            return false
        }
        for ((fieldProperty, otherFieldProperty) in fieldProps.zip(other.fieldProps)) {
            if (
                fieldProperty.isInitialized &&
                otherFieldProperty.isInitialized &&
                fieldProperty.value != otherFieldProperty.value
            ) {
                return false
            }
            if (fieldProperty.isInitialized != otherFieldProperty.isInitialized) {
                return false
            }
        }
        return true
    }

    override fun hashCode(): Int {
        var h = this::class.hashCode()
        for (p in fieldProps) {
            h = 37 * h + p.isInitialized.hashCode()
            if (p.isInitialized) {
                h = 37 * h + p.value.hashCode()
            }
        }
        return h
    }

    override fun toString(): String {
        return fieldProps
            .filter(FieldValueProperty<*>::isInitialized)
            .joinToString(
                separator = ", ", prefix = "${this::class.simpleName}(", postfix = ")"
            ) { prop ->
                "${prop.name}=${prop.value}"
            }
    }

    operator fun <V> BoundField<V & Any, *>.provideDelegate(
        thisRef: DocSource, property: KProperty<*>
    ): ReadWriteProperty<DocSource, V?> {
        return OptionalValueProperty(
            getFieldName(), getFieldType()
        )
            .also {
                thisRef.bindProperty(it)
            }
    }

    fun <V> BoundField<V & Any, *>.required(): RequiredListableValueDelegate<V> {
        return RequiredListableValueDelegate(
            getFieldName(), getFieldType()
        )
    }

    fun <V> BoundField<V, *>.list(): OptionalValueDelegate<MutableList<V?>> {
        return OptionalValueDelegate(
            getFieldName(), OptionalListType(getFieldType())
        )
    }

    fun <V> BoundField<V & Any, *>.default(defaultValue: () -> V & Any): OptionalValueDelegateWithDefault<V> {
        return OptionalValueDelegateWithDefault(
            getFieldName(), getFieldType(), defaultValue
        )
    }

    operator fun <V> SubFields<V & Any>.provideDelegate(
        thisRef: DocSource, property: KProperty<*>
    ): ReadWriteProperty<DocSource, V?> {
        return OptionalValueProperty(
            getFieldName(), getFieldType()
        )
            .also {
                thisRef.bindProperty(it)
            }
    }

    fun <V : BaseDocSource> SubDocument.source(sourceFactory: () -> V): OptionalListableValueDelegate<V> {
        val fieldType = getFieldType()
        return OptionalListableValueDelegate(
            getFieldName(), SourceType(fieldType, sourceFactory)
        )
    }

    open class OptionalValueDelegate<V>(
        protected val fieldName: String,
        protected val fieldType: FieldType<V & Any, *>,
    ) {
        operator fun provideDelegate(
            thisRef: DocSource, property: KProperty<*>
        ): ReadWriteProperty<DocSource, V?> {
            return OptionalValueProperty(fieldName, fieldType)
                .also { thisRef.bindProperty(it) }
        }

        open fun required(): RequiredValueDelegate<V> {
            return RequiredValueDelegate(fieldName, fieldType)
        }

        fun default(defaultValue: () -> V & Any): OptionalValueDelegateWithDefault<V> {
            return OptionalValueDelegateWithDefault(fieldName, fieldType, defaultValue)
        }
    }

    class OptionalValueDelegateWithDefault<V>(
        private val fieldName: String,
        private val fieldType: FieldType<V & Any, *>,
        private val defaultValue: () -> V & Any,
    ) {
        operator fun provideDelegate(
            thisRef: DocSource, property: KProperty<*>
        ): ReadWriteProperty<DocSource, V & Any> {
            return DefaultValueProperty(fieldName, fieldType, defaultValue)
                .also { thisRef.bindProperty(it) }
        }
    }


    class OptionalListableValueDelegate<V>(
        fieldName: String,
        fieldType: FieldType<V & Any, *>,
    ) : OptionalValueDelegate<V>(fieldName, fieldType) {
        override fun required(): RequiredListableValueDelegate<V> {
            return RequiredListableValueDelegate(fieldName, fieldType)
        }

        fun list(): OptionalValueDelegate<MutableList<V?>> {
            return OptionalValueDelegate(
                fieldName, OptionalListType(fieldType)
            )
        }
    }

    open class RequiredValueDelegate<V>(
        protected val fieldName: String,
        protected val fieldType: FieldType<V & Any, *>,
    ) {
        operator fun provideDelegate(
            thisRef: DocSource, property: KProperty<*>
        ): ReadWriteProperty<DocSource, V & Any> {
            return RequiredValueProperty(
                fieldName, fieldType
            )
                .also { thisRef.bindProperty(it) }
        }

    }

    class RequiredListableValueDelegate<V>(
        fieldName: String,
        fieldType: FieldType<V & Any, *>,
    ) : RequiredValueDelegate<V>(fieldName, fieldType) {
        fun list(): OptionalValueDelegate<MutableList<V & Any>> {
            return OptionalValueDelegate(
                fieldName, RequiredListType(fieldType)
            )
        }
    }

    /**
     * Container for a field value that distinguish null value from non-initialized.
     */
    private class FieldValue<V> {
        var isInitialized: Boolean = false
            private set

        private var _value: V? = null
        var value: V?
            get() = _value
            set(value) {
                isInitialized = true
                _value = value
            }

        fun clear() {
            isInitialized = false
            _value = null
        }
    }

    private sealed class FieldValueProperty<V>(
        val name: String,
        val type: FieldType<V & Any, *>,
        protected val fieldValue: FieldValue<V>,
    ) {
        abstract val isInitialized: Boolean
        abstract val value: V?

        open fun checkRequired() {}

        fun clear() = fieldValue.clear()

        abstract fun serialize(): Any?
        abstract fun deserialize(value: Any?)
    }

    private class OptionalValueProperty<V>(
        fieldName: String,
        fieldType: FieldType<V & Any, *>,
    ) :
        FieldValueProperty<V>(fieldName, fieldType, FieldValue()),
        ReadWriteProperty<DocSource, V?> {
        override val isInitialized get() = fieldValue.isInitialized

        override val value get() = fieldValue.value

        override fun serialize(): Any? {
            return fieldValue.value?.let { v ->
                type.serialize(v)
            }
        }

        override fun deserialize(value: Any?) {
            fieldValue.value = if (value != null) {
                type.deserialize(value)
            } else {
                null
            }
        }

        override fun getValue(thisRef: DocSource, property: KProperty<*>): V? = value

        override fun setValue(thisRef: DocSource, property: KProperty<*>, value: V?) {
            fieldValue.value = value
        }
    }

    private class DefaultValueProperty<V>(
        fieldName: String,
        fieldType: FieldType<V & Any, *>,
        val defaultValue: () -> V & Any,
    ) :
        FieldValueProperty<V>(fieldName, fieldType, FieldValue()),
        ReadWriteProperty<DocSource, V> {
        override val isInitialized = true

        override val value get(): V & Any {
                return when (val v = fieldValue.value) {
                    null -> {
                        defaultValue().also(fieldValue::value::set)
                    }
                    else -> v
                }
            }

        override fun serialize(): Any {
            return type.serialize(value)
        }

        override fun deserialize(value: Any?) {
            fieldValue.value = if (value != null) {
                type.deserialize(value)
            } else {
                null
            }
        }

        override fun getValue(thisRef: DocSource, property: KProperty<*>): V = value

        override fun setValue(thisRef: DocSource, property: KProperty<*>, value: V) {
            fieldValue.value = value
        }
    }

    private class RequiredValueProperty<V>(
        fieldName: String,
        fieldType: FieldType<V & Any, *>,
    ) :
        FieldValueProperty<V>(fieldName, fieldType, FieldValue()),
        ReadWriteProperty<DocSource, V>
    {
        override val isInitialized get() = fieldValue.isInitialized

        override fun checkRequired() {
            if (!isInitialized) {
                throw IllegalStateException("Field [$name] is required")
            }
        }

        override val value
            get(): V & Any {
                return fieldValue.value ?: error("Field [$name] is required")
            }

        override fun serialize(): Any {
            return type.serialize(value)
        }

        override fun deserialize(value: Any?) {
            require(value != null) { "Value cannot be null for required field [$name]" }
            fieldValue.value = type.deserialize(value)
        }

        override fun getValue(thisRef: DocSource, property: KProperty<*>): V = value

        override fun setValue(thisRef: DocSource, property: KProperty<*>, value: V) {
            fieldValue.value = value
        }
    }
}

class DynDocSource private constructor(
    rawSource: RawSource = emptyMap<Any?, Any?>(),
    private var prefix: List<String> = emptyList(),
) : BaseDocSource() {
    private var source: MutableMap<String, Any?> = mutableMapOf()

    init {
        fromSource(rawSource)
    }

    constructor() : this(emptyMap<Any?, Any?>())

    constructor(rawSource: RawSource) : this(rawSource, prefix = emptyList())

    constructor(setup: (DynDocSource) -> Unit) : this() {
        setup(this)
    }

    private object DynSourceSerde {
        fun serialize(value: Any?): Any? {
            return when (value) {
                is DynDocSource -> value.toSource()
                is List<*> -> value.map(DynSourceSerde::serialize)
                null -> null
                else -> value
            }
        }

        fun deserialize(fieldName: String, value: Any?, prefix: List<String>): Any? {
            return when (value) {
                is Map<*, *> -> DynDocSource(value, prefix = prefix + listOf(fieldName))
                is List<*> -> value.map { deserialize(fieldName, it, prefix) }
                null -> null
                else -> value
            }
        }
    }

    override fun equals(other: Any?): Boolean {
        if (other == null) {
            return false
        }
        if (other !is DynDocSource) {
            return false
        }

        return prefix == other.prefix && source == other.source
    }

    override fun hashCode(): Int {
        var h = this::class.hashCode()
        h = 37 * h + prefix.hashCode()
        h = 37 * h + source.hashCode()
        return h
    }

    override fun toSource(): Map<String, Any?> {
        val rawSource = mutableMapOf<String, Any?>()
        for ((fieldName, sourceValue) in source) {
            rawSource[fieldName] = DynSourceSerde.serialize(sourceValue)
        }
        return rawSource
    }

    override fun fromSource(rawSource: RawSource) {
        clearSource()
        for ((fieldName, fieldValue) in rawSource) {
            source[fieldName as String] = DynSourceSerde.deserialize(fieldName, fieldValue, prefix)
        }
    }

    fun clearSource() {
        source.clear()
    }

    private fun <V> setFieldValue(path: List<String>, value: V?, serialize: (V) -> Any) {
        var curSource = this.source
        for ((ix, fieldName) in path.subList(0, path.size - 1).withIndex()) {
            val subDocSource = when (val subDocSource = curSource[fieldName]) {
                null -> DynDocSource(prefix = prefix + path.subList(0, ix + 1))
                is DynDocSource -> subDocSource
                is List<*> -> throw IllegalArgumentException(
                    "Cannot traverse through a list value: ${currentFieldName(path, ix)}"
                )

                else -> throw IllegalArgumentException(
                    "Expected sub document for field: ${currentFieldName(path, ix)}"
                )
            }
            curSource[fieldName] = subDocSource
            curSource = subDocSource.source
        }

        val serializedValue = if (value != null) serialize(value) else null
        when (serializedValue) {
            is DynDocSource -> serializedValue.stripPrefix(prefix + path)
            is List<*> -> {
                for (item in serializedValue) {
                    if (item !is DynDocSource) {
                        continue
                    }
                    if (item.isRelativeTo(prefix + path)) {
                        item.bindTo(prefix + path)
                    } else {
                        item.stripPrefix(prefix + path)
                    }
                }
            }
        }
        curSource[path.last()] = serializedValue
    }

    private fun <V> getFieldValue(path: List<String>, deserialize: (Any) -> V): V? {
        var curSource: MutableMap<*, *> = source
        for ((ix, fieldName) in path.subList(0, path.size - 1).withIndex()) {
            curSource = when (val subSource = curSource[fieldName]) {
                null -> return null
                is DynDocSource -> subSource.source
                is List<*> -> throw IllegalArgumentException(
                    "Cannot traverse through a list value: ${currentFieldName(path, ix)}"
                )
                else -> throw IllegalArgumentException(
                    "Expected sub document for field: ${currentFieldName(path, ix)}"
                )
            }
        }
        return deserialize(curSource[path.last()] ?: return null)
    }

    private fun currentFieldName(path: List<String>, curIx: Int? = null): String {
        val toIndex = if (curIx != null) curIx + 1 else path.size
        return path.subList(0, toIndex).joinToString(".")
    }

    private fun checkPathStartsWithPrefix(path: List<String>): List<String> {
        require(prefix.size <= path.size) {
            failPrefixCheck(path)
        }
        for ((name, expectedName) in path.zip(prefix)) {
            if (name != expectedName) {
                failPrefixCheck(path)
            }
        }
        return path.subList(prefix.size, path.size)
    }

    private fun failPrefixCheck(path: List<String>): Nothing {
        throw IllegalArgumentException(
            "Field name ${path.joinToString(".")} does not start with " +
                    "sub document prefix: ${prefix.joinToString(".")}"
        )
    }

    /**
     * Checks if the document was filled without the [prefix], for example: `DynDocSource(mapOf("id" to 1))`.
     */
    private fun isRelativeTo(prefix: List<String>): Boolean {
        return this.prefix.isEmpty() && source.isNotEmpty() && prefix.first() !in source
    }

    /**
     * Sets the [prefix] for the document and all its nested documents without changing their fields.
     */
    private fun bindTo(prefix: List<String>) {
        this.prefix = prefix
        for ((fieldName, fieldValue) in source) {
            bindValueTo(fieldValue, prefix + fieldName)
        }
    }

    private fun bindValueTo(value: Any?, prefix: List<String>) {
        when (value) {
            is DynDocSource -> value.bindTo(prefix)
            is List<*> -> value.forEach { bindValueTo(it, prefix) }
        }
    }

    private fun stripPrefix(prefix: List<String>) {
        if (this.prefix == prefix) {
            // Already bound to the same place, possibly inside another document
            return
        }
        for ((ix, fieldName) in prefix.withIndex()) {
            when (val fieldValue = source[fieldName]) {
                null -> {
                    if (source.isNotEmpty()) {
                        throw IllegalArgumentException(
                            "Cannot bind sub document to prefix ${currentFieldName(prefix)}:" +
                                    " another fields are present"
                        )
                    }
                }
                is DynDocSource -> {
                    if (source.size > 1) {
                        throw IllegalArgumentException(
                            "Cannot bind sub document to prefix ${currentFieldName(prefix)}:" +
                                    " another fields are present"
                        )
                    }
                    source = fieldValue.source
                }
                else -> throw IllegalArgumentException(
                    "Expected sub document for field: ${currentFieldName(prefix, ix)}"
                )
            }
        }
        this.prefix = prefix
    }

    operator fun get(name: String): Any? {
        return getFieldValue(name.split('.'), AnyFieldType::deserialize)
    }

    operator fun <V> get(field: BoundField<V, *>): V? {
        val fieldType = field.getFieldType()
        val path = checkPathStartsWithPrefix(
            field.getQualifiedFieldName().split('.')
        )
        return getFieldValue(path) { v -> fieldType.deserialize(v) }
    }

    operator fun <V> get(field: SubFields<V>): V? {
        return get(field.getBoundField())
    }

    operator fun <V : SubDocument> get(subDoc: V): DynDocSource? {
        val path = checkPathStartsWithPrefix(
            subDoc.getQualifiedFieldName().split('.')
        )
        return getFieldValue(path, AnyFieldType::deserialize) as DynDocSource?
    }

    operator fun set(name: String, value: Any?) {
        return setFieldValue(name.split('.'), value, AnyFieldType::serialize)
    }

    operator fun <V> set(field: BoundField<V, *>, value: V?) {
        val fieldType = field.getFieldType()
        val path = checkPathStartsWithPrefix(
            field.getQualifiedFieldName().split('.')
        )
        setFieldValue(path, value, fieldType::serialize)
    }

    operator fun <V> set(field: SubFields<V>, value: V?) {
        set(field.getBoundField(), value)
    }

    operator fun <V : SubDocument> set(subDoc: V, value: DynDocSource?) {
        val path = checkPathStartsWithPrefix(
            subDoc.getQualifiedFieldName().split('.')
        )
        setFieldValue(path, value, AnyFieldType::serialize)
    }

    override fun toString(): String {
        return "${this::class.simpleName}(prefix = $prefix, source = $source)"
    }
}

fun <V, T> BoundField<V, T>.list(): BoundField<MutableList<V?>, T> {
    return object : BoundField<MutableList<V?>, T>(
        getFieldName(),
        OptionalListType(getFieldType()),
        getMappingParams(),
        getParent()
    ) {
        override fun getQualifiedFieldName(): String {
            return this@list.getQualifiedFieldName()
        }
    }
}

fun SubDocument.list(): BoundField<MutableList<DynDocSource?>, Nothing> {
    val listType = OptionalListType(DynDocSourceFieldType)
    return object : BoundField<MutableList<DynDocSource?>, Nothing>(
        getFieldName(), listType, emptyMap(), getParent()
    ) {
        override fun getQualifiedFieldName(): String {
            return this@list.getQualifiedFieldName()
        }
    }
}
