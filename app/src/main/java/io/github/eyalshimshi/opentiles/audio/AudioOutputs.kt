package io.github.eyalshimshi.opentiles.audio

import android.content.Context
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Where the sound plays: the phone's speaker, or headphones by [kind] and, for Bluetooth ones,
 * [name] (GitHub #11). [key] keeps a timing offset for each.
 */
data class AudioOutput(val key: String, val kind: Kind, val name: String?) {
    enum class Kind { SPEAKER, WIRED, USB, BLUETOOTH }

    companion object {
        val SPEAKER = AudioOutput("speaker", Kind.SPEAKER, null)
    }
}

/**
 * Follows the sound output in use (GitHub #11): Bluetooth headphones or speakers before USB and
 * wired headphones, before the phone's speaker, as Android routes music. Android lists the devices
 * and their names without any permission.
 */
class AudioOutputs(context: Context) {
    private val audioManager = context.applicationContext.getSystemService(AudioManager::class.java)
    private val state = MutableStateFlow(current())

    /** The output in use now. */
    val output: StateFlow<AudioOutput> = state.asStateFlow()

    init {
        audioManager?.registerAudioDeviceCallback(
            object : AudioDeviceCallback() {
                override fun onAudioDevicesAdded(addedDevices: Array<out AudioDeviceInfo>?) {
                    state.value = current()
                }

                override fun onAudioDevicesRemoved(removedDevices: Array<out AudioDeviceInfo>?) {
                    state.value = current()
                }
            },
            Handler(Looper.getMainLooper()),
        )
    }

    private fun current(): AudioOutput {
        val devices = audioManager?.getDevices(AudioManager.GET_DEVICES_OUTPUTS) ?: return AudioOutput.SPEAKER
        val chosen = devices
            .mapNotNull { device -> rankOf(device.type)?.let { rank -> rank to device } }
            .minByOrNull { it.first }
            ?.second
            ?: return AudioOutput.SPEAKER
        val kind = kindOf(chosen.type)
        // Wired headphones often carry the phone's own name: only Bluetooth ones are told apart by name.
        val name = if (kind == AudioOutput.Kind.BLUETOOTH) chosen.productName?.toString()?.trim().orEmpty().ifEmpty { null } else null
        val key = kind.name.lowercase() + (name?.let { ":$it" } ?: "")
        return AudioOutput(key, kind, name)
    }

    /** Lower first: the device Android plays music on when several are connected; null for those it doesn't. */
    private fun rankOf(type: Int): Int? = when {
        type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP -> 0
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && (type == AudioDeviceInfo.TYPE_BLE_HEADSET || type == AudioDeviceInfo.TYPE_BLE_SPEAKER) -> 0
        type == AudioDeviceInfo.TYPE_USB_HEADSET || type == AudioDeviceInfo.TYPE_USB_DEVICE -> 1
        type == AudioDeviceInfo.TYPE_WIRED_HEADSET || type == AudioDeviceInfo.TYPE_WIRED_HEADPHONES -> 2
        else -> null
    }

    private fun kindOf(type: Int): AudioOutput.Kind = when (type) {
        AudioDeviceInfo.TYPE_USB_HEADSET, AudioDeviceInfo.TYPE_USB_DEVICE -> AudioOutput.Kind.USB
        AudioDeviceInfo.TYPE_WIRED_HEADSET, AudioDeviceInfo.TYPE_WIRED_HEADPHONES -> AudioOutput.Kind.WIRED
        else -> AudioOutput.Kind.BLUETOOTH
    }
}
