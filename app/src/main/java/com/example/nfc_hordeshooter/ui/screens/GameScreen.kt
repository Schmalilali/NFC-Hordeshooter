package com.example.nfc_hordeshooter.ui.screens

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.example.nfc_hordeshooter.data.CharacterArchetype
import com.example.nfc_hordeshooter.data.TagCharacter
import com.example.nfc_hordeshooter.game.HordeArenaCanvas
import com.example.nfc_hordeshooter.game.HordeGameEngine
import com.example.nfc_hordeshooter.game.HordeGameState
import com.example.nfc_hordeshooter.game.RunArmorSlot
import com.example.nfc_hordeshooter.game.Vec2
import com.example.nfc_hordeshooter.ui.components.drawableRes
import com.example.nfc_hordeshooter.ui.theme.NfcHordeshooterTheme
import java.util.Locale
import kotlin.math.roundToInt

/**
 * Zustand der Highscore-Speicherung nach Run-Ende.
 */
enum class HighscoreSaveState {
    NONE,
    PENDING,
    SAVED,
    INFO,
    ERROR
}

/**
 * Spielbildschirm für den reinen Roguelike-2D-Horde-Slayer.
 *
 * Zeigt Tag-Charaktername, Archetyp, HP, Score und Tag-Highscore.
 * Bei einem neuen Highscore am Run-Ende wird der Spieler aufgefordert, den NFC-Tag
 * zum Zurückschreiben ans Gerät zu halten.
 */
@Composable
fun GameScreen(
    character: TagCharacter,
    highscoreSaveState: HighscoreSaveState,
    highscoreSaveStatus: String?,
    onRunEnded: (score: Int) -> Unit,
    onRestartRun: () -> Unit,
    onBackToScanner: () -> Unit,
    modifier: Modifier = Modifier
) {
    val engine = remember { HordeGameEngine() }
    var arenaSize by remember { mutableStateOf(Size.Zero) }
    var runCounter by remember { mutableIntStateOf(0) }
    var moveInput by remember { mutableStateOf(Vec2.ZERO) }

    val previousHighscoreForRun = remember(character.tagUidHex, character.name, runCounter) {
        character.highscore
    }

    var gameState by remember(character.tagUidHex, character.name, character.archetype, runCounter) {
        mutableStateOf(
            engine.createInitialState(
                character = character,
                arenaWidth = arenaSize.width,
                arenaHeight = arenaSize.height
            )
        )
    }

    var hasReportedGameOver by remember(character.tagUidHex, character.name, runCounter) {
        mutableStateOf(false)
    }

    LaunchedEffect(
        character.tagUidHex,
        character.name,
        character.archetype,
        runCounter,
        gameState.pendingLevelUp,
        gameState.isGameOver
    ) {
        if (gameState.isGameOver || gameState.pendingLevelUp) {
            moveInput = Vec2.ZERO
            return@LaunchedEffect
        }

        var lastFrameNanos = 0L
        while (!gameState.isGameOver && !gameState.pendingLevelUp) {
            withFrameNanos { frameNanos ->
                if (lastFrameNanos != 0L) {
                    val deltaSec = (frameNanos - lastFrameNanos) / 1_000_000_000f
                    gameState = engine.step(gameState, deltaSec, moveInput)
                }
                lastFrameNanos = frameNanos
            }
        }
    }

    LaunchedEffect(gameState.isGameOver, runCounter) {
        if (gameState.isGameOver && !hasReportedGameOver) {
            hasReportedGameOver = true
            moveInput = Vec2.ZERO
            onRunEnded(gameState.score)
        }
    }

    Surface(
        modifier = modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.background
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .systemBarsPadding()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            GameHudHeader(
                character = character,
                gameState = gameState,
                onBackToScanner = onBackToScanner
            )

            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
            ) {
                HordeArenaCanvas(
                    gameState = gameState,
                    onArenaSizeChanged = { width, height ->
                        arenaSize = Size(width, height)
                        gameState = engine.resizeArena(gameState, width, height)
                    },
                    onMoveInputChanged = { input -> moveInput = input },
                    modifier = Modifier.fillMaxSize()
                )

                if (!gameState.isGameOver && !gameState.pendingLevelUp && gameState.elapsedSec < 3f) {
                    Text(
                        text = "Tippen & ziehen zum Bewegen · Angriff läuft automatisch",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.75f),
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .padding(bottom = 14.dp)
                    )
                }

                if (gameState.pendingLevelUp && !gameState.isGameOver) {
                    LevelUpOverlay(
                        gameState = gameState,
                        onSelectArmor = { slot ->
                            gameState = engine.applyArmorUpgrade(gameState, slot)
                        }
                    )
                }

                if (gameState.isGameOver) {
                    GameOverOverlay(
                        character = character,
                        gameState = gameState,
                        previousHighscore = previousHighscoreForRun,
                        highscoreSaveState = highscoreSaveState,
                        highscoreSaveStatus = highscoreSaveStatus,
                        onRestartRun = {
                            moveInput = Vec2.ZERO
                            onRestartRun()
                            runCounter += 1
                        },
                        onBackToScanner = onBackToScanner
                    )
                }
            }
        }
    }
}

@Composable
private fun GameHudHeader(
    character: TagCharacter,
    gameState: HordeGameState,
    onBackToScanner: () -> Unit
) {
    val player = gameState.player
    val hpProgress = if (player.maxHp > 0) {
        (player.hp.toFloat() / player.maxHp.toFloat()).coerceIn(0f, 1f)
    } else {
        0f
    }

    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surface
        )
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Text(
                        text = "${character.name} · Lv. ${gameState.level}",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "${character.archetype.displayName} · ${character.archetype.roleLabel}",
                        style = MaterialTheme.typography.labelSmall,
                        color = Color(character.archetype.accentColorArgb)
                    )
                }

                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    RunArmorSlot.entries.forEach { slot ->
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(2.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Image(
                                painter = painterResource(slot.drawableRes()),
                                contentDescription = slot.label,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = gameState.armorLevel(slot).toString(),
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    TextButton(onClick = onBackToScanner) {
                        Text(text = "Scanner")
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                HudPill(
                    label = "HP",
                    value = "${player.hp}/${player.maxHp}",
                    accentColor = if (hpProgress <= 0.3f) {
                        MaterialTheme.colorScheme.error
                    } else {
                        MaterialTheme.colorScheme.onSurface
                    }
                )
                HudPill(
                    label = "Score",
                    value = gameState.score.toString(),
                    accentColor = MaterialTheme.colorScheme.primary
                )
                HudPill(
                    label = "Tag Highscore",
                    value = character.highscore.toString(),
                    accentColor = MaterialTheme.colorScheme.secondary
                )
                HudPill(
                    label = "Kills / Zeit",
                    value = "${gameState.kills} · ${gameState.elapsedSec.roundToInt()}s",
                    accentColor = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            LinearProgressIndicator(
                progress = { hpProgress },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(6.dp),
                color = if (hpProgress <= 0.3f) {
                    MaterialTheme.colorScheme.error
                } else {
                    MaterialTheme.colorScheme.primary
                },
                trackColor = MaterialTheme.colorScheme.surfaceVariant
            )

            LinearProgressIndicator(
                progress = { gameState.xpProgress },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(4.dp),
                color = Color(character.archetype.accentColorArgb),
                trackColor = MaterialTheme.colorScheme.surfaceVariant
            )
        }
    }
}

@Composable
private fun LevelUpOverlay(
    gameState: HordeGameState,
    onSelectArmor: (RunArmorSlot) -> Unit
) {
    val player = gameState.player
    val cooldownFormatted = String.format(Locale.US, "%.2fs", player.attackCooldownSec)

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.72f))
            .padding(16.dp),
        contentAlignment = Alignment.Center
    ) {
        Card(
            modifier = Modifier
                .widthIn(max = 520.dp)
                .fillMaxWidth(),
            colors = CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.surface
            )
        ) {
            Column(
                modifier = Modifier
                    .verticalScroll(rememberScrollState())
                    .padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    text = "Level ${gameState.level}!",
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary
                )
                Text(
                    text = "Choose an armor piece to upgrade for this run:",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                RunArmorSlot.entries.forEach { slot ->
                    val currentRank = gameState.armorLevel(slot)
                    val effectDescription = when (slot) {
                        RunArmorSlot.HELMET ->
                            "More DPS (+Damage & faster attack) · Now ${player.attackDamage} DMG, $cooldownFormatted"

                        RunArmorSlot.CHESTPLATE ->
                            "+${HordeGameEngine.CHESTPLATE_FLAT_REDUCTION} Flat Damage Reduction · Now -${player.damageReduction} DMG taken"

                        RunArmorSlot.LEGWARE ->
                            "Faster Movement Speed · Now ${player.moveSpeed.roundToInt()} SPD"
                    }

                    OutlinedButton(
                        onClick = { onSelectArmor(slot) },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 6.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Image(
                                painter = painterResource(slot.drawableRes()),
                                contentDescription = slot.label,
                                modifier = Modifier.size(32.dp)
                            )
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                Text(
                                    text = "${slot.label} (Lv. $currentRank -> ${currentRank + 1})",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = effectDescription,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun HudPill(
    label: String,
    value: String,
    accentColor: Color
) {
    Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            text = value,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.Bold,
            color = accentColor
        )
    }
}

@Composable
private fun GameOverOverlay(
    character: TagCharacter,
    gameState: HordeGameState,
    previousHighscore: Int,
    highscoreSaveState: HighscoreSaveState,
    highscoreSaveStatus: String?,
    onRestartRun: () -> Unit,
    onBackToScanner: () -> Unit
) {
    val beatPreviousHighscore = gameState.score > previousHighscore

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.72f))
            .padding(16.dp),
        contentAlignment = Alignment.Center
    ) {
        Card(
            modifier = Modifier
                .widthIn(max = 520.dp)
                .fillMaxWidth(),
            colors = CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.surface
            )
        ) {
            Column(
                modifier = Modifier
                    .verticalScroll(rememberScrollState())
                    .padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Game Over",
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.error
                    )

                    if (beatPreviousHighscore) {
                        Surface(
                            shape = MaterialTheme.shapes.small,
                            color = MaterialTheme.colorScheme.primaryContainer
                        ) {
                            Text(
                                text = "New Highscore!",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                            )
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    RunStat(label = "Run Score", value = gameState.score.toString())
                    RunStat(label = "Tag Highscore", value = character.highscore.toString())
                    RunStat(label = "Run Lv.", value = gameState.level.toString())
                    RunStat(label = "Kills / Time", value = "${gameState.kills} · ${gameState.elapsedSec.roundToInt()}s")
                }

                if (highscoreSaveState != HighscoreSaveState.NONE || !highscoreSaveStatus.isNullOrBlank()) {
                    val statusText = when {
                        !highscoreSaveStatus.isNullOrBlank() -> highscoreSaveStatus
                        highscoreSaveState == HighscoreSaveState.PENDING -> "Hold your NFC tag to the device to save"
                        highscoreSaveState == HighscoreSaveState.SAVED -> "Highscore saved on NFC tag."
                        else -> ""
                    }
                    if (statusText.isNotEmpty()) {
                        val statusColor = when (highscoreSaveState) {
                            HighscoreSaveState.PENDING -> MaterialTheme.colorScheme.primary
                            HighscoreSaveState.SAVED -> Color(0xFF4CAF50)
                            HighscoreSaveState.ERROR -> MaterialTheme.colorScheme.error
                            HighscoreSaveState.INFO,
                            HighscoreSaveState.NONE -> MaterialTheme.colorScheme.onSurfaceVariant
                        }
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = MaterialTheme.shapes.small,
                            color = MaterialTheme.colorScheme.surfaceVariant
                        ) {
                            Text(
                                text = statusText,
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = statusColor,
                                modifier = Modifier.padding(12.dp)
                            )
                        }
                    }
                }

                Button(
                    onClick = onRestartRun,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(50.dp)
                ) {
                    Text(
                        text = "Play Again",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                }

                OutlinedButton(
                    onClick = onBackToScanner,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                ) {
                    Text(text = "Back to NFC Scanner")
                }
            }
        }
    }
}

@Composable
private fun RunStat(label: String, value: String) {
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

@Preview(name = "2D Horde-Arena")
@Composable
private fun GameScreenPreview() {
    NfcHordeshooterTheme(darkTheme = true) {
        GameScreen(
            character = TagCharacter(
                tagUidHex = "04A1B2C3",
                archetype = CharacterArchetype.CYBER_RANGER,
                name = "Blaze",
                highscore = 1280,
                isWritable = true
            ),
            highscoreSaveState = HighscoreSaveState.NONE,
            highscoreSaveStatus = null,
            onRunEnded = {},
            onRestartRun = {},
            onBackToScanner = {}
        )
    }
}
