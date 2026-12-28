package io.github.besliky.airplaytv.ui

import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import io.github.besliky.airplaytv.R
import io.github.besliky.airplaytv.Settings

/**
 * Picture status and rotation controls over the running video.
 * Remote: Left/Right or OK changes rotation; Back closes. Touch: tap Rotation.
 */
class PicturePanel(
    private val panel: ViewGroup,
    private val settings: Settings,
    private val onChanged: () -> Unit,
) {
    private val modeRow: TextView = panel.findViewById(R.id.pictureMode)
    private val rotationRow: TextView = panel.findViewById(R.id.pictureRotation)

    val isOpen: Boolean get() = panel.visibility == View.VISIBLE

    init {
        // Picture mode is informational; Rotation is the only adjustable row.
        modeRow.isFocusable = false
        rotationRow.isFocusable = true
        rotationRow.isFocusableInTouchMode = true
        rotationRow.setOnClickListener { changeRotation(1) }
    }

    fun open() {
        panel.visibility = View.VISIBLE
        bind()
        // Give the D-pad a real focus target as soon as the panel opens.
        rotationRow.requestFocus()
    }

    fun close() {
        panel.visibility = View.GONE
    }

    fun onKey(keyCode: Int): Boolean {
        when (keyCode) {
            KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_DOWN -> Unit
            KeyEvent.KEYCODE_DPAD_LEFT -> changeRotation(-1)
            KeyEvent.KEYCODE_DPAD_RIGHT,
            KeyEvent.KEYCODE_DPAD_CENTER,
            KeyEvent.KEYCODE_ENTER,
            KeyEvent.KEYCODE_NUMPAD_ENTER -> changeRotation(1)
            KeyEvent.KEYCODE_BACK, KeyEvent.KEYCODE_MENU -> close()
            else -> return false
        }
        return true
    }

    private fun changeRotation(direction: Int) {
        val rotations = listOf(0, 90, 180, 270)
        val index = rotations.indexOf(settings.videoRotation).coerceAtLeast(0)
        settings.videoRotation = rotations[(index + direction).mod(rotations.size)]
        bind()
        onChanged()
    }

    private fun bind() {
        val context = panel.context
        val automatic = settings.videoRotation == 0
        val mode = context.getString(
            if (automatic) R.string.picture_original else R.string.picture_stretch,
        )
        modeRow.text = context.getString(R.string.picture_mode, mode)
        rotationRow.text = context.getString(
            R.string.picture_rotation,
            if (automatic) context.getString(R.string.picture_rotation_auto) else "${settings.videoRotation}°",
        )
        modeRow.setTextColor(context.getColor(R.color.text_secondary))
        modeRow.setBackgroundColor(context.getColor(android.R.color.transparent))
        rotationRow.setTextColor(context.getColor(R.color.picture_selected_text))
        rotationRow.setBackgroundColor(context.getColor(R.color.picture_selected))
    }
}
