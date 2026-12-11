package com.kzeo.dtrzmanager.model

data class DtrzChunk(
    val index: Int,
    val offset: Long,
    val uncompressedSize: Long,
    val bufferSize: Long,
    val flags: Int,
    val extra: Int,
    var storedSize: Long = 0L
)
