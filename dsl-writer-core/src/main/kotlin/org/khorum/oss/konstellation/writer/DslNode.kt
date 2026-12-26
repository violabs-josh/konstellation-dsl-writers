package org.khorum.oss.konstellation.writer

/**
 * A format-neutral tree of the values a writer puts out.
 *
 * [DslNodeMapper] turns any object (usually one built with a Konstellation DSL) into this tree,
 * and each format writer (YAML, and later JSON, TOML and others) only has to write the tree.
 */
public sealed interface DslNode

/** A value with no children: [NullNode], [StringNode], [NumberNode] or [BooleanNode]. */
public sealed interface ScalarNode : DslNode

/** An absent value (`null`). */
public data object NullNode : ScalarNode

/**
 * Text.
 *
 * @property style how to quote this one value, for a [NodeAdapter] that needs a say in it. Leave it
 * at [StringStyle.DEFAULT] to follow the writer's own settings.
 */
public data class StringNode @JvmOverloads constructor(
    val value: String,
    val style: StringStyle = StringStyle.DEFAULT,
) : ScalarNode

/**
 * How one [StringNode] is quoted. It is a preference: a writer always keeps the text exact, so it
 * falls back to another style when this one can't carry the text, and a format with only one kind
 * of string ignores it.
 */
public enum class StringStyle {
    /** Follow the writer's settings. */
    DEFAULT,

    /** No quotes, unless the text would then be read as something else. */
    PLAIN,

    /** Single quotes, unless the text has characters they can't carry, such as a line break. */
    SINGLE_QUOTED,

    /** Double quotes. */
    DOUBLE_QUOTED,
}

/** A number. Writers print it exactly as given, so a [java.math.BigDecimal] keeps its scale. */
public data class NumberNode(val value: Number) : ScalarNode

/** `true` or `false`. */
public data class BooleanNode(val value: Boolean) : ScalarNode

/** An ordered list of values. */
public data class ListNode(val items: List<DslNode>) : DslNode {
    public constructor(vararg items: DslNode) : this(items.toList())
}

/**
 * Named values, kept in the order they were given. For an object this is the order of its
 * primary constructor, so the output reads in the same order as the class.
 */
public data class MapNode(val entries: Map<String, DslNode>) : DslNode {
    public constructor(vararg entries: Pair<String, DslNode>) : this(entries.toMap(LinkedHashMap()))
}
