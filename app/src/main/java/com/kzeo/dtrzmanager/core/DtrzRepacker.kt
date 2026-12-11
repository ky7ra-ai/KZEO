package com.kzeo.dtrzmanager.core

import com.kzeo.dtrzmanager.model.DtrzArchive
import com.kzeo.dtrzmanager.model.DtrzChunk
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.charset.StandardCharsets
import java.util.zip.Deflater

object DtrzRepacker {

    private val PRECOMPRESSED_EXTENSIONS = setOf("jpg", "jpeg", "png", "mp3", "ogg", "webp")

    /**
     * Rebuilds a valid DTRZ (.dz) archive with any replaced files, automatically
     * re-compressing compressible assets with Zlib (0x78 0xDA) and recalculating all offsets.
     */
    fun repack(
        originalFile: File,
        archive: DtrzArchive,
        replacements: Map<Int, ByteArray>, // chunkIndex -> new uncompressed bytes
        outputFile: File,
        onProgress: (Int, Int) -> Unit = { _, _ -> }
    ) {
        // Map chunkIndex -> extension for smart compression decision
        val chunkToExt = HashMap<Int, String>()
        for (entry in archive.entries) {
            chunkToExt[entry.chunkIndex] = entry.extension
        }

        // 1. Build Header & String Tables
        val metadataBuf = ByteArrayOutputStream()
        metadataBuf.write("DTRZ".toByteArray(StandardCharsets.US_ASCII))
        writeUInt16LE(metadataBuf, archive.header.fileCount)
        writeUInt16LE(metadataBuf, archive.header.dirCount)
        metadataBuf.write(archive.header.version and 0xFF)

        for (name in archive.fileNames) {
            metadataBuf.write(name.toByteArray(StandardCharsets.UTF_8))
            metadataBuf.write(0)
        }

        for (d in 1 until archive.rawDirNames.size) {
            metadataBuf.write(archive.rawDirNames[d].toByteArray(StandardCharsets.UTF_8))
            metadataBuf.write(0)
        }

        for (entry in archive.entries) {
            writeUInt16LE(metadataBuf, entry.dirIndex)
            writeUInt16LE(metadataBuf, entry.chunkIndex)
            writeUInt16LE(metadataBuf, entry.entryFlags)
        }

        // Chunk count header: uint16(0) + uint16(chunkCount)
        writeUInt16LE(metadataBuf, 0)
        writeUInt16LE(metadataBuf, archive.chunks.size)

        val headerAndStringsBytes = metadataBuf.toByteArray()
        val chunkTableSize = archive.chunks.size * 16
        val dataStartOffset = (headerAndStringsBytes.size + chunkTableSize).toLong()

        // 2. Prepare payloads and updated chunk records
        val updatedChunks = ArrayList<DtrzChunk>(archive.chunks.size)
        val payloadBlobs = ArrayList<ByteArray>(archive.chunks.size)
        var currentOffset = dataStartOffset

        val total = archive.chunks.size
        for (i in 0 until total) {
            onProgress(i + 1, total)
            val origChunk = archive.chunks[i]
            val ext = chunkToExt[i] ?: ""
            val replacedBytes = replacements[i]

            if (replacedBytes != null) {
                val shouldCompress = ext !in PRECOMPRESSED_EXTENSIONS && replacedBytes.size > 64
                val (storedBytes, flags) = if (shouldCompress) {
                    val compressed = compressZlib(replacedBytes)
                    if (compressed.size < replacedBytes.size) {
                        compressed to 1
                    } else {
                        replacedBytes to 0
                    }
                } else {
                    replacedBytes to 0
                }

                updatedChunks.add(
                    DtrzChunk(
                        index = i,
                        offset = currentOffset,
                        uncompressedSize = replacedBytes.size.toLong(),
                        bufferSize = replacedBytes.size.toLong(),
                        flags = flags,
                        extra = origChunk.extra,
                        storedSize = storedBytes.size.toLong()
                    )
                )
                payloadBlobs.add(storedBytes)
                currentOffset += storedBytes.size.toLong()
            } else {
                // Keep original uncompressed data and re-pack cleanly, or copy exact stored slice
                val uncompressed = DtrzParser.extractChunkBytes(originalFile, origChunk)
                val wasCompressed = origChunk.storedSize != origChunk.uncompressedSize && origChunk.uncompressedSize > 0L
                val (storedBytes, flags) = if (wasCompressed && uncompressed.isNotEmpty()) {
                    val compressed = compressZlib(uncompressed)
                    if (compressed.size < uncompressed.size) {
                        compressed to 1
                    } else {
                        uncompressed to 0
                    }
                } else {
                    uncompressed to 0
                }

                updatedChunks.add(
                    DtrzChunk(
                        index = i,
                        offset = currentOffset,
                        uncompressedSize = uncompressed.size.toLong(),
                        bufferSize = uncompressed.size.toLong(),
                        flags = flags,
                        extra = origChunk.extra,
                        storedSize = storedBytes.size.toLong()
                    )
                )
                payloadBlobs.add(storedBytes)
                currentOffset += storedBytes.size.toLong()
            }
        }

        // 3. Serialize Chunk Table
        val chunkTableBuf = ByteArrayOutputStream(chunkTableSize)
        for (chk in updatedChunks) {
            writeUInt32LE(chunkTableBuf, chk.offset)
            writeUInt32LE(chunkTableBuf, chk.uncompressedSize)
            writeUInt32LE(chunkTableBuf, chk.bufferSize)
            writeUInt16LE(chunkTableBuf, chk.flags)
            writeUInt16LE(chunkTableBuf, chk.extra)
        }

        // 4. Write Final DTRZ File
        FileOutputStream(outputFile).use { fos ->
            fos.write(headerAndStringsBytes)
            fos.write(chunkTableBuf.toByteArray())
            for (blob in payloadBlobs) {
                fos.write(blob)
            }
            fos.flush()
        }
    }

    private fun compressZlib(data: ByteArray): ByteArray {
        val deflater = Deflater(Deflater.BEST_COMPRESSION, false)
        return try {
            deflater.setInput(data)
            deflater.finish()
            val out = ByteArrayOutputStream(data.size)
            val buf = ByteArray(8192)
            while (!deflater.finished()) {
                val count = deflater.deflate(buf)
                out.write(buf, 0, count)
            }
            out.toByteArray()
        } finally {
            deflater.end()
        }
    }

    private fun writeUInt16LE(out: ByteArrayOutputStream, value: Int) {
        out.write(value and 0xFF)
        out.write((value shr 8) and 0xFF)
    }

    private fun writeUInt32LE(out: ByteArrayOutputStream, value: Long) {
        val buf = ByteBuffer.allocate(4).order(ByteOrder.LITTLE_ENDIAN)
        buf.putInt((value and 0xFFFFFFFFL).toInt())
        out.write(buf.array())
    }
}
