package io.github.besliky.airplaytv.ui

import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import io.github.besliky.airplaytv.R
import io.github.besliky.airplaytv.Settings
import io.github.besliky.airplaytv.core.VideoGeometry

/**
 * Live playback controls. D-pad Up/Down selects a row; Left/Right or OK activates it.
 * Back closes the panel. Picture changes are applied without restarting the stream.
 */
class PicturePanel(
    private val panel: ViewGroup,
    private val settings: Settings,
    private val videoCase: () -> VideoGeometry.Case,
    private val onChanged: () -> Unit,
    private val audioActive: () -> Boolean,
    private val audioMuted: () -> Boolean,
    private val onMuteToggle: () -> Unit,
    private val onStop: () -> Unit,
) {
    private val rows: List<TextView> = listOf(
        panel.findViewById(R.id.pictureRotation),
        panel.findViewById(R.id.pictureMode),
        panel.findViewById(R.id.pictureAudio),
        panel.findViewById(R.id.pictureStop),
    )
    private var selected = 0

    val isOpen: Boolean get() = panel.visibility == View.VISIBLE

    init {
        rows.forEachIndexed { index, row ->
            row.isFocusable = true
            row.isFocusableInTouchMode = true
            row.setOnFocusChangeListener { _, focused ->
                if (focused && selected != index) {
                    selected = index
                    bind()
                }
            }
            row.setOnClickListener {
                selected = index
                change(1)
            }
        }
    }

    fun open() {
        selected = 0
        panel.visibility = View.VISIBLE
        bind()
        rows[selected].requestFocus()
    }

    fun close() {
        panel.visibility = View.GONE
    }

    fun refresh() {
        if (isOpen) bind()
    }

    fun onKey(keyCode: Int): Boolean {
        when (keyCode) {
            KeyEvent.KEYCODE_DPAD_UP -> select(-1)
            KeyEvent.KEYCODE_DPAD_DOWN -> select(1)
            KeyEvent.KEYCODE_DPAD_LEFT -> change(-1)
            KeyEvent.KEYCODE_DPAD_RIGHT,
            KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER -> change(1)
            KeyEvent.KEYCODE_BACK, KeyEvent.KEYCODE_MENU -> close()
            else -> return false
        }
        return true
    }

    private fun select(by: Int) {
        selected = (selected + by).mod(rows.size)
        rows[selected].requestFocus()
        bind()
    }

    private fun change(direction: Int) {
        when (selected) {
            0 -> {
                val all = VideoGeometry.Rotation.entries
                settings.videoRotation = all[(settings.videoRotation.ordinal + direction).mod(all.size)]
                onChanged()
            }
            1 -> {
                val case = videoCase()
                val all = VideoGeometry.Mode.entries
                settings.setVideoMode(case, all[(settings.videoMode(case).ordinal + direction).mod(all.size)])
                onChanged()
            }
            2 -> if (audioActive()) onMuteToggle()
            3 -> onStop()
        }
        bind()
    }

    private fun bind() {
        val context = panel.context
        val case = videoCase()
        val mode = context.getString(
            when (settings.videoMode(case)) {
                VideoGeometry.Mode.ORIGINAL -> R.string.picture_original
                VideoGeometry.Mode.STRETCH -> R.string.picture_stretch
                VideoGeometry.Mode.CROP -> R.string.picture_crop
            },
        )
        val rotation = when (val value = settings.videoRotation) {
            VideoGeometry.Rotation.AUTO -> context.getString(R.string.picture_rotation_auto)
            VideoGeometry.Rotation.ORIGINAL -> context.getString(R.string.picture_rotation_original)
            else -> "${value.degrees}°"
        }
        val held = when (case) {
            VideoGeometry.Case.AUTO_PORTRAIT -> context.getString(R.string.picture_portrait)
            VideoGeometry.Case.AUTO_LANDSCAPE -> context.getString(R.string.picture_landscape)
            else -> null
        }
        val audio = if (!audioActive()) {
            context.getString(R.string.picture_audio_unavailable)
        } else {
            context.getString(
                R.string.picture_audio,
                context.getString(if (audioMuted()) R.string.picture_audio_muted else R.string.picture_audio_on),
            )
        }
        val values = listOf(
            context.getString(R.string.picture_rotation, rotation),
            context.getString(R.string.picture_mode, mode) + (held?.let { " ($it)" } ?: ""),
            audio,
            context.getString(R.string.picture_stop),
        )
        rows.forEachIndexed { index, row ->
            row.text = values[index]
            row.isEnabled = index != 2 || audioActive()
            row.alpha = if (row.isEnabled) 1f else 0.5f
            row.isSelected = index == selected
            row.setTextColor(context.getColor(if (index == selected) R.color.picture_selected_text else R.color.text_primary))
            row.setBackgroundColor(context.getColor(if (index == selected) R.color.picture_selected else android.R.color.transparent))
        }
    }
}
