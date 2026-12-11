package com.kzeo.dtrzmanager.ui

import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kzeo.dtrzmanager.core.AssetHelper
import com.kzeo.dtrzmanager.core.DtrzParser
import com.kzeo.dtrzmanager.core.DtrzRepacker
import com.kzeo.dtrzmanager.model.AssetCategory
import com.kzeo.dtrzmanager.model.DtrzArchive
import com.kzeo.dtrzmanager.model.DtrzEntry
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MainScreen() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var workingFile by remember { mutableStateOf<File?>(null) }
    var archive by remember { mutableStateOf<DtrzArchive?>(null) }
    var replacements by remember { mutableStateOf<Map<Int, ByteArray>>(emptyMap()) }

    var searchQuery by remember { mutableStateOf("") }
    var selectedCategory by remember { mutableStateOf(AssetCategory.ALL) }
    var selectedFolder by remember { mutableStateOf("ALL") }

    var isLoading by remember { mutableStateOf(false) }
    var statusText by remember { mutableStateOf("Siap membuka bundle DTRZ (.dz)") }

    // Preview dialog state
    var previewEntry by remember { mutableStateOf<DtrzEntry?>(null) }
    var previewBytes by remember { mutableStateOf<ByteArray?>(null) }
    var pendingSingleExtractEntry by remember { mutableStateOf<DtrzEntry?>(null) }
    var pendingReplaceEntry by remember { mutableStateOf<DtrzEntry?>(null) }

    // 1. Open .dz bundle launcher
    val openBundleLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) {
            scope.launch {
                isLoading = true
                statusText = "Membaca struktur DTRZ..."
                try {
                    val name = AssetHelper.getFileNameFromUri(context, uri)
                    val cached = withContext(Dispatchers.IO) {
                        AssetHelper.copyUriToCache(context, uri, "active_bundle.dz")
                    }
                    val parsed = withContext(Dispatchers.IO) {
                        DtrzParser.parse(cached, name)
                    }
                    workingFile = cached
                    archive = parsed
                    replacements = emptyMap()
                    selectedFolder = "ALL"
                    selectedCategory = AssetCategory.ALL
                    searchQuery = ""
                    statusText = "Berhasil memuat ${parsed.entries.size} file dari ${parsed.header.dirCount} folder"
                } catch (e: Exception) {
                    Toast.makeText(context, "Error: ${e.message}", Toast.LENGTH_LONG).show()
                    statusText = "Gagal membuka file: ${e.message}"
                } finally {
                    isLoading = false
                }
            }
        }
    }

    // 2. Replace single file picker
    val replaceFileLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        val target = pendingReplaceEntry
        if (uri != null && target != null) {
            scope.launch {
                try {
                    val newBytes = withContext(Dispatchers.IO) {
                        AssetHelper.readBytesFromUri(context, uri)
                    }
                    replacements = replacements + (target.chunkIndex to newBytes)
                    previewBytes = newBytes
                    previewEntry = target.copy(isModified = true, modifiedSize = newBytes.size.toLong())
                    Toast.makeText(
                        context,
                        "Diganti: ${target.fileName} (${AssetHelper.formatSize(newBytes.size.toLong())})",
                        Toast.LENGTH_SHORT
                    ).show()
                } catch (e: Exception) {
                    Toast.makeText(context, "Gagal mengganti file: ${e.message}", Toast.LENGTH_LONG).show()
                }
            }
        }
    }

    // 3. Export single extracted asset
    val exportSingleLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("*/*")
    ) { uri: Uri? ->
        val target = pendingSingleExtractEntry
        val file = workingFile
        if (uri != null && target != null && file != null) {
            scope.launch {
                try {
                    val bytes = replacements[target.chunkIndex] ?: withContext(Dispatchers.IO) {
                        DtrzParser.extractChunkBytes(file, target.chunk)
                    }
                    withContext(Dispatchers.IO) {
                        context.contentResolver.openOutputStream(uri)?.use { it.write(bytes) }
                    }
                    Toast.makeText(context, "Diekstrak: ${target.fileName}", Toast.LENGTH_SHORT).show()
                } catch (e: Exception) {
                    Toast.makeText(context, "Gagal ekstrak: ${e.message}", Toast.LENGTH_LONG).show()
                }
            }
        }
    }

    // 4. Repack & Export modified .dz archive
    val exportRepackedLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/octet-stream")
    ) { uri: Uri? ->
        val currentArchive = archive
        val origFile = workingFile
        if (uri != null && currentArchive != null && origFile != null) {
            scope.launch {
                isLoading = true
                statusText = "Membangun ulang archive DTRZ..."
                try {
                    val tempOut = File(context.cacheDir, "repacked_output.dz")
                    withContext(Dispatchers.IO) {
                        DtrzRepacker.repack(
                            originalFile = origFile,
                            archive = currentArchive,
                            replacements = replacements,
                            outputFile = tempOut
                        ) { done, total ->
                            statusText = "Repacking chunk $done / $total..."
                        }
                        context.contentResolver.openOutputStream(uri)?.use { outStream ->
                            tempOut.inputStream().use { inStream ->
                                inStream.copyTo(outStream)
                            }
                        }
                    }
                    statusText = "Sukses! Bundle baru berhasil diekspor (${replacements.size} file diganti)."
                    Toast.makeText(context, "Bundle DTRZ berhasil disimpan!", Toast.LENGTH_LONG).show()
                } catch (e: Exception) {
                    statusText = "Gagal repack: ${e.message}"
                    Toast.makeText(context, "Error repack: ${e.message}", Toast.LENGTH_LONG).show()
                } finally {
                    isLoading = false
                }
            }
        }
    }

    // Filtered list
    val filteredEntries = remember(archive, replacements, searchQuery, selectedCategory, selectedFolder) {
        val list = archive?.entries ?: emptyList()
        list.map { entry ->
            val mod = replacements[entry.chunkIndex]
            if (mod != null) entry.copy(isModified = true, modifiedSize = mod.size.toLong()) else entry
        }.filter { entry ->
            val matchesCat = selectedCategory == AssetCategory.ALL || entry.category == selectedCategory
            val matchesFolder = selectedFolder == "ALL" || entry.folderDisplay == selectedFolder
            val matchesSearch = searchQuery.isBlank() ||
                entry.displayPath.contains(searchQuery, ignoreCase = true)
            matchesCat && matchesFolder && matchesSearch
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(
                            "KZEO DTRZ STUDIO",
                            fontWeight = FontWeight.ExtraBold,
                            fontSize = 18.sp,
                            color = KzeoCyan
                        )
                        Text(
                            text = archive?.sourceName ?: "Marmalade / SF2 Asset Bundle Tool",
                            fontSize = 11.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                },
                actions = {
                    IconButton(onClick = { openBundleLauncher.launch(arrayOf("*/*")) }) {
                        Icon(Icons.Default.FolderOpen, contentDescription = "Buka Bundle", tint = KzeoCyan)
                    }
                    if (archive != null) {
                        IconButton(onClick = {
                            val baseName = archive!!.sourceName.substringBeforeLast('.')
                            exportRepackedLauncher.launch("${baseName}_KZEO.dz")
                        }) {
                            Icon(Icons.Default.Save, contentDescription = "Simpan / Repack Bundle", tint = KzeoGreen)
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = KzeoSurface)
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(KzeoDarkBg)
                .padding(padding)
        ) {
            if (isLoading) {
                LinearProgressIndicator(
                    modifier = Modifier.fillMaxWidth(),
                    color = KzeoCyan
                )
            }

            // Status / Summary Banner
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                shape = RoundedCornerShape(10.dp),
                color = KzeoSurface
            ) {
                Row(
                    modifier = Modifier.padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        Icons.Default.Info,
                        contentDescription = null,
                        tint = KzeoAmber,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = statusText,
                        fontSize = 12.sp,
                        modifier = Modifier.weight(1f)
                    )
                    if (replacements.isNotEmpty()) {
                        Badge(containerColor = KzeoGreen, contentColor = KzeoDarkBg) {
                            Text("${replacements.size} Edit", fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }

            if (archive == null) {
                // Empty State
                Box(
                    modifier = Modifier.fillMaxSize().padding(24.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(
                            imageVector = Icons.Default.Inventory2,
                            contentDescription = null,
                            tint = KzeoCyan,
                            modifier = Modifier.size(72.dp)
                        )
                        Spacer(modifier = Modifier.height(16.dp))
                        Text(
                            "Belum Ada Asset Bundle Dibuka",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            "Pilih file asset bundle DTRZ (.dz) seperti assets.dz atau archive pack Shadow Fight 2 untuk melihat, mengekstrak, dan mengganti isinya.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 16.dp)
                        )
                        Spacer(modifier = Modifier.height(20.dp))
                        Button(
                            onClick = { openBundleLauncher.launch(arrayOf("*/*")) },
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Icon(Icons.Default.FolderOpen, contentDescription = null)
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Buka File DTRZ (.dz)", fontWeight = FontWeight.Bold)
                        }
                    }
                }
            } else {
                // Search Bar
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp),
                    placeholder = { Text("Cari nama file atau folder (mis. hermit, armor, xml)...") },
                    leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                    trailingIcon = {
                        if (searchQuery.isNotEmpty()) {
                            IconButton(onClick = { searchQuery = "" }) {
                                Icon(Icons.Default.Clear, contentDescription = "Hapus")
                            }
                        }
                    },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp)
                )

                // Category Filter Chips
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    AssetCategory.entries.forEach { cat ->
                        FilterChip(
                            selected = selectedCategory == cat,
                            onClick = { selectedCategory = cat },
                            label = { Text(cat.label, fontSize = 12.sp) }
                        )
                    }
                }

                // Folder Selector Row
                val folders = remember(archive) {
                    listOf("ALL") + (archive?.entries?.map { it.folderDisplay }?.distinct() ?: emptyList())
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 12.dp, vertical = 2.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    folders.take(40).forEach { folder ->
                        val label = if (folder == "ALL") "Semua Folder (${archive?.header?.dirCount})" else folder
                        AssistChip(
                            onClick = { selectedFolder = folder },
                            label = {
                                Text(
                                    text = label,
                                    fontSize = 11.sp,
                                    color = if (selectedFolder == folder) KzeoCyan else Color.Unspecified
                                )
                            }
                        )
                    }
                }

                // Asset List
                LazyColumn(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(filteredEntries, key = { it.index }) { entry ->
                        AssetItemCard(
                            entry = entry,
                            onClick = {
                                val file = workingFile ?: return@AssetItemCard
                                scope.launch {
                                    val bytes = replacements[entry.chunkIndex] ?: withContext(Dispatchers.IO) {
                                        DtrzParser.extractChunkBytes(file, entry.chunk)
                                    }
                                    previewEntry = entry
                                    previewBytes = bytes
                                }
                            },
                            onQuickReplace = {
                                pendingReplaceEntry = entry
                                replaceFileLauncher.launch(arrayOf("*/*"))
                            }
                        )
                    }
                }
            }
        }
    }

    // Preview & Replace Dialog
    if (previewEntry != null && previewBytes != null) {
        val currentEntry = previewEntry!!
        val currentBytes = previewBytes!!
        AssetPreviewDialog(
            entry = currentEntry,
            assetBytes = currentBytes,
            onDismiss = {
                previewEntry = null
                previewBytes = null
            },
            onReplaceFromStorage = {
                pendingReplaceEntry = currentEntry
                replaceFileLauncher.launch(arrayOf("*/*"))
            },
            onSaveEditedText = { newBytes ->
                replacements = replacements + (currentEntry.chunkIndex to newBytes)
                previewBytes = newBytes
                previewEntry = currentEntry.copy(isModified = true, modifiedSize = newBytes.size.toLong())
                Toast.makeText(context, "Perubahan XML disimpan ke antrean repack!", Toast.LENGTH_SHORT).show()
            },
            onExtractSingle = {
                pendingSingleExtractEntry = currentEntry
                exportSingleLauncher.launch(currentEntry.fileName)
            }
        )
    }
}

@Composable
private fun AssetItemCard(
    entry: DtrzEntry,
    onClick: () -> Unit,
    onQuickReplace: () -> Unit
) {
    val icon = when (entry.category) {
        AssetCategory.ALL -> Icons.Default.Folder
        AssetCategory.IMAGE -> Icons.Default.Image
        AssetCategory.XML_PLIST -> Icons.Default.Code
        AssetCategory.ATF -> Icons.Default.ViewInAr
        AssetCategory.AUDIO -> Icons.Default.MusicNote
        AssetCategory.OTHER -> Icons.Default.InsertDriveFile
    }

    val tint = when {
        entry.isModified -> KzeoGreen
        entry.category == AssetCategory.IMAGE -> KzeoCyan
        entry.category == AssetCategory.XML_PLIST -> KzeoAmber
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(12.dp),
        color = KzeoSurface
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = tint,
                modifier = Modifier.size(28.dp)
            )
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = entry.fileName,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 14.sp,
                    color = if (entry.isModified) KzeoGreen else MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = entry.folderDisplay,
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "Size: ${AssetHelper.formatSize(entry.effectiveUncompressedSize)} • Chunk #${entry.chunkIndex}",
                    fontSize = 11.sp,
                    color = if (entry.isModified) KzeoGreen else KzeoCyan
                )
            }
            IconButton(onClick = onQuickReplace) {
                Icon(
                    imageVector = Icons.Default.SwapHoriz,
                    contentDescription = "Ganti File",
                    tint = KzeoAmber
                )
            }
        }
    }
}
