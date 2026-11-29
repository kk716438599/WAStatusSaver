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

    private val allowedExtensions = listOf(".jpg", ".jpeg", ".png", ".webp", ".mp4", ".3gp", ".mkv")

    fun getStatusFiles(context: Context, treeUri: Uri): List<DocumentFile> {
        val rootDir = DocumentFile.fromTreeUri(context, treeUri) ?: return emptyList()
        val collected = mutableListOf<DocumentFile>()
        collectMediaFiles(rootDir, collected, depth = 0, maxDepth = 2)

        return collected
            .distinctBy { it.uri.toString() }
            .sortedByDescending { it.lastModified() }
    }

    private fun collectMediaFiles(
        dir: DocumentFile,
        out: MutableList<DocumentFile>,
        depth: Int,
        maxDepth: Int
    ) {
        val children = try {
            dir.listFiles()
        } catch (_: Exception) {
            emptyArray()
        }

        for (file in children) {
            val name = file.name.orEmpty()
            if (name == ".nomedia") continue

            if (file.isFile) {
                if (name.isBlank()) continue
                val mime = file.type.orEmpty().lowercase()
                val hasMediaMime = mime.startsWith("image/") || mime.startsWith("video/")
                val hasMediaExt = allowedExtensions.any { ext -> name.endsWith(ext, ignoreCase = true) }

                if (hasMediaMime || hasMediaExt || mime.isEmpty()) {
                    out.add(file)
                }
            } else if (file.isDirectory && depth < maxDepth) {
                collectMediaFiles(file, out, depth + 1, maxDepth)
            }
        }
    }

    fun saveStatusToGallery(context: Context, statusFile: DocumentFile): Boolean {
        val rawName = statusFile.name?.takeIf { it.isNotBlank() } ?: "status_${System.currentTimeMillis()}"
        val detectedMime = statusFile.type?.takeIf { it.isNotBlank() } ?: when {
            rawName.endsWith(".mp4", ignoreCase = true) || rawName.endsWith(".3gp", ignoreCase = true) || rawName.endsWith(".mkv", ignoreCase = true) -> "video/mp4"
            rawName.endsWith(".png", ignoreCase = true) -> "image/png"
            rawName.endsWith(".webp", ignoreCase = true) -> "image/webp"
            else -> "image/jpeg"
        }

        val isVideo = detectedMime.startsWith("video/")
        val finalName = if (rawName.contains(".")) {
            rawName
        } else {
            if (isVideo) "$rawName.mp4" else "$rawName.jpg"
        }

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
            put(MediaStore.MediaColumns.DISPLAY_NAME, finalName)
            put(MediaStore.MediaColumns.MIME_TYPE, detectedMime)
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
