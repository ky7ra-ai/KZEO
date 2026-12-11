package com.kzeo.dtrzmanager.model

data class DtrzHeader(
    val magic: String,
    val fileCount: Int,
    val dirCount: Int,
    val version: Int
)
