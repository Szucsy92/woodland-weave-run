/*
 * Woodland Weave Run - gl/GlUtil.kt
 * Small OpenGL helpers: direct float buffers, shader compile / program link with readable errors, the linked programs kept
 * on disk (program binaries: no compile hitch from the second start on), texture loading.
 */
package com.woodlandweave.run.gl

import com.woodlandweave.run.diag.LoadLog
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.Shader
import android.opengl.GLES30 as GL
import android.opengl.GLUtils
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer

object GlUtil {
    fun floatBuffer(floats: Int): FloatBuffer =
        ByteBuffer.allocateDirect(floats * 4).order(ByteOrder.nativeOrder()).asFloatBuffer()

    private fun shader(type: Int, src: String): Int {
        val id = GL.glCreateShader(type)
        GL.glShaderSource(id, src)
        GL.glCompileShader(id)
        val ok = IntArray(1)
        GL.glGetShaderiv(id, GL.GL_COMPILE_STATUS, ok, 0)
        check(ok[0] != 0) { "Shader compile failed: " + GL.glGetShaderInfoLog(id) }
        return id
    }

    /**
     * Where linked programs are kept (the renderer sets it to a folder of the app's cache). null: none kept. The driver's own
     * binary is stored with the GPU and driver in its key, so a driver update (or another device) compiles anew (4.0.9).
     */
    @Volatile var binaryDir: java.io.File? = null
    private var deviceTag: String? = null

    /** Every program linked since the surface was made (gl/Warm.kt draws with each once). */
    val made = ArrayList<Int>()

    fun program(vs: String, fs: String): Int = LoadLog.load(LoadLog.Load.SHADER) { link(vs, fs) }.also { made += it }

    private fun link(vs: String, fs: String): Int {
        val key = binaryDir?.let { programKey(vs, fs) }
        if (key != null) loadProgram(key)?.let { return it }
        val p = GL.glCreateProgram()
        GL.glAttachShader(p, shader(GL.GL_VERTEX_SHADER, vs))
        GL.glAttachShader(p, shader(GL.GL_FRAGMENT_SHADER, fs))
        if (key != null) GL.glProgramParameteri(p, GL.GL_PROGRAM_BINARY_RETRIEVABLE_HINT, GL.GL_TRUE)
        GL.glLinkProgram(p)
        val ok = IntArray(1)
        GL.glGetProgramiv(p, GL.GL_LINK_STATUS, ok, 0)
        check(ok[0] != 0) { "Program link failed: " + GL.glGetProgramInfoLog(p) }
        if (key != null) saveProgram(p, key)
        return p
    }

    /** The file name of a program: its sources, the GPU and the driver (GL_RENDERER, GL_VERSION) hashed. */
    private fun programKey(vs: String, fs: String): String {
        val tag = deviceTag ?: (GL.glGetString(GL.GL_RENDERER).orEmpty() + "|" + GL.glGetString(GL.GL_VERSION).orEmpty()).also { deviceTag = it }
        val md = java.security.MessageDigest.getInstance("SHA-1")
        for (part in arrayOf(tag, vs, fs)) { md.update(part.toByteArray(Charsets.UTF_8)); md.update(0) }
        return md.digest().joinToString("") { "%02x".format(it) } + ".bin"
    }

    /** A kept program, or null (none, or the driver refuses it: it is then deleted and compiled anew). */
    private fun loadProgram(key: String): Int? {
        val f = java.io.File(binaryDir ?: return null, key)
        if (!f.exists()) return null
        return try {
            val bytes = f.readBytes()
            if (bytes.size < 8) { f.delete(); return null }
            val bb = ByteBuffer.wrap(bytes).order(ByteOrder.nativeOrder())
            val format = bb.getInt(0)
            val data = ByteBuffer.allocateDirect(bytes.size - 4).order(ByteOrder.nativeOrder())
            data.put(bytes, 4, bytes.size - 4); data.position(0)
            while (GL.glGetError() != GL.GL_NO_ERROR) { /* drop stale errors */ }
            val p = GL.glCreateProgram()
            GL.glProgramBinary(p, format, data, bytes.size - 4)
            val ok = IntArray(1)
            GL.glGetProgramiv(p, GL.GL_LINK_STATUS, ok, 0)
            if (ok[0] != 0 && GL.glGetError() == GL.GL_NO_ERROR) p else { GL.glDeleteProgram(p); f.delete(); null }
        } catch (_: Throwable) { f.delete(); null }
    }

    private fun saveProgram(p: Int, key: String) {
        try {
            val len = IntArray(1)
            GL.glGetProgramiv(p, GL.GL_PROGRAM_BINARY_LENGTH, len, 0)
            if (len[0] <= 0) return
            val data = ByteBuffer.allocateDirect(len[0]).order(ByteOrder.nativeOrder())
            val got = IntArray(1); val format = IntArray(1)
            GL.glGetProgramBinary(p, len[0], got, 0, format, 0, data)
            if (got[0] <= 0) return
            val out = ByteArray(4 + got[0])
            ByteBuffer.wrap(out).order(ByteOrder.nativeOrder()).putInt(0, format[0])
            data.position(0); data.get(out, 4, got[0])
            val dir = binaryDir ?: return
            dir.mkdirs()
            val tmp = java.io.File(dir, "$key.tmp")
            tmp.writeBytes(out)
            tmp.renameTo(java.io.File(dir, key))
        } catch (_: Throwable) { }   // (only a cache: the program works either way)
    }

    /** Like [program] but returns 0 instead of throwing, so an optional quality feature can fail without taking the game down. */
    fun programOrNull(vs: String, fs: String): Int = try {
        program(vs, fs)
    } catch (e: Throwable) {
        android.util.Log.e("WoodlandGL", "Optional shader failed, falling back: " + e.message)
        0
    }

    private fun texture(bitmap: Bitmap): Int {
        val t = IntArray(1)
        GL.glGenTextures(1, t, 0)
        GL.glBindTexture(GL.GL_TEXTURE_2D, t[0])
        GLUtils.texImage2D(GL.GL_TEXTURE_2D, 0, bitmap, 0)
        finish(false, false)
        return t[0]
    }

    /** The texture that is bound has all of its picture: its smaller sizes, and how it is read. */
    fun finish(repeat: Boolean, mipmaps: Boolean) {
        if (mipmaps) GL.glGenerateMipmap(GL.GL_TEXTURE_2D)
        GL.glTexParameteri(GL.GL_TEXTURE_2D, GL.GL_TEXTURE_MIN_FILTER, if (mipmaps) GL.GL_LINEAR_MIPMAP_LINEAR else GL.GL_LINEAR)
        GL.glTexParameteri(GL.GL_TEXTURE_2D, GL.GL_TEXTURE_MAG_FILTER, GL.GL_LINEAR)
        val wrap = if (repeat) GL.GL_REPEAT else GL.GL_CLAMP_TO_EDGE
        GL.glTexParameteri(GL.GL_TEXTURE_2D, GL.GL_TEXTURE_WRAP_S, wrap)
        GL.glTexParameteri(GL.GL_TEXTURE_2D, GL.GL_TEXTURE_WRAP_T, wrap)
        // Seen at a slant the ground and the bark are read in several places instead of one blurred one. Four are as good as the sixteen it was until 8.7.0 (at the most 8 of 255 apart, 0.05 on average) for four
        // fifths of the ground's work; two on a middling phone, whose picture is smaller.
        if (repeat) {
            val extensions = GL.glGetString(GL.GL_EXTENSIONS).orEmpty()
            if (extensions.contains("GL_EXT_texture_filter_anisotropic")) {
                val most = FloatArray(1)
                GL.glGetFloatv(0x84FF, most, 0) // MAX_TEXTURE_MAX_ANISOTROPY_EXT
                if (most[0] >= 1f) GL.glTexParameterf(GL.GL_TEXTURE_2D, 0x84FE, minOf(slant, most[0])) // TEXTURE_MAX_ANISOTROPY_EXT
            }
        }
    }
    /** In how many places at the most a surface is read that is seen at a slant (the renderer sets it by the GPU). */
    @Volatile var slant = 4f

    /** A picture of the assets, unpacked. */
    class Pixels(val w: Int, val h: Int, val b: ByteBuffer)
    /** Unpacks one ([kind]: [StagedPicture]'s), at half its size if [half]. Any thread. */
    fun pixels(context: Context, name: String, kind: Int, half: Boolean): Pixels {
        // (leaves and ferns: their colours as they are in the file, also where they are see-through; a phone would multiply them by the alpha: dark rims)
        val how = BitmapFactory.Options().apply { inPremultiplied = kind != StagedPicture.CUT; if (half && kind != StagedPicture.CUT) inSampleSize = 2 }
        val bmp = checkNotNull(context.assets.open(name).use { BitmapFactory.decodeStream(it, null, how) }) { name }; val src = if (bmp.config == Bitmap.Config.ARGB_8888) bmp else bmp.copy(Bitmap.Config.ARGB_8888, false)
        val w = src.width; val h = src.height; val b = ByteBuffer.allocateDirect(w * h * 4).order(ByteOrder.nativeOrder()); src.copyPixelsToBuffer(b); b.position(0); if (src !== bmp) src.recycle(); bmp.recycle()
        // A map of one number (the roughness: grey pictures) takes one byte a point instead of four.
        if (kind == StagedPicture.GRAY) { val one = ByteBuffer.allocateDirect(w * h); for (i in 0 until w * h) one.put(i, b.get(i * 4 + 1)); return Pixels(w, h, one) }
        if (kind == StagedPicture.CUT && half) {
            val n = w / 2; val m = h / 2; val o = ByteBuffer.allocateDirect(n * m * 4).order(ByteOrder.nativeOrder())
            for (y in 0 until m) for (x in 0 until n) { val i = (y * 2 * w + x * 2) * 4; val a0 = b.get(i + 3).toInt() and 255; val a1 = b.get(i + 7).toInt() and 255; val a2 = b.get(i + w * 4 + 3).toInt() and 255; val a3 = b.get(i + w * 4 + 7).toInt() and 255; val s = a0 + a1 + a2 + a3
                // (what is see-through does not count)
                for (c in 0..2) { val p0 = b.get(i + c).toInt() and 255; val p1 = b.get(i + 4 + c).toInt() and 255; val p2 = b.get(i + w * 4 + c).toInt() and 255; val p3 = b.get(i + w * 4 + 4 + c).toInt() and 255; o.put((y * n + x) * 4 + c, (if (s == 0) (p0 + p1 + p2 + p3) / 4 else (p0 * a0 + p1 * a1 + p2 * a2 + p3 * a3) / s).toByte()) }
                o.put((y * n + x) * 4 + 3, (s / 4).toByte()) }
            return Pixels(n, m, o)
        }
        return Pixels(w, h, b)
    }

    /** Radial white glow; only the alpha channel is sampled by the shaders. */
    fun glowTexture(stops: FloatArray, alphas: IntArray): Int {
        val size = 128
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        paint.shader = RadialGradient(64f, 64f, 64f, IntArray(alphas.size) { (alphas[it] shl 24) or 0xFFFFFF }, stops, Shader.TileMode.CLAMP)
        Canvas(bmp).drawRect(0f, 0f, size.toFloat(), size.toFloat(), paint)
        val id = texture(bmp)
        bmp.recycle()
        return id
    }

    /**
     * A radial glow with a smooth, analytic profile (no linear kinks): [profile] maps the radius 0..1 to alpha 0..1.
     * Used by the Medium and High tiers for softer lights.
     */
    fun smoothGlowTexture(profile: (Float) -> Float): Int {
        val size = 192
        val px = IntArray(size * size)
        val c = (size - 1) / 2f
        for (y in 0 until size) for (x in 0 until size) {
            val r = kotlin.math.hypot(x - c, y - c) / c
            val a = if (r >= 1f) 0f else profile(r).coerceIn(0f, 1f)
            px[y * size + x] = ((a * 255f + 0.5f).toInt() shl 24) or 0xFFFFFF
        }
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        bmp.setPixels(px, 0, size, 0, 0, size, size)
        val id = texture(bmp)
        bmp.recycle()
        return id
    }

    /** Soft glowing ring with faint uneven streaks (the black hole's accretion veil). */
    fun ringTexture(): Int {
        val size = 256
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        val c = size / 2f
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        val alphas = intArrayOf(0, 0, (0.55f * 255).toInt(), (0.22f * 255).toInt(), 0)
        paint.shader = RadialGradient(c, c, c, IntArray(5) { (alphas[it] shl 24) or 0xFFFFFF }, floatArrayOf(0f, .4f, .66f, .8f, 1f), Shader.TileMode.CLAMP)
        canvas.drawRect(0f, 0f, size.toFloat(), size.toFloat(), paint)
        val streak = Paint(Paint.ANTI_ALIAS_FLAG)
        streak.style = Paint.Style.STROKE
        streak.xfermode = android.graphics.PorterDuffXfermode(android.graphics.PorterDuff.Mode.DST_OUT)
        for (k in 0 until 14) {
            val a0 = rnd(k.toDouble(), 61.0) * Math.PI * 2
            val len = .3 + rnd(k.toDouble(), 62.0) * .9
            streak.color = ((((.12 + rnd(k.toDouble(), 63.0) * .2) * 255).toInt()) shl 24)
            streak.strokeWidth = (14 + rnd(k.toDouble(), 64.0) * 30).toFloat()
            val r = c * (.55f + rnd(k.toDouble(), 65.0).toFloat() * .3f)
            canvas.drawArc(c - r, c - r, c + r, c + r, Math.toDegrees(a0).toFloat(), Math.toDegrees(len).toFloat(), false, streak)
        }
        val id = texture(bmp)
        bmp.recycle()
        return id
    }
}
