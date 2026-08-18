package com.example.fxmusicplayer.data.editorial

import android.content.Context
import android.graphics.BitmapFactory
import java.io.ByteArrayOutputStream
import java.net.HttpURLConnection
import java.net.URI
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.MessageDigest
import java.util.UUID

class EditorialImageStore(context: Context) {
    private val imageDirectory = context.applicationContext.filesDir.toPath()
        .resolve("editorial")
        .resolve("images")

    fun saveEmbedded(trackKey: String, bytes: ByteArray): EditorialImageEntity? {
        if (bytes.isEmpty() || bytes.size > MAX_IMAGE_BYTES) return null
        val stored = store(bytes, detectMime(bytes)) ?: return null
        return EditorialImageEntity(
            imageId = "embedded-$trackKey",
            localPath = stored.path,
            sourceUrl = "",
            description = "Capa incorporada ao arquivo de áudio",
            author = "Arquivo local",
            attribution = "Capa incorporada — arquivo local",
            licenseName = "Local metadata",
            licenseUrl = "",
            sha256 = stored.sha256,
            width = stored.width,
            height = stored.height,
            sizeBytes = bytes.size.toLong(),
            fetchedAt = System.currentTimeMillis(),
        )
    }

    fun download(candidate: RemoteImageCandidate): EditorialImageEntity {
        val connection = URI(candidate.downloadUrl).toURL().openConnection() as HttpURLConnection
        val bytes: ByteArray
        val mime: String
        try {
            connection.connectTimeout = 12_000
            connection.readTimeout = 20_000
            connection.instanceFollowRedirects = true
            connection.setRequestProperty("User-Agent", "FXMusic/1.0 (personal Android music player)")
            val code = connection.responseCode
            if (code == 429 || code in 500..599) throw TransientEditorialException("Imagem HTTP $code")
            if (code !in 200..299) throw IllegalStateException("Imagem HTTP $code")
            val contentLength = connection.contentLengthLong
            if (contentLength > MAX_IMAGE_BYTES) throw IllegalStateException("Imagem excede 3 MB")
            mime = connection.contentType.orEmpty().substringBefore(';')
            bytes = connection.inputStream.use { input ->
                val output = ByteArrayOutputStream()
                val buffer = ByteArray(16 * 1024)
                var total = 0
                while (true) {
                    val read = input.read(buffer)
                    if (read < 0) break
                    total += read
                    if (total > MAX_IMAGE_BYTES) throw IllegalStateException("Imagem excede 3 MB")
                    output.write(buffer, 0, read)
                }
                output.toByteArray()
            }
        } finally {
            connection.disconnect()
        }
        val stored = store(bytes, mime) ?: throw IllegalStateException("Arquivo não é uma imagem válida")
        return EditorialImageEntity(
            imageId = stored.sha256,
            localPath = stored.path,
            sourceUrl = candidate.sourceUrl,
            description = candidate.description,
            author = candidate.author,
            attribution = candidate.attribution,
            licenseName = candidate.licenseName,
            licenseUrl = candidate.licenseUrl,
            sha256 = stored.sha256,
            width = stored.width,
            height = stored.height,
            sizeBytes = bytes.size.toLong(),
            fetchedAt = System.currentTimeMillis(),
        )
    }

    private fun store(bytes: ByteArray, declaredMime: String): StoredImage? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        val sha256 = MessageDigest.getInstance("SHA-256")
            .digest(bytes)
            .joinToString("") { "%02x".format(it) }
        val extension = when {
            declaredMime.contains("png", ignoreCase = true) -> "png"
            declaredMime.contains("webp", ignoreCase = true) -> "webp"
            else -> "jpg"
        }
        Files.createDirectories(imageDirectory)
        val target = imageDirectory.resolve("$sha256.$extension")
        if (!Files.exists(target)) {
            val temporary = imageDirectory.resolve("$sha256.${UUID.randomUUID()}.part")
            try {
                Files.write(temporary, bytes)
                try {
                    Files.move(
                        temporary,
                        target,
                        StandardCopyOption.ATOMIC_MOVE,
                        StandardCopyOption.REPLACE_EXISTING,
                    )
                } catch (_: AtomicMoveNotSupportedException) {
                    Files.move(temporary, target, StandardCopyOption.REPLACE_EXISTING)
                }
            } finally {
                Files.deleteIfExists(temporary)
            }
        }
        return StoredImage(
            path = target.toAbsolutePath().toString(),
            sha256 = sha256,
            width = bounds.outWidth,
            height = bounds.outHeight,
        )
    }

    private fun detectMime(bytes: ByteArray): String = when {
        bytes.size >= 8 && bytes[0] == 0x89.toByte() && bytes[1] == 0x50.toByte() -> "image/png"
        bytes.size >= 12 && String(bytes, 8, 4, Charsets.US_ASCII) == "WEBP" -> "image/webp"
        else -> "image/jpeg"
    }

    private data class StoredImage(
        val path: String,
        val sha256: String,
        val width: Int,
        val height: Int,
    )

    companion object {
        private const val MAX_IMAGE_BYTES = 3 * 1024 * 1024
    }
}
