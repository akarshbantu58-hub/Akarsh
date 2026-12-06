package com.example.qemu

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.BufferedReader
import java.io.BufferedWriter
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.InetSocketAddress
import java.net.Socket

/**
 * Real QEMU Machine Protocol (QMP) JSON-RPC client over localhost TCP.
 * Controls VM pause (`stop`), resume (`cont`), reset (`system_reset`),
 * ACPI shutdown (`system_powerdown`), exit (`quit`), and hardware key injection (`input-send-event`).
 */
class QmpClient {

    private val mutex = Mutex()
    private var socket: Socket? = null
    private var reader: BufferedReader? = null
    private var writer: BufferedWriter? = null

    val isConnected: Boolean
        get() = socket?.let { it.isConnected && !it.isClosed } == true

    suspend fun connect(port: Int, timeoutMs: Int = 2500): Result<String> = withContext(Dispatchers.IO) {
        mutex.withLock {
            runCatching {
                disconnectInternal()
                val s = Socket()
                s.connect(InetSocketAddress("127.0.0.1", port), timeoutMs)
                s.soTimeout = 3000
                val r = BufferedReader(InputStreamReader(s.getInputStream()))
                val w = BufferedWriter(OutputStreamWriter(s.getOutputStream()))

                val greeting = r.readLine() ?: ""
                w.write("""{"execute":"qmp_capabilities"}""")
                w.newLine()
                w.flush()
                val capResponse = r.readLine() ?: ""

                socket = s
                reader = r
                writer = w
                "$greeting | $capResponse"
            }
        }
    }

    suspend fun pause(): Result<String> = sendRawCommand("""{"execute":"stop"}""")

    suspend fun resume(): Result<String> = sendRawCommand("""{"execute":"cont"}""")

    suspend fun systemReset(): Result<String> = sendRawCommand("""{"execute":"system_reset"}""")

    suspend fun systemPowerdown(): Result<String> = sendRawCommand("""{"execute":"system_powerdown"}""")

    suspend fun quit(): Result<String> = sendRawCommand("""{"execute":"quit"}""")

    suspend fun sendKey(qKeyCode: String, down: Boolean): Result<String> {
        val escaped = qKeyCode.replace("\"", "")
        val payload =
            """{"execute":"input-send-event","arguments":{"events":[{"type":"key","data":{"down":$down,"key":{"type":"qcode","data":"$escaped"}}}]}}"""
        return sendRawCommand(payload)
    }

    suspend fun sendKeyCombo(qKeyCodes: List<String>): Result<String> {
        if (qKeyCodes.isEmpty()) return Result.success("empty")
        val downEvents = qKeyCodes.joinToString(",") { code ->
            val safe = code.replace("\"", "")
            """{"type":"key","data":{"down":true,"key":{"type":"qcode","data":"$safe"}}}"""
        }
        val upEvents = qKeyCodes.reversed().joinToString(",") { code ->
            val safe = code.replace("\"", "")
            """{"type":"key","data":{"down":false,"key":{"type":"qcode","data":"$safe"}}}"""
        }
        return sendRawCommand("""{"execute":"input-send-event","arguments":{"events":[$downEvents,$upEvents]}}""")
    }

    private suspend fun sendRawCommand(json: String): Result<String> = withContext(Dispatchers.IO) {
        mutex.withLock {
            runCatching {
                val w = writer ?: error("QMP control socket is not connected.")
                val r = reader ?: error("QMP reader is not connected.")
                w.write(json)
                w.newLine()
                w.flush()
                r.readLine() ?: ""
            }
        }
    }

    suspend fun disconnect() = withContext(Dispatchers.IO) {
        mutex.withLock { disconnectInternal() }
    }

    private fun disconnectInternal() {
        runCatching { writer?.close() }
        runCatching { reader?.close() }
        runCatching { socket?.close() }
        writer = null
        reader = null
        socket = null
    }
}
