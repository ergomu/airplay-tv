package io.github.besliky.airplaytv.ui

import android.app.Activity
import android.graphics.Matrix
import android.graphics.SurfaceTexture
import android.os.Bundle
import android.view.Choreographer
import android.view.Gravity
import android.view.KeyEvent
import android.view.Surface
import android.view.SurfaceHolder
import android.view.SurfaceView
import android.view.TextureView
import android.view.View
import android.os.Handler
import android.os.Looper
import android.widget.FrameLayout
import android.widget.TextView
import io.github.besliky.airplaytv.R
import io.github.besliky.airplaytv.Log
import io.github.besliky.airplaytv.Log.Category.DECODER
import io.github.besliky.airplaytv.Settings
import io.github.besliky.airplaytv.core.NativeBridge
import io.github.besliky.airplaytv.core.VideoGeometry
import io.github.besliky.airplaytv.service.ReceiverService
import io.github.besliky.airplaytv.service.ReceiverState

/**
 * Full-screen playback. The decoder renders straight into [surface]; this activity only
 * places the picture and shows the standby, PIN, performance and picture-control overlays
 * around it. Back ends the mirroring session.
 *
 * A SurfaceView cannot be turned, so with a fixed rotation the decoder renders into [texture]
 * instead. That costs some latency and GPU time, which is why it is not used for Auto.
 */
class MirrorActivity : Activity(), SurfaceHolder.Callback, TextureView.SurfaceTextureListener {

    private lateinit var root: FrameLayout
    private lateinit var surface: SurfaceView
    private lateinit var texture: TextureView
    private lateinit var cover: View
    private lateinit var panel: PicturePanel
    private lateinit var standby: View
    private lateinit var standbyText: TextView
    private lateinit var standbyInfo: TextView
    private lateinit var pinView: TextView
    private lateinit var overlay: TextView
    private lateinit var settings: Settings

    private lateinit var performance: PerformanceOverlay

    private val stateListener: (ReceiverState.Snapshot) -> Unit = { render(it) }

    /** The view whose surface the decoder renders into. */
    private var outputOwner: View? = null
    private var outputTarget: Surface? = null
    private var textureSurface: Surface? = null
    private var activityStarted = false
    private val recoveryHandler = Handler(Looper.getMainLooper())

    /** The stream size the screen is laid out for. */
    private var sizeWidth = 0
    private var sizeHeight = 0

    /** True if the native side holds new pictures back; otherwise [watchStream] covers them. */
    private var nativeGate = false
    private val stats = LongArray(25)
    private var streamWidth = 0L
    private var streamHeight = 0L

    /**
     * Without the native gate: the receiver counts the new stream size before it replaces the
     * decoder, so looking once per frame covers the screen before the first new picture.
     */
    private val watchStream = object : Choreographer.FrameCallback {
        override fun doFrame(frameTimeNanos: Long) {
            NativeBridge.nativeStats(stats)
            val w = stats[10]
            val h = stats[11]
            if (w > 0 && h > 0) {
                if (streamWidth > 0 && (w != streamWidth || h != streamHeight)) {
                    cover.removeCallbacks(uncover)
                    cover.visibility = View.VISIBLE
                    // in case the decoded size turns out to be the same as before
                    cover.postDelayed(uncover, UNCOVER_TIMEOUT_MS)
                }
                streamWidth = w
                streamHeight = h
            }
            Choreographer.getInstance().postFrameCallback(this)
        }
    }

    private val uncover = Runnable { cover.visibility = View.GONE }

    private val playbackRecovery = PlaybackRecovery(
        isActive = { activityStarted && ReceiverState.current.videoActive },
        recover = ::recoverDisplaySurface,
    )

    /** Runs two frames after a new size was laid out: the decoder may show its first picture. */
    private val layoutDone = Runnable {
        if (nativeGate && sizeWidth > 0) NativeBridge.nativeLayoutReady(sizeWidth, sizeHeight)
        cover.postDelayed(uncover, UNCOVER_DELAY_MS)
    }
    private val layoutApplied = Runnable { cover.postOnAnimation(layoutDone) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_mirror)
        showOverStandby()
        settings = Settings(this)
        root = findViewById(R.id.root)
        surface = findViewById(R.id.surface)
        texture = findViewById(R.id.texture)
        cover = findViewById(R.id.cover)
        panel = PicturePanel(
            panel = findViewById(R.id.picturePanel),
            settings = settings,
            videoCase = { videoCase(ReceiverState.current) },
            onChanged = ::applyPictureSettings,
            audioActive = { ReceiverState.current.audioActive },
            audioMuted = { ReceiverState.current.nowPlaying.volume == 0f },
            onMuteToggle = { ReceiverService.toggleMute(this) },
            onStop = {
                ReceiverService.disconnect(this)
                finish()
            },
        )
        standby = findViewById(R.id.standby)
        standbyText = findViewById(R.id.standbyText)
        standbyInfo = findViewById(R.id.standbyInfo)
        pinView = findViewById(R.id.pin)
        overlay = findViewById(R.id.overlay)
        performance = PerformanceOverlay(overlay)
        surface.holder.addCallback(this)
        texture.surfaceTextureListener = this
        texture.isOpaque = false
        chooseOutput()
        root.addOnLayoutChangeListener { _, left, top, right, bottom, oldLeft, oldTop, oldRight, oldBottom ->
            if (right - left != oldRight - oldLeft || bottom - top != oldBottom - oldTop) {
                root.post { layoutPicture(ReceiverState.current) }
            }
        }
        // touch screens have no OK button
        root.setOnClickListener { if (panel.isOpen) panel.close() else openPanel() }
        root.isFocusable = false
    }

    override fun onStart() {
        super.onStart()
        activityStarted = true
        playbackRecovery.start()
        // lay out and confirm again: the size may have changed while the screen was away
        sizeWidth = 0
        sizeHeight = 0
        nativeGate = NativeBridge.loaded && NativeBridge.trySetLayoutSync(true)
        streamWidth = 0
        streamHeight = 0
        if (NativeBridge.loaded && !nativeGate) Choreographer.getInstance().postFrameCallback(watchStream)
        val available = textureSurface
        if (textured && available != null) attach(texture, available)
        ReceiverState.observe(stateListener)
        performance.show(settings.performanceOverlay)
    }

    override fun onStop() {
        activityStarted = false
        playbackRecovery.stop()
        recoveryHandler.removeCallbacksAndMessages(null)
        ReceiverState.remove(stateListener)
        performance.show(false)
        panel.close()
        cover.removeCallbacks(layoutApplied)
        cover.removeCallbacks(layoutDone)
        cover.removeCallbacks(uncover)
        cover.visibility = View.GONE
        Choreographer.getInstance().removeFrameCallback(watchStream)
        if (nativeGate) NativeBridge.nativeSetLayoutSync(false)
        // a TextureView keeps its surface while stopped, but nothing would take the pictures from it
        detach(texture)
        super.onStop()
    }

    // ---- surface ----

    private fun attach(owner: View, target: Surface) {
        // handing the decoder the surface it already has may make it rebuild
        if (outputOwner === owner && outputTarget === target) return
        outputOwner = owner
        outputTarget = target
        NativeBridge.nativeSetSurface(target)
    }

    private fun detach(owner: View) {
        // the two views come and go in no fixed order; only the current one may take the output away
        if (outputOwner !== owner) return
        outputOwner = null
        NativeBridge.nativeSetSurface(null)
    }

    override fun surfaceCreated(holder: SurfaceHolder) {
        if (!textured) attach(surface, holder.surface)
    }

    override fun surfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) = Unit

    override fun surfaceDestroyed(holder: SurfaceHolder) {
        // Must be synchronous: the decoder moves to a background surface before this returns.
        detach(surface)
    }

    override fun onSurfaceTextureAvailable(st: SurfaceTexture, width: Int, height: Int) {
        val target = Surface(st)
        textureSurface = target
        layoutPicture(ReceiverState.current)
        if (textured) attach(texture, target)
    }

    override fun onSurfaceTextureSizeChanged(st: SurfaceTexture, width: Int, height: Int) {
        layoutPicture(ReceiverState.current)
    }

    override fun onSurfaceTextureDestroyed(st: SurfaceTexture): Boolean {
        detach(texture)
        textureSurface?.release()
        textureSurface = null
        return true
    }

    override fun onSurfaceTextureUpdated(st: SurfaceTexture) = Unit

    /**
     * TextureView is required for fixed rotation and UHD crop: its transform matrix applies
     * the crop geometry while keeping the decoder output surface full-screen.
     */
    private val textured: Boolean
        get() = settings.videoRotation.degrees != 0 ||
            (settings.resolution == Settings.Resolution.UHD &&
                settings.videoMode(videoCase(ReceiverState.current)) == VideoGeometry.Mode.CROP)

    private fun videoCase(s: ReceiverState.Snapshot): VideoGeometry.Case =
        VideoGeometry.Case.of(settings.videoRotation, s.videoWidth, s.videoHeight)

    /** Shows the view the rotation setting needs; the decoder follows without a restart. */
    private fun chooseOutput() {
        val useTexture = textured
        val opaqueCrop = useTexture &&
            settings.videoMode(videoCase(ReceiverState.current)) == VideoGeometry.Mode.CROP
        // CROP fills the entire TextureView. Marking it opaque avoids unnecessary alpha blending.
        // Letterbox/fit and standby transitions retain transparency.
        texture.isOpaque = opaqueCrop
        surface.visibility = if (useTexture) View.GONE else View.VISIBLE
        texture.visibility = if (useTexture) View.VISIBLE else View.GONE

        if (useTexture) {
            val target = textureSurface?.takeIf { it.isValid }
            if (target != null) {
                attach(texture, target)
            } else {
                // Do not leave the decoder writing to the now-hidden SurfaceView.
                detach(surface)
            }
        } else {
            val target = surface.holder.surface.takeIf { it.isValid }
            if (target != null) {
                // SurfaceView may have been created while TextureView was active, so
                // surfaceCreated() is not guaranteed to run again on this mode switch.
                attach(surface, target)
            } else {
                // surfaceCreated() will attach it when Android creates the visible surface.
                detach(texture)
            }
        }
    }

    /**
     * Rebinds the active decoder to the same display surface through its background sink.
     * The receiver session and audio pipeline remain untouched.
     */
    private fun recoverDisplaySurface(): Boolean {
        val owner = outputOwner ?: return false
        val target = when (owner) {
            surface -> surface.holder.surface.takeIf { it.isValid }
            texture -> textureSurface?.takeIf { it.isValid }
            else -> null
        } ?: return false

        Log.w(DECODER, "video output stalled; attempting a non-session surface rebind")
        NativeBridge.nativeSetSurface(null)
        outputOwner = null
        recoveryHandler.postDelayed({
            if (activityStarted && outputOwner == null && target.isValid) {
                attach(owner, target)
                Log.i(DECODER, "display surface rebound; decoder recovery requested")
            } else {
                Log.w(DECODER, "display surface rebind skipped because the target is no longer active")
            }
        }, 120L)
        return true
    }

    private fun applyPictureSettings() {
        chooseOutput()
        layoutPicture(ReceiverState.current)
    }

    private fun layoutPicture(s: ReceiverState.Snapshot) {
        val pw = root.width
        val ph = root.height
        if (pw <= 0 || ph <= 0) return
        val rotation = settings.videoRotation.degrees
        val box = VideoGeometry.place(
            pw, ph, s.videoWidth, s.videoHeight, settings.videoMode(videoCase(s)), rotation,
        )
        if (!textured) {
            val lp = surface.layoutParams as FrameLayout.LayoutParams
            val gravity = Gravity.TOP or Gravity.LEFT
            if (lp.width != box.width || lp.height != box.height || lp.leftMargin != box.left ||
                lp.topMargin != box.top || lp.gravity != gravity
            ) {
                lp.width = box.width
                lp.height = box.height
                lp.leftMargin = box.left
                lp.topMargin = box.top
                lp.gravity = gravity
                surface.layoutParams = lp
            }
        } else {
            // The TextureView covers the screen and shows the stream stretched over itself:
            // scale that to the picture's size before the turn, turn it, then move it into place.
            val sideways = rotation == 90 || rotation == 270
            val width = if (sideways) box.height else box.width
            val height = if (sideways) box.width else box.height
            val cx = pw / 2f
            val cy = ph / 2f
            val matrix = Matrix()
            matrix.setScale(width.toFloat() / pw, height.toFloat() / ph, cx, cy)
            matrix.postRotate(rotation.toFloat(), cx, cy)
            matrix.postTranslate(box.left + box.width / 2f - cx, box.top + box.height / 2f - cy)
            texture.setTransform(matrix)
        }
    }

    /**
     * The phone turned (or the stream changed otherwise). The decoder holds back the first picture
     * of the new size until the screen is laid out for it; the old one is covered meanwhile, so
     * neither is ever shown in the other's shape.
     */
    private fun followStreamSize(s: ReceiverState.Snapshot) {
        // Auto may crop in one way of holding the phone and not in the other
        if (textured != (texture.visibility == View.VISIBLE)) chooseOutput()
        if (s.videoWidth == sizeWidth && s.videoHeight == sizeHeight) {
            layoutPicture(s)
            return
        }
        val turning = sizeWidth > 0 && s.videoWidth > 0
        sizeWidth = s.videoWidth
        sizeHeight = s.videoHeight
        cover.removeCallbacks(layoutApplied)
        cover.removeCallbacks(layoutDone)
        cover.removeCallbacks(uncover)
        cover.visibility = if (turning) View.VISIBLE else View.GONE
        layoutPicture(s)
        panel.refresh()
        cover.postOnAnimation(layoutApplied)
    }

    // ---- state ----

    private fun render(s: ReceiverState.Snapshot) {
        val sessionOver = s.clientName == null && s.pin == null && !s.videoActive
        if (sessionOver) {
            finish()
            return
        }
        followStreamSize(s)
        panel.refresh()

        val client = s.clientName ?: "iPhone"
        val showPicture = s.videoActive && s.videoWidth > 0 && s.pin == null
        standby.visibility = if (showPicture) View.GONE else View.VISIBLE
        if (!showPicture) panel.close()
        if (s.pin != null) {
            pinView.visibility = View.VISIBLE
            pinView.text = s.pin
            standbyText.text = getString(R.string.pin_hint)
        } else {
            pinView.visibility = View.GONE
            standbyText.text = when {
                !s.videoActive && s.audioActive -> getString(R.string.playback_audio_only, client)
                s.clientName == null -> getString(R.string.playback_connecting)
                else -> getString(R.string.playback_waiting_for, client)
            }
        }
        val address = s.addresses.firstOrNull()
        standbyInfo.text = if (settings.showConnectionInfo && address != null) "${s.publishedName.ifEmpty { s.deviceName }}  ·  $address" else ""
    }

    private fun openPanel() {
        if (standby.visibility != View.VISIBLE) panel.open()
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent): Boolean {
        if (panel.isOpen && panel.onKey(keyCode)) return true
        val opens = keyCode == KeyEvent.KEYCODE_DPAD_CENTER || keyCode == KeyEvent.KEYCODE_ENTER ||
            keyCode == KeyEvent.KEYCODE_NUMPAD_ENTER || keyCode == KeyEvent.KEYCODE_MENU
        if (opens && event.repeatCount == 0) {
            openPanel()
            return true
        }
        if (keyCode == KeyEvent.KEYCODE_BACK) {
            // Back stops mirroring, like on an Apple TV.
            if (NativeBridge.loaded) NativeBridge.nativeDisconnect()
            finish()
            return true
        }
        return super.onKeyDown(keyCode, event)
    }

    private companion object {
        /** Time for the first picture of a new size to reach the screen. */
        const val UNCOVER_DELAY_MS = 100L
        const val UNCOVER_TIMEOUT_MS = 600L
    }
}
