/*
 * Native Android host for the AMLBG renderer (AGPL-3.0-only).
 * Original shader programs: assets/amlbg, from the AMLBG module included in
 * lyricsflow/player-core (yourLyrics). Original Catmull-Clark grid data from
 * Pear-Wall, matching the AMLBG portrait 1, 2, 3/4, 5 and landscape presets.
 * Changes: EGL/TextureView host, Android bitmap upload, lifecycle and audio bridge.
 */
package mx.starsplayer.music

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Matrix
import android.graphics.SurfaceTexture
import android.opengl.EGL14
import android.opengl.EGLExt
import android.opengl.GLES30 as G
import android.opengl.GLUtils
import android.util.Log
import android.view.Surface
import android.view.TextureView
import android.view.View
import androidx.compose.runtime.*
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.constrainHeight
import androidx.compose.ui.unit.constrainWidth
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import mx.starsplayer.music.pearfluid.PearMeshMesh
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.*

/** The previously accepted third pair remains the default before a song is known. */
internal const val DefaultAmlbgPairIndex = 2

/** Stable FNV-1a over the song ID. All five original pairs remain available,
 * but the preferred third/fourth pairs receive 97% of the weighted buckets.
 * This is deterministic selection, not an inferred cover-suitability score. */
internal fun amlbgPairForSeed(seed: String): Int {
    if (seed.isBlank()) return DefaultAmlbgPairIndex
    var hash = 0xcbf29ce484222325uL
    for (byte in seed.encodeToByteArray()) {
        hash = (hash xor (byte.toInt() and 0xff).toULong()) * 0x100000001b3uL
    }
    return amlbgPairForBucket((hash % 1000uL).toInt())
}

internal fun amlbgPairForBucket(bucket: Int): Int = when (bucket.coerceIn(0, 999)) {
    in 0..9 -> 0
    in 10..19 -> 1
    in 20..504 -> 2
    in 505..989 -> 3
    else -> 4
}

/** The upstream third and fourth portrait pairs share the same grid data.
 * Pear's four distinct portrait pairs therefore use the 0,1,2,2,3 mapping.
 * There is no separate tablet grid: both handheld and tablet landscape use
 * the five original wide meshes, projected into their actual viewport aspect. */
internal fun amlbgMeshPreset(pair: Int, landscape: Boolean): Int =
    if (landscape) pair.coerceIn(0, 4) else when (pair.coerceIn(0, 4)) { 3 -> 2; 4 -> 3; else -> pair.coerceIn(0, 2) }

/** Native view geometry and buffer geometry must agree. TextureView/HWUI can reset
 * its SurfaceTexture default buffer size on resume to the measured view size. */
/** Preserve the original handset Gaussian scale in the tablet's larger logical
 * viewport. Only the already downsampled intermediate textures change; final
 * EGL output, grid geometry, color grading and beat response remain native. */
internal fun amlbgWorkingViewport(w: Int, h: Int, density: Float): IntSize {
    val d = density.takeIf { it.isFinite() && it > 0f } ?: 1f
    val short = min(w, h).coerceAtLeast(1) / d
    val normalization = if (short >= 600f) 360f / short else 1f
    return IntSize((w / d / 4f * normalization).roundToInt().coerceAtLeast(1),
        (h / d / 4f * normalization).roundToInt().coerceAtLeast(1))
}
/** Preserve the native projection on narrow handset and 4:3 tablet displays. */
internal fun amlbgDrawableAspect(width: Int, height: Int): Float =
    width.coerceAtLeast(1).toFloat() / height.coerceAtLeast(1)

internal fun amlbgArtworkProjectionScale(aspect: Float, horizontal: Boolean): Float =
    if (horizontal) (if (aspect < 1f) 1f / aspect else 1f)
    else (if (aspect >= 1f) aspect else 1f)

internal fun amlbgDrawableDimension(eglPixels: Int?, measuredPixels: Int): Int =
    eglPixels?.takeIf { it > 0 } ?: measuredPixels.coerceAtLeast(1)

/** Keep a stable full-resolution native surface for the whole player session.
 * The display layer scales to the changing shell, without reallocating buffers. */
internal fun Modifier.amlbgFixedViewport(widthPx: Int, heightPx: Int): Modifier = layout { measurable, constraints ->
    val w = widthPx.coerceAtLeast(1)
    val h = heightPx.coerceAtLeast(1)
    val shellW = constraints.constrainWidth(w)
    val shellH = constraints.constrainHeight(h)
    val child = measurable.measure(Constraints.fixed(w, h))
    layout(shellW, shellH) {
        child.placeWithLayer(0, 0) {
            transformOrigin = TransformOrigin(0f, 0f)
            scaleX = shellW.toFloat() / w
            scaleY = shellH.toFloat() / h
        }
    }
}

/** Original 48-band analysis publishes low, mid, high, overall in order. */
internal fun amlbgLiveEnergy(packed: Int): FloatArray =
    FloatArray(4) { i -> ((packed ushr (8 * i)) and 255) / 255f }

/**
 * A standing renderer retains its EGL context and the last submitted frame, but
 * waits for an actual input/geometry change instead of polling at 20 Hz.
 * The caller snapshots the revision before reading inputs, so a change between
 * the read and wait cannot be lost.
 */
internal class AmlbgRenderWake {
    private val monitor = Object()
    private var revision = 0L
    fun revision(): Long = synchronized(monitor) { revision }
    fun signal() = synchronized(monitor) {
        revision++
        monitor.notifyAll()
    }
    fun awaitChange(observed: Long, running: () -> Boolean) = synchronized(monitor) {
        while (revision == observed && running()) monitor.wait()
    }
}

private data class AmlbgInputs(val artwork: Bitmap?, val lyrics: Boolean, val active: Boolean, val pair: Int = DefaultAmlbgPairIndex, val landscape: Boolean = false, val viewportWidth: Int = 0, val viewportHeight: Int = 0, val resumed: Boolean = false, val resumeEpoch: Int = 0, val seed: String = "")

private data class AmlbgStandingFrame(val seed: String, val bitmap: Bitmap)
private data class AmlbgMotionState(
    val time: Double, val pinch: Float, val radius: Float, val saturation: Float,
    val initialized: Boolean, val breath: AmlbgBreathResponse
)
@Composable
internal fun AmlbgBackground(
    artwork: Bitmap?, lyrics: Boolean, audioActive: Boolean, seed: String, landscape: Boolean, viewportWidth: Int, viewportHeight: Int, animating: Boolean,
    liveOutputBands: () -> Int, modifier: Modifier = Modifier,
    onOpaqueFrame: (Boolean) -> Unit = {},
) {
    val owner = LocalLifecycleOwner.current
    var resumed by remember { mutableStateOf(owner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) }
    var view by remember { mutableStateOf<AmlbgTextureView?>(null) }
    var resumeEpoch by remember(owner) { mutableIntStateOf(0) }
    var standingFrame by remember { mutableStateOf<AmlbgStandingFrame?>(null) }
    var handoffFrame by remember { mutableStateOf<AmlbgStandingFrame?>(null) }
    val standingAlpha = remember(standingFrame) { Animatable(1f) }
    LaunchedEffect(standingFrame, handoffFrame) {
        val frame = standingFrame ?: return@LaunchedEffect
        if (frame !== handoffFrame) { standingAlpha.snapTo(1f); return@LaunchedEffect }
        // Reveal only after the new surface has consumed a current-epoch buffer.
        // Draw the old image ABOVE the native layer until the handoff completes.
        withFrameNanos { }
        standingAlpha.animateTo(0f, tween(120))
        if (standingFrame === frame) {
            standingFrame = null
            handoffFrame = null
        }
    }
    val liveBands by rememberUpdatedState(liveOutputBands)
    val reportOpaque by rememberUpdatedState(onOpaqueFrame)
    val pair = remember(seed) { amlbgPairForSeed(seed) }
    DisposableEffect(owner) {
        val obs = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_PAUSE) view?.captureStandingFrame()
            if (event == Lifecycle.Event.ON_RESUME) resumeEpoch++
            resumed = owner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)
        }
        owner.lifecycle.addObserver(obs)
        onDispose { owner.lifecycle.removeObserver(obs) }
    }
    Box(modifier) {
        AndroidView(
            factory = { ctx -> AmlbgTextureView(ctx, { frame ->
                handoffFrame = null
                standingFrame = frame
            }, { frame -> handoffFrame = frame }, { reportOpaque(it) }).also { view = it } },
            modifier = Modifier.fillMaxSize(),
            update = { it.input = AmlbgInputs(artwork, lyrics, resumed && animating, pair, landscape, viewportWidth, viewportHeight, resumed, resumeEpoch, seed) },
            onRelease = { it.shutdown(); if (view === it) { reportOpaque(false); view = null } }
        )
        standingFrame?.takeIf { it.seed == seed }?.let { frame ->
            Image(frame.bitmap.asImageBitmap(), contentDescription = null,
                modifier = Modifier.fillMaxSize().graphicsLayer {
                    // Keep the underlying TextureView participating in HWUI even
                    // while the captured frame covers it.
                    alpha = standingAlpha.value * .999f
                },
                contentScale = ContentScale.FillBounds)
        }
    }
    // The effect captures the exact native view: disposing/replacing this
    // composition cannot leave an old producer alive. Pause/collapse do not
    // dispose it, so the retained buffer and fluid phase remain available.
    val disposalTarget = view
    DisposableEffect(disposalTarget) {
        onDispose { disposalTarget?.shutdown() }
    }
    LaunchedEffect(view, audioActive, resumed, animating) {
        val target = view ?: return@LaunchedEffect
        if (!audioActive || !resumed || !animating) { target.energy = FloatArray(4); return@LaunchedEffect }
        var last = 0L
        try {
            while (true) {
                val now = withFrameNanos { it }
                if (now - last >= 32_000_000L) {
                    // Use the same timestamped PCM meter in Debug and Release,
                    // including regular playback. Zero means silence or no output.
                    target.energy = amlbgLiveEnergy(liveBands())
                    last = now
                }
            }
        } finally { target.energy = FloatArray(4) }
    }
}

/** All live GL work runs on one private thread; one standing frame is copied only on pause. */
private class AmlbgTextureView(context: Context, private val onStandingFrame: (AmlbgStandingFrame?) -> Unit,
    private val onHandoffFrame: (AmlbgStandingFrame) -> Unit,
    private val onOpaqueFrame: (Boolean) -> Unit) : TextureView(context), TextureView.SurfaceTextureListener {
    @Volatile var input = AmlbgInputs(null, false, false)
        set(value) {
            if (field != value) {
                field = value
                worker?.signalInputs()
            }
        }
    @Volatile var energy = FloatArray(4)
    private var worker: Worker? = null
    private var retiringWorker: Worker? = null
    private var retainedFrame: AmlbgStandingFrame? = null
    private var awaitingFirstBuffer = true
    @Volatile private var presentedEpoch = -1
    @Volatile private var retainedMotion: AmlbgMotionState? = null
    init {
        isForceDarkAllowed = false
        isOpaque = true
        animate().cancel()
        alpha = 0.001f
        isClickable = false
        isFocusable = false
        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        surfaceTextureListener = this
    }
    /** Capture just once on leaving an expanded player, not per animation frame. */
    fun captureStandingFrame() {
        val current = input
        if ((!current.active && !current.lyrics) || !isAvailable || alpha < .99f || width <= 0 || height <= 0) return
        val bitmap = runCatching { getBitmap(width, height) }.getOrNull() ?: return
        // TextureView may fail to copy a released buffer. Do not use a black
        // placeholder in place of the original palette.
        val valid = bitmap.getPixel(bitmap.width / 2, bitmap.height / 2) and 0x00ffffff != 0 ||
            bitmap.getPixel(bitmap.width / 4, bitmap.height / 4) and 0x00ffffff != 0
        if (!valid) { bitmap.recycle(); return }
        retainedFrame = AmlbgStandingFrame(current.seed, bitmap)
        onStandingFrame(retainedFrame)
        Log.i("StarsAmlbg", "Standing frame captured for foreground handoff")
    }

    override fun onSurfaceTextureAvailable(st: SurfaceTexture, w: Int, h: Int) {
        onOpaqueFrame(retainedFrame?.seed == input.seed)
        shutdown()
        animate().cancel()
        alpha = 0.001f
        awaitingFirstBuffer = true
        presentedEpoch = -1
        // The Android view is measured at the full native viewport resolution.
        // Do not override SurfaceTexture sizing to a different value.
        Log.i("StarsAmlbg","Surface available ${w}x${h}, buffer ${w}x${h}")
        onStandingFrame(retainedFrame?.takeIf { it.seed == input.seed })
        worker = Worker(st, w, h, retiringWorker).also { it.start() }
    }
    override fun onSurfaceTextureSizeChanged(st: SurfaceTexture, w: Int, h: Int) {
        worker?.let { it.width = w; it.height = h; it.signalInputs() }
    }
    override fun onSurfaceTextureUpdated(st: SurfaceTexture) {
        // Producer submission is not presentation. Wait for TextureView to
        // consume a buffer from the current foreground epoch before revealing it.
        val renderer = worker ?: return
        if (surfaceTexture !== st || !input.resumed || renderer.submittedEpoch != input.resumeEpoch) return
        if (!awaitingFirstBuffer && presentedEpoch == input.resumeEpoch) return
        presentedEpoch = input.resumeEpoch
        val firstBuffer = awaitingFirstBuffer
        awaitingFirstBuffer = false
        val frame = retainedFrame?.takeIf { it.seed == input.seed }
        if (frame != null) {
            animate().cancel()
            alpha = 1f
            onOpaqueFrame(true)
            onHandoffFrame(frame)
            Log.i("StarsAmlbg", "Foreground buffer consumed; fading standing frame")
        } else if (firstBuffer) {
            animate().alpha(1f).setDuration(180L)
                .setInterpolator(android.view.animation.DecelerateInterpolator())
                .withEndAction { if (surfaceTexture === st && alpha >= .999f) onOpaqueFrame(true) }.start()
        }
    }
    override fun onSurfaceTextureDestroyed(st: SurfaceTexture): Boolean {
        onOpaqueFrame(retainedFrame?.seed == input.seed)
        animate().cancel()
        onStandingFrame(retainedFrame?.takeIf { it.seed == input.seed })
        alpha = 0.001f
        shutdown()
        return false // The GL thread owns and releases this surface.
    }
    fun shutdown() {
        worker?.let { retiringWorker = it; it.stopRendering() }
        worker = null
    }

    private inner class Worker(private val st: SurfaceTexture, w: Int, h: Int,
        private var previousWorker: Worker?) : Thread("Stars-AMLBG") {
        @Volatile var alive = true
            private set
        private val wake = AmlbgRenderWake()
        fun signalInputs() = wake.signal()
        fun stopRendering() {
            alive = false
            wake.signal()
        }
        @Volatile var submittedEpoch = -1
        @Volatile var width = w
        @Volatile var height = h
        override fun run() {
            // Never terminate an old EGL display while its replacement is initializing.
            previousWorker?.join()
            previousWorker = null
            val display = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY)
            var eglContext = EGL14.EGL_NO_CONTEXT
            var eglSurface = EGL14.EGL_NO_SURFACE
            val win = Surface(st)
            try {
                val ver = IntArray(2)
                check(EGL14.eglInitialize(display, ver, 0, ver, 1))
                val cfgs = arrayOfNulls<android.opengl.EGLConfig>(1)
                val count = IntArray(1)
                val attributes = intArrayOf(
                    EGL14.EGL_RED_SIZE,8,EGL14.EGL_GREEN_SIZE,8,EGL14.EGL_BLUE_SIZE,8,EGL14.EGL_ALPHA_SIZE,8,
                    EGL14.EGL_SURFACE_TYPE,EGL14.EGL_WINDOW_BIT,
                    EGL14.EGL_RENDERABLE_TYPE,EGLExt.EGL_OPENGL_ES3_BIT_KHR,EGL14.EGL_NONE)
                check(EGL14.eglChooseConfig(display, attributes, 0, cfgs, 0, 1, count, 0) && count[0]>0)
                val cfg=checkNotNull(cfgs[0])
                eglContext=EGL14.eglCreateContext(display,cfg,EGL14.EGL_NO_CONTEXT,intArrayOf(EGL14.EGL_CONTEXT_CLIENT_VERSION,3,EGL14.EGL_NONE),0)
                check(eglContext!=EGL14.EGL_NO_CONTEXT)
                eglSurface=EGL14.eglCreateWindowSurface(display,cfg,win,intArrayOf(EGL14.EGL_NONE),0)
                check(eglSurface!=EGL14.EGL_NO_SURFACE)
                check(EGL14.eglMakeCurrent(display,eglSurface,eglSurface,eglContext))
                EGL14.eglSwapInterval(display,1)
                val engine=AmlbgGlEngine(context, resources.displayMetrics.density)
                val restored = retainedMotion?.also(engine::restoreMotion)
                var previous=System.nanoTime()
                var ready=false
                var lastBitmap: Bitmap?=null
                var lastPair = -1
                var lastLyrics = false
                var lastLandscape = false
                var lastW = 0
                var lastH = 0
                var lastResumeEpoch = -1
                var lastSurfaceW = 0
                var lastSurfaceH = 0
                val surfaceSize = IntArray(1)
                while (alive) {
                    val observed = wake.revision()
                    val current=input
                    val artwork = current.artwork
                    val started=System.nanoTime()
                    if (!current.resumed || artwork==null || width<=0 || height<=0) {
                        wake.awaitChange(observed) { alive }
                        // Time spent standing or backgrounded must not advance
                        // the phase when activity resumes.
                        previous=System.nanoTime()
                        continue
                    }
                    val artworkChanged = lastBitmap !== artwork
                    val resumedFrame = lastResumeEpoch != current.resumeEpoch
                    val dirty = !ready || artworkChanged || lastPair != current.pair || lastLyrics != current.lyrics ||
                        lastLandscape != current.landscape || lastW != width || lastH != height || lastResumeEpoch != current.resumeEpoch
                    // Render a fresh standing frame for a track or viewport change,
                    // but keep the texture, phase and GPU context while collapsed.
                    if (!current.active && !dirty) {
                        wake.awaitChange(observed) { alive }
                        // Time spent standing or backgrounded must not advance
                        // the phase when activity resumes.
                        previous=System.nanoTime()
                        continue
                    }
                    if (artworkChanged) {
                        engine.setArtwork(artwork, immediate = !current.active)
                        lastBitmap=artwork
                    }
                    lastPair = current.pair; lastLyrics = current.lyrics; lastLandscape = current.landscape
                    lastW = width; lastH = height
                    lastResumeEpoch = current.resumeEpoch
                    val dt=if ((!ready && restored != null) || resumedFrame) 0f else if(current.active)((started-previous)/1e9f).coerceIn(0.001f,.08f) else .001f
                    previous=started
                    // EGL is the final authority on the actual drawable size.
                    // Covers transient driver changes even on a resumed surface.
                    val surfaceW = amlbgDrawableDimension(
                        if (EGL14.eglQuerySurface(display, eglSurface, EGL14.EGL_WIDTH, surfaceSize, 0)) surfaceSize[0] else null, width)
                    val surfaceH = amlbgDrawableDimension(
                        if (EGL14.eglQuerySurface(display, eglSurface, EGL14.EGL_HEIGHT, surfaceSize, 0)) surfaceSize[0] else null, height)
                    if (surfaceW != lastSurfaceW || surfaceH != lastSurfaceH) {
                        Log.i("StarsAmlbg","Drawable ${surfaceW}x${surfaceH}; measured ${width}x${height}")
                        lastSurfaceW = surfaceW; lastSurfaceH = surfaceH
                    }
                    engine.render(surfaceW,surfaceH,dt,current.lyrics,energy,current.pair,current.landscape,current.viewportWidth,current.viewportHeight)
                    if (!EGL14.eglSwapBuffers(display,eglSurface)) {
                        Log.e("StarsAmlbg", "eglSwapBuffers failed: 0x${EGL14.eglGetError().toString(16)}")
                        post { if (worker === this@Worker) { onOpaqueFrame(false); alpha = 0f } }
                        break
                    }
                    submittedEpoch = current.resumeEpoch
                    if (current.active && presentedEpoch != current.resumeEpoch) {
                        // A retained native view can be occluded during the system
                        // launcher transition. Request another draw until its fresh
                        // buffer has actually been consumed.
                        postInvalidateOnAnimation()
                    }
                    if (alive) retainedMotion = engine.captureMotion()
                    if (!ready) {
                        ready=true
                        Log.i("StarsAmlbg","Original AMLBG GPU pipeline ready")
                    }
                    val left=33L-(System.nanoTime()-started)/1_000_000L
                    if (left>0) sleep(left)
                }
                engine.close()
            } catch (e: Throwable) {
                Log.e("StarsAmlbg","AMLBG native render failed",e)
                post { if (worker===this@Worker) { onOpaqueFrame(false); alpha=0f } }
            } finally {
                EGL14.eglMakeCurrent(display,EGL14.EGL_NO_SURFACE,EGL14.EGL_NO_SURFACE,EGL14.EGL_NO_CONTEXT)
                if(eglSurface!=EGL14.EGL_NO_SURFACE) EGL14.eglDestroySurface(display,eglSurface)
                if(eglContext!=EGL14.EGL_NO_CONTEXT) EGL14.eglDestroyContext(display,eglContext)
                EGL14.eglTerminate(display)
                win.release()
                st.release()
            }
        }
    }
}

private class AmlbgGlEngine(private val context: Context, private val density: Float) {
    private class Program(val id: Int) {
        private val locations=HashMap<String,Int>()
        fun u(n:String)=locations.getOrPut(n){G.glGetUniformLocation(id,n)}
        fun f(n:String,v:Float)=G.glUniform1f(u(n),v)
        fun i(n:String,v:Int)=G.glUniform1i(u(n),v)
        fun f2(n:String,x:Float,y:Float)=G.glUniform2f(u(n),x,y)
        fun use()=G.glUseProgram(id)
    }
    private data class Target(val tex:Int,val fbo:Int,val w:Int,val h:Int)
    private val rotate=program("ROTATE_VS","ROTATE_FS")
    private val blur=program("FULLSCREEN_VS","BLUR_FS")
    private val pinch=program("PINCH_VS","PINCH_FS")
    private val blend=program("FULLSCREEN_VS","BLEND_FS")
    private val emptyVao=genVao()
    private val meshVao=genVao()
    private val meshVbo=genBuffer()
    private val meshIbo=genBuffer()
    private var indexCount=0
    private var meshLandscape: Boolean?=null
    private var meshPreset = -1
    private val halfFloat=(G.glGetString(G.GL_EXTENSIONS)?:"").contains("EXT_color_buffer_float")
    private val mixed=target(512,512,false)
    private var rotation:Target?=null
    private var blurA:Target?=null
    private var blurB:Target?=null
    private var previousArt=0
    private var currentArt=0
    private var previousRedAnchor=AmlbgRedHueAnchor()
    private var currentRedAnchor=AmlbgRedHueAnchor()
    private var cross=1f
    private var mixedDirty=true
    private var time=0.0
    private var pinchProgress=0f
    private var radius=0f
    private var saturation=0f
    private var initialized=false
    private var lastLandscape=false
    private var breath=AmlbgBreathResponse()
    init {
        G.glDisable(G.GL_BLEND);G.glDisable(G.GL_DEPTH_TEST);G.glDisable(G.GL_CULL_FACE);G.glDisable(G.GL_SCISSOR_TEST)
    }

    private fun program(v:String,f:String):Program {
        fun compile(type:Int,name:String):Int {
            val shader=G.glCreateShader(type)
            val src=context.assets.open("amlbg/$name.glsl").bufferedReader().use{it.readText()}
            G.glShaderSource(shader,src);G.glCompileShader(shader)
            val ok=IntArray(1);G.glGetShaderiv(shader,G.GL_COMPILE_STATUS,ok,0)
            check(ok[0]!=0){"$name: ${G.glGetShaderInfoLog(shader)}"}
            return shader
        }
        val vs=compile(G.GL_VERTEX_SHADER,v);val fs=compile(G.GL_FRAGMENT_SHADER,f)
        val id=G.glCreateProgram();G.glAttachShader(id,vs);G.glAttachShader(id,fs);G.glLinkProgram(id)
        G.glDeleteShader(vs);G.glDeleteShader(fs)
        val ok=IntArray(1);G.glGetProgramiv(id,G.GL_LINK_STATUS,ok,0)
        check(ok[0]!=0){G.glGetProgramInfoLog(id)}
        return Program(id)
    }
    private fun genVao()=IntArray(1).also{G.glGenVertexArrays(1,it,0)}[0]
    private fun genBuffer()=IntArray(1).also{G.glGenBuffers(1,it,0)}[0]
    private fun genTexture():Int {
        val id=IntArray(1).also{G.glGenTextures(1,it,0)}[0]
        G.glBindTexture(G.GL_TEXTURE_2D,id)
        G.glTexParameteri(G.GL_TEXTURE_2D,G.GL_TEXTURE_MIN_FILTER,G.GL_LINEAR)
        G.glTexParameteri(G.GL_TEXTURE_2D,G.GL_TEXTURE_MAG_FILTER,G.GL_LINEAR)
        G.glTexParameteri(G.GL_TEXTURE_2D,G.GL_TEXTURE_WRAP_S,G.GL_CLAMP_TO_EDGE)
        G.glTexParameteri(G.GL_TEXTURE_2D,G.GL_TEXTURE_WRAP_T,G.GL_CLAMP_TO_EDGE)
        return id
    }
    private fun target(w:Int,h:Int,high:Boolean):Target {
        val tex=genTexture()
        G.glTexImage2D(G.GL_TEXTURE_2D,0,if(high)G.GL_RGBA16F else G.GL_RGBA8,w,h,0,G.GL_RGBA,if(high)G.GL_HALF_FLOAT else G.GL_UNSIGNED_BYTE,null)
        val fbo=IntArray(1).also{G.glGenFramebuffers(1,it,0)}[0]
        G.glBindFramebuffer(G.GL_FRAMEBUFFER,fbo)
        G.glFramebufferTexture2D(G.GL_FRAMEBUFFER,G.GL_COLOR_ATTACHMENT0,G.GL_TEXTURE_2D,tex,0)
        check(G.glCheckFramebufferStatus(G.GL_FRAMEBUFFER)==G.GL_FRAMEBUFFER_COMPLETE)
        return Target(tex,fbo,w,h)
    }
    private fun free(t:Target?) { if(t!=null){G.glDeleteTextures(1,intArrayOf(t.tex),0);G.glDeleteFramebuffers(1,intArrayOf(t.fbo),0)} }
    private fun bind(t:Target){G.glBindFramebuffer(G.GL_FRAMEBUFFER,t.fbo);G.glViewport(0,0,t.w,t.h)}
    private fun texture(unit:Int,tex:Int){G.glActiveTexture(G.GL_TEXTURE0+unit);G.glBindTexture(G.GL_TEXTURE_2D,tex)}
    private fun ensure(w:Int,h:Int) {
        // Match logical-pixel Gaussian radius; intermediate buffers are quarter-size.
        val work = amlbgWorkingViewport(w, h, density)
        val rw = work.width
        val rh = work.height
        if(rotation?.w==rw && rotation?.h==rh)return
        free(rotation);free(blurA);free(blurB)
        rotation=target(rw,rh,halfFloat);blurA=target(rw,rh,halfFloat);blurB=target(rw,rh,halfFloat)
    }
    private fun mesh(landscape:Boolean,pair:Int) {
        val preset = amlbgMeshPreset(pair, landscape)
        if(meshLandscape==landscape && meshPreset==preset)return
        Log.i("StarsAmlbg", "Mesh pair=${pair+1}, preset=${preset+1}, landscape=$landscape")
        val m=PearMeshMesh.create(!landscape,preset)
        val vb=ByteBuffer.allocateDirect(m.vertices.size*4).order(ByteOrder.nativeOrder()).asFloatBuffer()
        vb.put(m.vertices).position(0)
        val ib=ByteBuffer.allocateDirect(m.indices.size*2).order(ByteOrder.nativeOrder()).asShortBuffer()
        ib.put(m.indices).position(0)
        G.glBindVertexArray(meshVao)
        G.glBindBuffer(G.GL_ARRAY_BUFFER,meshVbo);G.glBufferData(G.GL_ARRAY_BUFFER,m.vertices.size*4,vb,G.GL_STATIC_DRAW)
        // Pear storage is from.xy, to.xy, uv.xy; bind as AMLBG's original shader expects.
        for(i in 0..2){G.glEnableVertexAttribArray(i);G.glVertexAttribPointer(i,2,G.GL_FLOAT,false,24,intArrayOf(16,0,8)[i])}
        G.glBindBuffer(G.GL_ELEMENT_ARRAY_BUFFER,meshIbo);G.glBufferData(G.GL_ELEMENT_ARRAY_BUFFER,m.indices.size*2,ib,G.GL_STATIC_DRAW)
        G.glBindVertexArray(0);indexCount=m.indices.size;meshLandscape=landscape;meshPreset=preset
    }
    fun setArtwork(bitmap:Bitmap, immediate:Boolean=false) {
        val image=if(bitmap.config==Bitmap.Config.HARDWARE) bitmap.copy(Bitmap.Config.ARGB_8888,false) else bitmap
        val side=min(image.width,image.height)
        val crop=Bitmap.createBitmap(image,(image.width-side)/2,(image.height-side)/2,side,side,Matrix().apply{preScale(1f,-1f)},true)
        val small=Bitmap.createScaledBitmap(crop,min(512,side),min(512,side),true)
        val sample = Bitmap.createScaledBitmap(small, 48, 48, true)
        val palettePixels = IntArray(48 * 48)
        sample.getPixels(palettePixels, 0, 48, 0, 0, 48, 48)
        val redAnchor = amlbgRedHueAnchor(palettePixels)
        if (sample !== small) sample.recycle()
        previousRedAnchor = if (currentArt == 0 || immediate) redAnchor else currentRedAnchor
        currentRedAnchor = redAnchor
        val tex=genTexture();GLUtils.texImage2D(G.GL_TEXTURE_2D,0,small,0)
        if(small!==crop)small.recycle()
        if(crop!==image)crop.recycle()
        if(image!==bitmap)image.recycle()
        if(previousArt!=0 && previousArt!=currentArt) G.glDeleteTextures(1,intArrayOf(previousArt),0)
        previousArt=if(currentArt==0)tex else currentArt
        currentArt=tex;cross=if(previousArt==currentArt || immediate)1f else 0f;mixedDirty=true
    }
    fun captureMotion(): AmlbgMotionState = AmlbgMotionState(time, pinchProgress, radius,
        saturation, initialized, breath)

    fun restoreMotion(state: AmlbgMotionState) {
        time = state.time
        pinchProgress = state.pinch
        radius = state.radius
        saturation = state.saturation
        initialized = state.initialized
        breath = state.breath
    }

    private fun advance(dt:Float,lyrics:Boolean,landscape:Boolean,energy:FloatArray) {
        time+=dt
        val rate=dt/.4f
        cross=min(1f,cross+rate)
        pinchProgress=(pinchProgress+if(lyrics)rate else -rate).coerceIn(0f,1f)
        val blurTarget=if(landscape)if(lyrics)120f else 200f else if(lyrics)85f else 160f
        val satTarget=if(landscape)if(lyrics)2.4f else 2.9f else if(lyrics)2f else 2.4f
        if(!initialized){radius=blurTarget;saturation=satTarget;initialized=true}
        else {radius+=(blurTarget-radius).coerceIn(-60f*dt,60f*dt);saturation+=(satTarget-saturation)*min(1f,rate)}
        // PCM analysis already follows band energy over time. Smooth the *visible*
        // zoom and color response rather than peak-holding the samples again and
        // jumping through the nonlinear power curve in a single render frame.
        breath = breath.advance(dt, pinchProgress, energy)
    }

    fun render(w:Int,h:Int,dt:Float,lyrics:Boolean,energy:FloatArray,pair:Int,landscape:Boolean,viewportW:Int,viewportH:Int) {
        if(currentArt==0)return
        // Keep the original logical-pixel intermediate blur buffers; the final surface uses native resolution.
        ensure(viewportW.takeIf { it > 0 } ?: w, viewportH.takeIf { it > 0 } ?: h);mesh(landscape,pair);advance(dt,lyrics,landscape,energy)
        val r=checkNotNull(rotation);val a=checkNotNull(blurA);val b=checkNotNull(blurB)
        if(mixedDirty||cross<1f){
            bind(mixed);blend.use();G.glBindVertexArray(emptyVao)
            texture(0,previousArt);texture(1,currentArt);blend.i("uPrevious",0);blend.i("uCurrent",1)
            blend.f("uMix",ease(cross,0f,0f,.3f,1f));G.glDrawArrays(G.GL_TRIANGLES,0,3)
            mixedDirty=cross<1f
        }
        bind(r);G.glClearColor(0f,0f,0f,1f);G.glClear(G.GL_COLOR_BUFFER_BIT)
        rotate.use();G.glBindVertexArray(emptyVao);texture(0,mixed.tex);rotate.i("uArtwork",0)
        val aspect=amlbgDrawableAspect(w,h)
        for(i in 0..2)G.glUniformMatrix4fv(rotate.u("uModels[$i]"),1,false,instanceMatrix(i,aspect),0)
        rotate.f("uBlackScrim",.5f);rotate.f("uInstanceStep",.0075f)
        rotate.f("uContrast",1f+breath.contrast);rotate.f("uSaturation",saturation+breath.saturation)
        G.glDrawArraysInstanced(G.GL_TRIANGLES,0,6,3)
        // Original separable Gaussian blur with paired linear taps.
        val sigma=max(.5f,(radius/4f*2f).roundToInt()/2f)
        blur.use();blur.i("uTexture",0);blur.f2("uTexel",1f/r.w,1f/r.h)
        blur.f("uSigma",sigma);blur.i("uRadius",min(512,ceil(3*sigma).toInt()))
        bind(a);texture(0,r.tex);blur.f2("uDir",1f,0f);G.glDrawArrays(G.GL_TRIANGLES,0,3)
        bind(b);texture(0,a.tex);blur.f2("uDir",0f,1f);G.glDrawArrays(G.GL_TRIANGLES,0,3)
        G.glBindFramebuffer(G.GL_FRAMEBUFFER,0);G.glViewport(0,0,w,h)
        G.glClearColor(0f,0f,0f,1f);G.glClear(G.GL_COLOR_BUFFER_BIT)
        pinch.use();G.glBindVertexArray(meshVao);texture(0,b.tex);pinch.i("uBlurred",0)
        pinch.f("uPinchMix",ease(pinchProgress,.42f,0f,.58f,1f))
        pinch.f("uWarpMix",((sin(time/3.5)+1)*.5).toFloat())
        // Match the brighter Apple Music reference using AMLBG's own brightness control.
        pinch.f("uWhiteScrim",.1f);pinch.f("uBrightness",1.24f);pinch.f("uGrade",1f);pinch.f("uDitherStep",1f/255)
        val redAnchor = if (cross >= 1f) currentRedAnchor else mixAmlbgRedHueAnchor(previousRedAnchor, currentRedAnchor, ease(cross,0f,0f,.3f,1f))
        pinch.f2("uRedAnchor", redAnchor.hue, redAnchor.amount)
        G.glDrawElements(G.GL_TRIANGLES,indexCount,G.GL_UNSIGNED_SHORT,0)
        G.glBindVertexArray(0)
    }
    private fun instanceMatrix(i:Int,aspect:Float):FloatArray {
        val m=FloatArray(16);android.opengl.Matrix.setIdentityM(m,0)
        val s=1f+breath.zoom
        android.opengl.Matrix.scaleM(m,0,s*amlbgArtworkProjectionScale(aspect,true),s*amlbgArtworkProjectionScale(aspect,false),1f)
        // Original clockwise rotation matrices, using Android column-major transforms.
        if(i==2)android.opengl.Matrix.rotateM(m,0,(-time/120*360).toFloat(),0f,0f,1f)
        when(i) {
            0 -> android.opengl.Matrix.scaleM(m,0,1.4f,1.4f,1f)
            1 -> {android.opengl.Matrix.translateM(m,0,-.25f,.15f,0f);android.opengl.Matrix.scaleM(m,0,.7f,.7f,1f)}
            2 -> {android.opengl.Matrix.translateM(m,0,.7f,.7f,0f);android.opengl.Matrix.scaleM(m,0,.7f,.7f,1f)}
        }
        val period=when(i){0->120;1->70;else->90}
        android.opengl.Matrix.rotateM(m,0,(-time/period*360).toFloat(),0f,0f,1f)
        return m
    }
    private fun ease(x:Float,x1:Float,y1:Float,x2:Float,y2:Float):Float {
        if(x<=0f||x>=1f)return x.coerceIn(0f,1f)
        fun b(t:Float,a:Float,c:Float):Float {val u=1f-t;return 3*u*u*t*a+3*u*t*t*c+t*t*t}
        var lo=0f;var hi=1f
        repeat(12){val t=(lo+hi)/2;if(b(t,x1,x2)<x)lo=t else hi=t}
        return b((lo+hi)/2,y1,y2)
    }
    fun close() {
        free(rotation);free(blurA);free(blurB);free(mixed)
        if(previousArt!=currentArt)G.glDeleteTextures(1,intArrayOf(previousArt),0)
        G.glDeleteTextures(1,intArrayOf(currentArt),0)
        G.glDeleteBuffers(2,intArrayOf(meshVbo,meshIbo),0)
        G.glDeleteVertexArrays(2,intArrayOf(emptyVao,meshVao),0)
        for(p in listOf(rotate,blur,pinch,blend))G.glDeleteProgram(p.id)
    }
}
