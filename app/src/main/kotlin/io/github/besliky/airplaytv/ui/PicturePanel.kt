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
 *
 * [videoCase] is the case the picture is in now; the mode row changes the mode of that case only.
 */
class PicturePanel(
    private val panel: ViewGroup,
    private val settings: Settings,
    private val videoCase: () -> VideoGeometry.Case,
    private val onChanged: () -> Unit,
) {

    private val rows: List<TextView> = listOf(
        panel.findViewById(R.id.pictureRotation),
        panel.findViewById(R.id.pictureMode),
    )
    private var selected = 0

    val isOpen: Boolean get() = panel.visibility == View.VISIBLE

    init {
        rows.forEachIndexed { index, row ->
            // a real focus target for the D-pad; OK on the focused row arrives as a click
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

    /** The phone turned: the rows may now show another case. */
    fun refresh() {
        if (isOpen) bind()
    }

    /** True if the key belonged to the open panel. */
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
        if (selected == 0) {
            val all = VideoGeometry.Rotation.entries
            settings.videoRotation = all[(settings.videoRotation.ordinal + direction).mod(all.size)]
        } else {
            val case = videoCase()
            val all = VideoGeometry.Mode.entries
            settings.setVideoMode(case, all[(settings.videoMode(case).ordinal + direction).mod(all.size)])
        }
        onChanged()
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
                VideoGeometry.Mode.CROP_75 -> R.string.picture_crop_75
            },
        )
        val rotation = when (val value = settings.videoRotation) {
            VideoGeometry.Rotation.AUTO -> context.getString(R.string.picture_rotation_auto)
            VideoGeometry.Rotation.ORIGINAL -> context.getString(R.string.picture_original)
            else -> "${value.degrees}°"
        }
        // only Auto has a mode per way of holding the phone, so only there say which one this is
        val held = when (case) {
            VideoGeometry.Case.AUTO_PORTRAIT -> context.getString(R.string.picture_portrait)
            VideoGeometry.Case.AUTO_LANDSCAPE -> context.getString(R.string.picture_landscape)
            else -> null
        }
        val values = listOf(
            context.getString(R.string.picture_rotation, rotation),
            context.getString(R.string.picture_mode, mode) + (held?.let { " ($it)" } ?: ""),
        )
        rows.forEachIndexed { index, row ->
            row.text = values[index]
            row.isSelected = index == selected
            row.setTextColor(context.getColor(if (index == selected) R.color.picture_selected_text else R.color.text_primary))
            row.setBackgroundColor(context.getColor(if (index == selected) R.color.picture_selected else android.R.color.transparent))
        }
    }
}
