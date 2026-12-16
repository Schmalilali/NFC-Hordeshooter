package com.example.nfc_hordeshooter.game

import com.example.nfc_hordeshooter.data.CharacterArchetype
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

/**
 * Einfacher 2D-Vektor für Positionen, Richtungen und Geschwindigkeiten in der Arena.
 */
data class Vec2(val x: Float, val y: Float) {
    operator fun plus(other: Vec2): Vec2 = Vec2(x + other.x, y + other.y)

    operator fun minus(other: Vec2): Vec2 = Vec2(x - other.x, y - other.y)

    operator fun times(scalar: Float): Vec2 = Vec2(x * scalar, y * scalar)

    fun dot(other: Vec2): Float = x * other.x + y * other.y

    fun length(): Float = hypot(x, y)

    fun distanceTo(other: Vec2): Float = (this - other).length()

    fun normalized(): Vec2 {
        val len = length()
        return if (len > 1e-4f) Vec2(x / len, y / len) else ZERO
    }

    fun rotated(radians: Float): Vec2 {
        val c = cos(radians)
        val s = sin(radians)
        return Vec2(
            x = x * c - y * s,
            y = x * s + y * c
        )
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
 * Rüstungsslots für das temporäre In-Round-Leveling (wird am Run-Ende zurückgesetzt).
 */
enum class RunArmorSlot(val label: String) {
    HELMET("Helmet"),
    CHESTPLATE("Chestplate"),
    LEGWARE("Legware")
}

/**
 * Pfeil-/Projektil-Entität des Cyber Rangers.
 */
data class ProjectileEntity(
    val id: Long,
    val position: Vec2,
    val velocity: Vec2,
    val radius: Float = 7f,
    val damage: Int,
    val remainingRange: Float
)

/**
 * Die drei Gegnertypen in der Arena.
 */
enum class EnemyType {
    /** Ausgewogener Standard-Verfolger. */
    STANDARD,

    /** Langsamer, schwer gepanzerter Gegner mit deutlich mehr HP. */
    BRUTE,

    /** Schneller Gegner mit einem Dash, dessen Reichweite größer als die Ranger-AoE ist. */
    DASHER
}

/**
 * Zustandsautomat für den Dash-Angriff des [EnemyType.DASHER].
 */
enum class DashPhase {
    CHASING,
    TELEGRAPHING,
    DASHING
}

/**
 * Gegner-Entität in der 2D-Arena.
 */
data class EnemyEntity(
    val id: Long,
    val type: EnemyType = EnemyType.STANDARD,
    val position: Vec2,
    val facing: Vec2 = Vec2(0f, -1f),
    val radius: Float = 20f,
    val hp: Int = 45,
    val maxHp: Int = 45,
    val moveSpeed: Float = 135f,
    val contactDamage: Int = 15,
    val scoreValue: Int = 25,
    val xpValue: Int = 10,
    val dashPhase: DashPhase = DashPhase.CHASING,
    val dashTimerSec: Float = 0f,
    val dashCooldownSec: Float = 0f,
    val dashDirection: Vec2 = Vec2.ZERO
)

/**
 * Visuelle Effekte der charakterspezifischen Nah-/Linienangriffe.
 */
sealed interface AttackEffect {
    val remainingSec: Float
    val durationSec: Float

    val progress: Float
        get() = if (durationSec > 0f) 1f - (remainingSec / durationSec).coerceIn(0f, 1f) else 1f

    fun ticked(deltaSec: Float): AttackEffect?

    /** Halbkreis-Hieb des Iron Vanguard in Laufrichtung. */
    data class HalfCircleSwing(
        val origin: Vec2,
        val direction: Vec2,
        val radius: Float,
        override val remainingSec: Float,
        override val durationSec: Float
    ) : AttackEffect {
        override fun ticked(deltaSec: Float): AttackEffect? {
            val next = remainingSec - deltaSec
            return if (next > 0f) copy(remainingSec = next) else null
        }
    }

    /** Breiter, gerader Energie-Stoß des Volt Strikers auf den nächsten Gegner. */
    data class StraightLinePunch(
        val start: Vec2,
        val end: Vec2,
        val halfWidth: Float,
        override val remainingSec: Float,
        override val durationSec: Float
    ) : AttackEffect {
        override fun ticked(deltaSec: Float): AttackEffect? {
            val next = remainingSec - deltaSec
            return if (next > 0f) copy(remainingSec = next) else null
        }
    }
}

/**
 * Gesamtzustand eines laufenden oder beendeten Roguelike-Runs.
 */
data class HordeGameState(
    val arenaWidth: Float,
    val arenaHeight: Float,
    val archetype: CharacterArchetype = CharacterArchetype.CYBER_RANGER,
    val player: PlayerEntity,
    val enemies: List<EnemyEntity> = emptyList(),
    val projectiles: List<ProjectileEntity> = emptyList(),
    val attackEffect: AttackEffect? = null,
    val score: Int = 0,
    val kills: Int = 0,
    val level: Int = 1,
    val xp: Int = 0,
    val xpToNextLevel: Int = 30,
    val pendingLevelUp: Boolean = false,
    val helmLevel: Int = 0,
    val chestplateLevel: Int = 0,
    val legwareLevel: Int = 0,
    val elapsedSec: Float = 0f,
    val spawnTimerSec: Float = 0.6f,
    val nextEnemyId: Long = 1L,
    val nextProjectileId: Long = 1L,
    val isGameOver: Boolean = false
) {
    val xpProgress: Float
        get() = if (xpToNextLevel > 0) (xp.toFloat() / xpToNextLevel.toFloat()).coerceIn(0f, 1f) else 0f

    fun armorLevel(slot: RunArmorSlot): Int = when (slot) {
        RunArmorSlot.HELMET -> helmLevel
        RunArmorSlot.CHESTPLATE -> chestplateLevel
        RunArmorSlot.LEGWARE -> legwareLevel
    }
}
