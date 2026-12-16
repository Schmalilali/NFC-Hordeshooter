package com.example.nfc_hordeshooter.game

import com.example.nfc_hordeshooter.data.CharacterProfile
import kotlin.random.Random

/**
 * Reine Kotlin-Simulationslogik für den 2D-Horde-Slayer-Prototyp.
 *
 * Verantwortlich für:
 * - Direkte Ableitung der Spielerwerte aus `helmLevel`, `brustLevel` und `beineLevel`
 * - Spielerbewegung (begrenzt auf die Arena)
 * - Regelmäßiges Spawnen des Gegnertyps am Arenarand & Gegnerverfolgung
 * - Automatischen Nahbereichsangriff & XP-/Level-Fortschritt pro Kill
 * - Pausieren beim Level-Up zur Auswahl von Helm, Brust oder Beine
 * - Kontaktschaden mit Schadensreduktion & Game-Over-Erkennung
 */
class HordeGameEngine(
    private val random: Random = Random.Default
) {
    private data class PlayerCombatStats(
        val maxHp: Int,
        val damageReduction: Int,
        val moveSpeed: Float,
        val attackDamage: Int,
        val attackCooldownSec: Float
    )

    /**
     * Erstellt den Startzustand eines neuen Runs auf Basis der Werte aus [profile].
     */
    fun createInitialState(
        profile: CharacterProfile,
        arenaWidth: Float,
        arenaHeight: Float
    ): HordeGameState {
        val safeWidth = arenaWidth.coerceAtLeast(0f)
        val safeHeight = arenaHeight.coerceAtLeast(0f)
        val stats = computePlayerStats(profile)
        val startLevel = profile.level.coerceAtLeast(CharacterProfile.INITIAL_LEVEL)

        val player = PlayerEntity(
            position = Vec2(safeWidth / 2f, safeHeight / 2f),
            hp = stats.maxHp,
            maxHp = stats.maxHp,
            damageReduction = stats.damageReduction,
            moveSpeed = stats.moveSpeed,
            attackRadius = profile.archetype.attackRadius,
            attackDamage = stats.attackDamage,
            attackCooldownSec = stats.attackCooldownSec
        )

        return HordeGameState(
            arenaWidth = safeWidth,
            arenaHeight = safeHeight,
            archetype = profile.archetype,
            player = player,
            currentLevel = startLevel,
            currentXp = 0,
            xpToNextLevel = xpRequiredForLevel(startLevel),
            spawnTimerSec = INITIAL_SPAWN_DELAY_SEC
        )
    }

    /**
     * Überträgt aktualisierte Ausrüstungsstufen aus [updatedProfile] sofort auf den laufenden Run.
     * Erhöht sich dadurch `maxHp` (Brust-Upgrade), erhält der Spieler die zusätzlichen HP direkt dazu.
     */
    fun applyProfileUpgrade(
        state: HordeGameState,
        updatedProfile: CharacterProfile,
        clearPendingLevelUp: Boolean = true
    ): HordeGameState {
        val stats = computePlayerStats(updatedProfile)
        val hpGain = (stats.maxHp - state.player.maxHp).coerceAtLeast(0)
        val newHp = (state.player.hp + hpGain).coerceIn(0, stats.maxHp)

        val updatedPlayer = state.player.copy(
            hp = newHp,
            maxHp = stats.maxHp,
            damageReduction = stats.damageReduction,
            moveSpeed = stats.moveSpeed,
            attackDamage = stats.attackDamage,
            attackCooldownSec = stats.attackCooldownSec,
            attackTimerSec = state.player.attackTimerSec.coerceAtMost(stats.attackCooldownSec)
        )

        val nextLevel = maxOf(state.currentLevel, updatedProfile.level)
        return state.copy(
            player = updatedPlayer,
            currentLevel = nextLevel,
            xpToNextLevel = xpRequiredForLevel(nextLevel),
            pendingLevelUp = if (clearPendingLevelUp) false else state.pendingLevelUp
        )
    }

    /**
     * Passt die Arenagröße an (z. B. nach erstem Layout-Messdurchlauf oder Rotation).
     */
    fun resizeArena(state: HordeGameState, newWidth: Float, newHeight: Float): HordeGameState {
        val safeWidth = newWidth.coerceAtLeast(0f)
        val safeHeight = newHeight.coerceAtLeast(0f)
        if (safeWidth <= 0f || safeHeight <= 0f) return state

        val wasUninitialized = state.arenaWidth <= 0f || state.arenaHeight <= 0f
        val newPlayerPos = if (wasUninitialized) {
            Vec2(safeWidth / 2f, safeHeight / 2f)
        } else {
            clampPosition(state.player.position, state.player.radius, safeWidth, safeHeight)
        }

        return state.copy(
            arenaWidth = safeWidth,
            arenaHeight = safeHeight,
            player = state.player.copy(position = newPlayerPos)
        )
    }

    /**
     * Führt genau einen Simulationsschritt über [deltaSec] Sekunden aus.
     * Während `isGameOver` oder `pendingLevelUp` pausiert die Simulation.
     */
    fun step(
        state: HordeGameState,
        deltaSec: Float,
        moveInput: Vec2
    ): HordeGameState {
        if (state.isGameOver || state.pendingLevelUp || state.arenaWidth <= 0f || state.arenaHeight <= 0f) {
            return state
        }

        val dt = deltaSec.coerceIn(0f, MAX_DELTA_SEC)
        if (dt <= 0f) return state

        val newElapsed = state.elapsedSec + dt

        // 1. Spielerbewegung anhand des normierten Touch-/Stick-Inputs
        val clampedInput = moveInput.clampedToUnit()
        val movedPlayerPos = clampPosition(
            pos = state.player.position + clampedInput * (state.player.moveSpeed * dt),
            radius = state.player.radius,
            width = state.arenaWidth,
            height = state.arenaHeight
        )
        val newFacing = if (clampedInput.length() > 0.1f) clampedInput.normalized() else state.player.facing

        var updatedPlayer = state.player.copy(
            position = movedPlayerPos,
            facing = newFacing,
            attackTimerSec = (state.player.attackTimerSec - dt).coerceAtLeast(0f),
            invulnerabilityTimerSec = (state.player.invulnerabilityTimerSec - dt).coerceAtLeast(0f)
        )

        // 2. Gegnerbewegung Richtung Spieler
        val movedEnemies = state.enemies.map { enemy ->
            val direction = (updatedPlayer.position - enemy.position).normalized()
            val nextPos = enemy.position + direction * (enemy.moveSpeed * dt)
            enemy.copy(position = nextPos)
        }.toMutableList()

        // 3. Regelmäßiges Spawnen neuer Gegner am Arenarand
        var nextSpawnTimer = state.spawnTimerSec - dt
        var nextEnemyId = state.nextEnemyId
        if (nextSpawnTimer <= 0f) {
            if (movedEnemies.size < MAX_ACTIVE_ENEMIES) {
                movedEnemies.add(
                    spawnEdgeEnemy(
                        id = nextEnemyId,
                        arenaWidth = state.arenaWidth,
                        arenaHeight = state.arenaHeight,
                        elapsedSec = newElapsed
                    )
                )
                nextEnemyId += 1L
            }
            nextSpawnTimer = currentSpawnInterval(newElapsed)
        }

        // 4. Visuellen Angriffspuls herunterzählen
        var nextPulse = state.attackPulse
            ?.let { pulse ->
                val remaining = pulse.remainingSec - dt
                if (remaining > 0f) pulse.copy(remainingSec = remaining) else null
            }

        // 5. Automatischer Nahbereichsangriff gegen Gegner im Radius
        var killsThisStep = 0
        val survivingEnemies = if (updatedPlayer.attackTimerSec <= 0f) {
            val enemiesInRange = movedEnemies.any { enemy ->
                updatedPlayer.position.distanceTo(enemy.position) <=
                    updatedPlayer.attackRadius + enemy.radius
            }

            if (enemiesInRange) {
                updatedPlayer = updatedPlayer.copy(attackTimerSec = updatedPlayer.attackCooldownSec)
                nextPulse = AttackPulseEffect(
                    position = updatedPlayer.position,
                    radius = updatedPlayer.attackRadius,
                    remainingSec = ATTACK_PULSE_DURATION_SEC,
                    durationSec = ATTACK_PULSE_DURATION_SEC
                )

                movedEnemies.mapNotNull { enemy ->
                    val inRange = updatedPlayer.position.distanceTo(enemy.position) <=
                        updatedPlayer.attackRadius + enemy.radius
                    if (!inRange) {
                        enemy
                    } else {
                        val remainingHp = enemy.hp - updatedPlayer.attackDamage
                        if (remainingHp <= 0) {
                            killsThisStep += 1
                            null
                        } else {
                            enemy.copy(hp = remainingHp)
                        }
                    }
                }
            } else {
                movedEnemies
            }
        } else {
            movedEnemies
        }

        // 6. Kontaktschaden durch Gegner prüfen (abzüglich Brust-Schadensreduktion)
        if (updatedPlayer.invulnerabilityTimerSec <= 0f) {
            val collidingEnemy = survivingEnemies.firstOrNull { enemy ->
                updatedPlayer.position.distanceTo(enemy.position) <
                    updatedPlayer.radius + enemy.radius
            }
            if (collidingEnemy != null) {
                val effectiveDamage =
                    (collidingEnemy.contactDamage - updatedPlayer.damageReduction).coerceAtLeast(1)
                val remainingHp = (updatedPlayer.hp - effectiveDamage).coerceAtLeast(0)
                updatedPlayer = updatedPlayer.copy(
                    hp = remainingHp,
                    invulnerabilityTimerSec = INVULNERABILITY_DURATION_SEC
                )
            }
        }

        // 7. XP und Level-Up durch besiegte Gegner berechnen
        val isGameOver = updatedPlayer.hp <= 0
        var nextLevel = state.currentLevel
        var nextXp = state.currentXp + killsThisStep * XP_PER_KILL
        var nextXpTarget = state.xpToNextLevel
        var pendingLevelUp = state.pendingLevelUp

        if (!isGameOver && nextXp >= nextXpTarget) {
            nextXp -= nextXpTarget
            nextLevel += 1
            nextXpTarget = xpRequiredForLevel(nextLevel)
            pendingLevelUp = true
        }

        return state.copy(
            player = updatedPlayer,
            enemies = survivingEnemies,
            attackPulse = nextPulse,
            score = state.score + killsThisStep * SCORE_PER_KILL,
            kills = state.kills + killsThisStep,
            currentLevel = nextLevel,
            currentXp = nextXp,
            xpToNextLevel = nextXpTarget,
            pendingLevelUp = pendingLevelUp,
            elapsedSec = newElapsed,
            spawnTimerSec = nextSpawnTimer,
            nextEnemyId = nextEnemyId,
            isGameOver = isGameOver
        )
    }

    private fun computePlayerStats(profile: CharacterProfile): PlayerCombatStats {
        val archetype = profile.archetype
        return PlayerCombatStats(
            maxHp = archetype.baseHp + profile.brustLevel * BRUST_HP_PER_LEVEL,
            damageReduction = (profile.brustLevel * BRUST_ARMOR_PER_LEVEL).coerceAtMost(MAX_DAMAGE_REDUCTION),
            moveSpeed = archetype.baseSpeed + profile.beineLevel * BEINE_SPEED_PER_LEVEL,
            attackDamage = archetype.baseDamage + profile.helmLevel * HELM_DAMAGE_PER_LEVEL,
            attackCooldownSec = (archetype.baseAttackCooldownSec - profile.helmLevel * HELM_COOLDOWN_REDUCTION_SEC)
                .coerceAtLeast(MIN_ATTACK_COOLDOWN_SEC)
        )
    }

    internal fun xpRequiredForLevel(level: Int): Int {
        return BASE_XP_TO_LEVEL + (level.coerceAtLeast(1) - 1) * XP_STEP_PER_LEVEL
    }

    private fun spawnEdgeEnemy(
        id: Long,
        arenaWidth: Float,
        arenaHeight: Float,
        elapsedSec: Float
    ): EnemyEntity {
        val margin = ENEMY_RADIUS + 8f
        val spawnPos = when (random.nextInt(4)) {
            0 -> Vec2(randomCoordinate(arenaWidth), margin) // Oben
            1 -> Vec2(randomCoordinate(arenaWidth), (arenaHeight - margin).coerceAtLeast(margin)) // Unten
            2 -> Vec2(margin, randomCoordinate(arenaHeight)) // Links
            else -> Vec2((arenaWidth - margin).coerceAtLeast(margin), randomCoordinate(arenaHeight)) // Rechts
        }

        val speedBonus = (elapsedSec * 1.2f).coerceAtMost(55f)
        return EnemyEntity(
            id = id,
            position = spawnPos,
            radius = ENEMY_RADIUS,
            hp = ENEMY_HP,
            maxHp = ENEMY_HP,
            moveSpeed = ENEMY_BASE_SPEED + speedBonus,
            contactDamage = ENEMY_CONTACT_DAMAGE
        )
    }

    private fun currentSpawnInterval(elapsedSec: Float): Float {
        val reduction = elapsedSec * 0.015f
        return (BASE_SPAWN_INTERVAL_SEC - reduction).coerceAtLeast(MIN_SPAWN_INTERVAL_SEC)
    }

    private fun randomCoordinate(max: Float): Float {
        return if (max <= 0f) 0f else random.nextFloat() * max
    }

    private fun clampPosition(pos: Vec2, radius: Float, width: Float, height: Float): Vec2 {
        val maxX = (width - radius).coerceAtLeast(radius)
        val maxY = (height - radius).coerceAtLeast(radius)
        return Vec2(
            x = pos.x.coerceIn(radius, maxX),
            y = pos.y.coerceIn(radius, maxY)
        )
    }

    companion object {
        private const val MAX_DELTA_SEC = 0.05f

        private const val BRUST_HP_PER_LEVEL = 20
        private const val BRUST_ARMOR_PER_LEVEL = 2
        private const val MAX_DAMAGE_REDUCTION = 10

        private const val BEINE_SPEED_PER_LEVEL = 25f

        private const val HELM_DAMAGE_PER_LEVEL = 8
        private const val HELM_COOLDOWN_REDUCTION_SEC = 0.05f
        private const val MIN_ATTACK_COOLDOWN_SEC = 0.30f

        private const val INVULNERABILITY_DURATION_SEC = 0.55f
        private const val ATTACK_PULSE_DURATION_SEC = 0.22f

        private const val ENEMY_RADIUS = 20f
        private const val ENEMY_HP = 45
        private const val ENEMY_BASE_SPEED = 130f
        private const val ENEMY_CONTACT_DAMAGE = 15

        private const val INITIAL_SPAWN_DELAY_SEC = 0.4f
        private const val BASE_SPAWN_INTERVAL_SEC = 1.2f
        private const val MIN_SPAWN_INTERVAL_SEC = 0.45f
        private const val MAX_ACTIVE_ENEMIES = 40

        private const val SCORE_PER_KILL = 25
        private const val XP_PER_KILL = 10
        private const val BASE_XP_TO_LEVEL = 30
        private const val XP_STEP_PER_LEVEL = 15
    }
}
