package com.example.qemu

import android.graphics.Bitmap
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.net.InetSocketAddress
import java.net.Socket

/**
 * Native RFB 3.8 (VNC) framebuffer client connecting directly to QEMU's `-vnc 127.0.0.1:<port>`.
 * Decodes real guest display updates into a live Bitmap and sends X11 KeyEvents & PointerEvents.
 */
class RfbDisplayClient {

    private val _framebuffer = MutableStateFlow<Bitmap?>(null)
    val framebuffer: StateFlow<Bitmap?> = _framebuffer.asStateFlow()

    private val _resolution = MutableStateFlow(1024 to 768)
    val resolution: StateFlow<Pair<Int, Int>> = _resolution.asStateFlow()

    private val _connected = MutableStateFlow(false)
    val connected: StateFlow<Boolean> = _connected.asStateFlow()

    private val writeMutex = Mutex()
    private var socket: Socket? = null
    private var output: DataOutputStream? = null
    private var renderJob: Job? = null

    fun connect(
        scope: CoroutineScope,
        port: Int,
        onLog: (String) -> Unit,
        onDisconnected: (String) -> Unit,
    ) {
        disconnect()
        renderJob = scope.launch(Dispatchers.IO) {
            try {
                var connectedSocket: Socket? = null
                var lastConnectError: Throwable? = null
                for (attempt in 1..20) {
                    if (!currentCoroutineContext().isActive) return@launch
                    val candidate = Socket()
                    try {
                        candidate.connect(InetSocketAddress("127.0.0.1", port), 1500)
                        candidate.tcpNoDelay = true
                        connectedSocket = candidate
                        break
                    } catch (t: Throwable) {
                        lastConnectError = t
                        runCatching { candidate.close() }
                        delay(300L)
                    }
                }
                val s = connectedSocket ?: throw (lastConnectError ?: IllegalStateException("Unable to connect to QEMU VNC on 127.0.0.1:$port"))
                socket = s

                val input = DataInputStream(BufferedInputStream(s.getInputStream(), 65536))
                val out = DataOutputStream(BufferedOutputStream(s.getOutputStream(), 8192))
                output = out

                // 1. RFB Protocol Version Handshake
                val serverVersionBytes = ByteArray(12)
                input.readFully(serverVersionBytes)
                val serverVersion = String(serverVersionBytes, Charsets.US_ASCII).trim()
                onLog("RFB handshake: server=$serverVersion")
                out.write("RFB 003.008\n".toByteArray(Charsets.US_ASCII))
                out.flush()

                // 2. Security Types (select Security Type 1: None on loopback)
                val numSecTypes = input.readUnsignedByte()
                if (numSecTypes == 0) {
                    val reasonLen = input.readInt().coerceIn(0, 512)
                    val reason = ByteArray(reasonLen).also { input.readFully(it) }
                    error("RFB rejected connection: ${String(reason)}")
                }
                val secTypes = ByteArray(numSecTypes).also { input.readFully(it) }
                if (!secTypes.contains(1.toByte())) {
                    error("QEMU VNC server did not offer loopback SecurityType=None.")
                }
                out.writeByte(1)
                out.flush()
                val secResult = input.readInt()
                if (secResult != 0) error("RFB security handshake failed (code=$secResult)")

                // 3. ClientInit (shared = 1)
                out.writeByte(1)
                out.flush()

                // 4. ServerInit
                var fbWidth = input.readUnsignedShort().coerceIn(320, 3840)
                var fbHeight = input.readUnsignedShort().coerceIn(200, 2160)
                input.skipBytes(16) // default server pixel format
                val nameLen = input.readInt().coerceIn(0, 1024)
                val nameBytes = ByteArray(nameLen).also { input.readFully(it) }
                onLog("RFB connected: ${String(nameBytes)} (${fbWidth}x${fbHeight})")

                // 5. SetPixelFormat: 32bpp, 24-bit depth, little-endian, true-color, R@16 G@8 B@0
                writeMutex.withLock {
                    out.writeByte(0) // SetPixelFormat
                    out.writeByte(0); out.writeByte(0); out.writeByte(0) // padding
                    out.writeByte(32) // bits-per-pixel
                    out.writeByte(24) // depth
                    out.writeByte(0)  // big-endian-flag = false
                    out.writeByte(1)  // true-color-flag = true
                    out.writeShort(255) // red-max
                    out.writeShort(255) // green-max
                    out.writeShort(255) // blue-max
                    out.writeByte(16) // red-shift
                    out.writeByte(8)  // green-shift
                    out.writeByte(0)  // blue-shift
                    out.writeByte(0); out.writeByte(0); out.writeByte(0) // padding
                    out.flush()

                    // 6. SetEncodings: Raw (0) + DesktopSize pseudo-encoding (-223)
                    out.writeByte(2)
                    out.writeByte(0)
                    out.writeShort(2)
                    out.writeInt(0)
                    out.writeInt(-223)
                    out.flush()
                }

                var pixels = IntArray(fbWidth * fbHeight)
                _resolution.value = fbWidth to fbHeight
                _connected.value = true

                requestFramebufferUpdate(out, incremental = false, width = fbWidth, height = fbHeight)

                while (currentCoroutineContext().isActive && !s.isClosed) {
                    val msgType = input.readUnsignedByte()
                    when (msgType) {
                        0 -> { // FramebufferUpdate
                            input.readUnsignedByte() // padding
                            val numRects = input.readUnsignedShort()
                            var updated = false
                            for (i in 0 until numRects) {
                                val rx = input.readUnsignedShort()
                                val ry = input.readUnsignedShort()
                                val rw = input.readUnsignedShort()
                                val rh = input.readUnsignedShort()
                                val encoding = input.readInt()

                                when (encoding) {
                                    -223 -> { // DesktopSize change
                                        fbWidth = rw.coerceIn(320, 3840)
                                        fbHeight = rh.coerceIn(200, 2160)
                                        pixels = IntArray(fbWidth * fbHeight)
                                        _resolution.value = fbWidth to fbHeight
                                        onLog("Guest display resized to ${fbWidth}x${fbHeight}")
                                    }
                                    0 -> { // Raw 32-bit BGRA/RGBX
                                        val rowBytes = ByteArray(rw * 4)
                                        for (row in 0 until rh) {
                                            input.readFully(rowBytes)
                                            val destY = ry + row
                                            if (destY in 0 until fbHeight) {
                                                var offset = 0
                                                val base = destY * fbWidth + rx
                                                for (col in 0 until rw) {
                                                    val destX = rx + col
                                                    if (destX in 0 until fbWidth) {
                                                        val b = rowBytes[offset].toInt() and 0xFF
                                                        val g = rowBytes[offset + 1].toInt() and 0xFF
                                                        val r = rowBytes[offset + 2].toInt() and 0xFF
                                                        pixels[base + col] = (0xFF shl 24) or (r shl 16) or (g shl 8) or b
                                                    }
                                                    offset += 4
                                                }
                                            }
                                        }
                                        updated = true
                                    }
                                    else -> {
                                        error("Unsupported RFB encoding: $encoding")
                                    }
                                }
                            }
                            if (updated) {
                                val bmp = Bitmap.createBitmap(pixels, fbWidth, fbHeight, Bitmap.Config.ARGB_8888)
                                _framebuffer.value = bmp
                            }
                            delay(33L) // ~30 FPS pacing to conserve tablet CPU & battery
                            requestFramebufferUpdate(out, incremental = true, width = fbWidth, height = fbHeight)
                        }
                        1 -> { // SetColourMapEntries (skip)
                            input.readUnsignedByte()
                            input.readUnsignedShort()
                            val count = input.readUnsignedShort()
                            input.skipBytes(count * 6)
                        }
                        2 -> { /* Bell */ }
                        3 -> { // ServerCutText (skip)
                            input.skipBytes(3)
                            val len = input.readInt().coerceIn(0, 65536)
                            input.skipBytes(len)
                        }
                    }
                }
            } catch (t: Throwable) {
                if (_connected.value) {
                    onDisconnected(t.message ?: t.javaClass.simpleName)
                }
            } finally {
                _connected.value = false
                runCatching { socket?.close() }
                socket = null
                output = null
            }
        }
    }

    private suspend fun requestFramebufferUpdate(
        out: DataOutputStream,
        incremental: Boolean,
        width: Int,
        height: Int,
    ) {
        writeMutex.withLock {
            out.writeByte(3) // FramebufferUpdateRequest
            out.writeByte(if (incremental) 1 else 0)
            out.writeShort(0)
            out.writeShort(0)
            out.writeShort(width)
            out.writeShort(height)
            out.flush()
        }
    }

    suspend fun sendKeyEvent(x11KeySym: Int, down: Boolean) = withContext(Dispatchers.IO) {
        val out = output ?: return@withContext
        runCatching {
            writeMutex.withLock {
                out.writeByte(4) // KeyEvent
                out.writeByte(if (down) 1 else 0)
                out.writeShort(0)
                out.writeInt(x11KeySym)
                out.flush()
            }
        }
    }

    /**
     * Sends RFB PointerEvent:
     * buttonMask bits: 1=Left, 2=Middle, 4=Right, 8=ScrollUp, 16=ScrollDown
     */
    suspend fun sendPointerEvent(x: Int, y: Int, buttonMask: Int) = withContext(Dispatchers.IO) {
        val out = output ?: return@withContext
        val (w, h) = _resolution.value
        val clampedX = x.coerceIn(0, (w - 1).coerceAtLeast(0))
        val clampedY = y.coerceIn(0, (h - 1).coerceAtLeast(0))
        runCatching {
            writeMutex.withLock {
                out.writeByte(5) // PointerEvent
                out.writeByte(buttonMask and 0xFF)
                out.writeShort(clampedX)
                out.writeShort(clampedY)
                out.flush()
            }
        }
    }

    fun disconnect() {
        renderJob?.cancel()
        renderJob = null
        runCatching { socket?.close() }
        socket = null
        output = null
        _connected.value = false
        _framebuffer.value = null
    }
}
