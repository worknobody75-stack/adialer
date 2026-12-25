package com.adialer.app

import android.telecom.Call
import android.telecom.InCallService

/**
 * Process-wide state for calls handed to us by Telecom. Written only by
 * [AdialerInCallService]; read by [InCallActivity] and [CallActionReceiver].
 * All access happens on the main thread.
 */
@Suppress("DEPRECATION")
object CallHolder {
    val calls = mutableListOf<Call>()
    var service: InCallService? = null
    private val listeners = mutableSetOf<() -> Unit>()

    fun addListener(l: () -> Unit) { listeners.add(l) }
    fun removeListener(l: () -> Unit) { listeners.remove(l) }
    fun notifyChanged() { listeners.toList().forEach { it() } }

    /** The call the UI should show: a ringing call wins, otherwise the first one. */
    fun primary(): Call? =
        calls.firstOrNull { it.state == Call.STATE_RINGING } ?: calls.firstOrNull()

    fun answer() { primary()?.answer(0) }

    fun hangUp() {
        val call = primary() ?: return
        if (call.state == Call.STATE_RINGING) call.reject(false, null) else call.disconnect()
    }

    fun isMuted(): Boolean = service?.callAudioState?.isMuted ?: false

    fun toggleMute() { service?.setMuted(!isMuted()) }

    fun isSpeaker(): Boolean =
        service?.callAudioState?.route == android.telecom.CallAudioState.ROUTE_SPEAKER

    fun toggleSpeaker() {
        val route = if (isSpeaker()) android.telecom.CallAudioState.ROUTE_WIRED_OR_EARPIECE
        else android.telecom.CallAudioState.ROUTE_SPEAKER
        service?.setAudioRoute(route)
    }

    fun toggleHold() {
        val call = primary() ?: return
        if (call.state == Call.STATE_HOLDING) call.unhold() else call.hold()
    }

    fun sendDtmf(digit: Char) {
        val call = primary() ?: return
        call.playDtmfTone(digit)
        call.stopDtmfTone()
    }
}
