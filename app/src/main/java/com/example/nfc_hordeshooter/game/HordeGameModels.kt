package com.example.nfc_hordeshooter.game

import com.example.nfc_hordeshooter.data.CharacterArchetype
import kotlin.math.hypot

/**
 * Einfacher 2D-Vektor für Positionen, Richtungen und Geschwindigkeiten in der Arena.
 */
data class Vec2(val x: Float, val y: Float) {
    operator fun plus(other: Vec2): Vec2 = Vec2(x + other.x, y + other.y)

    operator fun minus(other: Vec2): Vec2 = Vec2(x - other.x, y - other.y)

    operator fun times(scalar: Float): Vec2 = Vec2(x * scalar, y * scalar)

    fun length(): Float = hypot(x, y)

    fun distanceTo(other: Vec2): Float = (this - other).length()

    fun normalized(): Vec2 {
        val len = length()
        return if (len > 1e-4f) Vec2(x / len, y / len) else ZERO
    }

    /**
     * Begrenzt die Vektorlänge auf maximal `1f` (ideal für Touch-Drag / Virtual-Stick-Input).
     */
    fun clampedToUnit(): Vec2 {
        val len = length()
        return if (len > 1f) Vec2(x / len, y / len) else this
    }

    companion object {
        val ZERO = Vec2(0f, 0f)
    }
}

/**
 * Zustand des Spielers innerhalb der 2D-Arena.
 */
data class PlayerEntity(
    val position: Vec2,
    val facing: Vec2 = Vec2(0f, -1f),
    val radius: Float = 26f,
    val hp: Int,
    val maxHp: Int,
    val damageReduction: Int = 0,
    val moveSpeed: Float,
    val attackRadius: Float,
    val attackDamage: Int,
    val attackCooldownSec: Float,
    val attackTimerSec: Float = 0f,
    val invulnerabilityTimerSec: Float = 0f
)

/**
 * Einheitlicher Gegnertyp, der regelmäßig am Rand spawnt und sich auf den Spieler zubewegt.
 */
data class EnemyEntity(
    val id: Long,
    val position: Vec2,
    val radius: Float = 20f,
    val hp: Int = 45,
    val maxHp: Int = 45,
    val moveSpeed: Float = 135f,
    val contactDamage: Int = 15
)

/**
 * Kurzer visueller Impulsring beim Auslösen des automatischen Nahbereichsangriffs.
 */
data class AttackPulseEffect(
    val position: Vec2,
    val radius: Float,
    val remainingSec: Float,
    val durationSec: Float
) {
    val progress: Float
        get() = if (durationSec > 0f) 1f - (remainingSec / durationSec).coerceIn(0f, 1f) else 1f
}

/**
 * Gesamtzustand eines laufenden oder beendeten Horde-Slayer-Runs.
 */
data class HordeGameState(
    val arenaWidth: Float,
    val arenaHeight: Float,
    val archetype: CharacterArchetype = CharacterArchetype.CYBER_RANGER,
    val player: PlayerEntity,
    val enemies: List<EnemyEntity> = emptyList(),
    val attackPulse: AttackPulseEffect? = null,
    val score: Int = 0,
    val kills: Int = 0,
    val currentLevel: Int = 1,
    val currentXp: Int = 0,
    val xpToNextLevel: Int = 30,
    val pendingLevelUp: Boolean = false,
    val elapsedSec: Float = 0f,
    val spawnTimerSec: Float = 0.6f,
    val nextEnemyId: Long = 1L,
    val isGameOver: Boolean = false
) {
    val xpProgress: Float
        get() = if (xpToNextLevel > 0) (currentXp.toFloat() / xpToNextLevel.toFloat()).coerceIn(0f, 1f) else 0f
}
