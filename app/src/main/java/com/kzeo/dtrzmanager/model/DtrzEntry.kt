package com.kzeo.dtrzmanager.model

enum class AssetCategory(val label: String) {
    ALL("Semua"),
    IMAGE("Gambar"),
    XML_PLIST("XML / Plist"),
    ATF("ATF Model"),
    AUDIO("Audio"),
    OTHER("Lainnya")
}

data class DtrzEntry(
    val index: Int,
    val fileName: String,
    val dirIndex: Int,
    val rawDirPath: String, // Uses backslash e.g. assets\1536\image\battles
    val chunkIndex: Int,
    val entryFlags: Int,
    val chunk: DtrzChunk,
    val isModified: Boolean = false,
    val modifiedSize: Long? = null
) {
    val displayPath: String
        get() = if (rawDirPath.isEmpty()) fileName else "${rawDirPath.replace('\\', '/')}/$fileName"

    val folderDisplay: String
        get() = if (rawDirPath.isEmpty()) "/ (root)" else rawDirPath.replace('\\', '/')

    val extension: String
        get() = fileName.substringAfterLast('.', "").lowercase()

    val category: AssetCategory
        get() = when (extension) {
            "png", "jpg", "jpeg", "webp" -> AssetCategory.IMAGE
            "xml", "plist", "fnt", "json", "txt" -> AssetCategory.XML_PLIST
            "atf" -> AssetCategory.ATF
            "mp3", "wav", "ogg" -> AssetCategory.AUDIO
            else -> AssetCategory.OTHER
        }

    val effectiveUncompressedSize: Long
        get() = modifiedSize ?: chunk.uncompressedSize
}

data class DtrzArchive(
    val sourceName: String,
    val header: DtrzHeader,
    val fileNames: List<String>,
    val rawDirNames: List<String>,
    val entries: List<DtrzEntry>,
    val chunks: List<DtrzChunk>
)
