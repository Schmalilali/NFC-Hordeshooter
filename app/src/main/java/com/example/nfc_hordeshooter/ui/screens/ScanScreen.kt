package com.example.nfc_hordeshooter.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.example.nfc_hordeshooter.data.CharacterArchetype
import com.example.nfc_hordeshooter.data.CharacterProfile
import com.example.nfc_hordeshooter.data.EquipmentSlot
import com.example.nfc_hordeshooter.nfc.CharacterIdSource
import com.example.nfc_hordeshooter.ui.components.drawableRes
import com.example.nfc_hordeshooter.ui.components.spriteRes
import com.example.nfc_hordeshooter.ui.state.NfcScanStatus
import com.example.nfc_hordeshooter.ui.state.ScanUiState
import com.example.nfc_hordeshooter.ui.theme.NfcHordeshooterTheme

/**
 * Start- und Scanner-Bildschirm des Demo-Spiels.
 *
 * Zeigt:
 * - Den aktuellen NFC-Scan-Status
 * - Die aus dem NFC-Tag gelesene `characterId` samt geladenem Profil
 *   (Archetyp-Sprite, Level, Highscore und Ausrüstungs-Icons für Helm, Brust und Beine)
 * - Übersicht der drei spielbaren Charaktere (inkl. Demo-Auswahl bei fehlendem NFC-Chip)
 * - Den Button zum Starten des Spiels
 */
@Composable
fun ScanScreen(
    uiState: ScanUiState,
    onStartGame: (characterId: String) -> Unit,
    modifier: Modifier = Modifier,
    onOpenNfcSettings: () -> Unit = {},
    onSelectDemoCharacter: (characterId: String) -> Unit = {}
) {
    Surface(
        modifier = modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.background
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .systemBarsPadding(),
            contentAlignment = Alignment.TopCenter
        ) {
            Column(
                modifier = Modifier
                    .widthIn(max = 600.dp)
                    .fillMaxSize()
                    .padding(horizontal = 20.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    ScreenHeader()

                    ScanStatusCard(
                        scanStatus = uiState.scanStatus,
                        statusDetail = uiState.statusDetail,
                        onOpenNfcSettings = onOpenNfcSettings
                    )

                    CharacterResultCard(
                        characterId = uiState.characterId,
                        idSource = uiState.idSource,
                        profile = uiState.characterProfile,
                        isNewCharacter = uiState.isNewCharacter
                    )

                    AvailableCharactersCard(
                        activeArchetype = uiState.characterProfile?.archetype,
                        allowDemoSelection = uiState.scanStatus == NfcScanStatus.NFC_UNSUPPORTED ||
                            uiState.scanStatus == NfcScanStatus.NFC_DISABLED,
                        onSelectDemoCharacter = onSelectDemoCharacter
                    )
                }

                StartGameSection(
                    characterId = uiState.characterId,
                    canStartGame = uiState.canStartGame,
                    onStartGame = onStartGame
                )
            }
        }
    }
}

@Composable
private fun ScreenHeader() {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            text = "NFC Hordeshooter",
            style = MaterialTheme.typography.headlineMedium,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onBackground
        )
        Text(
            text = "Scanne einen NFC-Tag, um einen der drei Charaktere für die Demo-Runde zu laden.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun ScanStatusCard(
    scanStatus: NfcScanStatus,
    statusDetail: String?,
    onOpenNfcSettings: () -> Unit
) {
    val indicatorColor = when (scanStatus) {
        NfcScanStatus.WAITING_FOR_TAG -> MaterialTheme.colorScheme.primary
        NfcScanStatus.TAG_SCANNED -> Color(0xFF4CAF50)
        NfcScanStatus.NFC_DISABLED -> MaterialTheme.colorScheme.secondary
        NfcScanStatus.NFC_UNSUPPORTED,
        NfcScanStatus.SCAN_ERROR -> MaterialTheme.colorScheme.error
    }

    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surface
        )
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Text(
                text = "SCAN-STATUS",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            Row(verticalAlignment = Alignment.CenterVertically) {
                Canvas(modifier = Modifier.size(12.dp)) {
                    drawCircle(color = indicatorColor)
                }
                Spacer(modifier = Modifier.width(10.dp))
                Text(
                    text = scanStatus.label,
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }

            Text(
                text = statusDetail ?: scanStatus.description,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            if (scanStatus == NfcScanStatus.NFC_DISABLED) {
                Spacer(modifier = Modifier.height(4.dp))
                OutlinedButton(onClick = onOpenNfcSettings) {
                    Text(text = "NFC-Einstellungen öffnen")
                }
            }
        }
    }
}

@Composable
private fun CharacterResultCard(
    characterId: String?,
    idSource: CharacterIdSource?,
    profile: CharacterProfile?,
    isNewCharacter: Boolean
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant
        )
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = "ERKANNTE CHARACTER-ID",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                if (profile != null) {
                    Surface(
                        shape = MaterialTheme.shapes.medium,
                        color = MaterialTheme.colorScheme.surface,
                        modifier = Modifier.size(56.dp)
                    ) {
                        Image(
                            painter = painterResource(profile.archetype.spriteRes()),
                            contentDescription = profile.archetype.displayName,
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(6.dp)
                        )
                    }
                }

                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Text(
                        text = characterId ?: "Noch kein NFC-Tag gescannt",
                        style = MaterialTheme.typography.titleLarge,
                        fontFamily = if (characterId != null) FontFamily.Monospace else FontFamily.Default,
                        fontWeight = FontWeight.Bold,
                        color = if (characterId != null) {
                            Color(profile?.archetype?.accentColorArgb ?: 0xFF4DD0E1L)
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        }
                    )

                    if (profile != null) {
                        val originSuffix = if (isNewCharacter) " · Neu angelegt" else " · Profil geladen"
                        val sourceLabel = when (idSource) {
                            CharacterIdSource.NDEF_TEXT -> "NDEF-Text$originSuffix"
                            CharacterIdSource.TAG_ID -> "Tag-ID$originSuffix"
                            null -> if (isNewCharacter) "Demo · Neu angelegt" else "Demo · Geladen"
                        }

                        Text(
                            text = "${profile.archetype.displayName} (${profile.archetype.roleLabel})",
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "${profile.displayName} · $sourceLabel",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            if (profile != null) {
                HorizontalDivider(
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.2f)
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    ProfileMetric(label = "Level", value = profile.level.toString())
                    ProfileMetric(label = "Highscore", value = profile.highscore.toString())
                    ProfileMetric(label = "Coins", value = profile.coins.toString())
                }

                HorizontalDivider(
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.2f)
                )

                Text(
                    text = "AUSRÜSTUNGSSTUFEN",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    EquipmentSlot.entries.forEach { slot ->
                        EquipmentLevelBadge(
                            slot = slot,
                            level = profile.levelFor(slot),
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun AvailableCharactersCard(
    activeArchetype: CharacterArchetype?,
    allowDemoSelection: Boolean,
    onSelectDemoCharacter: (String) -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surface
        )
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = if (allowDemoSelection) {
                    "3 MÖGLICHE CHARAKTERE (DEMO-AUSWAHL OHNE NFC)"
                } else {
                    "3 MÖGLICHE CHARAKTERE"
                },
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                CharacterArchetype.entries.forEach { archetype ->
                    val isSelected = archetype == activeArchetype
                    Surface(
                        onClick = {
                            if (allowDemoSelection) {
                                onSelectDemoCharacter(archetype.defaultId)
                            }
                        },
                        enabled = allowDemoSelection,
                        modifier = Modifier.weight(1f),
                        shape = MaterialTheme.shapes.small,
                        color = if (isSelected) {
                            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
                        } else {
                            MaterialTheme.colorScheme.surfaceVariant
                        }
                    ) {
                        Column(
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 10.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Image(
                                painter = painterResource(archetype.spriteRes()),
                                contentDescription = archetype.displayName,
                                modifier = Modifier.size(32.dp)
                            )
                            Text(
                                text = archetype.displayName,
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = "HP ${archetype.baseHp} · DMG ${archetype.baseDamage}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ProfileMetric(label: String, value: String) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            text = value,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurface
        )
    }
}

@Composable
private fun EquipmentLevelBadge(
    slot: EquipmentSlot,
    level: Int,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        shape = MaterialTheme.shapes.small,
        color = MaterialTheme.colorScheme.surface
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Image(
                painter = painterResource(slot.drawableRes()),
                contentDescription = slot.label,
                modifier = Modifier.size(24.dp)
            )
            Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
                Text(
                    text = slot.label,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = "Lv. $level",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary
                )
            }
        }
    }
}

@Composable
private fun StartGameSection(
    characterId: String?,
    canStartGame: Boolean,
    onStartGame: (characterId: String) -> Unit
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Button(
            onClick = { characterId?.let(onStartGame) },
            enabled = canStartGame,
            modifier = Modifier
                .widthIn(max = 320.dp)
                .fillMaxWidth()
                .height(54.dp)
        ) {
            Text(
                text = "Spiel starten",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold
            )
        }

        if (!canStartGame) {
            Text(
                text = "Scanne zuerst einen NFC-Tag, um den Spielstart freizuschalten.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Preview(name = "Warten auf NFC-Tag")
@Composable
private fun ScanScreenWaitingPreview() {
    NfcHordeshooterTheme(darkTheme = true) {
        ScanScreen(
            uiState = ScanUiState(scanStatus = NfcScanStatus.WAITING_FOR_TAG),
            onStartGame = {}
        )
    }
}

@Preview(name = "Tag und Profil erkannt")
@Composable
private fun ScanScreenScannedPreview() {
    NfcHordeshooterTheme(darkTheme = true) {
        ScanScreen(
            uiState = ScanUiState(
                scanStatus = NfcScanStatus.TAG_SCANNED,
                characterId = "cyber_ranger_01",
                idSource = CharacterIdSource.NDEF_TEXT,
                characterProfile = CharacterProfile(
                    characterId = "cyber_ranger_01",
                    displayName = "Cyber Ranger 01",
                    archetype = CharacterArchetype.CYBER_RANGER,
                    level = 4,
                    highscore = 1280,
                    coins = 35,
                    helmLevel = 2,
                    brustLevel = 3,
                    beineLevel = 1
                ),
                isNewCharacter = false
            ),
            onStartGame = {}
        )
    }
}
