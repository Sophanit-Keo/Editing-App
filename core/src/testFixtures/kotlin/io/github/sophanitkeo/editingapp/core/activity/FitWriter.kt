package io.github.sophanitkeo.editingapp.core.activity

import java.io.ByteArrayOutputStream
import kotlin.math.roundToLong

/** FIT base types, as written in definition messages. */
object FitType {
    const val ENUM = 0x00
    const val SINT8 = 0x01
    const val UINT8 = 0x02
    const val SINT16 = 0x83
    const val UINT16 = 0x84
    const val SINT32 = 0x85
    const val UINT32 = 0x86
    const val STRING = 0x07
    const val FLOAT32 = 0x88
    const val UINT8Z = 0x0A
    const val UINT32Z = 0x8C
}

/** A field in a definition message: its number, base type and size in bytes (the type's own size unless given). */
data class FitField(val number: Int, val type: Int, val size: Int = sizeOf(type)) {
    companion object {
        fun sizeOf(type: Int): Int = when (type and 0x1F) {
            0, 1, 2, 7, 10, 13 -> 1
            3, 4, 11 -> 2
            5, 6, 8, 12 -> 4
            else -> 8
        }
    }
}

/**
 * Writes FIT files for tests: definition messages, data messages (with full or compressed timestamps), the header and
 * the checksums, as a watch would.
 */
class FitWriter {
    private val records = ByteArrayOutputStream()
    private val definitions = HashMap<Int, Pair<List<FitField>, Boolean>>()
    private val developerSizes = HashMap<Int, Int>()

    /** Defines local message type [local] as global message [global] with [fields]. */
    fun define(
        local: Int,
        global: Int,
        fields: List<FitField>,
        bigEndian: Boolean = false,
        developerFieldSizes: List<Int> = emptyList(),
    ): FitWriter {
        val developer = developerFieldSizes.isNotEmpty()
        records.write(0x40 or (if (developer) 0x20 else 0) or local)
        records.write(0)
        records.write(if (bigEndian) 1 else 0)
        writeInt(global.toLong(), 2, bigEndian)
        records.write(fields.size)
        for (field in fields) {
            records.write(field.number)
            records.write(field.size)
            records.write(field.type)
        }
        if (developer) {
            records.write(developerFieldSizes.size)
            developerFieldSizes.forEachIndexed { index, size ->
                records.write(index)
                records.write(size)
                records.write(0)
            }
        }
        definitions[local] = fields to bigEndian
        developerSizes[local] = developerFieldSizes.sum()
        return this
    }

    /** A data message of local type [local]; null values are written as the type's "invalid" value. */
    fun data(local: Int, vararg values: Any?): FitWriter {
        records.write(local)
        writeValues(local, values.toList())
        return this
    }

    /** A data message with a compressed timestamp header: [offsetSeconds] is the timestamp's low five bits. */
    fun compressed(local: Int, offsetSeconds: Int, vararg values: Any?): FitWriter {
        records.write(0x80 or ((local and 0x03) shl 5) or (offsetSeconds and 0x1F))
        writeValues(local, values.toList())
        return this
    }

    /** Raw bytes, for damaged files. */
    fun raw(vararg bytes: Int): FitWriter {
        bytes.forEach { records.write(it) }
        return this
    }

    /** The whole file: header, records and checksum. [declaredDataSize] overrides the size written in the header. */
    fun bytes(declaredDataSize: Long? = null): ByteArray {
        val data = records.toByteArray()
        val header = ByteArray(14)
        header[0] = 14
        header[1] = 0x20
        header[2] = (2195 and 0xFF).toByte()
        header[3] = (2195 shr 8).toByte()
        val size = declaredDataSize ?: data.size.toLong()
        for (i in 0 until 4) header[4 + i] = ((size shr (8 * i)) and 0xFF).toByte()
        ".FIT".forEachIndexed { i, c -> header[8 + i] = c.code.toByte() }
        val headerCrc = crc(header, 0, 12)
        header[12] = (headerCrc and 0xFF).toByte()
        header[13] = (headerCrc shr 8).toByte()
        val file = header + data
        val fileCrc = crc(file, 0, file.size)
        return file + byteArrayOf((fileCrc and 0xFF).toByte(), (fileCrc shr 8).toByte())
    }

    private fun writeValues(local: Int, values: List<Any?>) {
        val (fields, bigEndian) = definitions.getValue(local)
        require(values.size == fields.size) { "Expected ${fields.size} values but got ${values.size}" }
        fields.zip(values).forEach { (field, value) -> writeValue(field, value, bigEndian) }
        repeat(developerSizes.getValue(local)) { records.write(0x55) }
    }

    private fun writeValue(field: FitField, value: Any?, bigEndian: Boolean) {
        if (field.type == FitType.STRING) {
            val text = (value as String?).orEmpty().toByteArray(Charsets.UTF_8)
            for (i in 0 until field.size) records.write(if (i < text.size && i < field.size - 1) text[i].toInt() else 0)
            return
        }
        val elementSize = FitField.sizeOf(field.type)
        val count = field.size / elementSize
        val elements: List<Any?> = if (value is List<*>) value else List(count) { value }
        for (element in elements) {
            val raw = when {
                element == null -> invalid(field.type)
                field.type == FitType.FLOAT32 -> (element as Number).toFloat().toRawBits().toLong() and 0xFFFFFFFFL
                element is Double -> element.roundToLong()
                else -> (element as Number).toLong()
            }
            writeInt(raw, elementSize, bigEndian)
        }
    }

    private fun invalid(type: Int): Long = when (type) {
        FitType.SINT8 -> 0x7F
        FitType.SINT16 -> 0x7FFF
        FitType.SINT32 -> 0x7FFFFFFF
        FitType.UINT8Z, FitType.UINT32Z -> 0
        else -> -1L
    }

    private fun writeInt(value: Long, size: Int, bigEndian: Boolean) {
        val range = if (bigEndian) (size - 1 downTo 0) else (0 until size)
        for (i in range) records.write(((value shr (8 * i)) and 0xFF).toInt())
    }

    companion object {
        private val CRC_TABLE = intArrayOf(
            0x0000, 0xCC01, 0xD801, 0x1400, 0xF001, 0x3C00, 0x2800, 0xE401,
            0xA001, 0x6C00, 0x7800, 0xB401, 0x5000, 0x9C01, 0x8801, 0x4400,
        )

        /** The FIT checksum (CRC-16) of [bytes] from [from] until [to]. */
        fun crc(bytes: ByteArray, from: Int, to: Int): Int {
            var crc = 0
            for (i in from until to) {
                val byte = bytes[i].toInt() and 0xFF
                var tmp = CRC_TABLE[crc and 0xF]
                crc = (crc shr 4) and 0x0FFF
                crc = crc xor tmp xor CRC_TABLE[byte and 0xF]
                tmp = CRC_TABLE[crc and 0xF]
                crc = (crc shr 4) and 0x0FFF
                crc = crc xor tmp xor CRC_TABLE[(byte shr 4) and 0xF]
            }
            return crc
        }

        /** A FIT timestamp for a Unix time in milliseconds. */
        fun fitTime(epochMs: Long): Long = epochMs / 1000 - FitReader.FIT_EPOCH_S

        /** Degrees as FIT semicircles. */
        fun semicircles(degrees: Double): Long = (degrees * (2147483648.0 / 180.0)).roundToLong()
    }
}
