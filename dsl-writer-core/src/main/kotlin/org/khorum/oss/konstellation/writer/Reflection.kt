package org.khorum.oss.konstellation.writer

import java.lang.reflect.Modifier
import kotlin.reflect.KClass
import kotlin.reflect.KProperty1
import kotlin.reflect.KVisibility
import kotlin.reflect.full.memberProperties
import kotlin.reflect.full.primaryConstructor
import kotlin.reflect.jvm.isAccessible
import kotlin.reflect.jvm.javaField

private val PLATFORM_PACKAGES = listOf("java.", "javax.", "jdk.", "sun.", "kotlin.", "kotlinx.")

/** Classes from the JDK or the Kotlin standard library, and lambdas, are written as text. */
internal fun KClass<*>.isPlatformType(): Boolean {
    val name = java.name
    return PLATFORM_PACKAGES.any { name.startsWith(it) } || java.isSynthetic
}

/**
 * The properties to write: the primary constructor's properties in declared order, or, for a class
 * without them, its public properties by name. Private ones only when [includePrivate].
 */
internal fun KClass<*>.writableProperties(includePrivate: Boolean): List<KProperty1<Any, *>> {
    @Suppress("UNCHECKED_CAST")
    val all = memberProperties as Collection<KProperty1<Any, *>>
    val byName = all.associateBy { it.name }
    val constructorNames = primaryConstructor?.parameters?.mapNotNull { it.name }.orEmpty()
    val ordered = constructorNames.mapNotNull { byName[it] }
        .ifEmpty { all.filter { it.visibility == KVisibility.PUBLIC }.sortedBy { it.name } }
    return ordered.filter { includePrivate || it.visibility == KVisibility.PUBLIC }
}

/**
 * Reads the property from [owner]. A `const val` or `@JvmField` in an `object` is a static field,
 * which kotlin-reflect reads without a receiver, so those are read through their getter alone.
 */
internal fun KProperty1<Any, *>.readFrom(owner: Any): Any? {
    if (visibility != KVisibility.PUBLIC) isAccessible = true
    val isStatic = javaField?.let { Modifier.isStatic(it.modifiers) } == true
    if (!isStatic) return if (isUnsetValueClass(owner)) null else get(owner)
    // A companion object's const sits on the outer class but still takes the companion.
    return runCatching { getter.call() }.getOrElse { get(owner) }
}

/**
 * Whether this is a nullable value class property that is `null`. Kotlin can store one as its inner
 * value, and kotlin-reflect then wraps that `null` in an instance of the value class.
 */
private fun KProperty1<Any, *>.isUnsetValueClass(owner: Any): Boolean {
    if (!returnType.isMarkedNullable || (returnType.classifier as? KClass<*>)?.isValue != true) return false
    val field = javaField ?: return false
    field.isAccessible = true
    return field.get(owner) == null
}

internal fun keyText(key: Any?): String = when (key) {
    null -> "null"
    is Enum<*> -> key.name
    else -> key.toString()
}

internal fun DslNode.isEmptyContainer(): Boolean =
    (this is ListNode && items.isEmpty()) || (this is MapNode && entries.isEmpty())
