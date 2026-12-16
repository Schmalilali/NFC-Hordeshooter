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
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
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
import com.example.nfc_hordeshooter.data.CharacterArchetype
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
    val standardEnemyPainter = painterResource(R.drawable.sprite_enemy)
    val bruteEnemyPainter = painterResource(R.drawable.sprite_enemy_brute)
    val dasherEnemyPainter = painterResource(R.drawable.sprite_enemy_dasher)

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
            .pointerInput(gameState.isGameOver, stickMaxRadiusPx) {
                if (gameState.isGameOver) {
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
                    drawCharacterRangeIndicator(
                        archetype = gameState.archetype,
                        player = gameState.player,
                        accentColor = playerAccentColor
                    )

                    gameState.attackEffect?.let { effect ->
                        drawAttackEffect(effect = effect, accentColor = playerAccentColor)
                    }

                    // Dash-Telegraph-Linien unter den Sprites zeichnen
                    gameState.enemies.forEach { enemy ->
                        if (enemy.type == EnemyType.DASHER) {
                            drawDasherEffects(enemy)
                        }
                    }

                    gameState.enemies.forEach { enemy ->
                        val painter = when (enemy.type) {
                            EnemyType.STANDARD -> standardEnemyPainter
                            EnemyType.BRUTE -> bruteEnemyPainter
                            EnemyType.DASHER -> dasherEnemyPainter
                        }
                        drawEnemySprite(enemy = enemy, painter = painter)
                    }

                    gameState.projectiles.forEach { projectile ->
                        drawArrowProjectile(projectile = projectile, accentColor = playerAccentColor)
                    }

                    drawPlayerSprite(
                        player = gameState.player,
                        painter = playerPainter
                    )
                }
            }

            val origin = stickOrigin
            val current = stickCurrent
            if (!gameState.isGameOver && origin != null && current != null) {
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

private fun DrawScope.drawCharacterRangeIndicator(
    archetype: CharacterArchetype,
    player: PlayerEntity,
    accentColor: Color
) {
    val center = Offset(player.position.x, player.position.y)
    val radius = player.attackRadius

    when (archetype) {
        CharacterArchetype.IRON_VANGUARD -> {
            // Zeigt den kleineren 180°-Halbkreis-Schlagbereich in Laufrichtung
            val facingAngleDeg = atan2(player.facing.y, player.facing.x) * (180f / PI.toFloat())
            val arcTopLeft = Offset(center.x - radius, center.y - radius)
            val arcSize = Size(radius * 2f, radius * 2f)

            drawArc(
                color = accentColor.copy(alpha = 0.08f),
                startAngle = facingAngleDeg - 90f,
                sweepAngle = 180f,
                useCenter = true,
                topLeft = arcTopLeft,
                size = arcSize
            )
            drawArc(
                color = accentColor.copy(alpha = 0.28f),
                startAngle = facingAngleDeg - 90f,
                sweepAngle = 180f,
                useCenter = true,
                topLeft = arcTopLeft,
                size = arcSize,
                style = Stroke(width = 2f)
            )
        }

        CharacterArchetype.CYBER_RANGER -> {
            // Dezent dargestellte Pfeil-Reichweite + Blickrichtungs-Fächer
            drawCircle(
                color = accentColor.copy(alpha = 0.14f),
                radius = radius,
                center = center,
                style = Stroke(
                    width = 1.5f,
                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 10f), 0f)
                )
            )
            val aimDir = player.facing.normalized()
            val aimEnd = Offset(center.x + aimDir.x * (radius * 0.55f), center.y + aimDir.y * (radius * 0.55f))
            drawLine(
                color = accentColor.copy(alpha = 0.25f),
                start = center,
                end = aimEnd,
                strokeWidth = 2f,
                cap = StrokeCap.Round
            )
        }

        CharacterArchetype.VOLT_STRIKER -> {
            // Voller Trefferkreis für das Auto-Targeting auf den nächsten Gegner
            drawCircle(
                color = accentColor.copy(alpha = 0.22f),
                radius = radius,
                center = center,
                style = Stroke(width = 2f)
            )
        }
    }
}

private fun DrawScope.drawAttackEffect(effect: AttackEffect, accentColor: Color) {
    val alpha = (1f - effect.progress).coerceIn(0f, 1f)

    when (effect) {
        is AttackEffect.HalfCircleSwing -> {
            val facingAngleDeg = atan2(effect.direction.y, effect.direction.x) * (180f / PI.toFloat())
            val arcTopLeft = Offset(effect.origin.x - effect.radius, effect.origin.y - effect.radius)
            val arcSize = Size(effect.radius * 2f, effect.radius * 2f)

            drawArc(
                color = accentColor.copy(alpha = alpha * 0.38f),
                startAngle = facingAngleDeg - 90f,
                sweepAngle = 180f,
                useCenter = true,
                topLeft = arcTopLeft,
                size = arcSize
            )
            drawArc(
                color = Color(0xFFFFF8E1).copy(alpha = alpha * 0.85f),
                startAngle = facingAngleDeg - 90f,
                sweepAngle = 180f,
                useCenter = false,
                topLeft = arcTopLeft,
                size = arcSize,
                style = Stroke(width = 7f, cap = StrokeCap.Round)
            )
        }

        is AttackEffect.StraightLinePunch -> {
            val start = Offset(effect.start.x, effect.start.y)
            val end = Offset(effect.end.x, effect.end.y)

            // Breite Energie-Stoßbahn innerhalb des Trefferkreises
            drawLine(
                color = accentColor.copy(alpha = alpha * 0.45f),
                start = start,
                end = end,
                strokeWidth = effect.halfWidth * 2f,
                cap = StrokeCap.Round
            )
            drawLine(
                color = Color(0xFFF3E5F5).copy(alpha = alpha * 0.9f),
                start = start,
                end = end,
                strokeWidth = effect.halfWidth * 0.65f,
                cap = StrokeCap.Round
            )
        }
    }
}

private fun DrawScope.drawArrowProjectile(projectile: ProjectileEntity, accentColor: Color) {
    val dir = projectile.velocity.normalized()
    val angleDeg = (atan2(dir.y, dir.x) * (180f / PI.toFloat())) + 90f
    val center = Offset(projectile.position.x, projectile.position.y)

    rotate(degrees = angleDeg, pivot = center) {
        // Pfeilschaft
        drawLine(
            color = accentColor,
            start = Offset(center.x, center.y + 11f),
            end = Offset(center.x, center.y - 10f),
            strokeWidth = 3.5f,
            cap = StrokeCap.Round
        )
        // Pfeilspitze
        val tipPath = Path().apply {
            moveTo(center.x, center.y - 15f)
            lineTo(center.x - 6f, center.y - 4f)
            lineTo(center.x + 6f, center.y - 4f)
            close()
        }
        drawPath(path = tipPath, color = Color(0xFFE0F7FA))
    }
}

private fun DrawScope.drawDasherEffects(enemy: EnemyEntity) {
    val start = Offset(enemy.position.x, enemy.position.y)

    when (enemy.dashPhase) {
        DashPhase.TELEGRAPHING -> {
            val end = Offset(
                x = enemy.position.x + enemy.dashDirection.x * HordeGameEngine.DASHER_DASH_DISTANCE,
                y = enemy.position.y + enemy.dashDirection.y * HordeGameEngine.DASHER_DASH_DISTANCE
            )
            drawLine(
                color = Color(0xFFFFAB00).copy(alpha = 0.7f),
                start = start,
                end = end,
                strokeWidth = 4f,
                cap = StrokeCap.Round,
                pathEffect = PathEffect.dashPathEffect(floatArrayOf(12f, 10f), 0f)
            )
            drawCircle(
                color = Color(0xFFFF6D00).copy(alpha = 0.45f),
                radius = enemy.radius * 1.45f,
                center = start,
                style = Stroke(width = 3f)
            )
        }

        DashPhase.DASHING -> {
            val trailEnd = Offset(
                x = enemy.position.x - enemy.dashDirection.x * (enemy.radius * 3.2f),
                y = enemy.position.y - enemy.dashDirection.y * (enemy.radius * 3.2f)
            )
            drawLine(
                color = Color(0xFFFFD54F).copy(alpha = 0.6f),
                start = start,
                end = trailEnd,
                strokeWidth = enemy.radius * 1.1f,
                cap = StrokeCap.Round
            )
        }

        DashPhase.CHASING -> Unit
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
    val center = Offset(enemy.position.x, enemy.position.y)
    val topLeft = Offset(
        x = center.x - halfSize,
        y = center.y - halfSize
    )

    if (enemy.type == EnemyType.DASHER) {
        val facingDegrees = (atan2(enemy.facing.y, enemy.facing.x) * (180f / PI.toFloat())) + 90f
        val dashTint = if (enemy.dashPhase == DashPhase.DASHING) {
            ColorFilter.tint(Color(0xFFFFF59D), BlendMode.SrcAtop)
        } else {
            null
        }
        rotate(degrees = facingDegrees, pivot = center) {
            translate(left = topLeft.x, top = topLeft.y) {
                with(painter) {
                    draw(
                        size = Size(spriteSize, spriteSize),
                        colorFilter = dashTint
                    )
                }
            }
        }
    } else {
        translate(left = topLeft.x, top = topLeft.y) {
            with(painter) {
                draw(size = Size(spriteSize, spriteSize))
            }
        }
    }

    if (enemy.hp < enemy.maxHp && enemy.maxHp > 0) {
        val barWidth = enemy.radius * 2f
        val barHeight = 4.5f
        val barLeft = enemy.position.x - enemy.radius
        val barTop = enemy.position.y - halfSize - 8f
        val ratio = (enemy.hp.toFloat() / enemy.maxHp.toFloat()).coerceIn(0f, 1f)
        val hpFillColor = when (enemy.type) {
            EnemyType.BRUTE -> Color(0xFFCE93D8)
            EnemyType.DASHER -> Color(0xFFFFCA28)
            EnemyType.STANDARD -> Color(0xFFFF8A80)
        }

        drawRect(
            color = Color.Black.copy(alpha = 0.65f),
            topLeft = Offset(barLeft, barTop),
            size = Size(barWidth, barHeight)
        )
        drawRect(
            color = hpFillColor,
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
