package com.example.adb

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.app.RemoteInput

/**
 * Handles inline RemoteInput 6-digit pairing code submission and Stop action
 * from the Shizuku-style Wireless Debugging pairing notification.
 * Uses goAsync() so TLS + SPAKE2 + ADB connect completes reliably while Settings is foregrounded.
 */
class AdbPairingReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        when (intent?.action) {
            WirelessDebuggingManager.ACTION_PAIRING_REPLY -> {
                val results = RemoteInput.getResultsFromIntent(intent)
                val code = results?.getCharSequence(WirelessDebuggingManager.KEY_PAIRING_CODE)?.toString()
                if (!code.isNullOrBlank()) {
                    val pendingResult = goAsync()
                    WirelessDebuggingManager.submitPairingCode(
                        context = context,
                        rawCode = code,
                        onComplete = { pendingResult.finish() }
                    )
                }
            }
            WirelessDebuggingManager.ACTION_PAIRING_STOP -> {
                WirelessDebuggingManager.stopPairingSession(context)
            }
        }
    }
}
