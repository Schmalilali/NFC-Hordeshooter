package com.example.nfc_hordeshooter

import com.example.nfc_hordeshooter.data.CharacterProfile
import com.example.nfc_hordeshooter.data.EquipmentSlot
import com.example.nfc_hordeshooter.game.EnemyEntity
import com.example.nfc_hordeshooter.game.HordeGameEngine
import com.example.nfc_hordeshooter.game.Vec2
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class HordeGameEngineTest {

    private val defaultProfile = CharacterProfile(
        characterId = "cyber_ranger_01",
        displayName = "Cyber Ranger 01"
    )

    @Test
    fun playerMovesInBothAxesWithInputAndClampsInsideArena() {
        val engine = HordeGameEngine(Random(1))
        var state = engine.createInitialState(
            profile = defaultProfile,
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
            profile = defaultProfile,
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
    fun killingEnemiesFillsXpBarAndPausesOnLevelUpUntilUpgradeApplied() {
        val engine = HordeGameEngine(Random(7))
        val baseState = engine.createInitialState(
            profile = defaultProfile,
            arenaWidth = 800f,
            arenaHeight = 800f
        )

        // 3 Gegner in Angriffsreichweite mit jeweils 20 HP (werden in einem Schlag besiegt = 30 XP -> Level-Up)
        val enemies = (1L..3L).map { id ->
            EnemyEntity(
                id = id,
                position = baseState.player.position + Vec2(40f, 0f),
                hp = 20,
                maxHp = 45
            )
        }
        val preKillState = baseState.copy(
            enemies = enemies,
            spawnTimerSec = 10f
        )

        val levelUpState = engine.step(preKillState, deltaSec = 0.02f, moveInput = Vec2.ZERO)

        assertEquals(3, levelUpState.kills)
        assertEquals(2, levelUpState.currentLevel)
        assertTrue(levelUpState.pendingLevelUp)

        // Während pendingLevelUp aktiv ist, pausiert die Simulation.
        val posBeforePause = levelUpState.player.position
        val pausedStep = engine.step(levelUpState, deltaSec = 0.05f, moveInput = Vec2(1f, 0f))
        assertEquals(posBeforePause, pausedStep.player.position)

        // Nach Auswahl eines Upgrades (Helm) läuft das Spiel mit erhöhten Werten weiter.
        val upgradedProfile = defaultProfile.withUpgradedSlot(EquipmentSlot.HELM).copy(level = 2)
        val resumed = engine.applyProfileUpgrade(pausedStep, upgradedProfile)
        assertFalse(resumed.pendingLevelUp)
        assertTrue(resumed.player.attackDamage > baseState.player.attackDamage)
        assertTrue(resumed.player.attackCooldownSec < baseState.player.attackCooldownSec)
    }

    @Test
    fun gearLevelsDirectlyScaleCombatStatsAndDamageReduction() {
        val engine = HordeGameEngine(Random(5))
        val baseState = engine.createInitialState(defaultProfile, 800f, 800f)

        val gearedProfile = defaultProfile.copy(
            helmLevel = 2,
            brustLevel = 2,
            beineLevel = 2
        )
        val gearedState = engine.createInitialState(gearedProfile, 800f, 800f)

        assertTrue(gearedState.player.attackDamage > baseState.player.attackDamage)
        assertTrue(gearedState.player.attackCooldownSec < baseState.player.attackCooldownSec)
        assertTrue(gearedState.player.maxHp > baseState.player.maxHp)
        assertTrue(gearedState.player.damageReduction > baseState.player.damageReduction)
        assertTrue(gearedState.player.moveSpeed > baseState.player.moveSpeed)

        // Brust-Schadensreduktion verringert erlittenen Kontaktschaden.
        val overlappingEnemy = EnemyEntity(
            id = 1L,
            position = gearedState.player.position,
            hp = 200,
            maxHp = 200,
            contactDamage = 15
        )
        val afterHit = engine.step(
            gearedState.copy(
                player = gearedState.player.copy(attackTimerSec = 5f),
                enemies = listOf(overlappingEnemy),
                spawnTimerSec = 10f
            ),
            deltaSec = 0.02f,
            moveInput = Vec2.ZERO
        )
        val takenDamage = gearedState.player.maxHp - afterHit.player.hp
        assertEquals(15 - gearedState.player.damageReduction, takenDamage)
    }

    @Test
    fun enemyContactReducesHpAndTriggersGameOverAtZero() {
        val engine = HordeGameEngine(Random(3))
        val baseState = engine.createInitialState(
            profile = defaultProfile,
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
    fun threeCharacterArchetypesHaveDistinctStatsAndPlayThroughFullLoop() {
        val engine = HordeGameEngine(Random(123))

        val rangerProfile = CharacterProfile("cyber_ranger", "Cyber Ranger")
        val vanguardProfile = CharacterProfile("iron_vanguard", "Iron Vanguard")
        val strikerProfile = CharacterProfile("volt_striker", "Volt Striker")

        val rangerState = engine.createInitialState(rangerProfile, 600f, 800f)
        val vanguardState = engine.createInitialState(vanguardProfile, 600f, 800f)
        val strikerState = engine.createInitialState(strikerProfile, 600f, 800f)

        assertTrue(vanguardState.player.maxHp > rangerState.player.maxHp)
        assertTrue(strikerState.player.moveSpeed > rangerState.player.moveSpeed)
        assertTrue(strikerState.player.attackCooldownSec < vanguardState.player.attackCooldownSec)

        // Simuliere einen vollständigen Spielablauf über mehrere Sekunden mit Bewegung & Kampf.
        var state = rangerState
        var profile = rangerProfile
        var ticks = 0
        while (!state.isGameOver && ticks < 2_000) {
            if (state.pendingLevelUp) {
                profile = profile.withUpgradedSlot(EquipmentSlot.HELM).copy(level = state.currentLevel)
                state = engine.applyProfileUpgrade(state, profile)
            }
            val input = if (ticks % 40 < 20) Vec2(0.7f, 0.2f) else Vec2(-0.7f, -0.2f)
            state = engine.step(state, deltaSec = 0.03f, moveInput = input)
            ticks++
        }

        assertTrue(state.elapsedSec > 0f)
        assertTrue(state.kills > 0)
        assertTrue(state.score > 0)
    }
}
