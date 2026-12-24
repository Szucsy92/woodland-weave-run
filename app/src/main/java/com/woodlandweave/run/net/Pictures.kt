/*
 * Woodland Weave Run - net/Pictures.kt
 * The small round pictures of the players (6.0.0): one's own, made from any photo (its middle, [SIDE] pixels square), and the ones friends' phones have sent. Kept as files named by their mark (a hash),
 * so the same picture is never sent twice.
 */
package com.woodlandweave.run.net

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.net.Uri
import java.io.ByteArrayOutputStream
import java.io.File

class Pictures(context: Context) {
    private val app = context.applicationContext
    private val dir = File(app.filesDir, "pictures").apply { mkdirs() }
    fun file(mark: String): File? = if (cleanMark(mark).isEmpty()) null else File(dir, "$mark.jpg").takeIf { it.isFile }
    fun bytes(mark: String): ByteArray? = file(mark)?.let { runCatching { it.readBytes() }.getOrNull() }
    fun has(mark: String) = file(mark) != null

    /** A picture from another phone: taken only if it is what it says it is, small, and a picture. */
    fun take(mark: String, b: ByteArray): Boolean {
        if (b.size > MOST || cleanMark(mark).isEmpty() || markOf(b) != mark) return false
        val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }; BitmapFactory.decodeByteArray(b, 0, b.size, o); if (o.outWidth !in 1..512 || o.outHeight !in 1..512) return false
        return runCatching { File(dir, "$mark.jpg").writeBytes(b) }.isSuccess
    }

    /** One's own from a photo: its mark; "" when it cannot be read. */
    fun make(uri: Uri): String = runCatching {
        fun open() = app.contentResolver.openInputStream(uri)
        val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }; open()!!.use { BitmapFactory.decodeStream(it, null, o) }
        var k = 1; while (minOf(o.outWidth, o.outHeight) / (k * 2) >= SIDE) k *= 2
        val turn = open()!!.use { runCatching { android.media.ExifInterface(it).getAttributeInt(android.media.ExifInterface.TAG_ORIENTATION, 1) }.getOrDefault(1) }
        val src = open()!!.use { BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = k }) }!!
        val side = minOf(src.width, src.height); val out = Bitmap.createBitmap(SIDE, SIDE, Bitmap.Config.ARGB_8888); val m = Matrix()
        m.postTranslate(-src.width / 2f, -src.height / 2f); m.postRotate(when (turn) { 3 -> 180f; 6 -> 90f; 8 -> 270f; else -> 0f }); m.postScale(SIDE.toFloat() / side, SIDE.toFloat() / side); m.postTranslate(SIDE / 2f, SIDE / 2f)
        Canvas(out).drawBitmap(src, m, Paint(Paint.FILTER_BITMAP_FLAG))
        val b = ByteArrayOutputStream(); out.compress(Bitmap.CompressFormat.JPEG, 82, b); val bytes = b.toByteArray(); val mark = markOf(bytes); File(dir, "$mark.jpg").writeBytes(bytes); mark
    }.getOrDefault("")

    companion object { const val SIDE = 160; const val MOST = 60_000 }
}
