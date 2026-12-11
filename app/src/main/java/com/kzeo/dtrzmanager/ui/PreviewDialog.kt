package com.kzeo.dtrzmanager.ui

import android.graphics.BitmapFactory
import android.media.MediaPlayer
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.kzeo.dtrzmanager.core.AssetHelper
import com.kzeo.dtrzmanager.model.AssetCategory
import com.kzeo.dtrzmanager.model.DtrzEntry
import java.io.File
import java.io.FileOutputStream
import java.nio.charset.StandardCharsets

@Composable
fun AssetPreviewDialog(
    entry: DtrzEntry,
    assetBytes: ByteArray,
    onDismiss: () -> Unit,
    onReplaceFromStorage: () -> Unit,
    onSaveEditedText: (ByteArray) -> Unit,
    onExtractSingle: () -> Unit
) {
    val context = LocalContext.current
    var editedText by remember(entry, assetBytes) {
        mutableStateOf(
            if (entry.category == AssetCategory.XML_PLIST) {
                String(assetBytes, StandardCharsets.UTF_8)
            } else ""
        )
    }
    var isPlayingAudio by remember { mutableStateOf(false) }
    var mediaPlayer by remember { mutableStateOf<MediaPlayer?>(null) }

    DisposableEffect(Unit) {
        onDispose {
            mediaPlayer?.release()
            mediaPlayer = null
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth(0.95f)
                .fillMaxHeight(0.88f),
            shape = RoundedCornerShape(16.dp),
            color = KzeoSurface,
            tonalElevation = 8.dp
        ) {
            Column(modifier = Modifier.fillMaxSize().padding(16.dp)) {
                // Header
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = entry.fileName,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = KzeoCyan
                        )
                        Text(
                            text = "${entry.folderDisplay} • ${AssetHelper.formatSize(assetBytes.size.toLong())}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Default.Close, contentDescription = "Tutup")
                    }
                }

                HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))

                // Metadata Bar
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(KzeoSurfaceVariant, RoundedCornerShape(8.dp))
                        .padding(10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text("Chunk #${entry.chunkIndex}", fontSize = 12.sp, color = KzeoAmber)
                    Text("Offset: 0x${entry.chunk.offset.toString(16).uppercase()}", fontSize = 12.sp)
                    Text(
                        if (entry.isModified) "STATUS: MODIFIED" else "STATUS: ORIGINAL",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        color = if (entry.isModified) KzeoGreen else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                Spacer(modifier = Modifier.height(12.dp))

                // Content Viewer Area
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .background(KzeoDarkBg, RoundedCornerShape(12.dp))
                        .padding(12.dp)
                ) {
                    when (entry.category) {
                        AssetCategory.IMAGE -> {
                            val bitmap = remember(assetBytes) {
                                BitmapFactory.decodeByteArray(assetBytes, 0, assetBytes.size)
                            }
                            if (bitmap != null) {
                                Column(
                                    modifier = Modifier.fillMaxSize(),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.Center
                                ) {
                                    Image(
                                        bitmap = bitmap.asImageBitmap(),
                                        contentDescription = entry.fileName,
                                        modifier = Modifier
                                            .weight(1f)
                                            .fillMaxWidth(),
                                        contentScale = ContentScale.Fit
                                    )
                                    Spacer(modifier = Modifier.height(8.dp))
                                    Text(
                                        text = "Resolusi: ${bitmap.width} x ${bitmap.height} px",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = KzeoCyan
                                    )
                                }
                            } else {
                                Text("Gagal mendekode gambar.", color = KzeoRed)
                            }
                        }

                        AssetCategory.XML_PLIST -> {
                            OutlinedTextField(
                                value = editedText,
                                onValueChange = { editedText = it },
                                modifier = Modifier.fillMaxSize(),
                                textStyle = LocalTextStyle.current.copy(
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 12.sp
                                ),
                                label = { Text("Editor XML / Plist (Bisa diedit langsung)") }
                            )
                        }

                        AssetCategory.AUDIO -> {
                            Column(
                                modifier = Modifier.fillMaxSize(),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Audiotrack,
                                    contentDescription = null,
                                    tint = KzeoCyan,
                                    modifier = Modifier.size(64.dp)
                                )
                                Spacer(modifier = Modifier.height(12.dp))
                                Text("Audio Asset (${entry.extension.uppercase()})")
                                Spacer(modifier = Modifier.height(16.dp))
                                Button(
                                    onClick = {
                                        if (isPlayingAudio) {
                                            mediaPlayer?.stop()
                                            mediaPlayer?.release()
                                            mediaPlayer = null
                                            isPlayingAudio = false
                                        } else {
                                            try {
                                                val tempAudio = File(context.cacheDir, "preview_${entry.fileName}")
                                                FileOutputStream(tempAudio).use { it.write(assetBytes) }
                                                val mp = MediaPlayer().apply {
                                                    setDataSource(tempAudio.absolutePath)
                                                    prepare()
                                                    setOnCompletionListener {
                                                        isPlayingAudio = false
                                                    }
                                                    start()
                                                }
                                                mediaPlayer = mp
                                                isPlayingAudio = true
                                            } catch (_: Exception) {
                                                isPlayingAudio = false
                                            }
                                        }
                                    }
                                ) {
                                    Icon(
                                        if (isPlayingAudio) Icons.Default.Stop else Icons.Default.PlayArrow,
                                        contentDescription = null
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(if (isPlayingAudio) "Stop Audio" else "Putar Audio")
                                }
                            }
                        }

                        else -> {
                            val hexDump = remember(assetBytes) {
                                AssetHelper.buildHexDump(assetBytes, 1024)
                            }
                            Column(modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
                                Text(
                                    text = if (entry.category == AssetCategory.ATF)
                                        "Adobe Texture Format (.ATF) — Hex Inspector:"
                                    else "Binary Hex Inspector:",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = KzeoAmber
                                )
                                Spacer(modifier = Modifier.height(8.dp))
                                Text(
                                    text = hexDump,
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 11.sp,
                                    color = MaterialTheme.colorScheme.onBackground
                                )
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                // Bottom Action Buttons
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = onExtractSingle,
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Default.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Ekstrak", fontSize = 12.sp)
                    }

                    if (entry.category == AssetCategory.XML_PLIST) {
                        Button(
                            onClick = {
                                onSaveEditedText(editedText.toByteArray(StandardCharsets.UTF_8))
                            },
                            modifier = Modifier.weight(1f),
                            colors = ButtonDefaults.buttonColors(containerColor = KzeoGreen, contentColor = KzeoDarkBg)
                        ) {
                            Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Simpan Teks", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        }
                    }

                    Button(
                        onClick = onReplaceFromStorage,
                        modifier = Modifier.weight(1.2f)
                    ) {
                        Icon(Icons.Default.SwapHoriz, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Ganti File", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}
