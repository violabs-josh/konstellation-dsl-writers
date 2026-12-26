package org.khorum.oss.konstellation.writer.yaml

import org.khorum.oss.konstellation.writer.NodeAdapter
import org.khorum.oss.konstellation.writer.PropertyNaming
import org.khorum.oss.konstellation.writer.StringNode
import org.khorum.oss.konstellation.writer.StringStyle
import org.khorum.oss.konstellation.writer.WriterName
import org.khorum.oss.konstellation.writer.yaml.YamlReaders.assertReadsAs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

/** Quoting and blank lines, against YAML the way GitHub's own actions and workflows write it. */
class YamlStyleTest {

    data class Input(val description: String, val required: Boolean = false, val default: String? = null)
    data class Output(val description: String, val value: String)
    data class Step(
        val name: String? = null,
        @WriterName("if") val condition: Expression? = null,
        val uses: String? = null,
        val shell: String? = null,
        val run: String? = null,
        val with: Map<String, Any> = emptyMap(),
    )
    data class Runs(val using: String, val steps: List<Step>)
    data class Action(
        val name: String,
        val description: String,
        val inputs: Map<String, Input>,
        val outputs: Map<String, Output>,
        val runs: Runs,
    )

    @JvmInline
    value class Expression(val text: String)

    private val action = Action(
        name = "Set up tools",
        description = "Installs the project's tools",
        inputs = linkedMapOf(
            "java-version" to Input("Java version", required = true, default = "21"),
            "cache-key" to Input("Extra cache key", default = ""),
        ),
        outputs = mapOf("changed" to Output("Whether it changed", $$"${{ steps.check.outputs.changed }}")),
        runs = Runs(
            using = "composite",
            steps = listOf(
                Step(uses = "actions/checkout@v4", with = mapOf("fetch-depth" to 0, "clean" to true)),
                Step(
                    name = "Check",
                    condition = Expression("inputs.cache-key != ''"),
                    shell = "bash",
                    run = "echo one\necho two\n",
                ),
            ),
        ),
    )

    private fun github(configure: YamlWriterConfig.Builder.() -> Unit): YamlWriterConfig.Builder.() -> Unit = {
        propertyNaming = PropertyNaming.KEBAB_CASE
        includeEmptyProperties = false
        configure()
    }

    @Test
    fun `writes an action the way GitHub's own actions are written`() {
        val yaml = action.toYaml(
            github {
                stringQuoting = StringQuoting.ALWAYS_SINGLE
                blankLineDepth = 1
                adapter(NodeAdapter.forType<Expression> { value, _ -> StringNode(value.text, StringStyle.PLAIN) })
            }
        )
        assertEquals(
            $$"""
            name: 'Set up tools'

            description: 'Installs the project''s tools'

            inputs:
              java-version:
                description: 'Java version'
                required: true
                default: '21'
              cache-key:
                description: 'Extra cache key'
                required: false
                default: ''

            outputs:
              changed:
                description: 'Whether it changed'
                value: '${{ steps.check.outputs.changed }}'

            runs:
              using: 'composite'
              steps:
                - uses: 'actions/checkout@v4'
                  with:
                    fetch-depth: 0
                    clean: true
                - name: 'Check'
                  if: inputs.cache-key != ''
                  shell: 'bash'
                  run: |
                    echo one
                    echo two
            """.trimIndent() + "\n",
            yaml,
        )
        val minimal = action.toYaml(github { })
        assertReadsAs(YamlReaders.yaml12(minimal), yaml)
    }

    @Test
    fun `the defaults are minimal quoting and no blank lines`() {
        assertEquals(StringQuoting.MINIMAL, YamlWriterConfig().stringQuoting)
        assertEquals(0, YamlWriterConfig().blankLineDepth)
        assertEquals(YamlWriterConfig(), yamlWriterConfig())
        assertEquals("a: text\nb: ''\n", linkedMapOf("a" to "text", "b" to "").toYaml())
    }

    @Test
    fun `always quoting leaves keys, numbers, booleans, nulls and blocks alone`() {
        val value = linkedMapOf(
            "text" to "plain", "empty" to "", "word" to "true", "count" to 3, "flag" to false, "none" to null,
            "block" to "one\ntwo\n", "items" to listOf("a", 1), "true" to "it's", "control" to "a\u0007b",
            "path" to "C:\\\"x\"",
        )
        val single = value.toYaml { stringQuoting = StringQuoting.ALWAYS_SINGLE }
        assertEquals(
            """
            text: 'plain'
            empty: ''
            word: 'true'
            count: 3
            flag: false
            none: null
            block: |
              one
              two
            items:
              - 'a'
              - 1
            'true': 'it''s'
            control: "a\u0007b"
            path: 'C:\"x"'
            """.trimIndent() + "\n",
            single,
        )
        assertReadsAs(value, single)

        val double = value.toYaml { stringQuoting = StringQuoting.ALWAYS_DOUBLE }
        assertEquals(
            """
            text: "plain"
            empty: ""
            word: "true"
            count: 3
            flag: false
            none: null
            block: |
              one
              two
            items:
              - "a"
              - 1
            'true': "it's"
            control: "a\u0007b"
            path: "C:\\\"x\""
            """.trimIndent() + "\n",
            double,
        )
        assertReadsAs(value, double)
    }

    @Test
    fun `every quoting style reads back as the same text`() {
        val texts = listOf(
            "", " ", "plain", "true", "~", "on", "42", "- item", "key: value", "a # b", "#x", "it's", "''", "\"q\"",
            "back\\slash", "tab\tin", "\t", "a\r\nb", "nel\u0085x", "ls\u2028x", "bom\ufeffx", "nul\u0000", "\uD83D\uDE80",
            "one\ntwo", "one\ntwo\n", "one\n\n", "\n", "  lead\nline", "---", "...", "\${{ github.ref }}", "日本語",
        )
        for (quoting in StringQuoting.entries) {
            assertReadsAs(texts, texts.toYaml { stringQuoting = quoting })
            assertReadsAs(texts, texts.toYaml { stringQuoting = quoting; literalBlockStrings = false })
            for (style in StringStyle.entries) {
                assertReadsAs(texts, texts.map { StringNode(it, style) }.toYaml { stringQuoting = quoting })
            }
            for (text in texts) assertReadsAs(text, text.toYaml { stringQuoting = quoting })
        }
    }

    @Test
    fun `a node's style wins over the setting`() {
        fun styled(text: String, style: StringStyle, quoting: StringQuoting) =
            StringNode(text, style).toYaml { stringQuoting = quoting }

        assertEquals("composite\n", styled("composite", StringStyle.PLAIN, StringQuoting.ALWAYS_SINGLE))
        assertEquals("'composite'\n", styled("composite", StringStyle.SINGLE_QUOTED, StringQuoting.MINIMAL))
        assertEquals("\"composite\"\n", styled("composite", StringStyle.DOUBLE_QUOTED, StringQuoting.ALWAYS_SINGLE))
        assertEquals("'composite'\n", styled("composite", StringStyle.DEFAULT, StringQuoting.ALWAYS_SINGLE))
        // Text that isn't safe in the style asked for is still quoted.
        assertEquals("'true'\n", styled("true", StringStyle.PLAIN, StringQuoting.MINIMAL))
        assertEquals("\"a\\nb\"\n", styled("a\nb", StringStyle.SINGLE_QUOTED, StringQuoting.MINIMAL))
        assertEquals("\"a\\nb\"\n", styled("a\nb", StringStyle.DOUBLE_QUOTED, StringQuoting.MINIMAL))
        assertEquals("|-\n  a\n  b\n", styled("a\nb", StringStyle.PLAIN, StringQuoting.MINIMAL))
    }

    @Test
    fun `blank lines go as deep as asked and never into lists`() {
        val value = linkedMapOf(
            "name" to "CI",
            "jobs" to linkedMapOf(
                "build" to linkedMapOf("run" to "one\ntwo\n", "steps" to listOf(linkedMapOf("a" to 1, "b" to 2), 3)),
                "test" to linkedMapOf("needs" to "build", "env" to emptyMap<String, Any>()),
            ),
            "last" to "a\nb",
        )
        val depth2 = value.toYaml { blankLineDepth = 2 }
        assertEquals(
            """
            name: CI

            jobs:
              build:
                run: |
                  one
                  two
                steps:
                  - a: 1
                    b: 2
                  - 3

              test:
                needs: build
                env: {}

            last: |-
              a
              b
            """.trimIndent() + "\n",
            depth2,
        )
        for (depth in 0..4) assertReadsAs(value, value.toYaml { blankLineDepth = depth })
        val withoutBlanks = depth2.lines().filter { it.isNotEmpty() }.joinToString("\n", postfix = "\n")
        assertEquals(value.toYaml(), withoutBlanks)
        assertEquals("- a: 1\n  b: 2\n- 3\n", listOf(linkedMapOf("a" to 1, "b" to 2), 3).toYaml { blankLineDepth = 9 })
        assertEquals("---\na: 1\n\nb: 2\n", linkedMapOf("a" to 1, "b" to 2).toYaml { documentStart = true; blankLineDepth = 1 })
    }

    @Test
    fun `blank line depth can't be negative`() {
        assertFailsWith<IllegalArgumentException> { YamlWriterConfig(blankLineDepth = -1) }
    }
}
