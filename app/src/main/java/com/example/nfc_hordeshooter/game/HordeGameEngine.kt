package com.example.nfc_hordeshooter.game

import com.example.nfc_hordeshooter.data.CharacterArchetype
import com.example.nfc_hordeshooter.data.TagCharacter
import kotlin.math.PI
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.random.Random

/**
 * Reine Kotlin-Simulationslogik für den 2D-Roguelike-Horde-Slayer.
 *
 * Charakterspezifische Angriffe auf Basis der festen Archetyp-Werte:
 * - [CharacterArchetype.CYBER_RANGER]: Schießt 3 Pfeile in Laufrichtung (`player.facing`)
 * - [CharacterArchetype.IRON_VANGUARD]: Nahbereichs-Halbkreis-Hieb (180°) in Laufrichtung (`player.facing`)
 * - [CharacterArchetype.VOLT_STRIKER]: Auto-Targeting auf den nächsten Gegner mit breitem geradem Stoß im Trefferkreis
 */
class HordeGameEngine(
    private val random: Random = Random.Default
) {
    private data class CombatOutcome(
        var kills: Int = 0,
        var scoreGain: Int = 0,
        var xpGain: Int = 0
    )

    /**
     * Erstellt den Startzustand eines neuen Runs ausschließlich aus den festen Basiswerten
     * des [CharacterArchetype] von [character].
     */
    fun createInitialState(
        character: TagCharacter,
        arenaWidth: Float,
        arenaHeight: Float
    ): HordeGameState = createInitialState(
        archetype = character.archetype,
        arenaWidth = arenaWidth,
        arenaHeight = arenaHeight
    )

    /**
     * Erstellt den Startzustand eines neuen Runs aus den Basiswerten von [archetype].
     */
    fun createInitialState(
        archetype: CharacterArchetype,
        arenaWidth: Float,
        arenaHeight: Float
    ): HordeGameState {
        val safeWidth = arenaWidth.coerceAtLeast(0f)
        val safeHeight = arenaHeight.coerceAtLeast(0f)

        val player = PlayerEntity(
            position = Vec2(safeWidth / 2f, safeHeight / 2f),
            hp = archetype.baseHp,
            maxHp = archetype.baseHp,
            moveSpeed = archetype.baseSpeed,
            attackRadius = archetype.attackRadius,
            attackDamage = archetype.baseDamage,
            attackCooldownSec = archetype.baseAttackCooldownSec
        )

        return HordeGameState(
            arenaWidth = safeWidth,
            arenaHeight = safeHeight,
            archetype = archetype,
            player = player,
            xpToNextLevel = xpRequiredForLevel(1),
            spawnTimerSec = INITIAL_SPAWN_DELAY_SEC
        )
    }

    /**
     * Wendet das im Run gewählte Rüstungs-Upgrade ([slot]) auf den Spieler an
     * und hebt eine anstehende Level-Up-Pause auf, sofern kein weiteres Level aussteht.
     */
    fun applyArmorUpgrade(state: HordeGameState, slot: RunArmorSlot): HordeGameState {
        if (state.isGameOver || !state.pendingLevelUp) return state

        val updatedPlayer = when (slot) {
            RunArmorSlot.HELMET -> {
                val damageBonus = maxOf(
                    HELMET_MIN_DAMAGE_BONUS,
                    (state.player.attackDamage * HELMET_DAMAGE_SCALE).roundToInt()
                )
                val nextCooldown = (state.player.attackCooldownSec * HELMET_COOLDOWN_MULT)
                    .coerceAtLeast(MIN_ATTACK_COOLDOWN_SEC)
                state.player.copy(
                    attackDamage = state.player.attackDamage + damageBonus,
                    attackCooldownSec = nextCooldown,
                    attackTimerSec = state.player.attackTimerSec.coerceAtMost(nextCooldown)
                )
            }

            RunArmorSlot.CHESTPLATE -> {
                state.player.copy(
                    damageReduction = state.player.damageReduction + CHESTPLATE_FLAT_REDUCTION
                )
            }

            RunArmorSlot.LEGWARE -> {
                val speedBonus = maxOf(
                    LEGWARE_MIN_SPEED_BONUS,
                    state.archetype.baseSpeed * LEGWARE_SPEED_BONUS_FRACTION
                )
                val nextSpeed = (state.player.moveSpeed + speedBonus)
                    .coerceAtMost(MAX_PLAYER_MOVE_SPEED)
                state.player.copy(moveSpeed = nextSpeed)
            }
        }

        val nextHelmLevel = if (slot == RunArmorSlot.HELMET) state.helmLevel + 1 else state.helmLevel
        val nextChestLevel = if (slot == RunArmorSlot.CHESTPLATE) state.chestplateLevel + 1 else state.chestplateLevel
        val nextLegLevel = if (slot == RunArmorSlot.LEGWARE) state.legwareLevel + 1 else state.legwareLevel

        var nextLevel = state.level
        var nextXp = state.xp
        var nextXpThreshold = state.xpToNextLevel
        var stillPending = false

        if (nextXp >= nextXpThreshold) {
            nextXp -= nextXpThreshold
            nextLevel += 1
            nextXpThreshold = xpRequiredForLevel(nextLevel)
            stillPending = true
        }

        return state.copy(
            player = updatedPlayer,
            level = nextLevel,
            xp = nextXp,
            xpToNextLevel = nextXpThreshold,
            pendingLevelUp = stillPending,
            helmLevel = nextHelmLevel,
            chestplateLevel = nextChestLevel,
            legwareLevel = nextLegLevel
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
     * Pausiert bei Game Over oder ausstehender Level-Up-Rüstungswahl.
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

        // 2. Gegnerbewegung & Dash-KI aktualisieren
        val activeEnemies = state.enemies.map { enemy ->
            updateEnemy(
                enemy = enemy,
                playerPos = updatedPlayer.position,
                arenaWidth = state.arenaWidth,
                arenaHeight = state.arenaHeight,
                dt = dt
            )
        }.toMutableList()

        // 3. Regelmäßiges Spawnen neuer Gegner (Skalierung über elapsedSec)
        var nextSpawnTimer = state.spawnTimerSec - dt
        var nextEnemyId = state.nextEnemyId
        if (nextSpawnTimer <= 0f) {
            if (activeEnemies.size < MAX_ACTIVE_ENEMIES) {
                activeEnemies.add(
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

        // 4. Visuellen Angriffseffekt herunterzählen
        var nextAttackEffect = state.attackEffect?.ticked(dt)
        var nextProjectileId = state.nextProjectileId
        val activeProjectiles = state.projectiles.toMutableList()
        val outcome = CombatOutcome()

        // 5. Charakterspezifischen Angriff auslösen, wenn Cooldown abgelaufen
        if (updatedPlayer.attackTimerSec <= 0f) {
            when (state.archetype) {
                CharacterArchetype.CYBER_RANGER -> {
                    if (activeEnemies.isNotEmpty()) {
                        val aimDir = updatedPlayer.facing.normalized()
                            .let { if (it.length() > 0f) it else Vec2(0f, -1f) }
                        val spreadAngles = listOf(-RANGER_SPREAD_RADIANS, 0f, RANGER_SPREAD_RADIANS)
                        for (angle in spreadAngles) {
                            val dir = aimDir.rotated(angle).normalized()
                            activeProjectiles.add(
                                ProjectileEntity(
                                    id = nextProjectileId++,
                                    position = updatedPlayer.position + dir * (updatedPlayer.radius * 0.7f),
                                    velocity = dir * RANGER_PROJECTILE_SPEED,
                                    radius = RANGER_PROJECTILE_RADIUS,
                                    damage = updatedPlayer.attackDamage,
                                    remainingRange = updatedPlayer.attackRadius
                                )
                            )
                        }
                        updatedPlayer = updatedPlayer.copy(attackTimerSec = updatedPlayer.attackCooldownSec)
                    }
                }

                CharacterArchetype.IRON_VANGUARD -> {
                    val aimDir = updatedPlayer.facing.normalized()
                        .let { if (it.length() > 0f) it else Vec2(0f, -1f) }
                    val hasTargetInArc = activeEnemies.any { enemy ->
                        isInsideHalfCircle(
                            origin = updatedPlayer.position,
                            facing = aimDir,
                            swingRadius = updatedPlayer.attackRadius,
                            playerRadius = updatedPlayer.radius,
                            enemy = enemy
                        )
                    }

                    if (hasTargetInArc) {
                        updatedPlayer = updatedPlayer.copy(attackTimerSec = updatedPlayer.attackCooldownSec)
                        nextAttackEffect = AttackEffect.HalfCircleSwing(
                            origin = updatedPlayer.position,
                            direction = aimDir,
                            radius = updatedPlayer.attackRadius,
                            remainingSec = SWING_EFFECT_DURATION_SEC,
                            durationSec = SWING_EFFECT_DURATION_SEC
                        )

                        for (i in activeEnemies.indices.reversed()) {
                            val enemy = activeEnemies[i]
                            if (isInsideHalfCircle(
                                    origin = updatedPlayer.position,
                                    facing = aimDir,
                                    swingRadius = updatedPlayer.attackRadius,
                                    playerRadius = updatedPlayer.radius,
                                    enemy = enemy
                                )
                            ) {
                                applyDamageAt(activeEnemies, i, updatedPlayer.attackDamage, outcome)
                            }
                        }
                    }
                }

                CharacterArchetype.VOLT_STRIKER -> {
                    val nearestEnemy = activeEnemies
                        .filter { enemy ->
                            updatedPlayer.position.distanceTo(enemy.position) <=
                                updatedPlayer.attackRadius + enemy.radius
                        }
                        .minByOrNull { enemy ->
                            updatedPlayer.position.distanceTo(enemy.position)
                        }

                    if (nearestEnemy != null) {
                        val punchDir = (nearestEnemy.position - updatedPlayer.position).normalized()
                            .let { if (it.length() > 0f) it else updatedPlayer.facing }
                        val lineStart = updatedPlayer.position
                        val lineEnd = updatedPlayer.position + punchDir * updatedPlayer.attackRadius

                        updatedPlayer = updatedPlayer.copy(
                            facing = punchDir,
                            attackTimerSec = updatedPlayer.attackCooldownSec
                        )
                        nextAttackEffect = AttackEffect.StraightLinePunch(
                            start = lineStart,
                            end = lineEnd,
                            halfWidth = STRIKER_LINE_HALF_WIDTH,
                            remainingSec = PUNCH_EFFECT_DURATION_SEC,
                            durationSec = PUNCH_EFFECT_DURATION_SEC
                        )

                        for (i in activeEnemies.indices.reversed()) {
                            val enemy = activeEnemies[i]
                            val distToLine = distancePointToSegment(enemy.position, lineStart, lineEnd)
                            if (distToLine <= STRIKER_LINE_HALF_WIDTH + enemy.radius) {
                                applyDamageAt(activeEnemies, i, updatedPlayer.attackDamage, outcome)
                            }
                        }
                    }
                }
            }
        }

        // 6. Projektile (Pfeile des Cyber Rangers) bewegen & Treffer auswerten
        val survivingProjectiles = mutableListOf<ProjectileEntity>()
        for (projectile in activeProjectiles) {
            val stepDelta = projectile.velocity * dt
            val stepDist = stepDelta.length()
            val nextPos = projectile.position + stepDelta
            val nextRemainingRange = projectile.remainingRange - stepDist

            val hitIndex = activeEnemies.indexOfFirst { enemy ->
                distancePointToSegment(enemy.position, projectile.position, nextPos) <=
                    projectile.radius + enemy.radius
            }

            if (hitIndex >= 0) {
                applyDamageAt(activeEnemies, hitIndex, projectile.damage, outcome)
                continue
            }

            val inArena = nextPos.x >= -projectile.radius &&
                nextPos.x <= state.arenaWidth + projectile.radius &&
                nextPos.y >= -projectile.radius &&
                nextPos.y <= state.arenaHeight + projectile.radius
            if (nextRemainingRange > 0f && inArena) {
                survivingProjectiles.add(
                    projectile.copy(
                        position = nextPos,
                        remainingRange = nextRemainingRange
                    )
                )
            }
        }

        // 7. Kontaktschaden durch Gegner prüfen (abzüglich flacher Brustpanzer-Reduktion)
        if (updatedPlayer.invulnerabilityTimerSec <= 0f) {
            val collidingEnemy = activeEnemies.firstOrNull { enemy ->
                updatedPlayer.position.distanceTo(enemy.position) <
                    updatedPlayer.radius + enemy.radius
            }
            if (collidingEnemy != null) {
                val actualDamage = (collidingEnemy.contactDamage - updatedPlayer.damageReduction)
                    .coerceAtLeast(MIN_CONTACT_DAMAGE)
                val remainingHp = (updatedPlayer.hp - actualDamage).coerceAtLeast(0)
                updatedPlayer = updatedPlayer.copy(
                    hp = remainingHp,
                    invulnerabilityTimerSec = INVULNERABILITY_DURATION_SEC
                )
            }
        }

        val isGameOver = updatedPlayer.hp <= 0
        var nextLevel = state.level
        var nextXp = state.xp + outcome.xpGain
        var nextXpThreshold = state.xpToNextLevel
        var nextPendingLevelUp = state.pendingLevelUp

        if (!isGameOver && nextXp >= nextXpThreshold) {
            nextXp -= nextXpThreshold
            nextLevel += 1
            nextXpThreshold = xpRequiredForLevel(nextLevel)
            nextPendingLevelUp = true
        }

        return state.copy(
            player = updatedPlayer,
            enemies = activeEnemies,
            projectiles = survivingProjectiles,
            attackEffect = nextAttackEffect,
            score = state.score + outcome.scoreGain,
            kills = state.kills + outcome.kills,
            level = nextLevel,
            xp = nextXp,
            xpToNextLevel = nextXpThreshold,
            pendingLevelUp = nextPendingLevelUp,
            elapsedSec = newElapsed,
            spawnTimerSec = nextSpawnTimer,
            nextEnemyId = nextEnemyId,
            nextProjectileId = nextProjectileId,
            isGameOver = isGameOver
        )
    }

    private fun applyDamageAt(
        enemies: MutableList<EnemyEntity>,
        index: Int,
        damage: Int,
        outcome: CombatOutcome
    ) {
        val enemy = enemies[index]
        val remainingHp = enemy.hp - damage
        if (remainingHp <= 0) {
            outcome.kills += 1
            outcome.scoreGain += enemy.scoreValue
            outcome.xpGain += enemy.xpValue
            enemies.removeAt(index)
        } else {
            enemies[index] = enemy.copy(hp = remainingHp)
        }
    }

    private fun xpRequiredForLevel(level: Int): Int {
        val step = (level - 1).coerceAtLeast(0)
        return BASE_XP_TO_LEVEL + step * XP_PER_LEVEL_STEP + step * step * XP_QUADRATIC_STEP
    }

    private fun isInsideHalfCircle(
        origin: Vec2,
        facing: Vec2,
        swingRadius: Float,
        playerRadius: Float,
        enemy: EnemyEntity
    ): Boolean {
        val toEnemy = enemy.position - origin
        val dist = toEnemy.length()
        if (dist > swingRadius + enemy.radius) return false
        if (dist <= playerRadius + enemy.radius) return true
        return toEnemy.normalized().dot(facing) >= 0f
    }

    private fun distancePointToSegment(point: Vec2, segStart: Vec2, segEnd: Vec2): Float {
        val seg = segEnd - segStart
        val lenSq = seg.dot(seg)
        if (lenSq <= 1e-6f) return point.distanceTo(segStart)
        val t = ((point - segStart).dot(seg) / lenSq).coerceIn(0f, 1f)
        val closest = segStart + seg * t
        return point.distanceTo(closest)
    }

    private fun updateEnemy(
        enemy: EnemyEntity,
        playerPos: Vec2,
        arenaWidth: Float,
        arenaHeight: Float,
        dt: Float
    ): EnemyEntity {
        if (enemy.type != EnemyType.DASHER) {
            val direction = (playerPos - enemy.position).normalized()
            val nextPos = enemy.position + direction * (enemy.moveSpeed * dt)
            return enemy.copy(
                position = nextPos,
                facing = if (direction.length() > 0f) direction else enemy.facing
            )
        }

        return when (enemy.dashPhase) {
            DashPhase.CHASING -> {
                val nextCooldown = (enemy.dashCooldownSec - dt).coerceAtLeast(0f)
                val toPlayer = playerPos - enemy.position
                val distance = toPlayer.length()
                val direction = toPlayer.normalized()

                if (nextCooldown <= 0f && distance <= DASHER_TRIGGER_RANGE && distance > enemy.radius) {
                    enemy.copy(
                        facing = direction,
                        dashPhase = DashPhase.TELEGRAPHING,
                        dashTimerSec = DASHER_TELEGRAPH_SEC,
                        dashCooldownSec = 0f,
                        dashDirection = direction
                    )
                } else {
                    enemy.copy(
                        position = enemy.position + direction * (enemy.moveSpeed * dt),
                        facing = if (direction.length() > 0f) direction else enemy.facing,
                        dashCooldownSec = nextCooldown
                    )
                }
            }

            DashPhase.TELEGRAPHING -> {
                val remaining = enemy.dashTimerSec - dt
                if (remaining <= 0f) {
                    enemy.copy(
                        dashPhase = DashPhase.DASHING,
                        dashTimerSec = DASHER_DASH_DURATION_SEC
                    )
                } else {
                    enemy.copy(dashTimerSec = remaining)
                }
            }

            DashPhase.DASHING -> {
                val rawNextPos = enemy.position + enemy.dashDirection * (DASHER_DASH_SPEED * dt)
                val clampedPos = clampPosition(rawNextPos, enemy.radius, arenaWidth, arenaHeight)
                val remaining = enemy.dashTimerSec - dt
                if (remaining <= 0f) {
                    enemy.copy(
                        position = clampedPos,
                        dashPhase = DashPhase.CHASING,
                        dashTimerSec = 0f,
                        dashCooldownSec = DASHER_COOLDOWN_SEC,
                        dashDirection = Vec2.ZERO
                    )
                } else {
                    enemy.copy(
                        position = clampedPos,
                        dashTimerSec = remaining
                    )
                }
            }
        }
    }

    internal fun createEnemy(
        id: Long,
        type: EnemyType,
        position: Vec2,
        elapsedSec: Float = 0f
    ): EnemyEntity {
        val safeElapsed = elapsedSec.coerceAtLeast(0f)
        val speedBonus = (safeElapsed * 1.1f).coerceAtMost(45f)
        val hpScale = 1f + (safeElapsed / 40f) * 0.55f + (safeElapsed / 90f).pow(1.4f) * 0.25f
        val scoreScale = 1f + (safeElapsed / 60f) * 0.35f

        return when (type) {
            EnemyType.STANDARD -> {
                val scaledHp = (STANDARD_ENEMY_HP * hpScale).roundToInt().coerceAtLeast(STANDARD_ENEMY_HP)
                EnemyEntity(
                    id = id,
                    type = EnemyType.STANDARD,
                    position = position,
                    radius = STANDARD_ENEMY_RADIUS,
                    hp = scaledHp,
                    maxHp = scaledHp,
                    moveSpeed = STANDARD_ENEMY_SPEED + speedBonus,
                    contactDamage = STANDARD_CONTACT_DAMAGE,
                    scoreValue = (STANDARD_SCORE_VALUE * scoreScale).roundToInt(),
                    xpValue = STANDARD_XP_VALUE
                )
            }

            EnemyType.BRUTE -> {
                val scaledHp = (BRUTE_ENEMY_HP * hpScale).roundToInt().coerceAtLeast(BRUTE_ENEMY_HP)
                EnemyEntity(
                    id = id,
                    type = EnemyType.BRUTE,
                    position = position,
                    radius = BRUTE_ENEMY_RADIUS,
                    hp = scaledHp,
                    maxHp = scaledHp,
                    moveSpeed = BRUTE_ENEMY_SPEED + speedBonus * 0.45f,
                    contactDamage = BRUTE_CONTACT_DAMAGE,
                    scoreValue = (BRUTE_SCORE_VALUE * scoreScale).roundToInt(),
                    xpValue = BRUTE_XP_VALUE
                )
            }

            EnemyType.DASHER -> {
                val scaledHp = (DASHER_ENEMY_HP * hpScale).roundToInt().coerceAtLeast(DASHER_ENEMY_HP)
                EnemyEntity(
                    id = id,
                    type = EnemyType.DASHER,
                    position = position,
                    radius = DASHER_ENEMY_RADIUS,
                    hp = scaledHp,
                    maxHp = scaledHp,
                    moveSpeed = DASHER_ENEMY_SPEED + speedBonus * 0.8f,
                    contactDamage = DASHER_CONTACT_DAMAGE,
                    scoreValue = (DASHER_SCORE_VALUE * scoreScale).roundToInt(),
                    xpValue = DASHER_XP_VALUE,
                    dashCooldownSec = DASHER_INITIAL_COOLDOWN_SEC
                )
            }
        }
    }

    private fun spawnEdgeEnemy(
        id: Long,
        arenaWidth: Float,
        arenaHeight: Float,
        elapsedSec: Float
    ): EnemyEntity {
        val type = rollEnemyType()
        val radius = when (type) {
            EnemyType.STANDARD -> STANDARD_ENEMY_RADIUS
            EnemyType.BRUTE -> BRUTE_ENEMY_RADIUS
            EnemyType.DASHER -> DASHER_ENEMY_RADIUS
        }
        val margin = radius + 8f
        val spawnPos = when (random.nextInt(4)) {
            0 -> Vec2(randomCoordinate(arenaWidth), margin)
            1 -> Vec2(randomCoordinate(arenaWidth), (arenaHeight - margin).coerceAtLeast(margin))
            2 -> Vec2(margin, randomCoordinate(arenaHeight))
            else -> Vec2((arenaWidth - margin).coerceAtLeast(margin), randomCoordinate(arenaHeight))
        }

        return createEnemy(
            id = id,
            type = type,
            position = spawnPos,
            elapsedSec = elapsedSec
        )
    }

    private fun rollEnemyType(): EnemyType {
        val roll = random.nextFloat()
        return when {
            roll < 0.54f -> EnemyType.STANDARD
            roll < 0.77f -> EnemyType.BRUTE
            else -> EnemyType.DASHER
        }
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
        private const val INVULNERABILITY_DURATION_SEC = 0.55f
        private const val MIN_CONTACT_DAMAGE = 1

        // In-Round XP & Rüstungs-Upgrades
        private const val BASE_XP_TO_LEVEL = 30
        private const val XP_PER_LEVEL_STEP = 20
        private const val XP_QUADRATIC_STEP = 3

        private const val HELMET_MIN_DAMAGE_BONUS = 3
        private const val HELMET_DAMAGE_SCALE = 0.18f
        private const val HELMET_COOLDOWN_MULT = 0.90f
        private const val MIN_ATTACK_COOLDOWN_SEC = 0.20f

        internal const val CHESTPLATE_FLAT_REDUCTION = 3

        private const val LEGWARE_MIN_SPEED_BONUS = 22f
        private const val LEGWARE_SPEED_BONUS_FRACTION = 0.10f
        private const val MAX_PLAYER_MOVE_SPEED = 480f

        // Cyber Ranger: 3 Pfeile in Laufrichtung mit größerer Reichweite
        private const val RANGER_PROJECTILE_SPEED = 600f
        private const val RANGER_PROJECTILE_RADIUS = 7f
        private const val RANGER_SPREAD_RADIANS = (14f * PI / 180f).toFloat()

        // Iron Vanguard: Nahbereichs-Halbkreis-Hieb
        private const val SWING_EFFECT_DURATION_SEC = 0.24f

        // Volt Striker: Breiter gerader Energie-Stoß im Trefferkreis
        internal const val STRIKER_LINE_HALF_WIDTH = 28f
        private const val PUNCH_EFFECT_DURATION_SEC = 0.20f

        // Standard-Gegner
        private const val STANDARD_ENEMY_RADIUS = 20f
        private const val STANDARD_ENEMY_HP = 45
        private const val STANDARD_ENEMY_SPEED = 130f
        private const val STANDARD_CONTACT_DAMAGE = 15
        private const val STANDARD_SCORE_VALUE = 25
        private const val STANDARD_XP_VALUE = 10

        // Schwerer Brute-Gegner: deutlich mehr HP, niedrigere Laufgeschwindigkeit
        private const val BRUTE_ENEMY_RADIUS = 28f
        private const val BRUTE_ENEMY_HP = 125
        private const val BRUTE_ENEMY_SPEED = 75f
        private const val BRUTE_CONTACT_DAMAGE = 24
        private const val BRUTE_SCORE_VALUE = 50
        private const val BRUTE_XP_VALUE = 25

        // Schneller Dasher-Gegner: schneller + Dash-Reichweite (265 / 257.6) > Archer-Reichweite (215)
        private const val DASHER_ENEMY_RADIUS = 16f
        private const val DASHER_ENEMY_HP = 35
        private const val DASHER_ENEMY_SPEED = 175f
        private const val DASHER_CONTACT_DAMAGE = 18
        private const val DASHER_SCORE_VALUE = 40
        private const val DASHER_XP_VALUE = 16

        internal const val DASHER_TRIGGER_RANGE = 265f
        internal const val DASHER_TELEGRAPH_SEC = 0.45f
        internal const val DASHER_DASH_SPEED = 560f
        internal const val DASHER_DASH_DURATION_SEC = 0.46f
        internal const val DASHER_DASH_DISTANCE = DASHER_DASH_SPEED * DASHER_DASH_DURATION_SEC
        private const val DASHER_INITIAL_COOLDOWN_SEC = 0.7f
        private const val DASHER_COOLDOWN_SEC = 2.4f

        private const val INITIAL_SPAWN_DELAY_SEC = 0.4f
        private const val BASE_SPAWN_INTERVAL_SEC = 1.2f
        private const val MIN_SPAWN_INTERVAL_SEC = 0.45f
        private const val MAX_ACTIVE_ENEMIES = 40
    }
}
