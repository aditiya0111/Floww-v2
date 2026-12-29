package com.example.ui.screens

import android.net.Uri
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.MovieCreation
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.data.AgentMessage
import com.example.data.StoryboardSuggestion
import com.example.ui.components.MonoBadge
import com.example.viewmodel.AgentPanelMode
import com.example.viewmodel.DemoVideoUiState
import com.example.viewmodel.ProductAnalysisUiState

@Composable
fun FlowAgentTab(
    messages: List<AgentMessage>,
    streamingReply: String?,
    storyboardSuggestions: List<StoryboardSuggestion>,
    isBusy: Boolean,
    panelMode: AgentPanelMode,
    productImageUri: Uri?,
    productNote: String,
    productAnalysisState: ProductAnalysisUiState,
    demoVideoState: DemoVideoUiState,
    demoIncludeVoiceover: Boolean,
    onSelectPanelMode: (AgentPanelMode) -> Unit,
    onSelectProductPhoto: (Uri?) -> Unit,
    onProductNoteChange: (String) -> Unit,
    onAnalyzeProduct: () -> Unit,
    onSendProductPromptToStudio: (String) -> Unit,
    onToggleDemoVoiceover: (Boolean) -> Unit,
    onGenerateDemoVideo: () -> Unit,
    isVeoConfigured: Boolean,
    onGenerateVeoVideo: () -> Unit,
    onShowDemoVideoPreview: () -> Unit,
    onDismissDemoVideoPreview: () -> Unit,
    onSaveDemoVideo: ((Boolean, String) -> Unit) -> Unit,
    onSendMessage: (String) -> Unit,
    onRequestStoryboard: (String) -> Unit,
    onApplySuggestion: (StoryboardSuggestion) -> Unit,
    onClearHistory: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var inputText by remember { mutableStateOf("") }
    val listState = rememberLazyListState()

    LaunchedEffect(messages.size, streamingReply) {
        val total = messages.size + (if (streamingReply != null) 1 else 0)
        if (total > 0) listState.animateScrollToItem(total.coerceAtLeast(0))
    }

    val quickPrompts = listOf(
        "Breakdown 3 shot iklan kopi dingin",
        "Sarankan pencahayaan neon hujan malam",
        "Tulis prompt close-up dramatis",
    )

    Column(modifier = modifier.fillMaxSize()) {
        if (panelMode == AgentPanelMode.CHAT) {
            // Header strip shown only for Chat AI mode
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Rounded.AutoAwesome, contentDescription = null, tint = MaterialTheme.colorScheme.secondary)
                    Column {
                        Text("Chat AI", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onBackground)
                        Text("Bantu tulis prompt & storyboard", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                if (messages.isNotEmpty() || storyboardSuggestions.isNotEmpty()) {
                    IconButton(onClick = onClearHistory) {
                        Icon(
                            Icons.Rounded.DeleteSweep,
                            contentDescription = "Bersihkan riwayat",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        } else {
            Spacer(Modifier.height(10.dp))
        }

        // Mode switcher: Analisa Produk | Chat AI
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .padding(bottom = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            AgentPanelMode.entries.forEach { mode ->
                val selected = mode == panelMode
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = if (selected) MaterialTheme.colorScheme.secondaryContainer
                    else MaterialTheme.colorScheme.surfaceContainer,
                    border = BorderStroke(
                        1.dp,
                        if (selected) MaterialTheme.colorScheme.secondary
                        else MaterialTheme.colorScheme.outline
                    ),
                    onClick = { onSelectPanelMode(mode) },
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("agent_mode_${mode.name.lowercase()}"),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center,
                        modifier = Modifier.padding(horizontal = 8.dp),
                    ) {
                        Text(
                            text = mode.label,
                            style = MaterialTheme.typography.labelLarge,
                            color = if (selected) MaterialTheme.colorScheme.secondary
                            else MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                        )
                    }
                }
            }
        }

        if (panelMode == AgentPanelMode.PRODUCT) {
            ProductAnalyzerPanel(
                selectedImageUri = productImageUri,
                productNote = productNote,
                analysisState = productAnalysisState,
                demoVideoState = demoVideoState,
                demoIncludeVoiceover = demoIncludeVoiceover,
                onSelectImage = onSelectProductPhoto,
                onNoteChange = onProductNoteChange,
                onAnalyzeClick = onAnalyzeProduct,
                onSendPromptToStudio = onSendProductPromptToStudio,
                onToggleVoiceover = onToggleDemoVoiceover,
                onGenerateDemoVideo = onGenerateDemoVideo,
                isVeoConfigured = isVeoConfigured,
                onGenerateVeoVideo = onGenerateVeoVideo,
                onShowDemoVideoPreview = onShowDemoVideoPreview,
                onDismissDemoVideoPreview = onDismissDemoVideoPreview,
                onSaveDemoVideo = onSaveDemoVideo,
                modifier = Modifier.weight(1f),
            )
            return@Column
        }

        // Conversation + Storyboard Suggestions
        LazyColumn(
            state = listState,
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (messages.isEmpty() && streamingReply == null && storyboardSuggestions.isEmpty()) {
                item {
                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(
                            modifier = Modifier.padding(18.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Text("Halo, saya Flow Agent", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.secondary)
                            Text(
                                text = "Tulis konsep film atau iklan Anda. Saya dapat membantu memperkaya prompt kamera, pencahayaan, atau merancang 3 shot storyboard terstruktur siap pakai.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }

            if (storyboardSuggestions.isNotEmpty()) {
                item {
                    Text("Rekomendasi Storyboard AI", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.tertiary)
                }
                items(storyboardSuggestions) { s ->
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.surfaceContainer,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.tertiary.copy(alpha = 0.45f)),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(s.title, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface, modifier = Modifier.weight(1f))
                                MonoBadge(text = "${s.durationSec}s · ${s.cameraMotion.label}")
                            }
                            Text(s.prompt, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            OutlinedButton(
                                onClick = { onApplySuggestion(s) },
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.6f)),
                                modifier = Modifier.height(48.dp),
                            ) {
                                Icon(Icons.Rounded.MovieCreation, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Kirim ke Prompt Studio")
                            }
                        }
                    }
                }
            }

            items(messages, key = { it.id }) { msg ->
                val isUser = msg.role == "user"
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = if (isUser) Arrangement.End else Arrangement.Start,
                ) {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = if (isUser) MaterialTheme.colorScheme.primaryContainer
                        else MaterialTheme.colorScheme.surface,
                        border = BorderStroke(
                            1.dp,
                            if (isUser) MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)
                            else MaterialTheme.colorScheme.outline
                        ),
                        modifier = Modifier.fillMaxWidth(0.88f),
                    ) {
                        Text(
                            text = msg.text,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.padding(12.dp),
                        )
                    }
                }
            }

            if (streamingReply != null) {
                item {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.secondary.copy(alpha = 0.5f)),
                        modifier = Modifier.fillMaxWidth(0.88f),
                    ) {
                        if (streamingReply.isEmpty()) {
                            Row(
                                modifier = Modifier.padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp, color = MaterialTheme.colorScheme.secondary)
                                Text("Flow Agent sedang berpikir...", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        } else {
                            Text(
                                text = streamingReply,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.padding(12.dp),
                            )
                        }
                    }
                }
            }
        }

        // Quick action chips + composer
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                items(quickPrompts) { qp ->
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = MaterialTheme.colorScheme.surfaceContainer,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                        modifier = Modifier.height(48.dp),
                        onClick = { inputText = qp },
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(horizontal = 12.dp),
                        ) {
                            Text(qp, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                        }
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.Bottom,
            ) {
                OutlinedTextField(
                    value = inputText,
                    onValueChange = { inputText = it },
                    placeholder = { Text("Tulis konsep atau pertanyaan sutradara...") },
                    maxLines = 3,
                    shape = RoundedCornerShape(14.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = MaterialTheme.colorScheme.secondary,
                        unfocusedBorderColor = MaterialTheme.colorScheme.outline,
                        focusedContainerColor = MaterialTheme.colorScheme.surfaceContainer,
                        unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainer,
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("agent_input"),
                )
                IconButton(
                    onClick = {
                        val txt = inputText
                        inputText = ""
                        onSendMessage(txt)
                    },
                    enabled = !isBusy && inputText.isNotBlank(),
                    modifier = Modifier.testTag("agent_send_button"),
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.Send,
                        contentDescription = "Kirim ke Flow Agent",
                        tint = if (!isBusy && inputText.isNotBlank()) MaterialTheme.colorScheme.secondary
                        else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            Button(
                onClick = {
                    val concept = inputText.ifBlank { "Iklan sinematik produk futuristik di malam hujan" }
                    onRequestStoryboard(concept)
                },
                enabled = !isBusy,
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.secondary,
                    contentColor = MaterialTheme.colorScheme.onSecondary,
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .testTag("generate_storyboard_button"),
            ) {
                Icon(Icons.Rounded.AutoAwesome, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text("Rancang 3 Shot Storyboard (JSON)")
            }
        }
    }
}
