package app.uangmu.android.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.uangmu.android.data.PairedInboxState
import app.uangmu.android.domain.FieldPriority
import app.uangmu.android.domain.HandlerArchetypeSpec
import app.uangmu.android.domain.HandlerRole
import app.uangmu.android.domain.InputChannel
import app.uangmu.android.domain.SpendHandler
import app.uangmu.android.ui.theme.UangmuColors

private val HANDLER_CHIP_HEALTHY_BG = Color(0xFFE8F8F0)
private val HANDLER_CHIP_WARNING_BG = Color(0xFFFFF3E6)

private fun outcomeColor(outcome: String): Color = when (outcome) {
    "expense" -> UangmuColors.Ink
    "transfer" -> UangmuColors.Payday
    "income" -> UangmuColors.Healthy
    "ignored" -> UangmuColors.InkSubtle
    else -> UangmuColors.Smoothing
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun HandlerDetailScreen(
    handler: SpendHandler,
    isEnabled: Boolean,
    notificationAccessEnabled: Boolean,
    listenerConnected: Boolean,
    pairedInbox: PairedInboxState,
    onBack: () -> Unit,
    onToggleEnabled: (Boolean) -> Unit
) {
    val notifArchetypes = handler.archetypes.filter { it.channel == InputChannel.ANDROID_NOTIFICATION }
    val emailArchetypes = handler.archetypes.filter { it.channel == InputChannel.EMAIL }

    Scaffold(
        containerColor = UangmuColors.Background,
        topBar = {
            TopAppBar(
                navigationIcon = {
                    TextButton(onClick = onBack) {
                        Text("← Kembali", fontWeight = FontWeight.SemiBold, color = UangmuColors.Ink)
                    }
                },
                title = {
                    Text(
                        text = handler.name,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = UangmuColors.Background)
            )
        }
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item(key = "overview") {
                OutlinedCard(
                    modifier = Modifier.fillMaxWidth(),
                    border = BorderStroke(1.dp, UangmuColors.Border)
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = handler.name,
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = UangmuColors.Ink
                                )
                                Spacer(Modifier.height(2.dp))
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = handler.id,
                                        fontFamily = FontFamily.Monospace,
                                        fontSize = 11.sp,
                                        color = UangmuColors.InkSubtle
                                    )
                                    HandlerPill(
                                        text = if (handler.role == HandlerRole.PRIMARY_ACCOUNT) "Akun Utama" else "Pengaya Struk",
                                        textColor = UangmuColors.InkMuted,
                                        bgColor = UangmuColors.Surface
                                    )
                                }
                            }
                            Spacer(Modifier.width(12.dp))
                            Switch(
                                checked = isEnabled,
                                onCheckedChange = onToggleEnabled
                            )
                        }

                        Spacer(Modifier.height(10.dp))
                        Text(
                            text = handler.description,
                            style = MaterialTheme.typography.bodySmall,
                            color = UangmuColors.InkMuted
                        )

                        Spacer(Modifier.height(12.dp))
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            handler.supportedChannels.forEach { channel ->
                                when (channel) {
                                    InputChannel.ANDROID_NOTIFICATION -> when {
                                        notificationAccessEnabled && listenerConnected ->
                                            HandlerPill("Notifikasi · Terhubung", UangmuColors.Healthy, HANDLER_CHIP_HEALTHY_BG)
                                        notificationAccessEnabled ->
                                            HandlerPill("Notifikasi · Terputus", UangmuColors.Smoothing, HANDLER_CHIP_WARNING_BG)
                                        else ->
                                            HandlerPill("Notifikasi · Nonaktif", UangmuColors.InkSubtle, UangmuColors.Surface)
                                    }
                                    InputChannel.EMAIL -> when {
                                        pairedInbox.isRelayActive ->
                                            HandlerPill("Email · Aktif", UangmuColors.Healthy, HANDLER_CHIP_HEALTHY_BG)
                                        pairedInbox.relayEnabled && !pairedInbox.hasToken ->
                                            HandlerPill("Email · Perlu dipasangkan", UangmuColors.Smoothing, HANDLER_CHIP_WARNING_BG)
                                        else ->
                                            HandlerPill("Email · Nonaktif", UangmuColors.InkSubtle, UangmuColors.Surface)
                                    }
                                }
                            }
                        }

                        if (handler.androidPackageNames.isNotEmpty() || handler.emailSenderAddresses.isNotEmpty()) {
                            Spacer(Modifier.height(12.dp))
                            HorizontalDivider(color = UangmuColors.Border)
                            Spacer(Modifier.height(10.dp))
                            if (handler.androidPackageNames.isNotEmpty()) {
                                Text(
                                    text = "Paket Android",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = UangmuColors.InkSubtle
                                )
                                Text(
                                    text = handler.androidPackageNames.joinToString("\n"),
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 11.sp,
                                    color = UangmuColors.InkMuted
                                )
                            }
                            if (handler.emailSenderAddresses.isNotEmpty()) {
                                if (handler.androidPackageNames.isNotEmpty()) Spacer(Modifier.height(8.dp))
                                Text(
                                    text = "Pengirim Email",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = UangmuColors.InkSubtle
                                )
                                Text(
                                    text = handler.emailSenderAddresses.joinToString(", "),
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 11.sp,
                                    color = UangmuColors.InkMuted
                                )
                            }
                        }
                    }
                }
            }

            item(key = "archetypes_header") {
                Spacer(Modifier.height(6.dp))
                Text(
                    text = "ARKETIPE YANG DITANGANI (${handler.archetypes.size})",
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 0.7.sp,
                    color = UangmuColors.InkSubtle
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = "Setiap arketipe hanya cocok jika format pesan sesuai 100%; format lain masuk ke Log & Diagnostik sebagai UNPARSED.",
                    style = MaterialTheme.typography.bodySmall,
                    color = UangmuColors.InkMuted
                )
            }

            if (notifArchetypes.isNotEmpty()) {
                item(key = "notif_group") {
                    Text(
                        text = "Notifikasi Android (${notifArchetypes.size})",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = UangmuColors.Ink
                    )
                }
                items(notifArchetypes, key = { it.id }) { spec ->
                    ArchetypeCard(spec)
                }
            }

            if (emailArchetypes.isNotEmpty()) {
                item(key = "email_group") {
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = "Email Struk (${emailArchetypes.size})",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = UangmuColors.Ink
                    )
                }
                items(emailArchetypes, key = { it.id }) { spec ->
                    ArchetypeCard(spec)
                }
            }

            item(key = "bottom_spacer") {
                Spacer(Modifier.height(16.dp))
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ArchetypeCard(spec: HandlerArchetypeSpec) {
    OutlinedCard(
        modifier = Modifier.fillMaxWidth(),
        border = BorderStroke(1.dp, UangmuColors.Border)
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = spec.outcome.uppercase(),
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.ExtraBold,
                    letterSpacing = 0.4.sp,
                    color = outcomeColor(spec.outcome)
                )
                Text(
                    text = spec.id,
                    fontFamily = FontFamily.Monospace,
                    fontSize = 10.sp,
                    color = UangmuColors.InkSubtle
                )
            }
            Spacer(Modifier.height(4.dp))
            Text(
                text = spec.title,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Bold,
                color = UangmuColors.Ink
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = spec.description,
                style = MaterialTheme.typography.bodySmall,
                color = UangmuColors.InkMuted
            )
            Spacer(Modifier.height(8.dp))
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(UangmuColors.Surface, RoundedCornerShape(8.dp))
                    .padding(10.dp)
            ) {
                Text(
                    text = spec.templateExample,
                    fontFamily = FontFamily.Monospace,
                    fontSize = 11.sp,
                    color = UangmuColors.Ink
                )
            }
            if (spec.fieldPriorities.isNotEmpty()) {
                Spacer(Modifier.height(8.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    spec.fieldPriorities.forEach { (field, priority) ->
                        val isFallback = priority <= FieldPriority.RAIL_FALLBACK
                        HandlerPill(
                            text = "$field · p$priority",
                            textColor = if (isFallback) UangmuColors.Smoothing else UangmuColors.InkMuted,
                            bgColor = if (isFallback) HANDLER_CHIP_WARNING_BG else UangmuColors.Surface
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun HandlerPill(text: String, textColor: Color, bgColor: Color) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelSmall,
        fontWeight = FontWeight.SemiBold,
        color = textColor,
        modifier = Modifier
            .background(bgColor, RoundedCornerShape(999.dp))
            .padding(horizontal = 9.dp, vertical = 3.dp)
    )
}
