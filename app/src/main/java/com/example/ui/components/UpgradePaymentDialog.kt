package com.example.ui.components

import android.content.ClipData
import android.content.ClipboardManager
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccountBalanceWallet
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Login
import androidx.compose.material.icons.rounded.MarkEmailRead
import androidx.compose.material.icons.rounded.Payments
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.PaymentRequest
import com.example.data.PlanStatus

private const val ADMIN_DANA_NUMBER = "0895351175557"

enum class PaymentMethod(
    val id: String,
    val label: String,
    val badge: String,
    val availableForPreview: Boolean,
) {
    DANA(
        id = "dana",
        label = "DANA",
        badge = "MANUAL",
        availableForPreview = true,
    ),
    GOPAY(
        id = "gopay",
        label = "GoPay",
        badge = "SEGERA HADIR",
        availableForPreview = false,
    ),
}

@Composable
fun UpgradePlansDialog(
    currentPlan: PlanStatus,
    currentUserUid: String,
    userEmail: String?,
    isGuestMode: Boolean,
    isSigningIn: Boolean,
    signInError: String?,
    paymentRequests: List<PaymentRequest> = emptyList(),
    isSubmittingPayment: Boolean = false,
    paymentFeedback: Pair<Boolean, String>? = null,
    onSubmitPayment: (PlanStatus, String, String, String, String) -> Unit = { _, _, _, _, _ -> },
    onClearPaymentFeedback: () -> Unit = {},
    onGoogleSignIn: () -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val initialPlan = if (currentPlan == PlanStatus.GRATIS) PlanStatus.MINGGUAN else currentPlan
    var selectedPlan by remember(currentPlan) {
        mutableStateOf(initialPlan)
    }
    var selectedPayment by remember { mutableStateOf(PaymentMethod.DANA) }
    var copiedLabel by remember { mutableStateOf<String?>(null) }
    var senderInfo by remember { mutableStateOf("") }
    var amountInput by remember(currentPlan) {
        mutableStateOf(if (initialPlan.priceIdr > 0L) initialPlan.priceIdr.toString() else "")
    }
    var referenceNote by remember { mutableStateOf("") }

    val copyText: (String, String, String) -> Unit = { clipLabel, value, feedback ->
        val clipboard = context.getSystemService(ClipboardManager::class.java)
        clipboard?.setPrimaryClip(ClipData.newPlainText(clipLabel, value))
        copiedLabel = feedback
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surface,
        title = {
            Text(if (isGuestMode) "Berlangganan Flow Studio" else "Paket & Pembayaran")
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 460.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    text = if (isGuestMode) {
                        "Anda menggunakan Akun Tamu (kuota gratis lokal). Lihat paket & metode pembayaran di bawah, lalu login Google untuk mengaktifkan langganan."
                    } else {
                        "Transfer ke DANA di bawah lalu kirim konfirmasi. Notifikasi otomatis masuk ke Gmail Admin, dan paket Anda langsung aktif begitu disetujui."
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )

                if (!signInError.isNullOrBlank()) {
                    Surface(
                        color = MaterialTheme.colorScheme.errorContainer,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            text = signInError,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error,
                            modifier = Modifier.padding(10.dp),
                        )
                    }
                }

                Text(
                    text = "Pilih Paket",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                )

                PlanStatus.entries.forEach { plan ->
                    val isCurrent = plan == currentPlan
                    val isSelected = plan == selectedPlan && plan != PlanStatus.GRATIS
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = when {
                            isSelected -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f)
                            isCurrent -> MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.35f)
                            else -> MaterialTheme.colorScheme.surfaceContainer
                        },
                        border = BorderStroke(
                            1.dp,
                            when {
                                isSelected -> MaterialTheme.colorScheme.primary
                                isCurrent -> MaterialTheme.colorScheme.tertiary.copy(alpha = 0.7f)
                                else -> MaterialTheme.colorScheme.outline
                            }
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable(enabled = plan != PlanStatus.GRATIS) {
                                selectedPlan = plan
                                amountInput = if (plan.priceIdr > 0L) plan.priceIdr.toString() else ""
                                if (paymentFeedback != null) onClearPaymentFeedback()
                            }
                            .testTag("plan_option_${plan.name.lowercase()}"),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(2.dp),
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    Text(
                                        text = plan.label,
                                        style = MaterialTheme.typography.titleSmall,
                                        color = if (isSelected) MaterialTheme.colorScheme.primary
                                        else MaterialTheme.colorScheme.onSurface,
                                    )
                                    MonoBadge(
                                        text = if (plan.includesVeo) "VEO" else "LOKAL",
                                        containerColor = if (plan.includesVeo) {
                                            MaterialTheme.colorScheme.secondaryContainer
                                        } else {
                                            MaterialTheme.colorScheme.surfaceContainerHigh
                                        },
                                        contentColor = if (plan.includesVeo) {
                                            MaterialTheme.colorScheme.secondary
                                        } else {
                                            MaterialTheme.colorScheme.onSurfaceVariant
                                        },
                                    )
                                }
                                Text(
                                    text = plan.summary,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                Text(
                                    text = plan.priceLabel,
                                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                                    color = if (plan.includesVeo) MaterialTheme.colorScheme.primary
                                    else MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            if (isCurrent) {
                                MonoBadge(
                                    text = "AKTIF",
                                    containerColor = MaterialTheme.colorScheme.tertiaryContainer,
                                    contentColor = MaterialTheme.colorScheme.tertiary,
                                )
                            } else if (isSelected) {
                                MonoBadge(
                                    text = "DIPILIH",
                                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                                    contentColor = MaterialTheme.colorScheme.primary,
                                )
                            }
                        }
                    }
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                Text(
                    text = "Metode Pembayaran",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                )

                // --- DANA Method Card ---
                val isDanaSelected = selectedPayment == PaymentMethod.DANA
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = if (isDanaSelected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f)
                    else MaterialTheme.colorScheme.surfaceContainer,
                    border = BorderStroke(
                        1.dp,
                        if (isDanaSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { selectedPayment = PaymentMethod.DANA }
                        .testTag("payment_method_dana"),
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
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.AccountBalanceWallet,
                                    contentDescription = "DANA",
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(20.dp),
                                )
                                Text(
                                    text = "DANA",
                                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                            }
                            MonoBadge(
                                text = "BELUM OTOMATIS",
                                containerColor = MaterialTheme.colorScheme.tertiaryContainer,
                                contentColor = MaterialTheme.colorScheme.tertiary,
                            )
                        }

                        Text(
                            text = "Admin DANA: $ADMIN_DANA_NUMBER",
                            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                            color = MaterialTheme.colorScheme.onSurface,
                        )

                        Text(
                            text = "Tautan pembayaran otomatis belum aktif. Nomor di atas disiapkan untuk konfirmasi manual ke Admin (${selectedPlan.label}).",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )

                        OutlinedButton(
                            onClick = {
                                copyText("Admin DANA", ADMIN_DANA_NUMBER, "Nomor DANA disalin!")
                            },
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.6f)),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("copy_dana_number_button"),
                        ) {
                            Icon(
                                imageVector = if (copiedLabel == "Nomor DANA disalin!") Icons.Rounded.Check
                                else Icons.Rounded.ContentCopy,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp),
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = if (copiedLabel == "Nomor DANA disalin!") "Nomor DANA disalin!"
                                else "Salin Nomor DANA",
                                maxLines = 1,
                            )
                        }
                    }
                }

                // --- GoPay Method Card ---
                val isGopaySelected = selectedPayment == PaymentMethod.GOPAY
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = if (isGopaySelected) MaterialTheme.colorScheme.surfaceContainerHigh
                    else MaterialTheme.colorScheme.surfaceContainer,
                    border = BorderStroke(
                        1.dp,
                        if (isGopaySelected) MaterialTheme.colorScheme.secondary.copy(alpha = 0.7f)
                        else MaterialTheme.colorScheme.outline
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { selectedPayment = PaymentMethod.GOPAY }
                        .testTag("payment_method_gopay"),
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Payments,
                                    contentDescription = "GoPay",
                                    tint = MaterialTheme.colorScheme.secondary,
                                    modifier = Modifier.size(20.dp),
                                )
                                Text(
                                    text = "GoPay",
                                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                            }
                            MonoBadge(
                                text = "SEGERA HADIR",
                                containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                                contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }

                        Text(
                            text = "Tautan pembayaran GoPay belum dapat digunakan saat ini dan akan diaktifkan pada pembaruan berikutnya.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }

                if (!isGuestMode) {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = 12.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "ID Akun untuk Konfirmasi Admin",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                Text(
                                    text = userEmail ?: currentUserUid,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            IconButton(
                                onClick = {
                                    copyText("UID Akun", currentUserUid, "ID akun disalin!")
                                },
                                modifier = Modifier.testTag("copy_account_uid_button"),
                            ) {
                                Icon(
                                    imageVector = if (copiedLabel == "ID akun disalin!") Icons.Rounded.Check
                                    else Icons.Rounded.ContentCopy,
                                    contentDescription = "Salin ID akun",
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                        }
                    }
                }

                if (!isGuestMode) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Icon(
                            Icons.Rounded.MarkEmailRead,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.secondary,
                            modifier = Modifier.size(18.dp),
                        )
                        Text(
                            text = "Konfirmasi Pembayaran (Verifikasi Otomatis + Gmail)",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                    }

                    OutlinedTextField(
                        value = senderInfo,
                        onValueChange = {
                            senderInfo = it.take(120)
                            if (paymentFeedback != null) onClearPaymentFeedback()
                        },
                        label = { Text("Nama / No. DANA Pengirim") },
                        singleLine = true,
                        enabled = !isSubmittingPayment,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("payment_sender_input"),
                    )

                    OutlinedTextField(
                        value = amountInput,
                        onValueChange = {
                            amountInput = it.filter { ch -> ch.isDigit() }.take(8)
                            if (paymentFeedback != null) onClearPaymentFeedback()
                        },
                        label = { Text("Nominal Transfer (Rp)") },
                        placeholder = { Text("mis. 299000") },
                        singleLine = true,
                        enabled = !isSubmittingPayment,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("payment_amount_input"),
                    )

                    OutlinedTextField(
                        value = referenceNote,
                        onValueChange = { referenceNote = it.take(200) },
                        label = { Text("No. Referensi / Catatan (opsional)") },
                        singleLine = true,
                        enabled = !isSubmittingPayment,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("payment_reference_input"),
                    )

                    if (paymentFeedback != null) {
                        val (ok, msg) = paymentFeedback
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = if (ok) MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.55f)
                            else MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.55f),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(
                                text = msg,
                                style = MaterialTheme.typography.bodySmall,
                                color = if (ok) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.error,
                                modifier = Modifier.padding(10.dp),
                            )
                        }
                    }

                    Button(
                        onClick = {
                            onSubmitPayment(
                                selectedPlan,
                                selectedPayment.name,
                                senderInfo,
                                amountInput,
                                referenceNote,
                            )
                        },
                        enabled = !isSubmittingPayment && selectedPlan != PlanStatus.GRATIS,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("submit_payment_confirmation_button"),
                    ) {
                        if (isSubmittingPayment) {
                            CircularProgressIndicator(
                                color = MaterialTheme.colorScheme.onPrimary,
                                strokeWidth = 2.dp,
                                modifier = Modifier.size(16.dp),
                            )
                            Spacer(Modifier.width(8.dp))
                            Text("Mengirim Konfirmasi...")
                        } else {
                            Text("Kirim Konfirmasi (${selectedPlan.label})")
                        }
                    }

                    if (paymentRequests.isNotEmpty()) {
                        Text(
                            text = "Riwayat Verifikasi Terakhir",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        paymentRequests.take(3).forEach { req ->
                            val badgeText = when (req.status) {
                                "APPROVED" -> "AKTIF"
                                "REJECTED" -> "DITOLAK"
                                else -> "MENUNGGU"
                            }
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = MaterialTheme.colorScheme.surfaceContainer,
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = "${req.requestedPlan} · Rp ${req.amountIdr}",
                                            style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.SemiBold),
                                            color = MaterialTheme.colorScheme.onSurface,
                                        )
                                        Text(
                                            text = req.senderInfo,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                    MonoBadge(
                                        text = badgeText,
                                        containerColor = when (req.status) {
                                            "APPROVED" -> MaterialTheme.colorScheme.tertiaryContainer
                                            "REJECTED" -> MaterialTheme.colorScheme.errorContainer
                                            else -> MaterialTheme.colorScheme.primaryContainer
                                        },
                                        contentColor = when (req.status) {
                                            "APPROVED" -> MaterialTheme.colorScheme.tertiary
                                            "REJECTED" -> MaterialTheme.colorScheme.error
                                            else -> MaterialTheme.colorScheme.primary
                                        },
                                    )
                                }
                            }
                        }
                    }
                }

                if (copiedLabel != null) {
                    Text(
                        text = copiedLabel.orEmpty(),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.tertiary,
                    )
                }
            }
        },
        confirmButton = {
            if (isGuestMode) {
                Button(
                    onClick = onGoogleSignIn,
                    enabled = !isSigningIn,
                    modifier = Modifier.testTag("upgrade_login_google_button"),
                ) {
                    if (isSigningIn) {
                        CircularProgressIndicator(
                            color = MaterialTheme.colorScheme.onPrimary,
                            strokeWidth = 2.dp,
                            modifier = Modifier.size(16.dp),
                        )
                        Spacer(Modifier.width(8.dp))
                        Text("Menghubungkan...")
                    } else {
                        Icon(Icons.Rounded.Login, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Login Google")
                    }
                }
            } else {
                Button(
                    onClick = onDismiss,
                    modifier = Modifier.testTag("close_upgrade_dialog_button"),
                ) {
                    Text("Tutup")
                }
            }
        },
        dismissButton = if (isGuestMode) {
            {
                TextButton(
                    onClick = onDismiss,
                    enabled = !isSigningIn,
                    modifier = Modifier.testTag("close_upgrade_dialog_button"),
                ) {
                    Text("Nanti Saja")
                }
            }
        } else {
            null
        },
    )
}
