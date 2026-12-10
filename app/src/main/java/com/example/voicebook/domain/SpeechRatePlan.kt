package com.example.voicebook.domain

/** One synthesis timebase per queue; live changes stretch that same PCM without resetting it. */
data class SpeechRatePlan private constructor(val synthesisRate: Float) {
    fun playbackSpeed(requestedRate: Float): Float = safeRate(requestedRate) / synthesisRate

    companion object {
        private fun safeRate(rate: Float) = if(rate.isFinite()) rate.coerceIn(.5f,2.5f) else 1f
        fun start(rate: Float) = SpeechRatePlan(safeRate(rate).coerceAtLeast(1f))
    }
}
