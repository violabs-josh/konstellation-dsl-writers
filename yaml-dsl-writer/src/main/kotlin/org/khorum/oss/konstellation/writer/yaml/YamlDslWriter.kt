package org.khorum.oss.konstellation.writer.yaml

import org.khorum.oss.konstellation.writer.BooleanNode
import org.khorum.oss.konstellation.writer.DslNode
import org.khorum.oss.konstellation.writer.DslNodeMapper
import org.khorum.oss.konstellation.writer.DslWriter
import org.khorum.oss.konstellation.writer.ListNode
import org.khorum.oss.konstellation.writer.MapNode
import org.khorum.oss.konstellation.writer.NullNode
import org.khorum.oss.konstellation.writer.NumberNode
import org.khorum.oss.konstellation.writer.ScalarNode
import org.khorum.oss.konstellation.writer.StringNode
import org.khorum.oss.konstellation.writer.StringStyle

/**
 * Writes values as block-style YAML.
 *
 * ```kotlin
 * val workflow = workflow { ... }            // built with a Konstellation DSL
 * val text = workflow.toYaml {
 *     propertyNaming = PropertyNaming.KEBAB_CASE
 * }
 * ```
 *
 * Objects become mappings in the order of their constructor, lists become `-` sequences, and
 * text is left plain unless YAML would read it as something else (a number, `true`, `null`, a
 * date, `yes`/`no`), in which case it is quoted; [YamlWriterConfig.stringQuoting] can quote all
 * text instead. Multi-line text is written as a `|` block.
 * Empty lists and maps are written as `[]` and `{}`. The output always ends with a line break.
 */
public class YamlDslWriter(public val config: YamlWriterConfig = YamlWriterConfig()) : DslWriter {

    private val mapper = DslNodeMapper(config.mapping)
    private val scalars = YamlScalars(config.quoteYaml11Words, config.stringQuoting)

    override fun write(value: Any?, out: Appendable) {
        writeNode(mapper.toNode(value), out)
    }

    /** Writes a node tree that is already built. */
    public fun writeNode(node: DslNode): String = buildString { writeNode(node, this) }

    /** Writes a node tree that is already built to [out]. */
    public fun writeNode(node: DslNode, out: Appendable) {
        if (config.documentStart) out.append("---\n")
        when (node) {
            is MapNode if node.entries.isNotEmpty() -> writeMap(node, 0, inline = false, config.blankLineDepth, out)
            is ListNode if node.items.isNotEmpty() -> writeList(node, 0, inline = false, out)
            else -> writeInlineValue(node, config.indent, out)
        }
    }

    /** [spacedLevels] is how many levels of mappings, this one included, get blank lines between entries. */
    private fun writeMap(node: MapNode, indent: Int, inline: Boolean, spacedLevels: Int, out: Appendable) {
        var first = true
        for ((key, value) in node.entries) {
            if (!first && spacedLevels > 0) out.append('\n')
            if (!(first && inline)) out.pad(indent)
            first = false
            out.append(scalars.minimal(key)).append(':')
            when {
                value is MapNode && value.entries.isNotEmpty() -> {
                    out.append('\n')
                    writeMap(value, indent + config.indent, inline = false, spacedLevels - 1, out)
                }
                value is ListNode && value.items.isNotEmpty() -> {
                    out.append('\n')
                    val listIndent = if (config.indentSequences) indent + config.indent else indent
                    writeList(value, listIndent, inline = false, out)
                }
                else -> {
                    out.append(' ')
                    writeInlineValue(value, indent + config.indent, out)
                }
            }
        }
    }

    private fun writeList(node: ListNode, indent: Int, inline: Boolean, out: Appendable) {
        var first = true
        // Content after "- " sits two columns in, whatever the indent setting.
        val itemIndent = indent + 2
        for (item in node.items) {
            if (!(first && inline)) out.pad(indent)
            first = false
            out.append("- ")
            when {
                item is MapNode && item.entries.isNotEmpty() -> writeMap(item, itemIndent, inline = true, 0, out)
                item is ListNode && item.items.isNotEmpty() -> writeList(item, itemIndent, inline = true, out)
                else -> writeInlineValue(item, itemIndent, out)
            }
        }
    }

    /**
     * Writes a scalar, `{}` or `[]` after a key or dash, then the line break. A literal block's
     * lines are indented to [blockIndent].
     */
    private fun writeInlineValue(node: DslNode, blockIndent: Int, out: Appendable) {
        when (node) {
            is MapNode -> out.append("{}\n")
            is ListNode -> out.append("[]\n")
            is StringNode -> writeString(node, blockIndent, out)
            is ScalarNode -> out.append(scalarText(node)).append('\n')
        }
    }

    private fun scalarText(node: ScalarNode): String = when (node) {
        NullNode -> "null"
        is BooleanNode -> node.value.toString()
        is NumberNode -> scalars.number(node.value)
        is StringNode -> scalars.flow(node)
    }

    private fun writeString(node: StringNode, blockIndent: Int, out: Appendable) {
        // A node that asks for quotes gets them, so its text stays on one line.
        val blockAllowed = node.style == StringStyle.DEFAULT || node.style == StringStyle.PLAIN
        val block = if (config.literalBlockStrings && blockAllowed) scalars.literalBlock(node.value) else null
        if (block == null) {
            out.append(scalars.flow(node)).append('\n')
            return
        }
        out.append(block.header).append('\n')
        for (line in block.lines) {
            if (line.isNotEmpty()) out.pad(blockIndent).append(line)
            out.append('\n')
        }
    }

    private fun Appendable.pad(count: Int): Appendable {
        repeat(count) { append(' ') }
        return this
    }
}

/** Builds a [YamlDslWriter]. */
public fun yamlDslWriter(configure: YamlWriterConfig.Builder.() -> Unit = {}): YamlDslWriter =
    YamlDslWriter(yamlWriterConfig(configure))

/** Writes this value as YAML. */
public fun Any?.toYaml(configure: YamlWriterConfig.Builder.() -> Unit = {}): String =
    yamlDslWriter(configure).write(this)
