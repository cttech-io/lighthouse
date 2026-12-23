package io.cttech.lighthouse.metadata

import java.io.DataInputStream
import java.io.EOFException
import java.io.InputStream
import java.io.IOException

/**
 * Reads RetroArch's game databases (the .rdb files in libretro-database): the 8 bytes "RARCHDB\0", an 8-byte offset to
 * the trailer, then one MessagePack map per game, ended by a nil. Only the MessagePack types those files use are
 * understood; anything else ends the read with an [IOException]. Strings come back as [String], integers as
 * [Long]; binary values (crc, md5, sha1) and nested arrays or maps are skipped.
 */
object RetroDb {
    private val MAGIC = "RARCHDB".toByteArray()
    /** No single string in these files comes near this; a bigger length means a corrupt or wrong file. */
    private const val MAX_LENGTH = 1 shl 20

    fun read(input: InputStream, onRecord: (Map<String, Any>) -> Unit) {
        val data = DataInputStream(input.buffered())
        val header = ByteArray(16).also { data.readFully(it) }
        if (!header.copyOfRange(0, 7).contentEquals(MAGIC)) throw IOException("not a RetroArch database")
        val reader = Reader(data)
        while (true) {
            // The file may end between two games, but not inside one: that's a download cut short.
            val type = data.read().takeIf { it >= 0 } ?: return
            @Suppress("UNCHECKED_CAST")
            val record = try { reader.value(type) } catch (e: EOFException) { throw IOException("cut short", e) } as? Map<String, Any> ?: return
            onRecord(record)
        }
    }

    private object Skipped

    private class Reader(private val ins: DataInputStream) {
        fun value(b: Int = ins.readUnsignedByte()): Any? {
            return when {
                b <= 0x7f -> b.toLong()
                b in 0x80..0x8f -> map(b and 0x0f)
                b in 0x90..0x9f -> array(b and 0x0f)
                b in 0xa0..0xbf -> string(b and 0x1f)
                b >= 0xe0 -> (b - 256).toLong()
                else -> when (b) {
                    0xc0 -> null
                    0xc2 -> false
                    0xc3 -> true
                    0xc4 -> skip(ins.readUnsignedByte())
                    0xc5 -> skip(ins.readUnsignedShort())
                    0xc6 -> skip(length(ins.readInt()))
                    0xca -> ins.readFloat().toDouble()
                    0xcb -> ins.readDouble()
                    0xcc -> ins.readUnsignedByte().toLong()
                    0xcd -> ins.readUnsignedShort().toLong()
                    0xce -> ins.readInt().toLong() and 0xffffffffL
                    0xcf -> ins.readLong()
                    0xd0 -> ins.readByte().toLong()
                    0xd1 -> ins.readShort().toLong()
                    0xd2 -> ins.readInt().toLong()
                    0xd3 -> ins.readLong()
                    0xd9 -> string(ins.readUnsignedByte())
                    0xda -> string(ins.readUnsignedShort())
                    0xdb -> string(length(ins.readInt()))
                    0xdc -> array(ins.readUnsignedShort())
                    0xdd -> array(length(ins.readInt()))
                    0xde -> map(ins.readUnsignedShort())
                    0xdf -> map(length(ins.readInt()))
                    else -> throw IOException("unexpected MessagePack type 0x${b.toString(16)}")
                }
            }
        }

        private fun length(n: Int): Int = if (n < 0 || n > MAX_LENGTH) throw IOException("bad length $n") else n

        private fun string(n: Int): String = ByteArray(n).also { ins.readFully(it) }.decodeToString()

        private fun skip(n: Int): Skipped {
            var left = n
            while (left > 0) {
                val skipped = ins.skipBytes(left)
                if (skipped <= 0) { ins.readByte(); left-- } else left -= skipped
            }
            return Skipped
        }

        private fun array(n: Int): Skipped { repeat(n) { value() }; return Skipped }

        private fun map(n: Int): Map<String, Any> {
            val out = HashMap<String, Any>(n * 2)
            repeat(n) {
                val k = value()
                val v = value()
                if (k is String && v != null && v !is Skipped) out[k] = v
            }
            return out
        }
    }
}
