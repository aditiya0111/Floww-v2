package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AdminPanelSettings
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.MarkEmailRead
import androidx.compose.material.icons.rounded.PersonAdd
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.AdminEntry
import com.example.data.FlowModel
import com.example.data.PaymentRequest
import com.example.data.PlanStatus
import com.example.data.QuotaPolicy
import com.example.data.STYLE_PRESETS
import com.example.data.StudioConfig
import com.example.data.UserProfile
import com.example.ui.components.MonoBadge
import com.example.ui.components.StatusBanner
import com.example.viewmodel.GenerationBannerState

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AdminPanelTab(
    currentUserUid: String,
    currentUserEmail: String?,
    studioConfig: StudioConfig,
    users: List<UserProfile>,
    admins: List<AdminEntry>,
    paymentRequests: List<PaymentRequest> = emptyList(),
    bannerState: GenerationBannerState,
    onSaveStudioConfig: (FlowModel, String, String, Boolean) -> Unit,
    onGrantAdmin: (String, String) -> Unit,
    onRevokeAdmin: (String) -> Unit,
    onUpdateUserPlan: (String, PlanStatus, Boolean) -> Unit,
    onResolvePaymentRequest: (PaymentRequest, Boolean) -> Unit = { _, _ -> },
    onDismissBanner: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var defaultModel by remember(studioConfig.defaultModel) {
        mutableStateOf(FlowModel.fromWire(studioConfig.defaultModel))
    }
    var defaultStyle by remember(studioConfig.defaultStylePreset) {
        mutableStateOf(studioConfig.defaultStylePreset.ifBlank { STYLE_PRESETS.first() })
    }
    var announcement by remember(studioConfig.announcement) {
        mutableStateOf(studioConfig.announcement)
    }
    var maintenanceEnabled by remember(studioConfig.maintenanceEnabled) {
        mutableStateOf(studioConfig.maintenanceEnabled)
    }

    var newAdminUid by remember { mutableStateOf("") }
    var newAdminLabel by remember { mutableStateOf("") }

    val adminUidSet = remember(admins) { admins.map { it.uid }.toSet() }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item {
            StatusBanner(state = bannerState, onDismiss = onDismissBanner)
        }

        // --- Verified Admin Header Card ---
        item {
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.45f),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.tertiary.copy(alpha = 0.5f)),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier.padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.AdminPanelSettings,
                        contentDescription = "Panel Admin",
                        tint = MaterialTheme.colorScheme.tertiary,
                        modifier = Modifier.size(32.dp),
                    )
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Text(
                                text = "Panel Admin",
                                style = MaterialTheme.typography.titleLarge,
                                color = MaterialTheme.colorScheme.onBackground,
                            )
                            MonoBadge(
                                text = "TERVERIFIKASI",
                                containerColor = MaterialTheme.colorScheme.tertiaryContainer,
                                contentColor = MaterialTheme.colorScheme.tertiary,
                            )
                        }
                        Text(
                            text = currentUserEmail ?: currentUserUid,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = "UID: $currentUserUid",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }

        // --- KPI Strip ---
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                AdminMetricCard(
                    label = "Pengguna",
                    value = users.size.toString(),
                    modifier = Modifier.weight(1f),
                )
                AdminMetricCard(
                    label = "Co-Admin",
                    value = admins.size.toString(),
                    modifier = Modifier.weight(1f),
                )
                AdminMetricCard(
                    label = "Status",
                    value = if (studioConfig.maintenanceEnabled) "Jeda" else "Aktif",
                    modifier = Modifier.weight(1f),
                )
            }
        }

        // --- Global Studio Settings ---
        item {
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Rounded.Settings, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        Text("Pengaturan Studio Global", style = MaterialTheme.typography.titleMedium)
                    }

                    Text("Model Bawaan Studio", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        FlowModel.entries.forEach { m ->
                            FilterChip(
                                selected = m == defaultModel,
                                onClick = { defaultModel = m },
                                label = { Text(m.shortLabel) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                                    selectedLabelColor = MaterialTheme.colorScheme.primary,
                                ),
                            )
                        }
                    }

                    Text("Gaya Bawaan", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        STYLE_PRESETS.forEach { style ->
                            FilterChip(
                                selected = style == defaultStyle,
                                onClick = { defaultStyle = style },
                                label = { Text(style) },
                            )
                        }
                    }

                    OutlinedTextField(
                        value = announcement,
                        onValueChange = { announcement = it.take(300) },
                        label = { Text("Banner Pengumuman Global") },
                        placeholder = { Text("Kosongkan untuk menyembunyikan banner...") },
                        minLines = 2,
                        maxLines = 3,
                        modifier = Modifier.fillMaxWidth().testTag("admin_announcement_input"),
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Mode Pemeliharaan", style = MaterialTheme.typography.titleSmall)
                            Text(
                                "Tampilkan pemberitahuan jeda pada semua pengguna.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Switch(
                            checked = maintenanceEnabled,
                            onCheckedChange = { maintenanceEnabled = it },
                            modifier = Modifier.testTag("admin_maintenance_switch"),
                        )
                    }

                    Button(
                        onClick = { onSaveStudioConfig(defaultModel, defaultStyle, announcement, maintenanceEnabled) },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.primary,
                            contentColor = MaterialTheme.colorScheme.onPrimary,
                        ),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("admin_save_config_button"),
                    ) {
                        Icon(Icons.Rounded.Save, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Simpan Pengaturan Global")
                    }
                }
            }
        }

        // --- Manage Admins (/admins) ---
        item {
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Rounded.PersonAdd, contentDescription = null, tint = MaterialTheme.colorScheme.secondary)
                        Text("Kelola Akses Admin", style = MaterialTheme.typography.titleMedium)
                    }
                    OutlinedTextField(
                        value = newAdminUid,
                        onValueChange = { newAdminUid = it },
                        label = { Text("Firebase UID Pengguna") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("admin_uid_input"),
                    )
                    OutlinedTextField(
                        value = newAdminLabel,
                        onValueChange = { newAdminLabel = it.take(80) },
                        label = { Text("Label / Email Catatan") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("admin_label_input"),
                    )
                    OutlinedButton(
                        onClick = {
                            onGrantAdmin(newAdminUid, newAdminLabel)
                            newAdminUid = ""
                            newAdminLabel = ""
                        },
                        enabled = newAdminUid.isNotBlank(),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("admin_grant_button"),
                    ) {
                        Text("Berikan Akses Admin")
                    }
                }
            }
        }

        items(admins, key = { "adm_${it.uid}" }) { entry ->
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.surfaceContainer,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Icon(Icons.Rounded.VerifiedUser, contentDescription = null, tint = MaterialTheme.colorScheme.tertiary, modifier = Modifier.size(20.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(entry.label, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(entry.uid, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    if (entry.uid != currentUserUid) {
                        IconButton(onClick = { onRevokeAdmin(entry.uid) }) {
                            Icon(Icons.Rounded.DeleteOutline, contentDescription = "Cabut akses admin", tint = MaterialTheme.colorScheme.error)
                        }
                    }
                }
            }
        }

        // --- Payment Confirmations (/payment_requests) ---
        if (paymentRequests.isNotEmpty()) {
            val pendingCount = paymentRequests.count { it.status == "PENDING" }
            item {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(Icons.Rounded.MarkEmailRead, contentDescription = null, tint = MaterialTheme.colorScheme.secondary)
                    Text(
                        text = "Konfirmasi Pembayaran ($pendingCount menunggu)",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onBackground,
                    )
                }
            }
            items(paymentRequests, key = { "pay_${it.id}" }) { req ->
                val isPending = req.status == "PENDING"
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(
                        1.dp,
                        if (isPending) MaterialTheme.colorScheme.secondary.copy(alpha = 0.6f)
                        else MaterialTheme.colorScheme.outline
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("admin_payment_card_${req.id}"),
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "${req.requestedPlan} · Rp ${req.amountIdr}",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                                Text(
                                    text = "${req.displayName.ifBlank { req.userEmail }} (${req.userEmail})",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            MonoBadge(
                                text = when (req.status) {
                                    "APPROVED" -> "DISETUJUI"
                                    "REJECTED" -> "DITOLAK"
                                    else -> "MENUNGGU"
                                },
                                containerColor = when (req.status) {
                                    "APPROVED" -> MaterialTheme.colorScheme.tertiaryContainer
                                    "REJECTED" -> MaterialTheme.colorScheme.errorContainer
                                    else -> MaterialTheme.colorScheme.secondaryContainer
                                },
                                contentColor = when (req.status) {
                                    "APPROVED" -> MaterialTheme.colorScheme.tertiary
                                    "REJECTED" -> MaterialTheme.colorScheme.error
                                    else -> MaterialTheme.colorScheme.secondary
                                },
                            )
                        }
                        Text(
                            text = "${req.paymentMethod} · Pengirim: ${req.senderInfo}" +
                                if (req.referenceNote.isNotBlank()) " · Ref: ${req.referenceNote}" else "",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        if (isPending) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Button(
                                    onClick = { onResolvePaymentRequest(req, true) },
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(48.dp)
                                        .testTag("admin_approve_payment_${req.id}"),
                                ) {
                                    Text("Setujui & Upgrade")
                                }
                                OutlinedButton(
                                    onClick = { onResolvePaymentRequest(req, false) },
                                    modifier = Modifier
                                        .height(48.dp)
                                        .testTag("admin_reject_payment_${req.id}"),
                                ) {
                                    Text("Tolak")
                                }
                            }
                        }
                    }
                }
            }
        }

        // --- Registered Users (/user_profiles) ---
        item {
            Text(
                text = "Pengguna Terdaftar (${users.size})",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onBackground,
            )
        }

        items(users, key = { "usr_${it.userId.ifBlank { it.id }}" }) { profile ->
            val targetUid = profile.userId.ifBlank { profile.id }
            val alreadyAdmin = targetUid in adminUidSet
            val usage = remember(profile) { QuotaPolicy.effectiveUsage(profile) }
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("admin_user_card_$targetUid"),
            ) {
                Column(
                    modifier = Modifier.padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                text = profile.displayName.ifBlank { profile.email },
                                style = MaterialTheme.typography.titleSmall,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = profile.email,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = "H: ${usage.hariIni}/${usage.plan.dailyLimit} · M: ${usage.mingguIni} · B: ${usage.bulanIni} · Gratis: ${usage.totalGratis}/3",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary,
                            )
                        }
                        if (alreadyAdmin || targetUid == currentUserUid) {
                            MonoBadge(
                                text = if (targetUid == currentUserUid) "Anda" else "Admin",
                                containerColor = MaterialTheme.colorScheme.tertiaryContainer,
                                contentColor = MaterialTheme.colorScheme.tertiary,
                            )
                        } else {
                            OutlinedButton(
                                onClick = { onGrantAdmin(targetUid, profile.email.ifBlank { profile.displayName }) },
                                modifier = Modifier.height(48.dp),
                            ) {
                                Text("Jadikan Admin")
                            }
                        }
                    }

                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        PlanStatus.entries.forEach { plan ->
                            val selected = plan == usage.plan
                            FilterChip(
                                selected = selected,
                                onClick = { onUpdateUserPlan(targetUid, plan, false) },
                                label = { Text(plan.label, style = MaterialTheme.typography.labelSmall) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                                    selectedLabelColor = MaterialTheme.colorScheme.primary,
                                ),
                                modifier = Modifier.testTag("admin_plan_chip_${targetUid}_${plan.name.lowercase()}"),
                            )
                        }
                    }

                    OutlinedButton(
                        onClick = { onUpdateUserPlan(targetUid, usage.plan, true) },
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("admin_reset_quota_button_$targetUid"),
                    ) {
                        Icon(Icons.Rounded.RestartAlt, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Reset Kuota (${usage.plan.label})")
                    }
                }
            }
        }

        item { Spacer(Modifier.height(12.dp)) }
    }
}

@Composable
private fun AdminMetricCard(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        modifier = modifier,
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(value, style = MaterialTheme.typography.headlineSmall, color = MaterialTheme.colorScheme.onSurface)
        }
    }
}
