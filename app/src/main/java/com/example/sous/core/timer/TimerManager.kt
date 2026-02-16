package com.example.sous.core.timer

import android.os.CountDownTimer

class TimerManager {

    private var countDownTimer: CountDownTimer? = null

    fun startTimer(
        durationSec: Long,
        onTick: (remainingSec: Long) -> Unit,
        onFinish: () -> Unit
    ) {
        stopTimer()
        countDownTimer = object : CountDownTimer(durationSec * 1000, 1000) {
            override fun onTick(millisUntilFinished: Long) {
                val remainingSec = (millisUntilFinished / 1000).coerceAtLeast(0)
                onTick(remainingSec)
            }

            override fun onFinish() {
                onTick(0)
                onFinish()
            }
        }.also { it.start() }
    }

    fun stopTimer() {
        countDownTimer?.cancel()
        countDownTimer = null
    }
}

