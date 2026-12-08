package org.sidamp.player.media

import android.content.ContentProvider
import android.content.ContentValues
import android.database.Cursor
import android.net.Uri
import android.os.ParcelFileDescriptor
import kotlinx.coroutines.runBlocking
import java.io.File
import java.security.MessageDigest

/**
 * Serves crisp 640x640 PNG C64 artwork (Koala, Doodle, or 40-column PETSCII Title Cards)
 * to Android Auto head units, Bluetooth AVRCP, and System Lock Screen via content:// URIs,
 * avoiding Android Binder 1MB IPC transaction limits when browsing large playlists.
 */
class SidArtContentProvider : ContentProvider() {

    companion object {
        fun buildArtworkUri(packageName: String, trackId: String): Uri =
            Uri.Builder()
                .scheme("content")
                .authority("$packageName.art")
                .appendPath("cover")
                .appendQueryParameter("id", trackId)
                .appendQueryParameter("v", artVersion.toString())
                .build()

        /** Bumped when the Car cover settings change, so the car fetches the new art instead of its cached copy. */
        @Volatile var artVersion: Int = 0
    }

    override fun onCreate(): Boolean = true

    override fun getType(uri: Uri): String = "image/png"

    override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor? {
        val ctx = context ?: return null
        val trackId = uri.getQueryParameter("id") ?: return null
        val cacheDir = File(ctx.cacheDir, "sid_art").apply { mkdirs() }
        val safeKey = sha1Hex(trackId)
        val cachedFile = File(cacheDir, "$safeKey.png")

        if (!cachedFile.exists() || cachedFile.length() == 0L) {
            val repo = SidLibraryHub.get(ctx)
            val pngBytes = repo.getOrGenerateArtworkPng(trackId) ?: return null
            runCatching { cachedFile.writeBytes(pngBytes) }
        }
        if (!cachedFile.exists()) return null
        return ParcelFileDescriptor.open(cachedFile, ParcelFileDescriptor.MODE_READ_ONLY)
    }

    private fun sha1Hex(input: String): String {
        val digest = MessageDigest.getInstance("SHA-1").digest(input.toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }
    }

    override fun query(
        uri: Uri,
        projection: Array<out String>?,
        selection: String?,
        selectionArgs: Array<out String>?,
        sortOrder: String?
    ): Cursor? = null

    override fun insert(uri: Uri, values: ContentValues?): Uri? = null
    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int = 0
    override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?): Int = 0
}
