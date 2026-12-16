package com.example.nfc_hordeshooter.game

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.input.pointer.changedToUpIgnoreConsumed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import com.example.nfc_hordeshooter.R
import com.example.nfc_hordeshooter.ui.components.spriteRes
import kotlin.math.PI
import kotlin.math.atan2

/**
 * Normierte Referenzgröße für die kürzere Arenaseite, damit Gameplay, Reichweiten
 * und 2D-Sprites auf Phones und Tablets einheitlich skalieren.
 */
private const val LOGICAL_ARENA_SHORT_SIDE = 600f

/**
 * 2D-Spielfläche für den Horde-Slayer-Prototyp mit skalierbaren 2D-Sprites aus `res/drawable/`
 * und einem dichtebasierten Virtual-Stick / Touch-Drag zur Steuerung.
 */
@Composable
fun HordeArenaCanvas(
    gameState: HordeGameState,
    onArenaSizeChanged: (logicalWidth: Float, logicalHeight: Float) -> Unit,
    onMoveInputChanged: (Vec2) -> Unit,
    modifier: Modifier = Modifier
) {
    val latestOnMoveInput by rememberUpdatedState(onMoveInputChanged)
    val density = LocalDensity.current
    val stickMaxRadiusPx = with(density) { 46.dp.toPx() }
    val stickKnobRadiusPx = with(density) { 12.dp.toPx() }

    val playerPainter = painterResource(gameState.archetype.spriteRes())
    val enemyPainter = painterResource(R.drawable.sprite_enemy)

    var stickOrigin by remember { mutableStateOf<Offset?>(null) }
    var stickCurrent by remember { mutableStateOf<Offset?>(null) }

    val arenaShape = RoundedCornerShape(16.dp)
    val playerAccentColor = Color(gameState.archetype.accentColorArgb)
    val borderColor = MaterialTheme.colorScheme.surfaceVariant

    Box(
        modifier = modifier
            .clip(arenaShape)
            .background(Color(0xFF121820))
            .border(width = 1.5.dp, color = borderColor, shape = arenaShape)
            .onSizeChanged { size ->
                val pxWidth = size.width.toFloat()
                val pxHeight = size.height.toFloat()
                if (pxWidth > 0f && pxHeight > 0f) {
                    val worldScale = minOf(pxWidth, pxHeight) / LOGICAL_ARENA_SHORT_SIDE
                    onArenaSizeChanged(pxWidth / worldScale, pxHeight / worldScale)
                }
            }
            .pointerInput(gameState.isGameOver, gameState.pendingLevelUp, stickMaxRadiusPx) {
                if (gameState.isGameOver || gameState.pendingLevelUp) {
                    stickOrigin = null
                    stickCurrent = null
                    latestOnMoveInput(Vec2.ZERO)
                    return@pointerInput
                }

                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)

                    stickOrigin = down.position
                    stickCurrent = down.position
                    latestOnMoveInput(Vec2.ZERO)

                    var activePointerId = down.id
                    while (true) {
                        val event = awaitPointerEvent()
                        val change = event.changes.firstOrNull { it.id == activePointerId }
                            ?: event.changes.firstOrNull()
                        if (change == null || change.changedToUpIgnoreConsumed() || !change.pressed) {
                            break
                        }
                        activePointerId = change.id
                        change.consume()

                        val origin = stickOrigin ?: change.position
                        stickCurrent = change.position
                        val delta = Vec2(
                            x = (change.position.x - origin.x) / stickMaxRadiusPx,
                            y = (change.position.y - origin.y) / stickMaxRadiusPx
                        ).clampedToUnit()
                        latestOnMoveInput(delta)
                    }

                    stickOrigin = null
                    stickCurrent = null
                    latestOnMoveInput(Vec2.ZERO)
                }
            }
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val worldScale = if (size.width > 0f && size.height > 0f) {
                minOf(size.width, size.height) / LOGICAL_ARENA_SHORT_SIDE
            } else {
                1f
            }

            scale(scale = worldScale, pivot = Offset.Zero) {
                val logicalWidth = size.width / worldScale
                val logicalHeight = size.height / worldScale
                drawArenaGrid(logicalWidth = logicalWidth, logicalHeight = logicalHeight)

                if (gameState.arenaWidth > 0f && gameState.arenaHeight > 0f) {
                    drawAttackAuraAndPulse(
                        player = gameState.player,
                        pulse = gameState.attackPulse,
                        accentColor = playerAccentColor
                    )

                    gameState.enemies.forEach { enemy ->
                        drawEnemySprite(enemy = enemy, painter = enemyPainter)
                    }

                    drawPlayerSprite(
                        player = gameState.player,
                        painter = playerPainter
                    )
                }
            }

            val origin = stickOrigin
            val current = stickCurrent
            if (!gameState.isGameOver && !gameState.pendingLevelUp && origin != null && current != null) {
                drawVirtualStick(
                    origin = origin,
                    current = current,
                    maxRadiusPx = stickMaxRadiusPx,
                    knobRadiusPx = stickKnobRadiusPx,
                    accentColor = playerAccentColor
                )
            }
        }
    }
}

private fun DrawScope.drawArenaGrid(logicalWidth: Float, logicalHeight: Float) {
    val step = 60f
    val gridColor = Color(0xFF1D2733)

    var x = step
    while (x < logicalWidth) {
        drawLine(
            color = gridColor,
            start = Offset(x, 0f),
            end = Offset(x, logicalHeight),
            strokeWidth = 1f
        )
        x += step
    }

    var y = step
    while (y < logicalHeight) {
        drawLine(
            color = gridColor,
            start = Offset(0f, y),
            end = Offset(logicalWidth, y),
            strokeWidth = 1f
        )
        y += step
    }
}

private fun DrawScope.drawAttackAuraAndPulse(
    player: PlayerEntity,
    pulse: AttackPulseEffect?,
    accentColor: Color
) {
    val playerCenter = Offset(player.position.x, player.position.y)

    drawCircle(
        color = accentColor.copy(alpha = 0.2f),
        radius = player.attackRadius,
        center = playerCenter,
        style = Stroke(width = 2f)
    )

    if (pulse != null) {
        val progress = pulse.progress
        val pulseRadius = player.radius + (pulse.radius - player.radius) * progress
        val alpha = (1f - progress) * 0.55f
        drawCircle(
            color = accentColor.copy(alpha = alpha),
            radius = pulseRadius,
            center = Offset(pulse.position.x, pulse.position.y),
            style = Stroke(width = 4.5f)
        )
    }
}

private fun DrawScope.drawPlayerSprite(player: PlayerEntity, painter: Painter) {
    val spriteSize = player.radius * 2.25f
    val halfSize = spriteSize / 2f
    val center = Offset(player.position.x, player.position.y)
    val facingDegrees = (atan2(player.facing.y, player.facing.x) * (180f / PI.toFloat())) + 90f
    val hitTint = if (player.invulnerabilityTimerSec > 0f) {
        ColorFilter.tint(Color(0xFFFFB74D), BlendMode.SrcAtop)
    } else {
        null
    }

    rotate(degrees = facingDegrees, pivot = center) {
        translate(left = center.x - halfSize, top = center.y - halfSize) {
            with(painter) {
                draw(
                    size = Size(spriteSize, spriteSize),
                    colorFilter = hitTint
                )
            }
        }
    }
}

private fun DrawScope.drawEnemySprite(enemy: EnemyEntity, painter: Painter) {
    val spriteSize = enemy.radius * 2.3f
    val halfSize = spriteSize / 2f
    val topLeft = Offset(
        x = enemy.position.x - halfSize,
        y = enemy.position.y - halfSize
    )

    translate(left = topLeft.x, top = topLeft.y) {
        with(painter) {
            draw(size = Size(spriteSize, spriteSize))
        }
    }

    if (enemy.hp < enemy.maxHp && enemy.maxHp > 0) {
        val barWidth = enemy.radius * 2f
        val barHeight = 4.5f
        val barLeft = enemy.position.x - enemy.radius
        val barTop = enemy.position.y - halfSize - 8f
        val ratio = (enemy.hp.toFloat() / enemy.maxHp.toFloat()).coerceIn(0f, 1f)

        drawRect(
            color = Color.Black.copy(alpha = 0.65f),
            topLeft = Offset(barLeft, barTop),
            size = Size(barWidth, barHeight)
        )
        drawRect(
            color = Color(0xFFFF8A80),
            topLeft = Offset(barLeft, barTop),
            size = Size(barWidth * ratio, barHeight)
        )
    }
}

private fun DrawScope.drawVirtualStick(
    origin: Offset,
    current: Offset,
    maxRadiusPx: Float,
    knobRadiusPx: Float,
    accentColor: Color
) {
    drawCircle(
        color = accentColor.copy(alpha = 0.22f),
        radius = maxRadiusPx,
        center = origin,
        style = Stroke(width = 3f)
    )

    val delta = Vec2(current.x - origin.x, current.y - origin.y)
    val clamped = if (delta.length() > maxRadiusPx) {
        delta.normalized() * maxRadiusPx
    } else {
        delta
    }

    drawCircle(
        color = accentColor.copy(alpha = 0.55f),
        radius = knobRadiusPx,
        center = Offset(origin.x + clamped.x, origin.y + clamped.y)
    )
}
