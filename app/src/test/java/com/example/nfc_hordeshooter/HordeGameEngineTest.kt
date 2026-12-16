package com.example.nfc_hordeshooter

import com.example.nfc_hordeshooter.data.CharacterArchetype
import com.example.nfc_hordeshooter.data.TagCharacter
import com.example.nfc_hordeshooter.game.AttackEffect
import com.example.nfc_hordeshooter.game.DashPhase
import com.example.nfc_hordeshooter.game.EnemyEntity
import com.example.nfc_hordeshooter.game.EnemyType
import com.example.nfc_hordeshooter.game.HordeGameEngine
import com.example.nfc_hordeshooter.game.RunArmorSlot
import com.example.nfc_hordeshooter.game.Vec2
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class HordeGameEngineTest {

    private val rangerCharacter = TagCharacter(
        tagUidHex = "04A1B2C3",
        archetype = CharacterArchetype.CYBER_RANGER,
        name = "Blaze"
    )

    private val vanguardCharacter = TagCharacter(
        tagUidHex = "04D4E5F6",
        archetype = CharacterArchetype.IRON_VANGUARD,
        name = "Titan"
    )

    private val strikerCharacter = TagCharacter(
        tagUidHex = "04112233",
        archetype = CharacterArchetype.VOLT_STRIKER,
        name = "Nova"
    )

    @Test
    fun createInitialState_usesPureArchetypeBaseStats() {
        val engine = HordeGameEngine(Random(1))

        val rangerState = engine.createInitialState(rangerCharacter, 600f, 800f)
        assertEquals(CharacterArchetype.CYBER_RANGER.baseHp, rangerState.player.maxHp)
        assertEquals(CharacterArchetype.CYBER_RANGER.baseSpeed, rangerState.player.moveSpeed)
        assertEquals(CharacterArchetype.CYBER_RANGER.baseDamage, rangerState.player.attackDamage)
        assertEquals(CharacterArchetype.CYBER_RANGER.attackRadius, rangerState.player.attackRadius)

        val vanguardState = engine.createInitialState(vanguardCharacter, 600f, 800f)
        assertEquals(CharacterArchetype.IRON_VANGUARD.baseHp, vanguardState.player.maxHp)
        assertEquals(CharacterArchetype.IRON_VANGUARD.baseDamage, vanguardState.player.attackDamage)

        val strikerState = engine.createInitialState(strikerCharacter, 600f, 800f)
        assertEquals(CharacterArchetype.VOLT_STRIKER.baseHp, strikerState.player.maxHp)
        assertEquals(CharacterArchetype.VOLT_STRIKER.baseSpeed, strikerState.player.moveSpeed)
        assertEquals(11, strikerState.player.attackDamage)
    }

    @Test
    fun playerMovesInBothAxesWithInputAndClampsInsideArena() {
        val engine = HordeGameEngine(Random(1))
        var state = engine.createInitialState(
            character = rangerCharacter,
            arenaWidth = 400f,
            arenaHeight = 400f
        )

        val startPos = state.player.position
        state = engine.step(state, deltaSec = 0.05f, moveInput = Vec2(0.6f, 0.8f))
        assertTrue(state.player.position.x > startPos.x)
        assertTrue(state.player.position.y > startPos.y)

        repeat(40) {
            state = engine.step(state, deltaSec = 0.05f, moveInput = Vec2(1f, 0f))
        }
        assertTrue(state.player.position.x <= state.arenaWidth - state.player.radius + 0.01f)
    }

    @Test
    fun enemiesSpawnPeriodicallyAndMoveTowardPlayer() {
        val engine = HordeGameEngine(Random(42))
        var state = engine.createInitialState(
            character = rangerCharacter,
            arenaWidth = 800f,
            arenaHeight = 800f
        )

        repeat(15) {
            state = engine.step(state, deltaSec = 0.04f, moveInput = Vec2.ZERO)
        }
        assertTrue(state.enemies.isNotEmpty())

        val firstEnemy = state.enemies.first()
        val initialDistance = firstEnemy.position.distanceTo(state.player.position)

        state = engine.step(state, deltaSec = 0.05f, moveInput = Vec2.ZERO)
        val movedEnemy = state.enemies.first { it.id == firstEnemy.id }
        val newDistance = movedEnemy.position.distanceTo(state.player.position)

        assertTrue(newDistance < initialDistance)
    }

    @Test
    fun cyberRangerShootsThreeArrowsInWalkingDirectionAtLongRange() {
        val engine = HordeGameEngine(Random(2))
        val baseState = engine.createInitialState(rangerCharacter, 800f, 800f)

        val farEnemy = EnemyEntity(
            id = 1L,
            position = baseState.player.position + Vec2(280f, 0f),
            hp = 45,
            maxHp = 45
        )
        val readyState = baseState.copy(
            player = baseState.player.copy(facing = Vec2(1f, 0f)),
            enemies = listOf(farEnemy),
            spawnTimerSec = 99f
        )

        val afterShot = engine.step(readyState, deltaSec = 0.02f, moveInput = Vec2(1f, 0f))
        assertEquals(3, afterShot.projectiles.size)
        assertTrue(afterShot.projectiles.all { it.velocity.x > 0f })

        val targetAtLongRange = EnemyEntity(
            id = 2L,
            position = baseState.player.position + Vec2(185f, 0f),
            hp = 20,
            maxHp = 45
        )
        assertTrue(rangerCharacter.archetype.attackRadius >= 200f)
        var combatState = baseState.copy(
            player = baseState.player.copy(facing = Vec2(1f, 0f)),
            enemies = listOf(targetAtLongRange),
            spawnTimerSec = 99f
        )
        repeat(14) {
            combatState = engine.step(combatState, deltaSec = 0.03f, moveInput = Vec2.ZERO)
        }
        assertTrue(combatState.enemies.isEmpty())
        assertEquals(1, combatState.kills)
    }

    @Test
    fun ironVanguardSwingsSmallerHalfCircleInWalkingDirectionOnly() {
        val engine = HordeGameEngine(Random(4))
        val baseState = engine.createInitialState(vanguardCharacter, 800f, 800f)

        assertTrue(vanguardCharacter.archetype.attackRadius < rangerCharacter.archetype.attackRadius)

        val frontEnemy = EnemyEntity(
            id = 1L,
            position = baseState.player.position + Vec2(75f, 0f),
            hp = 20,
            maxHp = 45
        )
        val backEnemy = EnemyEntity(
            id = 2L,
            position = baseState.player.position + Vec2(-75f, 0f),
            hp = 20,
            maxHp = 45
        )

        val state = baseState.copy(
            player = baseState.player.copy(facing = Vec2(1f, 0f)),
            enemies = listOf(frontEnemy, backEnemy),
            spawnTimerSec = 99f
        )

        val afterSwing = engine.step(state, deltaSec = 0.02f, moveInput = Vec2.ZERO)

        assertTrue(afterSwing.attackEffect is AttackEffect.HalfCircleSwing)
        assertEquals(1, afterSwing.kills)
        assertEquals(listOf(2L), afterSwing.enemies.map { it.id })
    }

    @Test
    fun voltStrikerAutoTargetsNearestEnemyWithBroadStraightPunch() {
        val engine = HordeGameEngine(Random(6))
        val baseState = engine.createInitialState(strikerCharacter, 800f, 800f)

        assertEquals(11, baseState.player.attackDamage)

        val nearestLeft = EnemyEntity(
            id = 1L,
            position = baseState.player.position + Vec2(-70f, 0f),
            hp = 11,
            maxHp = 45
        )
        val linedUpBehind = EnemyEntity(
            id = 2L,
            position = baseState.player.position + Vec2(-120f, 15f),
            hp = 11,
            maxHp = 45
        )
        val offAxisRight = EnemyEntity(
            id = 3L,
            position = baseState.player.position + Vec2(110f, 0f),
            hp = 11,
            maxHp = 45
        )

        val state = baseState.copy(
            player = baseState.player.copy(facing = Vec2(0f, -1f)),
            enemies = listOf(nearestLeft, linedUpBehind, offAxisRight),
            spawnTimerSec = 99f
        )

        val afterPunch = engine.step(state, deltaSec = 0.02f, moveInput = Vec2.ZERO)

        assertTrue(afterPunch.attackEffect is AttackEffect.StraightLinePunch)
        assertTrue(afterPunch.player.facing.x < -0.9f)
        assertEquals(2, afterPunch.kills)
        assertEquals(listOf(3L), afterPunch.enemies.map { it.id })
    }

    @Test
    fun enemyContactReducesHpAndTriggersGameOverAtZero() {
        val engine = HordeGameEngine(Random(3))
        val baseState = engine.createInitialState(
            character = rangerCharacter,
            arenaWidth = 800f,
            arenaHeight = 800f
        )

        val overlappingEnemy = EnemyEntity(
            id = 1L,
            position = baseState.player.position,
            hp = 200,
            maxHp = 200,
            contactDamage = 10
        )
        val lowHpState = baseState.copy(
            player = baseState.player.copy(hp = 10, attackTimerSec = 5f),
            enemies = listOf(overlappingEnemy),
            spawnTimerSec = 10f
        )

        assertFalse(lowHpState.isGameOver)

        val afterHit = engine.step(lowHpState, deltaSec = 0.02f, moveInput = Vec2.ZERO)

        assertEquals(0, afterHit.player.hp)
        assertTrue(afterHit.isGameOver)
    }

    @Test
    fun pureRoguelikeRunPlaysThroughFullLoopToGameOver() {
        val engine = HordeGameEngine(Random(123))

        var state = engine.createInitialState(strikerCharacter, 600f, 800f)
        var ticks = 0
        while (!state.isGameOver && ticks < 2_500) {
            if (state.pendingLevelUp) {
                state = engine.applyArmorUpgrade(state, RunArmorSlot.HELMET)
            }
            val input = if (ticks % 40 < 20) Vec2(0.7f, 0.2f) else Vec2(-0.7f, -0.2f)
            state = engine.step(state, deltaSec = 0.03f, moveInput = input)
            ticks++
        }

        assertTrue(state.elapsedSec > 0f)
        assertTrue(state.kills > 0)
        assertTrue(state.score > 0)
    }

    @Test
    fun enemyHealthScalesOverTimeWhileContactDamageStaysFlat() {
        val engine = HordeGameEngine(Random(7))

        for (type in EnemyType.entries) {
            val early = engine.createEnemy(1L, type, Vec2(100f, 100f), elapsedSec = 0f)
            val late = engine.createEnemy(2L, type, Vec2(100f, 100f), elapsedSec = 90f)

            assertEquals(early.hp, early.maxHp)
            assertEquals(late.hp, late.maxHp)
            assertTrue("Expected $type late HP (${late.maxHp}) > early HP (${early.maxHp})", late.maxHp > early.maxHp)
            assertEquals(early.contactDamage, late.contactDamage)
        }
    }

    @Test
    fun killingEnemiesGrantsXpTriggersLevelUpAndPausesUntilChosen() {
        val engine = HordeGameEngine(Random(8))
        val baseState = engine.createInitialState(vanguardCharacter, 800f, 800f)
        val enemies = (1L..3L).map { id ->
            EnemyEntity(
                id = id,
                type = EnemyType.STANDARD,
                position = baseState.player.position + Vec2(60f, 0f),
                hp = 10,
                maxHp = 45,
                xpValue = 12
            )
        }
        val state = baseState.copy(
            player = baseState.player.copy(facing = Vec2(1f, 0f)),
            enemies = enemies,
            spawnTimerSec = 99f
        )

        val leveledState = engine.step(state, deltaSec = 0.02f, moveInput = Vec2.ZERO)

        assertEquals(3, leveledState.kills)
        assertEquals(2, leveledState.level)
        assertEquals(6, leveledState.xp)
        assertTrue(leveledState.pendingLevelUp)

        val pausedStep = engine.step(leveledState, deltaSec = 0.05f, moveInput = Vec2(1f, 0f))
        assertEquals(leveledState, pausedStep)
    }

    @Test
    fun armorUpgradesImproveHelmetDpsChestplateReductionAndLegwareSpeedAndResetOnNewRun() {
        val engine = HordeGameEngine(Random(9))
        val initial = engine.createInitialState(rangerCharacter, 800f, 800f)
        val pending = initial.copy(level = 2, pendingLevelUp = true)

        val afterHelmet = engine.applyArmorUpgrade(pending, RunArmorSlot.HELMET)
        assertFalse(afterHelmet.pendingLevelUp)
        assertEquals(1, afterHelmet.helmLevel)
        assertTrue(afterHelmet.player.attackDamage > initial.player.attackDamage)
        assertTrue(afterHelmet.player.attackCooldownSec < initial.player.attackCooldownSec)

        val afterChest = engine.applyArmorUpgrade(
            afterHelmet.copy(level = 3, pendingLevelUp = true),
            RunArmorSlot.CHESTPLATE
        )
        assertEquals(1, afterChest.chestplateLevel)
        assertEquals(HordeGameEngine.CHESTPLATE_FLAT_REDUCTION, afterChest.player.damageReduction)

        // Verify Chestplate reduces enemy contact damage flatly, with minimum floor of 1
        val attacker = EnemyEntity(
            id = 1L,
            position = afterChest.player.position,
            hp = 100,
            maxHp = 100,
            contactDamage = 15
        )
        val hitState = engine.step(
            afterChest.copy(
                player = afterChest.player.copy(attackTimerSec = 99f),
                enemies = listOf(attacker),
                spawnTimerSec = 99f
            ),
            deltaSec = 0.02f,
            moveInput = Vec2.ZERO
        )
        assertEquals(
            afterChest.player.hp - (15 - HordeGameEngine.CHESTPLATE_FLAT_REDUCTION),
            hitState.player.hp
        )

        // High chestplate reduction clamps damage to minimum 1
        val tankHitState = engine.step(
            afterChest.copy(
                player = afterChest.player.copy(damageReduction = 50, attackTimerSec = 99f),
                enemies = listOf(attacker),
                spawnTimerSec = 99f
            ),
            deltaSec = 0.02f,
            moveInput = Vec2.ZERO
        )
        assertEquals(afterChest.player.hp - 1, tankHitState.player.hp)

        val afterLegs = engine.applyArmorUpgrade(
            afterChest.copy(level = 4, pendingLevelUp = true),
            RunArmorSlot.LEGWARE
        )
        assertEquals(1, afterLegs.legwareLevel)
        assertTrue(afterLegs.player.moveSpeed > initial.player.moveSpeed)

        // New run resets everything back to base archetype values
        val resetRun = engine.createInitialState(rangerCharacter, 800f, 800f)
        assertEquals(1, resetRun.level)
        assertEquals(0, resetRun.xp)
        assertEquals(0, resetRun.helmLevel)
        assertEquals(0, resetRun.chestplateLevel)
        assertEquals(0, resetRun.legwareLevel)
        assertEquals(0, resetRun.player.damageReduction)
        assertEquals(CharacterArchetype.CYBER_RANGER.baseDamage, resetRun.player.attackDamage)
        assertEquals(CharacterArchetype.CYBER_RANGER.baseSpeed, resetRun.player.moveSpeed)
    }

    @Test
    fun bruteHasMoreHpAndLowerSpeedThanStandardEnemy() {
        val engine = HordeGameEngine(Random(10))
        val standard = engine.createEnemy(1L, EnemyType.STANDARD, Vec2(100f, 100f))
        val brute = engine.createEnemy(2L, EnemyType.BRUTE, Vec2(100f, 100f))

        assertTrue(brute.maxHp > standard.maxHp)
        assertTrue(brute.moveSpeed < standard.moveSpeed)
        assertTrue(brute.radius > standard.radius)
    }

    @Test
    fun dasherIsFasterAndDashesFurtherThanRangerRange() {
        val engine = HordeGameEngine(Random(11))
        val rangerRange = CharacterArchetype.CYBER_RANGER.attackRadius
        val standard = engine.createEnemy(1L, EnemyType.STANDARD, Vec2(100f, 100f))

        val baseState = engine.createInitialState(rangerCharacter, arenaWidth = 1000f, arenaHeight = 1000f)
        val dasherStart = baseState.player.position + Vec2(240f, 0f)
        val dasher = engine.createEnemy(2L, EnemyType.DASHER, dasherStart).copy(dashCooldownSec = 0f)

        assertTrue(dasher.moveSpeed > standard.moveSpeed)
        assertTrue(HordeGameEngine.DASHER_TRIGGER_RANGE > rangerRange)
        assertTrue(HordeGameEngine.DASHER_DASH_DISTANCE > rangerRange)

        var state = baseState.copy(
            player = baseState.player.copy(attackTimerSec = 99f, hp = 500, maxHp = 500),
            enemies = listOf(dasher),
            spawnTimerSec = 99f
        )

        state = engine.step(state, deltaSec = 0.02f, moveInput = Vec2.ZERO)
        assertEquals(DashPhase.TELEGRAPHING, state.enemies.single().dashPhase)

        repeat(15) {
            state = engine.step(state, deltaSec = 0.04f, moveInput = Vec2.ZERO)
        }
        assertEquals(DashPhase.DASHING, state.enemies.single().dashPhase)

        repeat(15) {
            state = engine.step(state, deltaSec = 0.04f, moveInput = Vec2.ZERO)
        }
        val finishedDasher = state.enemies.single()
        val traveledDistance = dasherStart.distanceTo(finishedDasher.position)
        assertEquals(DashPhase.CHASING, finishedDasher.dashPhase)
        assertTrue(
            "Expected dash travel distance ($traveledDistance) > Ranger range ($rangerRange)",
            traveledDistance > rangerRange
        )
    }

    @Test
    fun edgeSpawningProducesAllThreeEnemyTypes() {
        val engine = HordeGameEngine(Random(99))
        val initial = engine.createInitialState(rangerCharacter, arenaWidth = 800f, arenaHeight = 800f)
        var state = initial.copy(
            player = initial.player.copy(hp = 9999, maxHp = 9999, attackTimerSec = 999f)
        )

        val seenTypes = mutableSetOf<EnemyType>()
        repeat(400) {
            state = engine.step(state, deltaSec = 0.05f, moveInput = Vec2.ZERO)
            state.enemies.forEach { seenTypes.add(it.type) }
        }

        assertTrue(seenTypes.contains(EnemyType.STANDARD))
        assertTrue(seenTypes.contains(EnemyType.BRUTE))
        assertTrue(seenTypes.contains(EnemyType.DASHER))
    }
}
