package org.khorum.oss.konstellation.writer

import java.math.BigDecimal
import java.math.BigInteger
import java.net.URI
import java.time.LocalDate
import java.util.UUID
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertSame

class DslNodeMapperTest {

    private val mapper = DslNodeMapper()

    enum class Runner { UBUNTU, MACOS }

    data class Step(val name: String, val run: String? = null, val with: Map<String, Any?> = emptyMap())

    data class Job(
        val runsOn: Runner,
        @WriterName("timeout-minutes") val timeoutMinutes: Int? = null,
        val steps: List<Step> = emptyList(),
        @WriterIgnore val note: String = "left out",
    )

    data class Secretive(val shown: String, private val hidden: String) {
        fun hiddenValue() = hidden
    }

    @JvmInline
    value class Port(val number: Int)

    @JvmInline
    value class Label(val text: String)

    @JvmInline
    value class MaybeText(val text: String?)

    data class Labelled(
        val label: Label?,
        private val hidden: Label? = null,
        val port: Port? = null,
        val maybe: MaybeText? = null,
    )

    data class Server(val port: Port, val tags: Set<String>)

    class Plain {
        val beta = 2
        val alpha = 1
        private val gamma = 3
        fun gamma() = gamma
    }

    class Node(val name: String, var next: Node? = null)

    object StepSchema {
        object CheckChanges {
            const val ID = "check-changes"

            object Outputs {
                const val CHANGED = "steps.check-changes.outputs.changed"

                @JvmField
                val changedFiles = "steps.$ID.outputs.changed-files"
                val plain = "plain"
            }
        }
    }

    data class Holds(val outputs: StepSchema.CheckChanges.Outputs)

    companion object {
        const val COMPANION_CONST = "companion"
    }

    data class Holder(val items: MutableList<Any?>)

    @Test
    fun `scalars map to scalar nodes`() {
        assertEquals(NullNode, mapper.toNode(null))
        assertEquals(StringNode("text"), mapper.toNode("text"))
        assertEquals(StringNode("c"), mapper.toNode('c'))
        assertEquals(StringNode("sb"), mapper.toNode(StringBuilder("sb")))
        assertEquals(BooleanNode(true), mapper.toNode(true))
        assertEquals(NumberNode(5), mapper.toNode(5))
        assertEquals(NumberNode(1.5), mapper.toNode(1.5))
        assertEquals(NumberNode(BigDecimal("1.50")), mapper.toNode(BigDecimal("1.50")))
        assertEquals(NumberNode(255), mapper.toNode(255.toUByte()))
        assertEquals(NumberNode(65535), mapper.toNode(65535.toUShort()))
        assertEquals(NumberNode(4_000_000_000L), mapper.toNode(4_000_000_000u))
        assertEquals(NumberNode(BigInteger("18446744073709551615")), mapper.toNode(ULong.MAX_VALUE))
        assertEquals(StringNode("MACOS"), mapper.toNode(Runner.MACOS))
    }

    @Test
    fun `a node is kept as it is`() {
        val node = MapNode("a" to NumberNode(1))
        assertSame(node, mapper.toNode(node))
    }

    @Test
    fun `platform types are written as text`() {
        val id = UUID.fromString("123e4567-e89b-12d3-a456-426614174000")
        assertEquals(StringNode(id.toString()), mapper.toNode(id))
        assertEquals(StringNode("https://khorum.org"), mapper.toNode(URI("https://khorum.org")))
        assertEquals(StringNode("2026-12-23"), mapper.toNode(LocalDate.of(2026, 12, 23)))
        assertEquals(StringNode("(1, 2)"), mapper.toNode(1 to 2))
    }

    @Test
    fun `collections, sequences and arrays map to lists`() {
        val expected = ListNode(NumberNode(1), NumberNode(2))
        assertEquals(expected, mapper.toNode(listOf(1, 2)))
        assertEquals(expected, mapper.toNode(sequenceOf(1, 2)))
        assertEquals(expected, mapper.toNode(arrayOf(1, 2)))
        assertEquals(expected, mapper.toNode(intArrayOf(1, 2)))
        assertEquals(expected, mapper.toNode(longArrayOf(1, 2).map { it.toInt() }))
        assertEquals(ListNode(NumberNode(1.toShort())), mapper.toNode(shortArrayOf(1)))
        assertEquals(ListNode(NumberNode(1.toByte())), mapper.toNode(byteArrayOf(1)))
        assertEquals(ListNode(NumberNode(1L)), mapper.toNode(longArrayOf(1)))
        assertEquals(ListNode(NumberNode(1.0)), mapper.toNode(doubleArrayOf(1.0)))
        assertEquals(ListNode(NumberNode(1.0f)), mapper.toNode(floatArrayOf(1.0f)))
        assertEquals(ListNode(BooleanNode(true)), mapper.toNode(booleanArrayOf(true)))
        assertEquals(ListNode(StringNode("x")), mapper.toNode(charArrayOf('x')))
    }

    @Test
    fun `maps keep their order and write keys as text`() {
        val node = mapper.toNode(linkedMapOf(Runner.UBUNTU to 1, 2 to null, null to "x"))
        assertEquals(
            MapNode("UBUNTU" to NumberNode(1), "2" to NullNode, "null" to StringNode("x")),
            node,
        )
    }

    @Test
    fun `data classes map in constructor order with names, ignores and null skipping`() {
        val job = Job(
            runsOn = Runner.UBUNTU,
            steps = listOf(Step("checkout", with = mapOf("fetch-depth" to 0, "ref" to null))),
        )
        val expected = MapNode(
            "runsOn" to StringNode("UBUNTU"),
            "steps" to ListNode(
                MapNode(
                    "name" to StringNode("checkout"),
                    "with" to MapNode("fetch-depth" to NumberNode(0), "ref" to NullNode),
                )
            ),
        )
        assertEquals(expected, mapper.toNode(job))
    }

    @Test
    fun `null properties are written when asked`() {
        val node = DslNodeMapper(NodeMapping(includeNullProperties = true)).toNode(Step("build"))
        assertEquals(
            MapNode("name" to StringNode("build"), "run" to NullNode, "with" to MapNode()),
            node,
        )
    }

    @Test
    fun `property naming changes property names but not names given with WriterName`() {
        val node = DslNodeMapper(NodeMapping(propertyNaming = PropertyNaming.KEBAB_CASE))
            .toNode(Job(Runner.MACOS, timeoutMinutes = 10))
        assertEquals(
            MapNode(
                "runs-on" to StringNode("MACOS"),
                "timeout-minutes" to NumberNode(10),
                "steps" to ListNode(),
            ),
            node,
        )
    }

    @Test
    fun `empty collection properties are left out when asked`() {
        val node = DslNodeMapper(NodeMapping(includeEmptyProperties = false))
            .toNode(Job(Runner.UBUNTU, steps = listOf(Step("a", with = mapOf("empty" to emptyList<Any>())))))
        assertEquals(
            MapNode(
                "runsOn" to StringNode("UBUNTU"),
                "steps" to ListNode(MapNode("name" to StringNode("a"), "with" to MapNode("empty" to ListNode()))),
            ),
            node,
        )
    }

    @Test
    fun `classes ignore body properties when they have constructor properties`() {
        class Partial(val kept: Int) {
            val computed: Int get() = kept * 2
        }
        assertEquals(MapNode("kept" to NumberNode(1)), mapper.toNode(Partial(1)))
    }

    @Test
    fun `private constructor properties are written unless turned off`() {
        val value = Secretive("a", "b")
        assertEquals(MapNode("shown" to StringNode("a"), "hidden" to StringNode("b")), mapper.toNode(value))
        assertEquals(
            MapNode("shown" to StringNode("a")),
            DslNodeMapper(NodeMapping(includePrivateProperties = false)).toNode(value),
        )
        assertEquals("b", value.hiddenValue())
    }

    @Test
    fun `value classes write their one value`() {
        val node = mapper.toNode(Server(Port(8080), linkedSetOf("a", "b")))
        assertEquals(
            MapNode("port" to NumberNode(8080), "tags" to ListNode(StringNode("a"), StringNode("b"))),
            node,
        )
    }

    @Test
    fun `classes without constructor properties write public properties by name`() {
        val plain = Plain()
        assertEquals(MapNode("alpha" to NumberNode(1), "beta" to NumberNode(2)), mapper.toNode(plain))
        assertEquals(3, plain.gamma())
    }

    @Test
    fun `objects with const and JvmField properties are read`() {
        val expected = MapNode(
            "CHANGED" to StringNode("steps.check-changes.outputs.changed"),
            "changedFiles" to StringNode("steps.check-changes.outputs.changed-files"),
            "plain" to StringNode("plain"),
        )
        assertEquals(expected, mapper.toNode(StepSchema.CheckChanges.Outputs))
        assertEquals(MapNode("outputs" to expected), mapper.toNode(Holds(StepSchema.CheckChanges.Outputs)))
        assertEquals(MapNode("ID" to StringNode("check-changes")), mapper.toNode(StepSchema.CheckChanges))
        assertEquals(MapNode("COMPANION_CONST" to StringNode(COMPANION_CONST)), mapper.toNode(Companion))
    }

    @Test
    fun `a null value class property is null, not an empty value`() {
        assertEquals(MapNode(), mapper.toNode(Labelled(null)))
        assertEquals(
            MapNode(
                "label" to StringNode("a"),
                "hidden" to StringNode("b"),
                "port" to NumberNode(1),
                "maybe" to NullNode,
            ),
            mapper.toNode(Labelled(Label("a"), Label("b"), Port(1), MaybeText(null))),
        )
        val adapter = NodeAdapter.forType<Label> { value, _ -> StringNode(value.text, StringStyle.PLAIN) }
        val withAdapter = DslNodeMapper(NodeMapping(includeNullProperties = true, adapters = listOf(adapter)))
        assertEquals(NullNode, (withAdapter.toNode(Labelled(null)) as MapNode).entries["label"])
    }

    @Test
    fun `adapters run first, in order, and can map nested values`() {
        val upper = NodeAdapter.forType<String> { value, _ -> StringNode(value.uppercase()) }
        val portAsText = NodeAdapter.forType<Port> { value, mapper -> mapper.toNode(":${value.number}") }
        val node = DslNodeMapper(NodeMapping(adapters = listOf(portAsText, upper)))
            .toNode(Server(Port(80), setOf("web")))
        assertEquals(
            MapNode("port" to StringNode(":80"), "tags" to ListNode(StringNode("WEB"))),
            node,
        )
    }

    @Test
    fun `a value that contains itself fails with its path`() {
        val first = Node("first")
        first.next = Node("second").also { it.next = first }
        val error = assertFailsWith<DslWriterException> { mapper.toNode(first) }
        assertEquals("next.next", error.path)

        val holder = Holder(mutableListOf())
        holder.items.add(holder.items)
        val listError = assertFailsWith<DslWriterException> { mapper.toNode(holder) }
        assertEquals("items[0]", listError.path)
    }

    @Test
    fun `the same value twice is fine when it does not contain itself`() {
        val step = Step("shared")
        val node = mapper.toNode(listOf(step, step))
        val shared = MapNode("name" to StringNode("shared"), "with" to MapNode())
        assertEquals(ListNode(shared, shared), node)
    }
}
