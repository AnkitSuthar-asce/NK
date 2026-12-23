package com.example.data.io

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.content.FileProvider
import java.io.File

object FileShareHelper {

    fun createCameraCaptureUri(context: Context): Uri {
        val dir = File(context.cacheDir, "captures").apply { mkdirs() }
        val file = File(dir, "note_${System.currentTimeMillis()}.jpg")
        return FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
    }

    fun writeExportFile(context: Context, fileName: String, bytes: ByteArray): File {
        val dir = File(context.cacheDir, "exports").apply { mkdirs() }
        val safeName = fileName.replace(Regex("""[^a-zA-Z0-9._-]"""), "_")
        val file = File(dir, safeName)
        file.writeBytes(bytes)
        return file
    }

    fun shareFile(context: Context, file: File, mimeType: String, title: String) {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = mimeType
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, file.nameWithoutExtension)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(intent, title))
    }

    fun buildSafeFileBaseName(clientName: String, date: String): String {
        val c = clientName.trim().ifBlank { "Bill" }
            .replace(Regex("""[^a-zA-Z0-9]+"""), "_")
            .trim('_')
        val d = date.trim().ifBlank { "today" }
            .replace(Regex("""[^a-zA-Z0-9]+"""), "_")
            .trim('_')
        return "NK_WoodWork_${c}_$d"
    }
}
