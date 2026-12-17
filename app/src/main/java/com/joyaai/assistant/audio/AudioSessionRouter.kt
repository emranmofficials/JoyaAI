package com.joyaai.assistant.audio

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioDeviceInfo
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.Build

/**
 * Platform abstraction so communication routing & restoration can be unit-tested on JVM
 * while driving real Android AudioManager on devices.
 */
interface AudioRoutingBackend {
    val sdkInt: Int
    fun getMode(): Int
    fun setMode(mode: Int)
    fun isSpeakerphoneOn(): Boolean
    fun setSpeakerphoneOn(on: Boolean)
    fun hasExternalCommunicationOutput(): Boolean
    fun routeBuiltinSpeakerApi31(): Boolean
    fun clearCommunicationDeviceApi31()
    fun requestVoiceCommunicationFocus(): Boolean
    fun abandonVoiceCommunicationFocus()
}

private class AndroidAudioRoutingBackend(context: Context) : AudioRoutingBackend {
    private val audioManager =
        context.applicationContext.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private var focusRequest: AudioFocusRequest? = null

    override val sdkInt: Int
        get() = Build.VERSION.SDK_INT

    override fun getMode(): Int = runCatching { audioManager.mode }.getOrDefault(AudioManager.MODE_NORMAL)

    override fun setMode(mode: Int) {
        audioManager.mode = mode
    }

    @Suppress("DEPRECATION")
    override fun isSpeakerphoneOn(): Boolean = audioManager.isSpeakerphoneOn

    @Suppress("DEPRECATION")
    override fun setSpeakerphoneOn(on: Boolean) {
        audioManager.isSpeakerphoneOn = on
    }

    override fun hasExternalCommunicationOutput(): Boolean {
        val devices = audioManager.getDevices(AudioManager.GET_DEVICES_OUTPUTS)
        return devices.any { dev ->
            when (dev.type) {
                AudioDeviceInfo.TYPE_WIRED_HEADSET,
                AudioDeviceInfo.TYPE_WIRED_HEADPHONES,
                AudioDeviceInfo.TYPE_USB_HEADSET,
                AudioDeviceInfo.TYPE_USB_DEVICE,
                AudioDeviceInfo.TYPE_BLUETOOTH_SCO,
                AudioDeviceInfo.TYPE_BLUETOOTH_A2DP,
                AudioDeviceInfo.TYPE_BLE_HEADSET,
                AudioDeviceInfo.TYPE_HEARING_AID -> true
                else -> false
            }
        }
    }

    override fun routeBuiltinSpeakerApi31(): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return false
        val speaker = audioManager.availableCommunicationDevices.firstOrNull {
            it.type == AudioDeviceInfo.TYPE_BUILTIN_SPEAKER
        } ?: return false
        val routed = audioManager.setCommunicationDevice(speaker)
        if (!routed) {
            audioManager.clearCommunicationDevice()
        }
        return routed
    }

    override fun clearCommunicationDeviceApi31() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            audioManager.clearCommunicationDevice()
        }
    }

    override fun requestVoiceCommunicationFocus(): Boolean {
        val attrs = AudioAttributes.Builder()
            .setUsage(AudioEchoPolicy.PLAYBACK_USAGE)
            .setContentType(AudioEchoPolicy.PLAYBACK_CONTENT_TYPE)
            .build()

        val req = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
            .setAudioAttributes(attrs)
            .setOnAudioFocusChangeListener { }
            .build()
        focusRequest = req
        return audioManager.requestAudioFocus(req) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED
    }

    override fun abandonVoiceCommunicationFocus() {
        focusRequest?.let { audioManager.abandonAudioFocusRequest(it) }
        focusRequest = null
    }
}

/**
 * Manages audio focus, communication mode, and speakerphone routing so hardware AEC
 * cancels speaker output when no external headset is connected.
 */
class AudioSessionRouter(
    private val backend: AudioRoutingBackend
) {
    constructor(context: Context) : this(AndroidAudioRoutingBackend(context))

    private var previousSpeakerphoneOn: Boolean = false
    @Volatile
    private var active = false

    fun isActive(): Boolean = active

    fun acquire() {
        if (active) return
        active = true
        previousSpeakerphoneOn = runCatching { backend.isSpeakerphoneOn() }.getOrDefault(false)

        runCatching { backend.requestVoiceCommunicationFocus() }
        runCatching { backend.setMode(AudioEchoPolicy.COMMUNICATION_MODE) }
        routeOutput()
    }

    fun routeOutput() {
        val hasExternalHeadset = runCatching { backend.hasExternalCommunicationOutput() }.getOrDefault(false)
        if (backend.sdkInt >= Build.VERSION_CODES.S) {
            runCatching {
                if (!hasExternalHeadset) {
                    backend.routeBuiltinSpeakerApi31()
                } else {
                    backend.clearCommunicationDeviceApi31()
                }
            }
        } else {
            runCatching {
                backend.setSpeakerphoneOn(!hasExternalHeadset)
            }
        }
    }

    fun release() {
        if (!active) return
        active = false
        runCatching {
            if (backend.sdkInt >= Build.VERSION_CODES.S) {
                backend.clearCommunicationDeviceApi31()
            } else {
                backend.setSpeakerphoneOn(previousSpeakerphoneOn)
            }
        }
        runCatching { backend.setMode(AudioEchoPolicy.NORMAL_MODE) }
        runCatching { backend.abandonVoiceCommunicationFocus() }
    }
}
