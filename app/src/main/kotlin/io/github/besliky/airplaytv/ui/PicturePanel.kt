package io.github.besliky.airplaytv.ui

import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import io.github.besliky.airplaytv.R
import io.github.besliky.airplaytv.Settings
import io.github.besliky.airplaytv.core.VideoGeometry

/**
 * The picture controls over the running video, so every change is seen at once. Remote: Up and
 * Down choose a row, Left and Right change it, OK steps through it, Back closes. Touch: tap a row.
 */
class PicturePanel(
    private val panel: ViewGroup,
    private val settings: Settings,
    private val onChanged: () -> Unit,
) {

    private val rows: List<TextView> = listOf(
        panel.findViewById(R.id.pictureMode),
        panel.findViewById(R.id.pictureX),
        panel.findViewById(R.id.pictureY),
        panel.findViewById(R.id.pictureRotation),
        panel.findViewById(R.id.pictureReset),
    )
    private var selected = 0

    val isOpen: Boolean get() = panel.visibility == View.VISIBLE

    init {
        rows.forEachIndexed { index, row ->
            row.setOnClickListener {
                selected = index
                change(1, wrap = true)
            }
            // the activity handles the keys; a focused row would swallow them
            row.isFocusable = false
        }
    }

    fun open() {
        selected = 0
        panel.visibility = View.VISIBLE
        bind()
    }

    fun close() {
        panel.visibility = View.GONE
    }

    /** True if the key belonged to the open panel. */
    fun onKey(keyCode: Int): Boolean {
        when (keyCode) {
            KeyEvent.KEYCODE_DPAD_UP -> select(-1)
            KeyEvent.KEYCODE_DPAD_DOWN -> select(1)
            KeyEvent.KEYCODE_DPAD_LEFT -> change(-1, wrap = false)
            KeyEvent.KEYCODE_DPAD_RIGHT -> change(1, wrap = false)
            KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER -> change(1, wrap = true)
            KeyEvent.KEYCODE_BACK, KeyEvent.KEYCODE_MENU -> close()
            else -> return false
        }
        return true
    }

    private fun select(by: Int) {
        selected = (selected + by).mod(rows.size)
        bind()
    }

    private fun change(direction: Int, wrap: Boolean) {
        when (selected) {
            0 -> {
                val modes = VideoGeometry.Mode.entries
                settings.videoMode = modes[(settings.videoMode.ordinal + direction).mod(modes.size)]
            }
            1 -> settings.videoPositionX = step(settings.videoPositionX, direction, wrap)
            2 -> settings.videoPositionY = step(settings.videoPositionY, direction, wrap)
            3 -> {
                val all = VideoGeometry.ROTATIONS
                settings.videoRotation = all[(all.indexOf(settings.videoRotation) + direction).mod(all.size)]
            }
            4 -> {
                settings.videoMode = VideoGeometry.Mode.FIT
                settings.videoPositionX = 0
                settings.videoPositionY = 0
                settings.videoRotation = 0
            }
        }
        bind()
        onChanged()
    }

    /** OK and touch only go one way, so past the end they start again at the other end. */
    private fun step(value: Int, direction: Int, wrap: Boolean): Int {
        val next = value + direction * VideoGeometry.POSITION_STEP
        return if (wrap && next > VideoGeometry.POSITION_LIMIT) -VideoGeometry.POSITION_LIMIT else next
    }

    private fun bind() {
        val context = panel.context
        val mode = context.getString(
            when (settings.videoMode) {
                VideoGeometry.Mode.FIT -> R.string.picture_fit
                VideoGeometry.Mode.FILL -> R.string.picture_fill
                VideoGeometry.Mode.STRETCH -> R.string.picture_stretch
                VideoGeometry.Mode.ORIGINAL -> R.string.picture_original
            },
        )
        val rotation = settings.videoRotation
        val values = listOf(
            context.getString(R.string.picture_mode, mode),
            context.getString(R.string.picture_position_x, settings.videoPositionX),
            context.getString(R.string.picture_position_y, settings.videoPositionY),
            context.getString(
                R.string.picture_rotation,
                if (rotation == 0) context.getString(R.string.picture_rotation_auto) else "$rotation°",
            ),
            context.getString(R.string.picture_reset),
        )
        rows.forEachIndexed { index, row ->
            row.text = values[index]
            row.isSelected = index == selected
            row.setTextColor(context.getColor(if (index == selected) R.color.picture_selected_text else R.color.text_primary))
            row.setBackgroundColor(context.getColor(if (index == selected) R.color.picture_selected else android.R.color.transparent))
        }
    }
}
