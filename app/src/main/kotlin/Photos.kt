package com.goalguard.app

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.net.Uri
import android.util.Log
import java.io.File
import java.io.IOException

/** The owner's own photos for the warning screen. Smaller copies stay in GoalGuard's private storage. */
object Photos {
    const val MAX = 6
    private const val LONG_SIDE = 1600

    private fun dir(context: Context) = File(context.filesDir, "photos").apply { mkdirs() }

    fun list(context: Context): List<File> = dir(context).listFiles { f -> f.extension == "jpg" }.orEmpty().sortedBy { it.name }

    /** Returns how many were saved. */
    fun add(context: Context, uris: List<Uri>): Int {
        val room = MAX - list(context).size
        return uris.take(room.coerceAtLeast(0)).withIndex().count { (i, uri) ->
            val file = File(dir(context), "${System.currentTimeMillis()}-$i.jpg")
            try {
                val bitmap = ImageDecoder.decodeBitmap(ImageDecoder.createSource(context.contentResolver, uri)) { decoder, info, _ ->
                    decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                    val scale = LONG_SIDE.toFloat() / maxOf(info.size.width, info.size.height)
                    if (scale < 1) decoder.setTargetSize((info.size.width * scale).toInt().coerceAtLeast(1), (info.size.height * scale).toInt().coerceAtLeast(1))
                }
                file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.JPEG, 88, it) }
            } catch (e: IOException) {
                Log.w("GoalGuard", "Could not copy a photo", e)
                file.delete()
                false
            }
        }
    }

    fun load(file: File, sample: Int = 1): Bitmap? = BitmapFactory.decodeFile(file.path, BitmapFactory.Options().apply { inSampleSize = sample })
}
