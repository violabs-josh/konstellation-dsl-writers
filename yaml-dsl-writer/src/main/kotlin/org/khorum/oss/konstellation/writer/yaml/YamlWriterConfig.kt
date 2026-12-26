package org.khorum.oss.konstellation.writer.yaml

import org.khorum.oss.konstellation.writer.NodeAdapter
import org.khorum.oss.konstellation.writer.NodeMapping
import org.khorum.oss.konstellation.writer.PropertyNaming

/**
 * How [YamlDslWriter] lays out YAML. Build one with [yamlWriterConfig] or [yamlDslWriter].
 *
 * @property mapping how objects become keys and values (naming, nulls, adapters).
 * @property indent spaces per nesting level, 2 to 9.
 * @property indentSequences whether a list under a key is indented one level (`steps:` then
 * `  - name: ...`, the style GitHub and Kubernetes docs use). When false the `-` lines up with the
 * key.
 * @property documentStart whether the output starts with a `---` line.
 * @property literalBlockStrings whether multi-line text is written as a `|` block. When false it is
 * written as one double-quoted line with `\n` escapes.
 * @property quoteYaml11Words whether keys and values that YAML 1.1 readers take for a boolean
 * (`yes`, `no`, `on`, `off`, `y`, `n`) are quoted. YAML 1.2 reads them as text, but many tools still
 * read YAML 1.1, so they are quoted by default. Turn it off for a YAML 1.2 reader that expects them
 * plain, such as a GitHub Actions workflow's `on:` key (GitHub reads `'on':` too).
 * @property stringQuoting whether text values are quoted only when they have to be, or always. Keys,
 * numbers, booleans and `|` blocks are never affected.
 * @property blankLineDepth how many levels of mappings have a blank line between their entries: 0 for
 * none, 1 for the top-level entries, 2 for the entries right under those too, and so on. Lists, and
 * anything inside them, are never spaced out.
 */
public data class YamlWriterConfig(
    val mapping: NodeMapping = NodeMapping(),
    val indent: Int = 2,
    val indentSequences: Boolean = true,
    val documentStart: Boolean = false,
    val literalBlockStrings: Boolean = true,
    val quoteYaml11Words: Boolean = true,
    val stringQuoting: StringQuoting = StringQuoting.MINIMAL,
    val blankLineDepth: Int = 0,
) {
    init {
        require(indent in MIN_INDENT..MAX_INDENT) { "indent must be $MIN_INDENT to $MAX_INDENT, was $indent" }
        require(blankLineDepth >= 0) { "blankLineDepth must be 0 or more, was $blankLineDepth" }
    }

    /** Builds a [YamlWriterConfig]; every setting starts at its default. */
    @YamlWriterDsl
    public class Builder {
        /** See [YamlWriterConfig.indent]. */
        public var indent: Int = 2

        /** See [YamlWriterConfig.indentSequences]. */
        public var indentSequences: Boolean = true

        /** See [YamlWriterConfig.documentStart]. */
        public var documentStart: Boolean = false

        /** See [YamlWriterConfig.literalBlockStrings]. */
        public var literalBlockStrings: Boolean = true

        /** See [YamlWriterConfig.quoteYaml11Words]. */
        public var quoteYaml11Words: Boolean = true

        /** See [YamlWriterConfig.stringQuoting]. */
        public var stringQuoting: StringQuoting = StringQuoting.MINIMAL

        /** See [YamlWriterConfig.blankLineDepth]. */
        public var blankLineDepth: Int = 0

        /** See [NodeMapping.propertyNaming]. */
        public var propertyNaming: PropertyNaming = PropertyNaming.AS_IS

        /** See [NodeMapping.includeNullProperties]. */
        public var includeNullProperties: Boolean = false

        /** See [NodeMapping.includeEmptyProperties]. */
        public var includeEmptyProperties: Boolean = true

        /** See [NodeMapping.includePrivateProperties]. */
        public var includePrivateProperties: Boolean = true

        private val adapters = mutableListOf<NodeAdapter>()

        /** Adds a custom rule, tried before the built-in ones in the order added. */
        public fun adapter(adapter: NodeAdapter) {
            adapters += adapter
        }

        /** Builds the config. */
        public fun build(): YamlWriterConfig = YamlWriterConfig(
            mapping = NodeMapping(
                propertyNaming = propertyNaming,
                includeNullProperties = includeNullProperties,
                includeEmptyProperties = includeEmptyProperties,
                includePrivateProperties = includePrivateProperties,
                adapters = adapters.toList(),
            ),
            indent = indent,
            indentSequences = indentSequences,
            documentStart = documentStart,
            literalBlockStrings = literalBlockStrings,
            quoteYaml11Words = quoteYaml11Words,
            stringQuoting = stringQuoting,
            blankLineDepth = blankLineDepth,
        )
    }

    private companion object {
        const val MIN_INDENT = 2
        const val MAX_INDENT = 9
    }
}

/** When [YamlDslWriter] puts quotes around text values. */
public enum class StringQuoting {
    /** Only when YAML would read the plain text as something else. */
    MINIMAL,

    /** Always `'single'`, except text that only double quotes can carry (control characters). */
    ALWAYS_SINGLE,

    /** Always `"double"`. */
    ALWAYS_DOUBLE,
}

/** Scopes the YAML writer settings block. */
@DslMarker
public annotation class YamlWriterDsl

/** Builds a [YamlWriterConfig]. */
public fun yamlWriterConfig(configure: YamlWriterConfig.Builder.() -> Unit = {}): YamlWriterConfig =
    YamlWriterConfig.Builder().apply(configure).build()
