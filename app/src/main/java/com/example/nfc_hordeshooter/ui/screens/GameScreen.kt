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
import androidx.compose.material3.HorizontalDivider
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
import com.example.nfc_hordeshooter.data.CharacterProfile
import com.example.nfc_hordeshooter.data.EquipmentSlot
import com.example.nfc_hordeshooter.game.HordeArenaCanvas
import com.example.nfc_hordeshooter.game.HordeGameEngine
import com.example.nfc_hordeshooter.game.HordeGameState
import com.example.nfc_hordeshooter.game.Vec2
import com.example.nfc_hordeshooter.ui.components.drawableRes
import com.example.nfc_hordeshooter.ui.theme.NfcHordeshooterTheme
import kotlin.math.roundToInt

/**
 * Spielbildschirm für den 2D-Horde-Slayer-Prototyp.
 *
 * Steuert die Frame-Schleife über [HordeGameEngine], zeigt ein klares HUD für Level, HP,
 * Highscore und Ausrüstungs-Icons, pausiert beim Level-Up zur Auswahl zwischen Helm, Brust
 * und Beine und speichert Fortschritt lokal.
 */
@Composable
fun GameScreen(
    profile: CharacterProfile,
    upgradeCostProvider: (EquipmentSlot) -> Int,
    onSelectLevelUpUpgrade: (reachedLevel: Int, slot: EquipmentSlot) -> CharacterProfile,
    onRunEnded: (score: Int, earnedCoins: Int, reachedLevel: Int) -> Unit,
    onUpgradeEquipment: (EquipmentSlot) -> CharacterProfile?,
    onBackToScanner: () -> Unit,
    modifier: Modifier = Modifier,
    feedbackMessage: String? = null
) {
    val engine = remember { HordeGameEngine() }
    var arenaSize by remember { mutableStateOf(Size.Zero) }
    var runCounter by remember { mutableIntStateOf(0) }
    var moveInput by remember { mutableStateOf(Vec2.ZERO) }

    val initialHighscoreForRun = remember(profile.characterId, runCounter) { profile.highscore }

    var gameState by remember(profile.characterId, runCounter) {
        mutableStateOf(
            engine.createInitialState(
                profile = profile,
                arenaWidth = arenaSize.width,
                arenaHeight = arenaSize.height
            )
        )
    }

    var hasReportedGameOver by remember(profile.characterId, runCounter) { mutableStateOf(false) }

    LaunchedEffect(profile.characterId, runCounter, gameState.pendingLevelUp, gameState.isGameOver) {
        if (gameState.pendingLevelUp || gameState.isGameOver) {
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
            val earnedCoins = calculateEarnedCoins(gameState)
            onRunEnded(gameState.score, earnedCoins, gameState.currentLevel)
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
                profile = profile,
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
                        text = "Tippen & ziehen zum Bewegen · Nahangriff läuft automatisch",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.75f),
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .padding(bottom = 14.dp)
                    )
                }

                if (gameState.pendingLevelUp && !gameState.isGameOver) {
                    LevelUpOverlay(
                        reachedLevel = gameState.currentLevel,
                        profile = profile,
                        onSelectSlot = { slot ->
                            val updatedProfile = onSelectLevelUpUpgrade(gameState.currentLevel, slot)
                            gameState = engine.applyProfileUpgrade(
                                state = gameState,
                                updatedProfile = updatedProfile,
                                clearPendingLevelUp = true
                            )
                        }
                    )
                }

                if (gameState.isGameOver) {
                    GameOverOverlay(
                        profile = profile,
                        gameState = gameState,
                        previousHighscore = initialHighscoreForRun,
                        earnedCoins = calculateEarnedCoins(gameState),
                        upgradeCostProvider = upgradeCostProvider,
                        onUpgradeEquipment = { slot ->
                            val updatedProfile = onUpgradeEquipment(slot)
                            if (updatedProfile != null) {
                                gameState = engine.applyProfileUpgrade(
                                    state = gameState,
                                    updatedProfile = updatedProfile,
                                    clearPendingLevelUp = false
                                )
                            }
                        },
                        onRestartRun = {
                            moveInput = Vec2.ZERO
                            runCounter += 1
                        },
                        onBackToScanner = onBackToScanner,
                        feedbackMessage = feedbackMessage
                    )
                }
            }
        }
    }
}

@Composable
private fun GameHudHeader(
    profile: CharacterProfile,
    gameState: HordeGameState,
    onBackToScanner: () -> Unit
) {
    val player = gameState.player
    val hpProgress = if (player.maxHp > 0) {
        (player.hp.toFloat() / player.maxHp.toFloat()).coerceIn(0f, 1f)
    } else {
        0f
    }
    val displayedHighscore = maxOf(profile.highscore, gameState.score)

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
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = profile.displayName,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )

                    Row(
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        EquipmentSlot.entries.forEach { slot ->
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(3.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Image(
                                    painter = painterResource(slot.drawableRes()),
                                    contentDescription = slot.label,
                                    modifier = Modifier.size(16.dp)
                                )
                                Text(
                                    text = "${profile.levelFor(slot)}",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }

                TextButton(onClick = onBackToScanner) {
                    Text(text = "Scanner")
                }
            }

            // Kompakte HUD-Leiste für Level, HP, Score und Highscore
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                HudPill(
                    label = "Level",
                    value = gameState.currentLevel.toString(),
                    accentColor = MaterialTheme.colorScheme.secondary
                )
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
                    label = "Highscore",
                    value = displayedHighscore.toString(),
                    accentColor = MaterialTheme.colorScheme.onSurface
                )
            }

            // HP-Balken
            LinearProgressIndicator(
                progress = { hpProgress },
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 2.dp)
                    .height(6.dp),
                color = if (hpProgress <= 0.3f) {
                    MaterialTheme.colorScheme.error
                } else {
                    MaterialTheme.colorScheme.primary
                },
                trackColor = MaterialTheme.colorScheme.surfaceVariant
            )

            // Level- / XP-Balken
            Column(
                modifier = Modifier.padding(top = 4.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "XP ${gameState.currentXp} / ${gameState.xpToNextLevel}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.secondary
                    )
                    Text(
                        text = "Kills: ${gameState.kills} · ${gameState.elapsedSec.roundToInt()}s",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                LinearProgressIndicator(
                    progress = { gameState.xpProgress },
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 2.dp)
                        .height(6.dp),
                    color = MaterialTheme.colorScheme.secondary,
                    trackColor = MaterialTheme.colorScheme.surfaceVariant
                )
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
private fun LevelUpOverlay(
    reachedLevel: Int,
    profile: CharacterProfile,
    onSelectSlot: (EquipmentSlot) -> Unit
) {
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
                modifier = Modifier.padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    text = "Level-Up! Level $reachedLevel",
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.secondary
                )
                Text(
                    text = "Wähle eine der drei Ausrüstungs-Verbesserungen:",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                EquipmentSlot.entries.forEach { slot ->
                    val currentGearLevel = profile.levelFor(slot)
                    val effectDescription = when (slot) {
                        EquipmentSlot.HELM -> "+8 Schaden & schnellerer Angriff"
                        EquipmentSlot.BRUST -> "+20 Max-HP & +2 Schadensreduktion"
                        EquipmentSlot.BEINE -> "+25 Bewegungsgeschwindigkeit"
                    }

                    OutlinedButton(
                        onClick = { onSelectSlot(slot) },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Image(
                                painter = painterResource(slot.drawableRes()),
                                contentDescription = slot.label,
                                modifier = Modifier.size(30.dp)
                            )
                            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(
                                    text = "${slot.label}: Stufe $currentGearLevel → ${currentGearLevel + 1}",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = effectDescription,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.primary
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
private fun GameOverOverlay(
    profile: CharacterProfile,
    gameState: HordeGameState,
    previousHighscore: Int,
    earnedCoins: Int,
    upgradeCostProvider: (EquipmentSlot) -> Int,
    onUpgradeEquipment: (EquipmentSlot) -> Unit,
    onRestartRun: () -> Unit,
    onBackToScanner: () -> Unit,
    feedbackMessage: String?
) {
    val isNewHighscore = gameState.score > previousHighscore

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
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Run beendet",
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.error
                    )

                    if (isNewHighscore) {
                        Surface(
                            shape = MaterialTheme.shapes.small,
                            color = MaterialTheme.colorScheme.primaryContainer
                        ) {
                            Text(
                                text = "Neuer Highscore!",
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
                    RunStat(label = "Run-Score", value = gameState.score.toString())
                    RunStat(label = "Highscore", value = profile.highscore.toString())
                    RunStat(label = "Level", value = profile.level.toString())
                    RunStat(label = "+Coins", value = "+$earnedCoins")
                }

                HorizontalDivider(
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.2f)
                )

                Text(
                    text = "AUSRÜSTUNG MIT COINS VERBESSERN (${profile.coins} C)",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    EquipmentSlot.entries.forEach { slot ->
                        val cost = upgradeCostProvider(slot)
                        OutlinedButton(
                            onClick = { onUpgradeEquipment(slot) },
                            enabled = profile.coins >= cost,
                            modifier = Modifier.weight(1f)
                        ) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                Image(
                                    painter = painterResource(slot.drawableRes()),
                                    contentDescription = slot.label,
                                    modifier = Modifier.size(20.dp)
                                )
                                Text(
                                    text = "${slot.label} Lv.${profile.levelFor(slot)}",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Text(
                                    text = "$cost C",
                                    style = MaterialTheme.typography.labelSmall
                                )
                            }
                        }
                    }
                }

                if (!feedbackMessage.isNullOrBlank()) {
                    Text(
                        text = feedbackMessage,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                }

                Button(
                    onClick = onRestartRun,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(50.dp)
                ) {
                    Text(
                        text = "Erneut spielen",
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
                    Text(text = "Zurück zum NFC-Scanner")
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

private fun calculateEarnedCoins(gameState: HordeGameState): Int {
    return maxOf(5, gameState.kills * 2)
}

@Preview(name = "2D Horde-Arena")
@Composable
private fun GameScreenPreview() {
    NfcHordeshooterTheme(darkTheme = true) {
        val sampleProfile = CharacterProfile(
            characterId = "cyber_ranger_01",
            displayName = "Cyber Ranger 01",
            level = 3,
            highscore = 950,
            coins = 25,
            helmLevel = 1,
            brustLevel = 2,
            beineLevel = 0
        )
        GameScreen(
            profile = sampleProfile,
            upgradeCostProvider = { 10 },
            onSelectLevelUpUpgrade = { _, _ -> sampleProfile },
            onRunEnded = { _, _, _ -> },
            onUpgradeEquipment = { null },
            onBackToScanner = {}
        )
    }
}
