package com.example.monoplayer.service

import android.content.ContentProvider
import android.content.ContentValues
import android.database.Cursor
import android.graphics.Bitmap
import android.net.Uri
import android.os.ParcelFileDescriptor
import com.example.monoplayer.data.ArtworkLoader
import java.io.File
import java.io.FileNotFoundException
import java.io.FileOutputStream

/**
 * Read-only ContentProvider that exposes album artwork JPEG streams to Android Auto
 * and other external media controllers.
 */
class ArtworkContentProvider : ContentProvider() {

    override fun onCreate(): Boolean = true

    override fun getType(uri: Uri): String = "image/jpeg"

    override fun query(
        uri: Uri,
        projection: Array<out String>?,
        selection: String?,
        selectionArgs: Array<out String>?,
        sortOrder: String?
    ): Cursor? = null

    override fun insert(uri: Uri, values: ContentValues?): Uri? =
        throw UnsupportedOperationException("ArtworkContentProvider is read-only")

    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int =
        throw UnsupportedOperationException("ArtworkContentProvider is read-only")

    override fun update(
        uri: Uri,
        values: ContentValues?,
        selection: String?,
        selectionArgs: Array<out String>?
    ): Int = throw UnsupportedOperationException("ArtworkContentProvider is read-only")

    override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor {
        if (mode != "r") {
            throw SecurityException("ArtworkContentProvider only supports read-only access")
        }
        val ctx = context ?: throw FileNotFoundException("Provider context unavailable")
        val track = ArtworkLoader.trackFromArtworkUri(uri)
            ?: throw FileNotFoundException("Unsupported artwork URI: $uri")

        val cacheDir = File(ctx.cacheDir, "aa_art").apply { mkdirs() }
        val file = File(cacheDir, "${track.id.hashCode().toUInt()}.jpg")
        if (!file.exists() || file.length() == 0L) {
            val bitmap = ArtworkLoader.loadArtworkBlocking(ctx, track)
            val tmp = File(cacheDir, "${file.name}.tmp")
            FileOutputStream(tmp).use { out ->
                bitmap.compress(Bitmap.CompressFormat.JPEG, 85, out)
            }
            if (!tmp.renameTo(file)) {
                tmp.copyTo(file, overwrite = true)
                tmp.delete()
            }
        }
        return ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
    }
}
