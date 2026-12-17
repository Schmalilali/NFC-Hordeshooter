package com.example.nfc_hordeshooter.ui.screens

import androidx.compose.foundation.BorderStroke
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
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import com.example.nfc_hordeshooter.data.TagCharacter
import com.example.nfc_hordeshooter.nfc.NfcTagCodec
import com.example.nfc_hordeshooter.ui.components.spriteRes
import com.example.nfc_hordeshooter.ui.state.CharacterCreatorState
import com.example.nfc_hordeshooter.ui.state.NfcScanStatus
import com.example.nfc_hordeshooter.ui.state.ScanUiState
import com.example.nfc_hordeshooter.ui.state.ScannerMode
import com.example.nfc_hordeshooter.ui.state.TagDeleteState
import com.example.nfc_hordeshooter.ui.theme.NfcHordeshooterTheme

/**
 * Scanner- und Character-Creator-Bildschirm.
 *
 * Im `SCAN`-Modus werden NFC-Charakter-Tags eingelesen (inkl. direkter Weiterleitung bei
 * leeren Tags). Im `CREATE`-Modus lassen sich neue Charaktere auf beschreibbare NFC-Tags
 * schreiben.
 */
@Composable
fun ScanScreen(
    uiState: ScanUiState,
    onStartGame: (TagCharacter) -> Unit,
    onOpenCreator: () -> Unit,
    onCloseCreator: () -> Unit,
    onSelectCreatorArchetype: (CharacterArchetype) -> Unit,
    onCreatorNameChanged: (String) -> Unit,
    onConfirmOverwrite: () -> Unit,
    onCancelOverwrite: () -> Unit,
    modifier: Modifier = Modifier,
    onOpenDelete: () -> Unit = {},
    onCloseDelete: () -> Unit = {},
    onConfirmDelete: () -> Unit = {},
    onCancelDelete: () -> Unit = {},
    onOpenNfcSettings: () -> Unit = {},
    onSelectTestCharacter: ((CharacterArchetype) -> Unit)? = null,
    onClearTestCharacter: (() -> Unit)? = null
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
            when (uiState.mode) {
                ScannerMode.SCAN -> {
                    ScanModeContent(
                        uiState = uiState,
                        onStartGame = onStartGame,
                        onOpenCreator = onOpenCreator,
                        onOpenDelete = onOpenDelete,
                        onOpenNfcSettings = onOpenNfcSettings,
                        onSelectTestCharacter = onSelectTestCharacter,
                        onClearTestCharacter = onClearTestCharacter
                    )
                }

                ScannerMode.CREATE -> {
                    CharacterCreatorContent(
                        scanStatus = uiState.scanStatus,
                        creatorState = uiState.creatorState,
                        onCloseCreator = onCloseCreator,
                        onSelectArchetype = onSelectCreatorArchetype,
                        onNameChanged = onCreatorNameChanged,
                        onConfirmOverwrite = onConfirmOverwrite,
                        onCancelOverwrite = onCancelOverwrite,
                        onOpenNfcSettings = onOpenNfcSettings
                    )
                }

                ScannerMode.DELETE -> {
                    TagDeleteContent(
                        scanStatus = uiState.scanStatus,
                        deleteState = uiState.deleteState,
                        onCloseDelete = onCloseDelete,
                        onConfirmDelete = onConfirmDelete,
                        onCancelDelete = onCancelDelete,
                        onOpenNfcSettings = onOpenNfcSettings
                    )
                }
            }
        }
    }
}

@Composable
private fun ScanModeContent(
    uiState: ScanUiState,
    onStartGame: (TagCharacter) -> Unit,
    onOpenCreator: () -> Unit,
    onOpenDelete: () -> Unit,
    onOpenNfcSettings: () -> Unit,
    onSelectTestCharacter: ((CharacterArchetype) -> Unit)? = null,
    onClearTestCharacter: (() -> Unit)? = null
) {
    Column(
        modifier = Modifier
            .widthIn(max = 600.dp)
            .fillMaxSize()
            .padding(horizontal = 20.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = "NFC Hordeshooter",
                    style = MaterialTheme.typography.headlineMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onBackground
                )
                Text(
                    text = "Scan your NFC character tag to play.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedButton(
                    onClick = onOpenCreator,
                    modifier = Modifier.weight(1f)
                ) {
                    Text(text = "Create Tag")
                }

                OutlinedButton(
                    onClick = onOpenDelete,
                    modifier = Modifier.weight(1f)
                ) {
                    Text(text = "Delete Tag Data")
                }
            }

            ScanStatusCard(
                scanStatus = uiState.scanStatus,
                statusDetail = uiState.statusDetail,
                onOpenCreator = onOpenCreator,
                onOpenNfcSettings = onOpenNfcSettings
            )

            ScannedCharacterCard(character = uiState.scannedCharacter)

            if (onSelectTestCharacter != null) {
                val isTestCharacterLoaded = uiState.scannedCharacter != null &&
                    uiState.scannedCharacter.tagUidHex == null
                DemoTestCharacterPickerCard(
                    selectedArchetype = uiState.scannedCharacter?.archetype,
                    isTestCharacterLoaded = isTestCharacterLoaded,
                    onSelectTestCharacter = onSelectTestCharacter,
                    onClearTestCharacter = onClearTestCharacter
                )
            }
        }

        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Button(
                onClick = { uiState.scannedCharacter?.let(onStartGame) },
                enabled = uiState.canStartGame,
                modifier = Modifier
                    .widthIn(max = 320.dp)
                    .fillMaxWidth()
                    .height(54.dp)
            ) {
                Text(
                    text = "Start Game",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold
                )
            }

            if (!uiState.canStartGame) {
                Text(
                    text = "Scan a character NFC tag or create one to start.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun ScanStatusCard(
    scanStatus: NfcScanStatus,
    statusDetail: String?,
    onOpenCreator: () -> Unit,
    onOpenNfcSettings: () -> Unit
) {
    val indicatorColor = when (scanStatus) {
        NfcScanStatus.WAITING_FOR_TAG -> MaterialTheme.colorScheme.primary
        NfcScanStatus.TAG_SCANNED -> Color(0xFF4CAF50)
        NfcScanStatus.BLANK_TAG_DETECTED,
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
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = "SCAN STATUS",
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

            if (scanStatus == NfcScanStatus.BLANK_TAG_DETECTED) {
                Spacer(modifier = Modifier.height(2.dp))
                Button(onClick = onOpenCreator) {
                    Text(text = "Blank tag detected — Create character on this tag")
                }
            }

            if (scanStatus == NfcScanStatus.NFC_DISABLED) {
                Spacer(modifier = Modifier.height(2.dp))
                OutlinedButton(onClick = onOpenNfcSettings) {
                    Text(text = "Open NFC Settings")
                }
            }
        }
    }
}

@Composable
private fun ScannedCharacterCard(character: TagCharacter?) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant
        )
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = "TAG CHARACTER",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            if (character == null) {
                Text(
                    text = "No character tag loaded",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Surface(
                        shape = MaterialTheme.shapes.medium,
                        color = MaterialTheme.colorScheme.surface,
                        modifier = Modifier.size(60.dp)
                    ) {
                        Image(
                            painter = painterResource(character.archetype.spriteRes()),
                            contentDescription = character.archetype.displayName,
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(6.dp)
                        )
                    }

                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Text(
                            text = character.name,
                            style = MaterialTheme.typography.headlineSmall,
                            fontWeight = FontWeight.Bold,
                            color = Color(character.archetype.accentColorArgb)
                        )
                        Text(
                            text = "${character.archetype.displayName} · ${character.archetype.roleLabel}",
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        if (!character.tagUidHex.isNullOrBlank()) {
                            Text(
                                text = "UID: ${character.tagUidHex}",
                                style = MaterialTheme.typography.labelSmall,
                                fontFamily = FontFamily.Monospace,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }

                HorizontalDivider(
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.2f)
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    StatCell(label = "Tag Highscore", value = character.highscore.toString())
                    StatCell(label = "HP", value = character.archetype.baseHp.toString())
                    StatCell(label = "Damage", value = character.archetype.baseDamage.toString())
                    StatCell(label = "Speed", value = character.archetype.baseSpeed.toInt().toString())
                    StatCell(label = "Range", value = character.archetype.attackRadius.toInt().toString())
                }
            }
        }
    }
}

@Composable
private fun CharacterCreatorContent(
    scanStatus: NfcScanStatus,
    creatorState: CharacterCreatorState,
    onCloseCreator: () -> Unit,
    onSelectArchetype: (CharacterArchetype) -> Unit,
    onNameChanged: (String) -> Unit,
    onConfirmOverwrite: () -> Unit,
    onCancelOverwrite: () -> Unit,
    onOpenNfcSettings: () -> Unit
) {
    val nfcReady = scanStatus != NfcScanStatus.NFC_DISABLED && scanStatus != NfcScanStatus.NFC_UNSUPPORTED

    Column(
        modifier = Modifier
            .widthIn(max = 600.dp)
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Create Character Tag",
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onBackground
            )
            TextButton(onClick = onCloseCreator) {
                Text(text = "Back to Scanner")
            }
        }

        // Step A: Archetype Picker
        Text(
            text = "1. CHOOSE ARCHETYPE",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            CharacterArchetype.entries.forEach { archetype ->
                val isSelected = archetype == creatorState.selectedArchetype
                val accent = Color(archetype.accentColorArgb)

                Surface(
                    onClick = { onSelectArchetype(archetype) },
                    shape = MaterialTheme.shapes.medium,
                    color = if (isSelected) {
                        accent.copy(alpha = 0.14f)
                    } else {
                        MaterialTheme.colorScheme.surface
                    },
                    border = BorderStroke(
                        width = if (isSelected) 2.dp else 1.dp,
                        color = if (isSelected) accent else MaterialTheme.colorScheme.surfaceVariant
                    ),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Image(
                            painter = painterResource(archetype.spriteRes()),
                            contentDescription = archetype.displayName,
                            modifier = Modifier.size(44.dp)
                        )
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Text(
                                text = archetype.displayName,
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = accent
                            )
                            Text(
                                text = archetype.roleLabel,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = "HP ${archetype.baseHp} · SPD ${archetype.baseSpeed.toInt()} · " +
                                    "DMG ${archetype.baseDamage} · CD ${archetype.baseAttackCooldownSec}s · RNG ${archetype.attackRadius.toInt()}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        }

        // Step B: Character Name
        Text(
            text = "2. CHARACTER NAME",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        OutlinedTextField(
            value = creatorState.characterName,
            onValueChange = { raw ->
                val filtered = raw.filterNot { it.isISOControl() || it == NfcTagCodec.DELIMITER }
                if (filtered.length <= NfcTagCodec.MAX_NAME_LENGTH) {
                    onNameChanged(filtered)
                }
            },
            label = { Text("Name (max. ${NfcTagCodec.MAX_NAME_LENGTH} chars)") },
            placeholder = { Text("e.g. Blaze") },
            singleLine = true,
            isError = creatorState.characterName.isNotEmpty() && !creatorState.isInputValid,
            supportingText = {
                Text("${creatorState.sanitizedName.length}/${NfcTagCodec.MAX_NAME_LENGTH} characters")
            },
            modifier = Modifier
                .widthIn(max = 488.dp)
                .fillMaxWidth()
        )

        // Step C: Tap to Write Prompt / Overwrite Confirmation
        Text(
            text = "3. WRITE TO NFC TAG",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        val overwriteTarget = creatorState.confirmOverwriteCharacter
        if (overwriteTarget != null) {
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.errorContainer
                )
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = "This tag already contains ${overwriteTarget.name} (Highscore: ${overwriteTarget.highscore}). Overwrite?",
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onErrorContainer
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        OutlinedButton(
                            onClick = onCancelOverwrite,
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("Cancel")
                        }
                        Button(
                            onClick = onConfirmOverwrite,
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("Confirm")
                        }
                    }
                }
            }
        } else {
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.surfaceVariant
                )
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    val promptText = when {
                        scanStatus == NfcScanStatus.NFC_UNSUPPORTED ->
                            "NFC is not supported on this device."
                        scanStatus == NfcScanStatus.NFC_DISABLED ->
                            "Enable NFC in Android settings to write a character tag."
                        !creatorState.isInputValid ->
                            "Enter a character name above to enable tag writing."
                        creatorState.allowOverwrite ->
                            "Overwrite confirmed — hold the same NFC tag to the back of the device to write."
                        else ->
                            "Hold a blank or rewritable NFC tag to the back of the device to write."
                    }

                    Text(
                        text = promptText,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = if (creatorState.isInputValid && nfcReady) FontWeight.SemiBold else FontWeight.Normal,
                        color = if (creatorState.isInputValid && nfcReady) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        }
                    )

                    if (scanStatus == NfcScanStatus.NFC_DISABLED) {
                        OutlinedButton(onClick = onOpenNfcSettings) {
                            Text("Open NFC Settings")
                        }
                    }
                }
            }
        }

        if (!creatorState.writeFeedback.isNullOrBlank()) {
            Surface(
                shape = MaterialTheme.shapes.small,
                color = MaterialTheme.colorScheme.surface,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = creatorState.writeFeedback,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.padding(12.dp)
                )
            }
        }
    }
}

@Composable
private fun TagDeleteContent(
    scanStatus: NfcScanStatus,
    deleteState: TagDeleteState,
    onCloseDelete: () -> Unit,
    onConfirmDelete: () -> Unit,
    onCancelDelete: () -> Unit,
    onOpenNfcSettings: () -> Unit
) {
    val nfcReady = scanStatus != NfcScanStatus.NFC_DISABLED && scanStatus != NfcScanStatus.NFC_UNSUPPORTED

    Column(
        modifier = Modifier
            .widthIn(max = 600.dp)
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Delete Tag Data",
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onBackground
            )
            TextButton(onClick = onCloseDelete) {
                Text(text = "Back to Scanner")
            }
        }

        if (deleteState.awaitingConfirmation) {
            val targetChar = deleteState.confirmCharacter
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.errorContainer
                )
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    val confirmText = if (targetChar != null) {
                        "Delete '${targetChar.name}' (${targetChar.archetype.displayName}, Highscore: ${targetChar.highscore}) from this NFC tag? This cannot be undone."
                    } else {
                        "This NFC tag contains non-game data. Erase all saved NDEF data on this tag?"
                    }

                    Text(
                        text = confirmText,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onErrorContainer
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        OutlinedButton(
                            onClick = onCancelDelete,
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("Cancel")
                        }
                        Button(
                            onClick = onConfirmDelete,
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("Confirm Delete")
                        }
                    }
                }
            }
        } else {
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.surfaceVariant
                )
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    val promptText = when {
                        scanStatus == NfcScanStatus.NFC_UNSUPPORTED ->
                            "NFC is not supported on this device."
                        scanStatus == NfcScanStatus.NFC_DISABLED ->
                            "Enable NFC in Android settings to delete saved tag data."
                        deleteState.allowErase ->
                            "Deletion confirmed — hold the same NFC tag to the back of the device to erase it."
                        else ->
                            "Hold the NFC tag whose saved character and highscore you want to delete to the back of the device."
                    }

                    Text(
                        text = promptText,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = if (nfcReady) FontWeight.SemiBold else FontWeight.Normal,
                        color = if (deleteState.allowErase && nfcReady) {
                            MaterialTheme.colorScheme.error
                        } else if (nfcReady) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        }
                    )

                    if (scanStatus == NfcScanStatus.NFC_DISABLED) {
                        OutlinedButton(onClick = onOpenNfcSettings) {
                            Text("Open NFC Settings")
                        }
                    }
                }
            }
        }

        if (!deleteState.feedbackMessage.isNullOrBlank()) {
            Surface(
                shape = MaterialTheme.shapes.small,
                color = MaterialTheme.colorScheme.surface,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = deleteState.feedbackMessage,
                    style = MaterialTheme.typography.bodySmall,
                    color = if (deleteState.isFeedbackError) {
                        MaterialTheme.colorScheme.error
                    } else {
                        MaterialTheme.colorScheme.primary
                    },
                    modifier = Modifier.padding(12.dp)
                )
            }
        }
    }
}

@Composable
private fun DemoTestCharacterPickerCard(
    selectedArchetype: CharacterArchetype?,
    isTestCharacterLoaded: Boolean,
    onSelectTestCharacter: (CharacterArchetype) -> Unit,
    onClearTestCharacter: (() -> Unit)?
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surface
        )
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "DEBUG CHARACTERS (NO NFC)",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary
                )

                if (isTestCharacterLoaded && onClearTestCharacter != null) {
                    TextButton(onClick = onClearTestCharacter) {
                        Text(text = "Delete Test Data")
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                CharacterArchetype.entries.forEach { archetype ->
                    val isSelected = archetype == selectedArchetype
                    val accent = Color(archetype.accentColorArgb)

                    Surface(
                        onClick = { onSelectTestCharacter(archetype) },
                        modifier = Modifier.weight(1f),
                        shape = MaterialTheme.shapes.small,
                        color = if (isSelected) {
                            accent.copy(alpha = 0.16f)
                        } else {
                            MaterialTheme.colorScheme.surfaceVariant
                        },
                        border = BorderStroke(
                            width = if (isSelected) 2.dp else 1.dp,
                            color = if (isSelected) accent else Color.Transparent
                        )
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
private fun StatCell(label: String, value: String) {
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

@Preview(name = "Scanner - Tag Loaded")
@Composable
private fun ScanScreenScannedPreview() {
    NfcHordeshooterTheme(darkTheme = true) {
        ScanScreen(
            uiState = ScanUiState(
                mode = ScannerMode.SCAN,
                scanStatus = NfcScanStatus.TAG_SCANNED,
                scannedCharacter = TagCharacter(
                    tagUidHex = "04A1B2C3",
                    archetype = CharacterArchetype.CYBER_RANGER,
                    name = "Blaze",
                    highscore = 1280,
                    isWritable = true
                )
            ),
            onStartGame = {},
            onOpenCreator = {},
            onCloseCreator = {},
            onSelectCreatorArchetype = {},
            onCreatorNameChanged = {},
            onConfirmOverwrite = {},
            onCancelOverwrite = {}
        )
    }
}

@Preview(name = "Character Creator")
@Composable
private fun ScanScreenCreatorPreview() {
    NfcHordeshooterTheme(darkTheme = true) {
        ScanScreen(
            uiState = ScanUiState(
                mode = ScannerMode.CREATE,
                scanStatus = NfcScanStatus.WAITING_FOR_TAG,
                creatorState = CharacterCreatorState(
                    selectedArchetype = CharacterArchetype.IRON_VANGUARD,
                    characterName = "Titan"
                )
            ),
            onStartGame = {},
            onOpenCreator = {},
            onCloseCreator = {},
            onSelectCreatorArchetype = {},
            onCreatorNameChanged = {},
            onConfirmOverwrite = {},
            onCancelOverwrite = {}
        )
    }
}
