package com.example.qemu

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Manages local virtual hard disks inside app-private storage (`filesDir/disks`).
 * Generates genuine sparse QCOW2 v3 images (only ~192 KB allocated on disk until guest writes)
 * so a 24 GB Windows virtual disk fits cleanly on a 64 GB Samsung Galaxy Tab A9.
 */
class VirtualDiskManager(private val context: Context) {

    fun disksDirectory(): File = File(context.filesDir, "disks").apply { mkdirs() }

    suspend fun createVirtualDisk(
        rawName: String,
        sizeGb: Int,
        format: String = "qcow2",
    ): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            val safeSizeGb = sizeGb.coerceIn(4, 256)
            val sanitized = rawName
                .lowercase()
                .replace(Regex("[^a-z0-9_-]"), "_")
                .trim('_')
                .ifBlank { "win11_disk" }
                .take(36)
            val ext = if (format.equals("raw", ignoreCase = true)) "img" else "qcow2"
            val uniqueName = "${sanitized}_${System.currentTimeMillis() % 100000}.$ext"
            val diskFile = File(disksDirectory(), uniqueName)

            val virtualBytes = safeSizeGb.toLong() * 1024L * 1024L * 1024L
            if (ext == "qcow2") {
                writeMinimalQcow2V3(diskFile, virtualBytes)
            } else {
                RandomAccessFile(diskFile, "rw").use { raf ->
                    raf.setLength(virtualBytes)
                }
            }
            diskFile
        }
    }

    suspend fun deleteDiskFile(path: String): Boolean = withContext(Dispatchers.IO) {
        runCatching {
            val file = File(path)
            if (file.exists() && file.canonicalPath.startsWith(disksDirectory().canonicalPath)) {
                file.delete()
            } else {
                false
            }
        }.getOrDefault(false)
    }

    companion object {
        private const val QCOW2_MAGIC = 0x514649FB // "QFI\xfb"
        private const val CLUSTER_BITS = 16 // 64 KiB clusters
        private const val CLUSTER_SIZE = 1 shl CLUSTER_BITS // 65536 bytes

        /**
         * Writes a valid, QEMU-compatible QCOW2 v3 sparse disk image with:
         * - Cluster 0: QCOW2 v3 header (104 bytes)
         * - Cluster 1: Refcount table pointing to Cluster 2
         * - Cluster 2: Refcount block marking Clusters 0, 1, 2, 3 as refcount=1
         * - Cluster 3: Empty L1 table
         * Total initial footprint: 256 KiB for any virtual capacity up to 256 GiB.
         */
        fun writeMinimalQcow2V3(file: File, virtualSizeBytes: Long) {
            val l2EntriesPerCluster = CLUSTER_SIZE / 8 // 8192
            val bytesPerL1Entry = l2EntriesPerCluster.toLong() * CLUSTER_SIZE.toLong() // 512 MiB
            val l1Size = ((virtualSizeBytes + bytesPerL1Entry - 1L) / bytesPerL1Entry).toInt().coerceAtLeast(1)

            val refcountTableOffset = CLUSTER_SIZE.toLong() // Cluster 1
            val refcountBlockOffset = CLUSTER_SIZE.toLong() * 2L // Cluster 2
            val l1TableOffset = CLUSTER_SIZE.toLong() * 3L // Cluster 3

            val header = ByteBuffer.allocate(104).order(ByteOrder.BIG_ENDIAN).apply {
                putInt(QCOW2_MAGIC)                // 0..3: magic
                putInt(3)                          // 4..7: version = 3
                putLong(0L)                        // 8..15: backing_file_offset
                putInt(0)                          // 16..19: backing_file_size
                putInt(CLUSTER_BITS)               // 20..23: cluster_bits (64 KiB)
                putLong(virtualSizeBytes)          // 24..31: size
                putInt(0)                          // 32..35: crypt_method (none)
                putInt(l1Size)                     // 36..39: l1_size
                putLong(l1TableOffset)             // 40..47: l1_table_offset
                putLong(refcountTableOffset)       // 48..55: refcount_table_offset
                putInt(1)                          // 56..59: refcount_table_clusters
                putInt(0)                          // 60..63: nb_snapshots
                putLong(0L)                        // 64..71: snapshots_offset
                putLong(0L)                        // 72..79: incompatible_features
                putLong(0L)                        // 80..87: compatible_features
                putLong(0L)                        // 88..95: autoclear_features
                putInt(4)                          // 96..99: refcount_order (2^4 = 16-bit refcounts)
                putInt(104)                        // 100..103: header_length
            }

            RandomAccessFile(file, "rw").use { raf ->
                raf.setLength(CLUSTER_SIZE.toLong() * 4L) // 256 KiB total allocated
                raf.seek(0L)
                raf.write(header.array())

                // Cluster 1: Refcount table entry 0 -> Cluster 2
                raf.seek(refcountTableOffset)
                val rtEntry = ByteBuffer.allocate(8).order(ByteOrder.BIG_ENDIAN)
                    .putLong(refcountBlockOffset)
                raf.write(rtEntry.array())

                // Cluster 2: Refcount block marking clusters 0, 1, 2, 3 as in-use (refcount = 1)
                raf.seek(refcountBlockOffset)
                val rb = ByteBuffer.allocate(8).order(ByteOrder.BIG_ENDIAN)
                    .putShort(1)
                    .putShort(1)
                    .putShort(1)
                    .putShort(1)
                raf.write(rb.array())
            }
        }
    }
}
