package com.example.wastatussaver.util

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.documentfile.provider.DocumentFile
import java.io.OutputStream

object StatusHelper {

    fun getStatusFiles(context: Context, treeUri: Uri): List<DocumentFile> {
        val rootDir = DocumentFile.fromTreeUri(context, treeUri) ?: return emptyList()
        return rootDir.listFiles().filter { file ->
            file.isFile && !file.name.orEmpty().startsWith(".") &&
                (file.name.orEmpty().endsWith(".jpg", ignoreCase = true) ||
                    file.name.orEmpty().endsWith(".jpeg", ignoreCase = true) ||
                    file.name.orEmpty().endsWith(".png", ignoreCase = true) ||
                    file.name.orEmpty().endsWith(".mp4", ignoreCase = true))
        }
    }

    fun saveStatusToGallery(context: Context, statusFile: DocumentFile): Boolean {
        val fileName = statusFile.name ?: return false
        val mimeType = statusFile.type ?: when {
            fileName.endsWith(".mp4", ignoreCase = true) -> "video/mp4"
            fileName.endsWith(".png", ignoreCase = true) -> "image/png"
            else -> "image/jpeg"
        }
        val isVideo = mimeType.startsWith("video/")

        val resolver = context.contentResolver
        val collection = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            if (isVideo) {
                MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
            } else {
                MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
            }
        } else {
            if (isVideo) MediaStore.Video.Media.EXTERNAL_CONTENT_URI
            else MediaStore.Images.Media.EXTERNAL_CONTENT_URI
        }

        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, fileName)
            put(MediaStore.MediaColumns.MIME_TYPE, mimeType)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val subFolder = if (isVideo) Environment.DIRECTORY_MOVIES else Environment.DIRECTORY_PICTURES
                put(MediaStore.MediaColumns.RELATIVE_PATH, "$subFolder/WAStatusSaver")
                put(MediaStore.MediaColumns.IS_PENDING, 1)
            }
        }

        val itemUri = resolver.insert(collection, values) ?: return false

        return try {
            val input = resolver.openInputStream(statusFile.uri) ?: return false
            val output: OutputStream = resolver.openOutputStream(itemUri) ?: run {
                input.close()
                return false
            }

            input.use { inStream ->
                output.use { outStream ->
                    inStream.copyTo(outStream)
                }
            }

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val doneValues = ContentValues().apply {
                    put(MediaStore.MediaColumns.IS_PENDING, 0)
                }
                resolver.update(itemUri, doneValues, null, null)
            }
            true
        } catch (_: Exception) {
            resolver.delete(itemUri, null, null)
            false
        }
    }
}
