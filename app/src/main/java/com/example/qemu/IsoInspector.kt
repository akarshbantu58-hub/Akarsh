package com.example.qemu

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.OpenableColumns
import com.example.model.IsoValidationResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream

class IsoInspector(private val context: Context) {

    suspend fun importAndValidateIso(uri: Uri): IsoValidationResult = withContext(Dispatchers.IO) {
        // Persist read access across app restarts via SAF (no root or storage permission required)
        runCatching {
            context.contentResolver.takePersistableUriPermission(
                uri,
                Intent.FLAG_GRANT_READ_URI_PERMISSION,
            )
        }

        var displayName = "unknown.iso"
        var sizeBytes = 0L

        runCatching {
            context.contentResolver.query(
                uri,
                arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE),
                null,
                null,
                null,
            )?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    val sizeIdx = cursor.getColumnIndex(OpenableColumns.SIZE)
                    if (nameIdx >= 0 && !cursor.isNull(nameIdx)) {
                        displayName = cursor.getString(nameIdx)
                    }
                    if (sizeIdx >= 0 && !cursor.isNull(sizeIdx)) {
                        sizeBytes = cursor.getLong(sizeIdx)
                    }
                }
            }
        }

        val inspection = inspectHeader(uri)
        val warning = when {
            !inspection.isReadable -> "Unable to read the selected file. Storage access may have been denied."
            sizeBytes in 1 until (10L * 1024L * 1024L) -> "File is under 10 MB — unusually small for a Windows installation ISO."
            !inspection.isValid -> "No ISO-9660 (CD001) or UDF (BEA01/NSR02/NSR03) signature found at sector 16. Ensure this is an uncompressed .iso image."
            else -> null
        }

        IsoValidationResult(
            uriString = uri.toString(),
            displayName = displayName,
            sizeBytes = sizeBytes,
            isReadable = inspection.isReadable,
            signatureType = inspection.signatureType,
            isValidIso = inspection.isValid,
            warningMessage = warning,
        )
    }

    fun isUriReadable(uriString: String?): Boolean {
        if (uriString.isNullOrBlank()) return false
        return runCatching {
            val uri = Uri.parse(uriString)
            context.contentResolver.openFileDescriptor(uri, "r")?.use { true } ?: false
        }.getOrDefault(false)
    }

    /**
     * Imports a user-supplied OVMF UEFI firmware file (OVMF_CODE.fd) via SAF into private app storage.
     */
    suspend fun importUefiFirmware(uri: Uri): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            val firmwareDir = File(context.filesDir, "firmware").apply { mkdirs() }
            val destFile = File(firmwareDir, "OVMF_CODE.fd")
            val input = context.contentResolver.openInputStream(uri)
                ?: error("Could not open selected firmware file.")
            var bytesCopied = 0L
            input.use { stream ->
                FileOutputStream(destFile).use { out ->
                    val buffer = ByteArray(16 * 1024)
                    while (true) {
                        val read = stream.read(buffer)
                        if (read <= 0) break
                        out.write(buffer, 0, read)
                        bytesCopied += read
                        if (bytesCopied > 32L * 1024L * 1024L) {
                            error("Firmware file exceeds 32 MB limit; expected OVMF_CODE.fd (2-4 MB).")
                        }
                    }
                }
            }
            if (bytesCopied < 64 * 1024) {
                destFile.delete()
                error("Selected file is too small ($bytesCopied bytes) to be valid OVMF UEFI firmware.")
            }
            destFile
        }
    }

    internal data class HeaderInspection(
        val isReadable: Boolean,
        val isValid: Boolean,
        val signatureType: String,
    )

    private fun inspectHeader(uri: Uri): HeaderInspection {
        return runCatching {
            context.contentResolver.openInputStream(uri)?.use { stream ->
                // Sector 16 begins at offset 32768 (0x8000). Read first 40 KB to scan primary volume descriptors.
                val probe = ByteArray(40960)
                var totalRead = 0
                while (totalRead < probe.size) {
                    val read = stream.read(probe, totalRead, probe.size - totalRead)
                    if (read <= 0) break
                    totalRead += read
                }
                detectIsoSignature(probe, totalRead)
            } ?: HeaderInspection(isReadable = false, isValid = false, signatureType = "Unreadable")
        }.getOrElse {
            HeaderInspection(isReadable = false, isValid = false, signatureType = "Access Error")
        }
    }

    companion object {
        internal fun detectIsoSignature(bytes: ByteArray, length: Int = bytes.size): HeaderInspection {
            if (length < 32774) {
                return HeaderInspection(isReadable = length > 0, isValid = false, signatureType = "Too Small")
            }
            val window = String(bytes, 32768, (length - 32768).coerceAtMost(8192), Charsets.ISO_8859_1)
            val hasUdf = window.contains("BEA01") || window.contains("NSR02") || window.contains("NSR03")
            val hasIso9660 = window.contains("CD001")
            return when {
                hasUdf && hasIso9660 -> HeaderInspection(true, true, "ISO-9660 + UDF (Windows Bootable)")
                hasUdf -> HeaderInspection(true, true, "UDF Bridge (Windows 10/11 ISO)")
                hasIso9660 -> HeaderInspection(true, true, "ISO-9660 Standard")
                else -> HeaderInspection(true, false, "Unknown Format")
            }
        }
    }
}
