package com.example.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AddPhotoAlternate
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Lightbulb
import androidx.compose.material.icons.rounded.MovieFilter
import androidx.compose.material.icons.rounded.PlayCircle
import androidx.compose.material.icons.rounded.RecordVoiceOver
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.data.ProductAnalysis
import com.example.media.DemoVideoStorage
import com.example.ui.components.DemoVideoPreviewDialog
import com.example.viewmodel.DemoVideoUiState
import com.example.viewmodel.ProductAnalysisUiState

@Composable
fun ProductAnalyzerPanel(
    selectedImageUri: Uri?,
    productNote: String,
    analysisState: ProductAnalysisUiState,
    demoVideoState: DemoVideoUiState,
    demoIncludeVoiceover: Boolean,
    onSelectImage: (Uri?) -> Unit,
    onNoteChange: (String) -> Unit,
    onAnalyzeClick: () -> Unit,
    onSendPromptToStudio: (String) -> Unit,
    onToggleVoiceover: (Boolean) -> Unit,
    onGenerateDemoVideo: () -> Unit,
    isVeoConfigured: Boolean,
    onGenerateVeoVideo: () -> Unit,
    onShowDemoVideoPreview: () -> Unit,
    onDismissDemoVideoPreview: () -> Unit,
    onSaveDemoVideo: ((Boolean, String) -> Unit) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val isLoading = analysisState is ProductAnalysisUiState.Loading

    val photoPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) onSelectImage(uri)
    }

    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter,
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 600.dp),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            item {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    // Clean photo picker box
                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(
                            1.dp,
                            if (selectedImageUri != null) MaterialTheme.colorScheme.secondary.copy(alpha = 0.65f)
                            else MaterialTheme.colorScheme.outline
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .aspectRatio(4f / 3f)
                            .clickable(enabled = !isLoading) {
                                photoPicker.launch(
                                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                )
                            }
                            .testTag("pick_product_photo_button"),
                    ) {
                        if (selectedImageUri != null) {
                            Box(modifier = Modifier.fillMaxSize()) {
                                AsyncImage(
                                    model = selectedImageUri,
                                    contentDescription = "Foto produk terpilih",
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize(),
                                )
                                Surface(
                                    shape = RoundedCornerShape(999.dp),
                                    color = MaterialTheme.colorScheme.surface.copy(alpha = 0.88f),
                                    modifier = Modifier
                                        .align(Alignment.BottomEnd)
                                        .padding(12.dp),
                                ) {
                                    Text(
                                        text = "Ganti Foto",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.secondary,
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                                    )
                                }
                            }
                        } else {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.Center,
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(24.dp),
                            ) {
                                Icon(
                                    Icons.Rounded.AddPhotoAlternate,
                                    contentDescription = "Pilih foto produk",
                                    tint = MaterialTheme.colorScheme.secondary,
                                    modifier = Modifier.size(40.dp),
                                )
                                Spacer(Modifier.height(10.dp))
                                Text(
                                    text = "Pilih Foto Produk",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                                Spacer(Modifier.height(4.dp))
                                Text(
                                    text = "Otomatis buat Hook, Problem & Solusi, serta CTR",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }

                    OutlinedTextField(
                        value = productNote,
                        onValueChange = onNoteChange,
                        placeholder = { Text("Catatan singkat (opsional, mis. harga / target pembeli)") },
                        singleLine = true,
                        enabled = !isLoading,
                        shape = RoundedCornerShape(14.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = MaterialTheme.colorScheme.secondary,
                            unfocusedBorderColor = MaterialTheme.colorScheme.outline,
                            focusedContainerColor = MaterialTheme.colorScheme.surface,
                            unfocusedContainerColor = MaterialTheme.colorScheme.surface,
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("product_note_input"),
                    )

                    Button(
                        onClick = onAnalyzeClick,
                        enabled = selectedImageUri != null && !isLoading,
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.secondary,
                            contentColor = MaterialTheme.colorScheme.onSecondary,
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(50.dp)
                            .testTag("analyze_product_button"),
                    ) {
                        if (isLoading) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                strokeWidth = 2.dp,
                                color = MaterialTheme.colorScheme.onSecondary,
                            )
                            Spacer(Modifier.width(8.dp))
                            Text("Menganalisa...")
                        } else {
                            Icon(Icons.Rounded.AutoAwesome, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text("Analisa Produk")
                        }
                    }
                }
            }

            when (analysisState) {
                ProductAnalysisUiState.Idle -> Unit

                ProductAnalysisUiState.Loading -> {
                    item {
                        Text(
                            text = "Menyusun Hook, Problem & Solusi, serta skor CTR...",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 4.dp),
                        )
                    }
                }

                is ProductAnalysisUiState.Error -> {
                    item {
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.45f),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.5f)),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("product_analysis_error_card"),
                        ) {
                            Row(
                                modifier = Modifier.padding(14.dp),
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                verticalAlignment = Alignment.Top,
                            ) {
                                Icon(
                                    Icons.Rounded.ErrorOutline,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.error,
                                    modifier = Modifier.size(20.dp),
                                )
                                Text(
                                    text = analysisState.message,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                            }
                        }
                    }
                }

                is ProductAnalysisUiState.Success -> {
                    item {
                        SimpleProductResult(
                            result = analysisState.data,
                            demoVideoState = demoVideoState,
                            demoIncludeVoiceover = demoIncludeVoiceover,
                            onToggleVoiceover = onToggleVoiceover,
                            onGenerateDemoVideo = onGenerateDemoVideo,
                            isVeoConfigured = isVeoConfigured,
                            onGenerateVeoVideo = onGenerateVeoVideo,
                            onShowDemoVideoPreview = onShowDemoVideoPreview,
                            onCopy = { label, text -> copyText(context, label, text) },
                            onSendToStudio = onSendPromptToStudio,
                        )
                    }
                }
            }

            item { Spacer(Modifier.height(16.dp)) }
        }
    }

    if (demoVideoState is DemoVideoUiState.Ready && demoVideoState.showPreview) {
        val productName = (analysisState as? ProductAnalysisUiState.Success)
            ?.data?.productName.orEmpty().ifBlank { "Produk" }
        DemoVideoPreviewDialog(
            videoFile = demoVideoState.file,
            hasAudio = demoVideoState.hasAudio,
            durationSec = demoVideoState.durationSec,
            isSavedToGallery = demoVideoState.isSavedToGallery,
            fallbackNote = demoVideoState.fallbackNote,
            onSaveToGallery = {
                onSaveDemoVideo { _, msg ->
                    Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                }
            },
            onShare = {
                runCatching {
                    DemoVideoStorage.shareVideo(context, demoVideoState.file, productName)
                }.onFailure { err ->
                    Toast.makeText(context, err.localizedMessage ?: "Gagal membagikan video.", Toast.LENGTH_SHORT).show()
                }
            },
            onDismiss = onDismissDemoVideoPreview,
        )
    }
}

@Composable
private fun SimpleProductResult(
    result: ProductAnalysis,
    demoVideoState: DemoVideoUiState,
    demoIncludeVoiceover: Boolean,
    onToggleVoiceover: (Boolean) -> Unit,
    onGenerateDemoVideo: () -> Unit,
    isVeoConfigured: Boolean,
    onGenerateVeoVideo: () -> Unit,
    onShowDemoVideoPreview: () -> Unit,
    onCopy: (String, String) -> Unit,
    onSendToStudio: (String) -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("product_analysis_result"),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            // Product & CTR Score header
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = result.productName,
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        text = result.category,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Text(
                    text = "CTR ${result.ctrScore}/100",
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                    color = if (result.ctrScore >= 75) MaterialTheme.colorScheme.secondary
                    else MaterialTheme.colorScheme.tertiary,
                )
            }

            LinearProgressIndicator(
                progress = { (result.ctrScore / 100f).coerceIn(0f, 1f) },
                color = if (result.ctrScore >= 75) MaterialTheme.colorScheme.secondary
                else MaterialTheme.colorScheme.tertiary,
                trackColor = MaterialTheme.colorScheme.surfaceContainer,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(6.dp)
                    .clip(RoundedCornerShape(999.dp)),
            )

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

            // Hook
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("Hook", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.secondary)
                result.hooks.forEachIndexed { idx, hook ->
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            text = "${idx + 1}. $hook",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.weight(1f),
                        )
                        IconButton(
                            onClick = { onCopy("Hook ${idx + 1}", hook) },
                            modifier = Modifier.testTag("copy_hook_$idx"),
                        ) {
                            Icon(
                                Icons.Rounded.ContentCopy,
                                contentDescription = "Salin Hook ${idx + 1}",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }
                }
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

            // Problem & Solusi
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("Problem", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.error)
                Text(result.problem, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface)
                Spacer(Modifier.height(4.dp))
                Text("Solusi", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.secondary)
                Text(result.solution, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface)
            }

            if (result.voiceoverScript.isNotBlank()) {
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "Naskah Voiceover (Natural)",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.secondary,
                        )
                        IconButton(
                            onClick = { onCopy("Naskah Voiceover", result.voiceoverScript) },
                            modifier = Modifier.testTag("copy_voiceover_script_button"),
                        ) {
                            Icon(
                                Icons.Rounded.ContentCopy,
                                contentDescription = "Salin Naskah Voiceover",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surfaceContainer,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            text = result.voiceoverScript,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.padding(12.dp),
                        )
                    }
                }
            }

            if (result.complianceNote.isNotBlank() || result.avoidWords.isNotEmpty()) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.4f),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.secondary.copy(alpha = 0.35f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("affiliate_compliance_card"),
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.Top,
                    ) {
                        Icon(
                            Icons.Rounded.VerifiedUser,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.secondary,
                            modifier = Modifier.size(18.dp),
                        )
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(
                                text = "Aman Affiliate (TikTok & Marketplace)",
                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                color = MaterialTheme.colorScheme.secondary,
                            )
                            if (result.complianceNote.isNotBlank()) {
                                Text(
                                    text = result.complianceNote,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                            }
                            if (result.avoidWords.isNotEmpty()) {
                                Text(
                                    text = "Hindari klaim: ${result.avoidWords.joinToString(", ")}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

            // CTR & CTA
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("CTA & Optimasi CTR", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.tertiary)
                if (result.ctaText.isNotBlank()) {
                    Text(
                        text = result.ctaText,
                        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                }
                if (result.captionHeadline.isNotBlank()) {
                    Text(
                        text = result.captionHeadline,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                result.ctrTips.forEach { tip ->
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.Top,
                    ) {
                        Icon(
                            Icons.Rounded.Lightbulb,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.tertiary,
                            modifier = Modifier
                                .size(16.dp)
                                .padding(top = 2.dp),
                        )
                        Text(
                            text = tip,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

            // On-device MP4 Demo Video generator section
            val isRendering = demoVideoState is DemoVideoUiState.Rendering
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.weight(1f),
                    ) {
                        Icon(
                            Icons.Rounded.RecordVoiceOver,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.secondary,
                            modifier = Modifier.size(18.dp),
                        )
                        Text(
                            text = "Narasi suara otomatis (ID)",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                    Switch(
                        checked = demoIncludeVoiceover,
                        onCheckedChange = onToggleVoiceover,
                        enabled = !isRendering,
                        modifier = Modifier.testTag("demo_voiceover_switch"),
                    )
                }

                Button(
                    onClick = onGenerateDemoVideo,
                    enabled = !isRendering,
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.secondary,
                        contentColor = MaterialTheme.colorScheme.onSecondary,
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("generate_demo_video_button"),
                ) {
                    if (isRendering) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            strokeWidth = 2.dp,
                            color = MaterialTheme.colorScheme.onSecondary,
                        )
                        Spacer(Modifier.width(8.dp))
                        Text((demoVideoState as DemoVideoUiState.Rendering).statusLabel)
                    } else {
                        Icon(Icons.Rounded.Videocam, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(
                            if (demoVideoState is DemoVideoUiState.Ready) "Buat Ulang Video Demo (.mp4)"
                            else "Buat Video Demo (.mp4)"
                        )
                    }
                }

                OutlinedButton(
                    onClick = onGenerateVeoVideo,
                    enabled = !isRendering,
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(
                        1.dp,
                        MaterialTheme.colorScheme.primary.copy(alpha = if (isRendering) 0.35f else 0.7f),
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("generate_veo_video_button"),
                ) {
                    Icon(
                        Icons.Rounded.MovieFilter,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = "Render Video AI (Veo)",
                        color = MaterialTheme.colorScheme.primary,
                    )
                }

                if (!isVeoConfigured) {
                    Text(
                        text = "Veo tersedia untuk paket berbayar (HARIAN, MINGGUAN, BULANAN PRO, PREMIUM Veo) & Admin saat backend aktif.",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }

                if (demoVideoState is DemoVideoUiState.Rendering) {
                    LinearProgressIndicator(
                        progress = { demoVideoState.progress.coerceIn(0f, 1f) },
                        color = MaterialTheme.colorScheme.secondary,
                        trackColor = MaterialTheme.colorScheme.surfaceContainer,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(6.dp)
                            .clip(RoundedCornerShape(999.dp)),
                    )
                }

                if (demoVideoState is DemoVideoUiState.Ready) {
                    OutlinedButton(
                        onClick = onShowDemoVideoPreview,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("open_demo_video_preview_button"),
                    ) {
                        Icon(Icons.Rounded.PlayCircle, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Lihat Video Demo (${demoVideoState.durationSec} dtk)")
                    }
                }

                if (demoVideoState is DemoVideoUiState.Error) {
                    Text(
                        text = demoVideoState.message,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

            // Clean bottom actions
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Button(
                    onClick = { onCopy("Hasil Analisa Produk", result.toCopyableText()) },
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("copy_all_product_analysis_button"),
                ) {
                    Icon(Icons.Rounded.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Salin Semua")
                }
                TextButton(
                    onClick = {
                        val prompt = result.scenePromptIdea.ifBlank {
                            "Iklan produk ${result.productName}: ${result.hooks.firstOrNull().orEmpty()}"
                        }
                        onSendToStudio(prompt)
                    },
                    modifier = Modifier
                        .height(48.dp)
                        .testTag("send_product_prompt_to_studio_button"),
                ) {
                    Text("Buat Iklan")
                }
            }
        }
    }
}

private fun copyText(context: Context, label: String, text: String) {
    val cm = context.getSystemService(ClipboardManager::class.java)
    cm?.setPrimaryClip(ClipData.newPlainText(label, text))
    Toast.makeText(context, "$label disalin!", Toast.LENGTH_SHORT).show()
}
