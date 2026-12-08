package io.github.sophanitkeo.editingapp.core.activity

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class FitReaderTest {

    private fun read(bytes: ByteArray): List<FitMessage> = buildList { FitReader.read(bytes) { add(it) } }

    private val recordFields = listOf(
        FitField(253, FitType.UINT32),
        FitField(3, FitType.UINT8),
        FitField(0, FitType.SINT32),
        FitField(6, FitType.UINT16),
    )

    @Test
    fun `reads data messages as their definitions describe them`() {
        val bytes = FitWriter()
            .define(0, global = 20, fields = recordFields)
            .data(0, 1000L, 150, -5, 3500)
            .bytes()
        assertTrue(FitReader.isFit(bytes))
        val message = read(bytes).single()
        assertEquals(20, message.global)
        assertEquals(1000L, message.long(253))
        assertEquals(150L, message.long(3))
        assertEquals(-5L, message.long(0))
        assertEquals(3500L, message.long(6))
        assertEquals(3.5, message.scaled(6, 1000.0))
    }

    @Test
    fun `reads big-endian messages`() {
        val bytes = FitWriter()
            .define(0, global = 20, fields = recordFields, bigEndian = true)
            .data(0, 1000L, 150, -5, 3500)
            .bytes()
        val message = read(bytes).single()
        assertEquals(1000L, message.long(253))
        assertEquals(-5L, message.long(0))
        assertEquals(3500L, message.long(6))
    }

    @Test
    fun `leaves invalid values out`() {
        val bytes = FitWriter()
            .define(0, global = 20, fields = recordFields + FitField(1, FitType.SINT8) + FitField(2, FitType.UINT8Z))
            .data(0, 1000L, null, null, null, null, null)
            .bytes()
        val message = read(bytes).single()
        assertEquals(1000L, message.long(253))
        assertNull(message.long(3))
        assertNull(message.long(0))
        assertNull(message.double(6))
        assertNull(message.long(1))
        assertNull(message.long(2))
    }

    @Test
    fun `reads strings and floats and skips arrays`() {
        val bytes = FitWriter()
            .define(
                0,
                global = 12,
                fields = listOf(
                    FitField(3, FitType.STRING, size = 10),
                    FitField(4, FitType.FLOAT32),
                    FitField(5, FitType.UINT16, size = 4),
                ),
            )
            .data(0, "Run", 1.5, listOf(1, 2))
            .bytes()
        val message = read(bytes).single()
        assertEquals("Run", message.string(3))
        assertEquals(1.5, message.double(4))
        assertNull(message.long(5))
    }

    @Test
    fun `compressed timestamps count on from the last full timestamp and roll over`() {
        val bytes = FitWriter()
            .define(0, global = 20, fields = listOf(FitField(253, FitType.UINT32), FitField(3, FitType.UINT8)))
            .data(0, 1000L, 100)
            .define(1, global = 20, fields = listOf(FitField(3, FitType.UINT8)))
            // 1000 is 992 + 8: an offset of 10 is 1002.
            .compressed(1, offsetSeconds = 10, 101)
            // 2 is below 1002's offset of 10, so the five bits rolled over: 992 + 32 + 2.
            .compressed(1, offsetSeconds = 2, 102)
            .bytes()
        val messages = read(bytes)
        assertEquals(listOf(1000L, 1002L, 1026L), messages.map { it.long(253) })
        assertEquals(listOf(100L, 101L, 102L), messages.map { it.long(3) })
    }

    @Test
    fun `skips developer fields`() {
        val bytes = FitWriter()
            .define(0, global = 20, fields = listOf(FitField(3, FitType.UINT8)), developerFieldSizes = listOf(4, 1))
            .data(0, 120)
            .data(0, 121)
            .bytes()
        assertEquals(listOf(120L, 121L), read(bytes).map { it.long(3) })
    }

    @Test
    fun `reads files chained one after another`() {
        fun file(value: Int) = FitWriter()
            .define(0, global = 20, fields = listOf(FitField(3, FitType.UINT8)))
            .data(0, value)
            .bytes()
        assertEquals(listOf(1L, 2L), read(file(1) + file(2)).map { it.long(3) })
    }

    @Test
    fun `a cut-off file gives the messages before the cut`() {
        val whole = FitWriter()
            .define(0, global = 20, fields = recordFields)
            .data(0, 1000L, 150, 1, 1)
            .data(0, 1001L, 151, 2, 2)
            .data(0, 1002L, 152, 3, 3)
            .bytes()
        // Cut in the middle of the third message: its header and a few bytes made it.
        val cut = whole.copyOf(whole.size - 2 - 6)
        assertEquals(listOf(150L, 151L), read(cut).map { it.long(3) })
    }

    @Test
    fun `a file whose size was never written is read to the end`() {
        val bytes = FitWriter()
            .define(0, global = 20, fields = listOf(FitField(3, FitType.UINT8)))
            .data(0, 120)
            .data(0, 121)
            .bytes(declaredDataSize = 0)
        // A writer that was cut off wrote no checksum either.
        assertEquals(listOf(120L, 121L), read(bytes.copyOf(bytes.size - 2)).map { it.long(3) })
    }

    @Test
    fun `stops at data for a type that was never defined`() {
        val bytes = FitWriter()
            .define(0, global = 20, fields = listOf(FitField(3, FitType.UINT8)))
            .data(0, 120)
            .raw(0x05, 0x01, 0x02)
            .data(0, 121)
            .bytes()
        assertEquals(listOf(120L), read(bytes).map { it.long(3) })
    }

    @Test
    fun `rejects what isn't a FIT file`() {
        val text = "Not a FIT file at all".toByteArray()
        assertFalse(FitReader.isFit(text))
        assertFailsWith<ActivityFileException> { read(text) }
        assertFailsWith<ActivityFileException> { read(ByteArray(0)) }
    }

    @Test
    fun `converts FIT timestamps to Unix time`() {
        assertEquals(631_065_600_000L + 0x10000000L * 1000, FitReader.epochMs(0x10000000L))
        // Seconds since the watch was switched on aren't dates.
        assertNull(FitReader.epochMs(5_000L))
        assertNull(FitReader.epochMs(null))
    }

    @Test
    fun `the test writer's checksum is the FIT checksum`() {
        // The checksum of a whole file, its own checksum included, is zero.
        val bytes = FitWriter().define(0, global = 20, fields = recordFields).data(0, 1L, 2, 3, 4).bytes()
        assertEquals(0, FitWriter.crc(bytes, 0, bytes.size))
        assertEquals(0, FitWriter.crc(bytes, 0, 14))
    }
}
