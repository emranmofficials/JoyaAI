package com.aponai.assistant.chat.presentation

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.OpenableColumns
import com.aponai.assistant.chat.data.AttachmentType
import com.aponai.assistant.chat.data.ChatAttachment
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.UUID

/**
 * Storage Access Framework helper for reading attachment metadata, classifying file types,
 * reading small text/code previews, and opening attachments via Android intents.
 */
object AttachmentHelper {

    private val CODE_EXTENSIONS = setOf(
        "kt", "kts", "java", "py", "js", "ts", "tsx", "jsx", "json", "xml",
        "html", "css", "sh", "bash", "yaml", "yml", "md", "sql", "c", "cpp", "h", "rs", "go"
    )

    private val DOC_EXTENSIONS = setOf(
        "doc", "docx", "txt", "rtf", "odt", "csv", "xls", "xlsx", "ppt", "pptx"
    )

    suspend fun loadAttachment(
        context: Context,
        uri: Uri,
        onProgress: (Float) -> Unit = {}
    ): ChatAttachment = withContext(Dispatchers.IO) {
        onProgress(0.25f)
        runCatching {
            context.contentResolver.takePersistableUriPermission(
                uri,
                Intent.FLAG_GRANT_READ_URI_PERMISSION
            )
        }

        var name = "attachment"
        var size = -1L
        runCatching {
            context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    val sizeIdx = cursor.getColumnIndex(OpenableColumns.SIZE)
                    if (nameIdx >= 0) name = cursor.getString(nameIdx) ?: name
                    if (sizeIdx >= 0 && !cursor.isNull(sizeIdx)) size = cursor.getLong(sizeIdx)
                }
            }
        }
        onProgress(0.6f)

        val mime = context.contentResolver.getType(uri).orEmpty().ifEmpty { "*/*" }
        val ext = name.substringAfterLast('.', "").lowercase()
        val type = classifyType(mime, ext)

        val codePreview = if (type == AttachmentType.CODE || mime.startsWith("text/")) {
            readTextSnippet(context, uri)
        } else {
            null
        }
        onProgress(1f)

        ChatAttachment(
            id = UUID.randomUUID().toString(),
            uriString = uri.toString(),
            displayName = name,
            mimeType = mime,
            sizeBytes = size,
            type = type,
            codePreview = codePreview,
            progress = 1f
        )
    }

    fun openAttachment(context: Context, attachment: ChatAttachment): String? {
        val uri = runCatching { Uri.parse(attachment.uriString) }.getOrNull()
            ?: return "invalid file uri"
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, attachment.mimeType.ifEmpty { "*/*" })
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return try {
            context.startActivity(intent)
            null
        } catch (_: ActivityNotFoundException) {
            "no app installed to open ${attachment.type.badge.lowercase()} (${attachment.mimeType})"
        } catch (_: SecurityException) {
            "file access permission expired — please reattach"
        } catch (t: Throwable) {
            t.message ?: "could not open attachment"
        }
    }

    fun formatBytes(bytes: Long): String {
        if (bytes < 0L) return "unknown size"
        if (bytes < 1024L) return "$bytes B"
        val kb = bytes / 1024.0
        if (kb < 1024.0) return "%.1f KB".format(kb)
        val mb = kb / 1024.0
        return "%.1f MB".format(mb)
    }

    private fun classifyType(mime: String, ext: String): AttachmentType {
        return when {
            mime.startsWith("image/") -> AttachmentType.IMAGE
            mime == "application/pdf" || ext == "pdf" -> AttachmentType.PDF
            ext in CODE_EXTENSIONS -> AttachmentType.CODE
            ext in DOC_EXTENSIONS || mime.startsWith("text/") ||
                mime.contains("document") || mime.contains("msword") ||
                mime.contains("spreadsheet") -> AttachmentType.DOCUMENT
            else -> AttachmentType.FILE
        }
    }

    private fun readTextSnippet(context: Context, uri: Uri): String? {
        return runCatching {
            context.contentResolver.openInputStream(uri)?.use { stream ->
                val buf = ByteArray(16_384)
                val read = stream.read(buf)
                if (read <= 0) return null
                String(buf, 0, read, Charsets.UTF_8)
            }
        }.getOrNull()
    }
}
