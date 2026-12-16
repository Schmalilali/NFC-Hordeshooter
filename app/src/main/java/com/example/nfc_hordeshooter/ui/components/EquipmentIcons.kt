package com.example.nfc_hordeshooter.ui.components

import androidx.annotation.DrawableRes
import com.example.nfc_hordeshooter.R
import com.example.nfc_hordeshooter.data.CharacterArchetype

/**
 * Liefert das 2D-Sprite aus `res/drawable/` für einen der drei Charakter-Archetypen.
 */
@DrawableRes
fun CharacterArchetype.spriteRes(): Int = when (this) {
    CharacterArchetype.CYBER_RANGER -> R.drawable.sprite_player
    CharacterArchetype.IRON_VANGUARD -> R.drawable.sprite_player_vanguard
    CharacterArchetype.VOLT_STRIKER -> R.drawable.sprite_player_striker
}
