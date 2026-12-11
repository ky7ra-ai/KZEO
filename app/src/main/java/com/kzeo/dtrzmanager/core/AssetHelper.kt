package com.kzeo.dtrzmanager.core

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import java.io.File
import java.io.FileOutputStream
import java.util.Locale

object AssetHelper {

    fun formatSize(bytes: Long): String {
        if (bytes < 1024) return "$bytes B"
        val kb = bytes / 1024.0
        if (kb < 1024) return String.format(Locale.US, "%.1f KB", kb)
        val mb = kb / 1024.0
        return String.format(Locale.US, "%.2f MB", mb)
    }

    fun getFileNameFromUri(context: Context, uri: Uri): String {
        var result: String? = null
        if (uri.scheme == "content") {
            context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (idx >= 0) {
                        result = cursor.getString(idx)
                    }
                }
            }
        }
        if (result == null) {
            result = uri.path?.substringAfterLast('/') ?: "bundle.dz"
        }
        return result!!
    }

    fun copyUriToCache(context: Context, uri: Uri, targetName: String): File {
        val outFile = File(context.cacheDir, targetName)
        context.contentResolver.openInputStream(uri)?.use { input ->
            FileOutputStream(outFile).use { output ->
                input.copyTo(output)
            }
        } ?: throw IllegalStateException("Gagal membaca file dari URI.")
        return outFile
    }

    fun readBytesFromUri(context: Context, uri: Uri): ByteArray {
        return context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
            ?: throw IllegalStateException("Gagal membaca file pengganti.")
    }

    fun buildHexDump(bytes: ByteArray, maxBytes: Int = 512): String {
        val limit = minOf(bytes.size, maxBytes)
        val sb = StringBuilder()
        for (i in 0 until limit step 16) {
            sb.append(String.format(Locale.US, "%04X: ", i))
            for (j in 0 until 16) {
                if (i + j < limit) {
                    sb.append(String.format(Locale.US, "%02X ", bytes[i + j].toInt() and 0xFF))
                } else {
                    sb.append("   ")
                }
            }
            sb.append(" | ")
            for (j in 0 until 16) {
                if (i + j < limit) {
                    val c = bytes[i + j].toInt() and 0xFF
                    sb.append(if (c in 32..126) c.toChar() else '.')
                }
            }
            sb.append('\n')
        }
        if (bytes.size > maxBytes) {
            sb.append("\n... (${bytes.size - maxBytes} bytes lainnya)")
        }
        return sb.toString()
    }
}
