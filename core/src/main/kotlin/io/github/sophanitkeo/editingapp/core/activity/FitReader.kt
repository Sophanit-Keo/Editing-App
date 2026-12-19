package io.github.sophanitkeo.editingapp.core.activity

/**
 * One message read from a FIT file: its global message number and its valid field values, by field number. Integer
 * fields are [Long]s, floating-point fields [Double]s and strings [String]s. Fields holding their type's "invalid"
 * value are left out, and so are arrays, which nothing here needs.
 */
internal class FitMessage(val global: Int, private val fields: Map<Int, Any>) {
    fun long(field: Int): Long? = fields[field] as? Long

    fun double(field: Int): Double? = when (val value = fields[field]) {
        is Long -> value.toDouble()
        is Double -> value
        else -> null
    }

    fun string(field: Int): String? = fields[field] as? String

    /** A value stored as an integer times [scale] plus [offset], in its real units. */
    fun scaled(field: Int, scale: Double, offset: Double = 0.0): Double? = double(field)?.let { it / scale - offset }
}

/**
 * Reads the messages of a FIT file, the format Garmin watches record activities in (the "Flexible and Interoperable
 * Data Transfer" protocol). Only the file's structure is read here; what the messages mean is up to the caller.
 *
 * Reading is lenient: a damaged or cut-off file gives the messages before the damage, so most of a recording that
 * was interrupted still shows. The file's checksum isn't checked for the same reason. Several FIT files chained one
 * after another are read in turn.
 */
internal object FitReader {

    /** The FIT epoch, 1989-12-31T00:00:00Z, in Unix seconds. */
    const val FIT_EPOCH_S: Long = 631_065_600L

    /** Timestamps below this are seconds since the device was switched on, not real dates. */
    const val MIN_DATE_TIME: Long = 0x10000000L

    /** The field number of every message's timestamp. */
    const val TIMESTAMP_FIELD: Int = 253

    private const val MIN_HEADER_SIZE = 12

    /** Whether [bytes] start like a FIT file. */
    fun isFit(bytes: ByteArray): Boolean = hasHeaderAt(bytes, 0)

    /** Calls [onMessage] with every data message in [bytes], in file order. */
    fun read(bytes: ByteArray, onMessage: (FitMessage) -> Unit) {
        if (!hasHeaderAt(bytes, 0)) throw ActivityFileException("Not a FIT file")
        var offset = 0
        while (hasHeaderAt(bytes, offset)) {
            offset = readFile(bytes, offset, onMessage)
        }
    }

    /** Unix time in milliseconds for a FIT timestamp, or null when it isn't a real date. */
    fun epochMs(fitSeconds: Long?): Long? =
        fitSeconds?.takeIf { it >= MIN_DATE_TIME }?.let { (it + FIT_EPOCH_S) * 1000 }

    private fun hasHeaderAt(bytes: ByteArray, offset: Int): Boolean {
        if (offset < 0 || bytes.size - offset < MIN_HEADER_SIZE) return false
        val headerSize = bytes[offset].toInt() and 0xFF
        return headerSize >= MIN_HEADER_SIZE &&
            bytes[offset + 8] == '.'.code.toByte() &&
            bytes[offset + 9] == 'F'.code.toByte() &&
            bytes[offset + 10] == 'I'.code.toByte() &&
            bytes[offset + 11] == 'T'.code.toByte()
    }

    /** Reads one file starting at [offset] and returns where the next one would start. */
    private fun readFile(bytes: ByteArray, offset: Int, onMessage: (FitMessage) -> Unit): Int {
        val headerSize = bytes[offset].toInt() and 0xFF
        val dataSize = unsigned(bytes, offset + 4, 4, bigEndian = false)
        val dataStart = offset + headerSize
        val available = (bytes.size - dataStart).toLong()
        // A writer that was cut off may leave the size at 0: read up to the end then.
        val dataEnd = dataStart + (if (dataSize in 1..available) dataSize else available).toInt()
        RecordDecoder(bytes, dataStart, dataEnd, onMessage).run()
        return dataEnd + CRC_SIZE
    }

    private const val CRC_SIZE = 2

    /** What a definition message says the data messages of one local type hold. */
    private class Definition(
        val global: Int,
        val bigEndian: Boolean,
        /** Field number, size and base type of each field, three entries per field. */
        val fields: IntArray,
        /** Bytes of developer fields after the regular ones, which are skipped. */
        val developerBytes: Int,
    ) {
        val size: Int = (0 until fields.size / 3).sumOf { fields[it * 3 + 1] } + developerBytes
    }

    private class RecordDecoder(
        private val bytes: ByteArray,
        start: Int,
        private val end: Int,
        private val onMessage: (FitMessage) -> Unit,
    ) {
        private var pos = start
        private val definitions = arrayOfNulls<Definition>(16)

        /** The last full timestamp seen, which compressed timestamps count from; -1 before the first. */
        private var lastTimestamp = -1L

        fun run() {
            while (pos < end) {
                val header = bytes[pos].toInt() and 0xFF
                pos++
                val ok = when {
                    header and 0x80 != 0 -> readCompressedTimestampData(header)
                    header and 0x40 != 0 -> readDefinition(header)
                    else -> readData(definitions[header and 0x0F], timestamp = null)
                }
                if (!ok) return
            }
        }

        private fun readCompressedTimestampData(header: Int): Boolean {
            val definition = definitions[(header shr 5) and 0x03]
            val offset = (header and 0x1F).toLong()
            val timestamp = if (lastTimestamp < 0) {
                null
            } else {
                var value = (lastTimestamp and 0x1FL.inv()) + offset
                // The 5-bit offset rolled over since the last full timestamp.
                if (offset < (lastTimestamp and 0x1F)) value += 0x20
                value
            }
            return readData(definition, timestamp)
        }

        private fun readDefinition(header: Int): Boolean {
            if (pos + 5 > end) return false
            val bigEndian = bytes[pos + 1].toInt() == 1
            val global = unsigned(bytes, pos + 2, 2, bigEndian).toInt()
            val count = bytes[pos + 4].toInt() and 0xFF
            pos += 5
            if (pos + count * 3 > end) return false
            val fields = IntArray(count * 3)
            for (i in 0 until count) {
                fields[i * 3] = bytes[pos].toInt() and 0xFF
                fields[i * 3 + 1] = bytes[pos + 1].toInt() and 0xFF
                fields[i * 3 + 2] = bytes[pos + 2].toInt() and 0xFF
                pos += 3
            }
            var developerBytes = 0
            if (header and 0x20 != 0) {
                if (pos >= end) return false
                val developerCount = bytes[pos].toInt() and 0xFF
                pos++
                if (pos + developerCount * 3 > end) return false
                repeat(developerCount) {
                    developerBytes += bytes[pos + 1].toInt() and 0xFF
                    pos += 3
                }
            }
            definitions[header and 0x0F] = Definition(global, bigEndian, fields, developerBytes)
            return true
        }

        private fun readData(definition: Definition?, timestamp: Long?): Boolean {
            // Data for a type that was never defined: the file is damaged from here on.
            if (definition == null || pos + definition.size > end) return false
            val values = HashMap<Int, Any>()
            val fields = definition.fields
            for (i in 0 until fields.size / 3) {
                val number = fields[i * 3]
                val size = fields[i * 3 + 1]
                decodeValue(bytes, pos, size, fields[i * 3 + 2], definition.bigEndian)?.let { values[number] = it }
                pos += size
            }
            pos += definition.developerBytes
            if (timestamp != null && TIMESTAMP_FIELD !in values) values[TIMESTAMP_FIELD] = timestamp
            (values[TIMESTAMP_FIELD] as? Long)?.let { lastTimestamp = it }
            onMessage(FitMessage(definition.global, values))
            return true
        }
    }

    /** Bytes per value of each base type, by its number (the low five bits of the base type byte). */
    private val ELEMENT_SIZES = intArrayOf(1, 1, 1, 2, 2, 4, 4, 1, 4, 8, 1, 2, 4, 1, 8, 8, 8)

    private const val TYPE_STRING = 7

    /** One field's value, or null when it's invalid, an array or of an unknown type. */
    private fun decodeValue(bytes: ByteArray, pos: Int, size: Int, baseType: Int, bigEndian: Boolean): Any? {
        val type = baseType and 0x1F
        if (type >= ELEMENT_SIZES.size || size == 0) return null
        if (type == TYPE_STRING) return decodeString(bytes, pos, size)
        if (size != ELEMENT_SIZES[type]) return null
        val raw = unsigned(bytes, pos, size, bigEndian)
        return when (type) {
            // enum, uint8, byte
            0, 2, 13 -> raw.takeIf { it != 0xFFL }
            // sint8, sint16, sint32
            1 -> raw.toByte().toLong().takeIf { it != 0x7FL }
            3 -> raw.toShort().toLong().takeIf { it != 0x7FFFL }
            5 -> raw.toInt().toLong().takeIf { it != 0x7FFFFFFFL }
            // uint16, uint32
            4 -> raw.takeIf { it != 0xFFFFL }
            6 -> raw.takeIf { it != 0xFFFFFFFFL }
            // uint8z, uint16z, uint32z, uint64z: zero is invalid
            10, 11, 12, 16 -> raw.takeIf { it != 0L }
            8 -> if (raw == 0xFFFFFFFFL) null else Float.fromBits(raw.toInt()).toDouble().takeIf { it.isFinite() }
            9 -> if (raw == -1L) null else Double.fromBits(raw).takeIf { it.isFinite() }
            14 -> raw.takeIf { it != Long.MAX_VALUE }
            15 -> raw.takeIf { it != -1L }
            else -> null
        }
    }

    private fun decodeString(bytes: ByteArray, pos: Int, size: Int): String? {
        var length = 0
        while (length < size && bytes[pos + length].toInt() != 0) length++
        if (length == 0) return null
        return String(bytes, pos, length, Charsets.UTF_8).trim().ifEmpty { null }
    }

    /** [size] bytes at [pos] as an unsigned integer (eight bytes fill the whole [Long]). */
    private fun unsigned(bytes: ByteArray, pos: Int, size: Int, bigEndian: Boolean): Long {
        var value = 0L
        if (bigEndian) {
            for (i in 0 until size) value = (value shl 8) or (bytes[pos + i].toLong() and 0xFF)
        } else {
            for (i in size - 1 downTo 0) value = (value shl 8) or (bytes[pos + i].toLong() and 0xFF)
        }
        return value
    }
}
