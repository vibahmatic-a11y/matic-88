package com.example.video

import android.media.audiofx.Equalizer
import android.media.audiofx.LoudnessEnhancer
import kotlin.math.roundToInt

enum class VmEqPreset(
    val title: String,
    val bandWeights: List<Float>,
) {
    FLAT("Flat", listOf(0f, 0f, 0f, 0f, 0f)),
    CINEMA_BASS("Cinema Bass", listOf(0.85f, 0.45f, 0.05f, 0.35f, 0.55f)),
    CRYSTAL_VOICE("Crystal Voice", listOf(-0.25f, 0.25f, 0.85f, 0.65f, 0.2f)),
    NIGHT_MODE("Night Mode", listOf(-0.55f, 0.3f, 0.7f, 0.35f, -0.35f)),
    CLUB_BOOST("Club 3x", listOf(1.0f, 0.65f, 0.2f, 0.65f, 0.9f)),
}

class VmVideoAudioEngine {
    private var attachedSessionId: Int = 0
    private var equalizer: Equalizer? = null
    private var loudnessEnhancer: LoudnessEnhancer? = null

    fun attach(
        audioSessionId: Int,
        preset: VmEqPreset,
        boostPercent: Int,
    ) {
        if (audioSessionId <= 0) return
        if (attachedSessionId != audioSessionId) {
            release()
            attachedSessionId = audioSessionId
            try {
                equalizer = Equalizer(0, audioSessionId).apply { enabled = true }
            } catch (_: Exception) {
                equalizer = null
            }
            try {
                loudnessEnhancer = LoudnessEnhancer(audioSessionId).apply { enabled = true }
            } catch (_: Exception) {
                loudnessEnhancer = null
            }
        }
        applyPreset(preset)
        applyBoost(boostPercent)
    }

    fun applyPreset(preset: VmEqPreset) {
        val eq = equalizer ?: return
        try {
            val bands = eq.numberOfBands.toInt()
            if (bands <= 0) return
            val range = eq.bandLevelRange
            val minMb = range[0].toInt()
            val maxMb = range[1].toInt()
            val weights = preset.bandWeights
            for (b in 0 until bands) {
                val weightIdx = ((b.toFloat() / bands.coerceAtLeast(1)) * weights.size).toInt()
                    .coerceIn(0, weights.lastIndex)
                val weight = weights[weightIdx]
                val targetMb = if (weight >= 0f) {
                    (maxMb * weight).roundToInt()
                } else {
                    (-minMb * weight).roundToInt()
                }.coerceIn(minMb, maxMb)
                eq.setBandLevel(b.toShort(), targetMb.toShort())
            }
        } catch (_: Exception) {
        }
    }

    fun applyBoost(boostPercent: Int) {
        val enhancer = loudnessEnhancer ?: return
        try {
            // boostPercent 100 = normal (0 mB), 200 = +1500 mB extra loudness gain
            val clamped = boostPercent.coerceIn(100, 200)
            val gainMb = ((clamped - 100) * 15).coerceIn(0, 1500)
            enhancer.setTargetGain(gainMb)
            enhancer.enabled = gainMb > 0
        } catch (_: Exception) {
        }
    }

    fun release() {
        attachedSessionId = 0
        try {
            equalizer?.release()
        } catch (_: Exception) {
        }
        equalizer = null
        try {
            loudnessEnhancer?.release()
        } catch (_: Exception) {
        }
        loudnessEnhancer = null
    }
}
