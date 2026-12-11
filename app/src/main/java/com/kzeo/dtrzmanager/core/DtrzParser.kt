package com.kzeo.dtrzmanager.core

import com.kzeo.dtrzmanager.model.DtrzArchive
import com.kzeo.dtrzmanager.model.DtrzChunk
import com.kzeo.dtrzmanager.model.DtrzEntry
import com.kzeo.dtrzmanager.model.DtrzHeader
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.charset.StandardCharsets
import java.util.zip.Inflater

object DtrzParser {

    fun parse(file: File, displayName: String = file.name): DtrzArchive {
        RandomAccessFile(file, "r").use { raf ->
            val fileLength = raf.length()
            if (fileLength < 16) {
                throw IllegalArgumentException("File terlalu kecil untuk format DTRZ.")
            }

            // 1. Magic ("DTRZ")
            val magicBytes = ByteArray(4)
            raf.readFully(magicBytes)
            val magic = String(magicBytes, StandardCharsets.US_ASCII)
            if (magic != "DTRZ") {
                throw IllegalArgumentException("Header tidak valid: '$magic' (harus 'DTRZ').")
            }

            // 2. Counts & version
            val fileCount = readUInt16LE(raf)
            val dirCount = readUInt16LE(raf)
            val version = raf.readUnsignedByte()

            val header = DtrzHeader(
                magic = magic,
                fileCount = fileCount,
                dirCount = dirCount,
                version = version
            )

            // 3. File Names Table (fileCount null-terminated strings)
            val fileNames = ArrayList<String>(fileCount)
            for (i in 0 until fileCount) {
                fileNames.add(readNullTerminatedString(raf))
            }

            // 4. Directory Paths Table (dirCount - 1 null-terminated strings; index 0 is root "")
            val rawDirNames = ArrayList<String>(dirCount)
            rawDirNames.add("")
            for (d in 1 until dirCount) {
                rawDirNames.add(readNullTerminatedString(raf))
            }

            // 5. File Entry Mapping Table (fileCount * 6 bytes: dirIndex, chunkIndex, flags=0xFFFF)
            data class RawFileEntry(val dirIndex: Int, val chunkIndex: Int, val flags: Int)
            val rawEntries = ArrayList<RawFileEntry>(fileCount)
            for (i in 0 until fileCount) {
                val dirIdx = readUInt16LE(raf)
                val chkIdx = readUInt16LE(raf)
                val flags = readUInt16LE(raf)
                rawEntries.add(RawFileEntry(dirIdx, chkIdx, flags))
            }

            // 6. Chunk Table Header
            // DTRZ archives store a uint16 group-count followed by a uint16 chunk-count.
            // In the supplied SF2 archives, group-count is 1 and chunk-count equals fileCount.
            val groupCount = readUInt16LE(raf)
            val chunkCount = readUInt16LE(raf)
            if (groupCount > 1024) {
                throw IllegalArgumentException("Jumlah grup chunk DTRZ tidak valid: $groupCount")
            }
            if (chunkCount <= 0 || chunkCount > 100_000) {
                throw IllegalArgumentException("Jumlah chunk DTRZ tidak valid: $chunkCount")
            }

            // 7. Chunk Table (chunkCount * 16 bytes)
            val chunks = ArrayList<DtrzChunk>(chunkCount)
            for (c in 0 until chunkCount) {
                val offset = readUInt32LE(raf)
                val uncompressedSize = readUInt32LE(raf)
                val bufferSize = readUInt32LE(raf)
                val flags = readUInt16LE(raf)
                val extra = readUInt16LE(raf)
                chunks.add(
                    DtrzChunk(
                        index = c,
                        offset = offset,
                        uncompressedSize = uncompressedSize,
                        bufferSize = bufferSize,
                        flags = flags,
                        extra = extra
                    )
                )
            }

            // Calculate exact stored byte length for each chunk by sorting offsets
            val sortedByOffset = chunks.filter { it.offset > 0 }.sortedBy { it.offset }
            for (i in sortedByOffset.indices) {
                val current = sortedByOffset[i]
                val nextOffset = if (i + 1 < sortedByOffset.size) {
                    sortedByOffset[i + 1].offset
                } else {
                    fileLength
                }
                current.storedSize = (nextOffset - current.offset).coerceAtLeast(0L)
            }

            // 8. Build final entries
            val entries = ArrayList<DtrzEntry>(fileCount)
            for (i in 0 until fileCount) {
                val re = rawEntries[i]
                val dirPath = rawDirNames.getOrElse(re.dirIndex) { "" }
                val chunk = chunks.getOrElse(re.chunkIndex) {
                    DtrzChunk(re.chunkIndex, 0L, 0L, 0L, 0, 0, 0L)
                }
                entries.add(
                    DtrzEntry(
                        index = i,
                        fileName = fileNames[i],
                        dirIndex = re.dirIndex,
                        rawDirPath = dirPath,
                        chunkIndex = re.chunkIndex,
                        entryFlags = re.flags,
                        chunk = chunk
                    )
                )
            }

            return DtrzArchive(
                sourceName = displayName,
                header = header,
                fileNames = fileNames,
                rawDirNames = rawDirNames,
                entries = entries,
                chunks = chunks
            )
        }
    }

    fun extractChunkBytes(archiveFile: File, chunk: DtrzChunk): ByteArray {
        if (chunk.offset <= 0L || chunk.storedSize <= 0L) {
            return ByteArray(0)
        }
        val rawSlice = ByteArray(chunk.storedSize.toInt())
        RandomAccessFile(archiveFile, "r").use { raf ->
            raf.seek(chunk.offset)
            raf.readFully(rawSlice)
        }

        // If stored size matches uncompressed size, it's already raw (e.g. JPG/PNG/MP3)
        if (chunk.storedSize == chunk.uncompressedSize && chunk.uncompressedSize > 0L) {
            return rawSlice
        }

        if (rawSlice.size >= 2) {
            val b0 = rawSlice[0].toInt() and 0xFF
            val b1 = rawSlice[1].toInt() and 0xFF

            // DTRZ uses a 10-byte GZIP header followed by a raw DEFLATE stream.
            // The usual GZIP trailer (CRC32 + ISIZE) is not stored in each chunk.
            // Therefore GZIPInputStream cannot decode these chunks; strip the header
            // and inflate the remaining bytes with nowrap=true.
            if (b0 == 0x1F && b1 == 0x8B) {
                if (rawSlice.size <= 10) {
                    throw IllegalArgumentException("Data GZIP chunk terlalu pendek.")
                }
                val deflatePayload = rawSlice.copyOfRange(10, rawSlice.size)
                val decoded = inflateZlib(deflatePayload, nowrap = true)
                    ?: throw IllegalArgumentException("Gagal mendekompresi DEFLATE pada chunk ${chunk.index}.")
                if (chunk.uncompressedSize > 0L && decoded.size.toLong() != chunk.uncompressedSize) {
                    throw IllegalArgumentException(
                        "Ukuran chunk ${chunk.index} tidak cocok: ${decoded.size} / ${chunk.uncompressedSize} bytes."
                    )
                }
                return decoded
            }

            // Check Zlib header (0x78 0x01 / 0x5E / 0x9C / 0xDA)
            if (b0 == 0x78 && (b1 == 0x01 || b1 == 0x5E || b1 == 0x9C || b1 == 0xDA)) {
                return inflateZlib(rawSlice, nowrap = false) ?: rawSlice
            }
        }

        // Fallback: try standard zlib, then raw deflate, else return rawSlice
        return inflateZlib(rawSlice, nowrap = false)
            ?: inflateZlib(rawSlice, nowrap = true)
            ?: rawSlice
    }

    private fun inflateZlib(input: ByteArray, nowrap: Boolean): ByteArray? {
        val inflater = Inflater(nowrap)
        return try {
            inflater.setInput(input)
            val out = ByteArrayOutputStream(input.size * 2)
            val buf = ByteArray(8192)
            while (!inflater.finished()) {
                val count = inflater.inflate(buf)
                if (count == 0) {
                    if (inflater.needsInput() || inflater.needsDictionary()) break
                }
                out.write(buf, 0, count)
            }
            if (out.size() > 0) out.toByteArray() else null
        } catch (_: Exception) {
            null
        } finally {
            inflater.end()
        }
    }

    private fun readNullTerminatedString(raf: RandomAccessFile): String {
        val baos = ByteArrayOutputStream()
        while (true) {
            val b = raf.read()
            if (b == -1 || b == 0) break
            baos.write(b)
        }
        return baos.toString(StandardCharsets.UTF_8.name())
    }

    private fun readUInt16LE(raf: RandomAccessFile): Int {
        val b0 = raf.readUnsignedByte()
        val b1 = raf.readUnsignedByte()
        return b0 or (b1 shl 8)
    }

    private fun readUInt32LE(raf: RandomAccessFile): Long {
        val bytes = ByteArray(4)
        raf.readFully(bytes)
        return ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN).int.toLong() and 0xFFFFFFFFL
    }
}
