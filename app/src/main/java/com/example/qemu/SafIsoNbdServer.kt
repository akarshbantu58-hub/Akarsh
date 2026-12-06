package com.example.qemu

import android.os.ParcelFileDescriptor
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.Closeable
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.FileInputStream
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.nio.ByteBuffer
import java.nio.channels.FileChannel

/**
 * Local loopback-only (127.0.0.1) read-only NBD (Fixed Newstyle) server backed directly by
 * an Android Storage Access Framework [ParcelFileDescriptor] or seekable [FileChannel].
 *
 * Why this exists:
 * Java's [ProcessBuilder] on Android closes all file descriptors >= 3 in the child process
 * before `execve()`, which breaks `/proc/self/fd/<N>` paths for SAF `content://` ISOs.
 * Serving the SAF descriptor via QEMU's built-in NBD block driver (`nbd:127.0.0.1:<port>`)
 * enables zero-copy, zero-storage-permission, random-access booting of multi-GB Windows ISOs
 * on Android 16 without copying the ISO into private app storage.
 */
class SafIsoNbdServer private constructor(
    private val fileChannel: FileChannel,
    private val exportSize: Long,
    private val backingCloseables: List<Closeable>,
    private val onLog: (String) -> Unit,
) : Closeable {

    private val serverSocket = ServerSocket(0, 8, InetAddress.getByName("127.0.0.1"))
    val port: Int get() = serverSocket.localPort
    val qemuNbdUri: String get() = "nbd:127.0.0.1:$port"

    private var acceptJob: Job? = null
    @Volatile
    private var closed = false

    fun start(scope: CoroutineScope) {
        acceptJob = scope.launch(Dispatchers.IO) {
            onLog("SAF ISO NBD bridge listening on 127.0.0.1:$port (${exportSize / (1024 * 1024)} MiB)")
            while (isActive && !closed && !serverSocket.isClosed) {
                val client = try {
                    serverSocket.accept()
                } catch (_: Throwable) {
                    break
                }
                launch(Dispatchers.IO) {
                    handleClient(client)
                }
            }
        }
    }

    private fun handleClient(socket: Socket) {
        try {
            socket.tcpNoDelay = true
            val input = DataInputStream(BufferedInputStream(socket.getInputStream(), 65536))
            val out = DataOutputStream(BufferedOutputStream(socket.getOutputStream(), 65536))

            // 1. Fixed Newstyle Server Handshake
            out.writeLong(NBD_MAGIC)
            out.writeLong(NBD_OPT_MAGIC)
            out.writeShort(NBD_FLAG_FIXED_NEWSTYLE or NBD_FLAG_NO_ZEROES)
            out.flush()

            val clientFlags = input.readInt()
            val noZeroes = (clientFlags and NBD_FLAG_C_NO_ZEROES) != 0

            // 2. Option Haggling Phase
            var enterTransmission = false
            while (!closed && !socket.isClosed) {
                val optMagic = input.readLong()
                if (optMagic != NBD_OPT_MAGIC) {
                    return
                }
                val optCode = input.readInt()
                val optLen = input.readInt()
                if (optLen < 0 || optLen > MAX_OPT_LENGTH) {
                    return
                }
                if (optLen > 0) {
                    skipFully(input, optLen.toLong())
                }

                when (optCode) {
                    NBD_OPT_EXPORT_NAME -> {
                        out.writeLong(exportSize)
                        out.writeShort(NBD_TRANSMISSION_FLAGS)
                        if (!noZeroes) {
                            out.write(ByteArray(124))
                        }
                        out.flush()
                        enterTransmission = true
                        break
                    }
                    NBD_OPT_ABORT -> {
                        writeOptionReply(out, optCode, NBD_REP_ACK, ByteArray(0))
                        out.flush()
                        return
                    }
                    NBD_OPT_LIST -> {
                        // Single default empty-name export
                        writeOptionReply(out, optCode, NBD_REP_SERVER, ByteArray(4))
                        writeOptionReply(out, optCode, NBD_REP_ACK, ByteArray(0))
                        out.flush()
                    }
                    NBD_OPT_INFO, NBD_OPT_GO -> {
                        // NBD_INFO_EXPORT: u16(0) + u64(size) + u16(transmission flags)
                        val exportInfo = ByteBuffer.allocate(12).apply {
                            putShort(NBD_INFO_EXPORT.toShort())
                            putLong(exportSize)
                            putShort(NBD_TRANSMISSION_FLAGS.toShort())
                        }.array()
                        writeOptionReply(out, optCode, NBD_REP_INFO, exportInfo)

                        // NBD_INFO_BLOCK_SIZE: u16(3) + u32(min=512) + u32(pref=4096) + u32(max=4MiB)
                        val blockInfo = ByteBuffer.allocate(14).apply {
                            putShort(NBD_INFO_BLOCK_SIZE.toShort())
                            putInt(512)
                            putInt(4096)
                            putInt(MAX_READ_LENGTH)
                        }.array()
                        writeOptionReply(out, optCode, NBD_REP_INFO, blockInfo)

                        writeOptionReply(out, optCode, NBD_REP_ACK, ByteArray(0))
                        out.flush()
                        if (optCode == NBD_OPT_GO) {
                            enterTransmission = true
                            break
                        }
                    }
                    else -> {
                        // Structured reply / TLS / meta contexts cleanly declined; QEMU falls back to simple replies
                        writeOptionReply(out, optCode, NBD_REP_ERR_UNSUP, ByteArray(0))
                        out.flush()
                    }
                }
            }

            if (!enterTransmission) return

            // 3. Transmission Phase
            var readBuf = ByteArray(65536)
            while (!closed && !socket.isClosed) {
                val reqMagic = try {
                    input.readInt()
                } catch (_: Throwable) {
                    break
                }
                if (reqMagic != NBD_REQUEST_MAGIC) break

                input.readUnsignedShort() // command flags
                val cmdType = input.readUnsignedShort()
                val handle = input.readLong()
                val offset = input.readLong()
                val length = input.readInt()

                when (cmdType) {
                    NBD_CMD_READ -> {
                        if (offset < 0L || length < 0 || length > MAX_READ_LENGTH || offset + length > exportSize) {
                            writeSimpleReply(out, NBD_EINVAL, handle)
                            out.flush()
                        } else {
                            if (readBuf.size < length) {
                                readBuf = ByteArray(length)
                            }
                            val readOk = readFullyAt(offset, readBuf, length)
                            if (readOk) {
                                writeSimpleReply(out, 0, handle)
                                if (length > 0) {
                                    out.write(readBuf, 0, length)
                                }
                                out.flush()
                            } else {
                                writeSimpleReply(out, NBD_EIO, handle)
                                out.flush()
                            }
                        }
                    }
                    NBD_CMD_WRITE -> {
                        if (length > 0) {
                            skipFully(input, length.toLong())
                        }
                        writeSimpleReply(out, NBD_EPERM, handle)
                        out.flush()
                    }
                    NBD_CMD_FLUSH -> {
                        writeSimpleReply(out, 0, handle)
                        out.flush()
                    }
                    NBD_CMD_TRIM, NBD_CMD_WRITE_ZEROES -> {
                        writeSimpleReply(out, NBD_EPERM, handle)
                        out.flush()
                    }
                    NBD_CMD_DISC -> {
                        break
                    }
                    else -> {
                        writeSimpleReply(out, NBD_EINVAL, handle)
                        out.flush()
                    }
                }
            }
        } catch (_: Throwable) {
            // Client disconnected or VM stopped
        } finally {
            runCatching { socket.close() }
        }
    }

    private fun readFullyAt(offset: Long, dest: ByteArray, length: Int): Boolean {
        return try {
            val bb = ByteBuffer.wrap(dest, 0, length)
            var pos = offset
            while (bb.hasRemaining()) {
                val n = fileChannel.read(bb, pos)
                if (n <= 0) {
                    // Pad trailing partial sector with zeroes if image is slightly unaligned
                    while (bb.hasRemaining()) bb.put(0)
                    break
                }
                pos += n
            }
            true
        } catch (_: Throwable) {
            false
        }
    }

    private fun writeOptionReply(
        out: DataOutputStream,
        optCode: Int,
        replyType: Int,
        payload: ByteArray,
    ) {
        out.writeLong(NBD_REP_MAGIC)
        out.writeInt(optCode)
        out.writeInt(replyType)
        out.writeInt(payload.size)
        if (payload.isNotEmpty()) {
            out.write(payload)
        }
    }

    private fun writeSimpleReply(out: DataOutputStream, errorCode: Int, handle: Long) {
        out.writeInt(NBD_SIMPLE_REPLY_MAGIC)
        out.writeInt(errorCode)
        out.writeLong(handle)
    }

    private fun skipFully(input: DataInputStream, bytes: Long) {
        var remaining = bytes
        val scratch = ByteArray(4096)
        while (remaining > 0) {
            val chunk = minOf(remaining, scratch.size.toLong()).toInt()
            input.readFully(scratch, 0, chunk)
            remaining -= chunk
        }
    }

    override fun close() {
        closed = true
        acceptJob?.cancel()
        acceptJob = null
        runCatching { serverSocket.close() }
        backingCloseables.forEach { closeable -> runCatching { closeable.close() } }
    }

    companion object {
        private const val NBD_MAGIC = 0x4e42444d41474943L // "NBDMAGIC"
        private const val NBD_OPT_MAGIC = 0x49484156454f5054L // "IHAVEOPT"
        private const val NBD_REP_MAGIC = 0x0003e889045565a9L

        private const val NBD_REQUEST_MAGIC = 0x25609513
        private const val NBD_SIMPLE_REPLY_MAGIC = 0x67446698

        private const val NBD_FLAG_FIXED_NEWSTYLE = 1 shl 0
        private const val NBD_FLAG_NO_ZEROES = 1 shl 1
        private const val NBD_FLAG_C_NO_ZEROES = 1 shl 1

        private const val NBD_FLAG_HAS_FLAGS = 1 shl 0
        private const val NBD_FLAG_READ_ONLY = 1 shl 1
        private const val NBD_TRANSMISSION_FLAGS = NBD_FLAG_HAS_FLAGS or NBD_FLAG_READ_ONLY

        private const val NBD_OPT_EXPORT_NAME = 1
        private const val NBD_OPT_ABORT = 2
        private const val NBD_OPT_LIST = 3
        private const val NBD_OPT_INFO = 6
        private const val NBD_OPT_GO = 7

        private const val NBD_REP_ACK = 1
        private const val NBD_REP_SERVER = 2
        private const val NBD_REP_INFO = 3
        private const val NBD_REP_ERR_UNSUP = 0x80000001.toInt()

        private const val NBD_INFO_EXPORT = 0
        private const val NBD_INFO_BLOCK_SIZE = 3

        private const val NBD_CMD_READ = 0
        private const val NBD_CMD_WRITE = 1
        private const val NBD_CMD_DISC = 2
        private const val NBD_CMD_FLUSH = 3
        private const val NBD_CMD_TRIM = 4
        private const val NBD_CMD_WRITE_ZEROES = 6

        private const val NBD_EPERM = 1
        private const val NBD_EIO = 5
        private const val NBD_EINVAL = 22

        private const val MAX_OPT_LENGTH = 65536
        private const val MAX_READ_LENGTH = 4 * 1024 * 1024 // 4 MiB

        fun fromParcelFileDescriptor(
            pfd: ParcelFileDescriptor,
            onLog: (String) -> Unit = {},
        ): SafIsoNbdServer {
            val fis = FileInputStream(pfd.fileDescriptor)
            val channel = fis.channel
            val size = runCatching { channel.size() }
                .getOrElse { pfd.statSize }
                .takeIf { it > 0L }
                ?: pfd.statSize.coerceAtLeast(0L)
            return SafIsoNbdServer(
                fileChannel = channel,
                exportSize = size,
                backingCloseables = listOf(channel, fis, pfd),
                onLog = onLog,
            )
        }

        fun fromFileChannel(
            channel: FileChannel,
            size: Long = channel.size(),
            extraCloseables: List<Closeable> = emptyList(),
            onLog: (String) -> Unit = {},
        ): SafIsoNbdServer {
            return SafIsoNbdServer(
                fileChannel = channel,
                exportSize = size,
                backingCloseables = listOf(channel) + extraCloseables,
                onLog = onLog,
            )
        }
    }
}
