package com.example

import com.example.qemu.SafIsoNbdServer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.io.RandomAccessFile
import java.net.Socket

class SafIsoNbdServerTest {

    @Test
    fun fixedNewstyleHandshakeOptGoAndReadServeExactIsoBytes() {
        val tmpIso = File.createTempFile("windroid_test_iso", ".iso")
        val payload = ByteArray(16384) { idx -> ((idx * 37 + 11) and 0xFF).toByte() }
        tmpIso.writeBytes(payload)

        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val raf = RandomAccessFile(tmpIso, "r")
        val server = SafIsoNbdServer.fromFileChannel(
            channel = raf.channel,
            size = payload.size.toLong(),
            extraCloseables = listOf(raf),
        )
        server.start(scope)

        try {
            assertTrue(server.port > 0)
            assertEquals("nbd:127.0.0.1:${server.port}", server.qemuNbdUri)

            Socket("127.0.0.1", server.port).use { socket ->
                val input = DataInputStream(socket.getInputStream())
                val out = DataOutputStream(socket.getOutputStream())

                // Verify server initial Fixed Newstyle handshake
                assertEquals(0x4e42444d41474943L, input.readLong()) // NBDMAGIC
                assertEquals(0x49484156454f5054L, input.readLong()) // IHAVEOPT
                val serverFlags = input.readUnsignedShort()
                assertEquals(3, serverFlags) // FIXED_NEWSTYLE | NO_ZEROES

                // Client flags
                out.writeInt(3)

                // Send NBD_OPT_STRUCTURED_REPLY (8) -> expect NBD_REP_ERR_UNSUP
                out.writeLong(0x49484156454f5054L)
                out.writeInt(8)
                out.writeInt(0)
                out.flush()

                assertEquals(0x0003e889045565a9L, input.readLong())
                assertEquals(8, input.readInt())
                assertEquals(0x80000001.toInt(), input.readInt())
                assertEquals(0, input.readInt())

                // Send NBD_OPT_GO (7) with empty export name
                out.writeLong(0x49484156454f5054L)
                out.writeInt(7)
                out.writeInt(6)
                out.writeInt(0) // export name length = 0
                out.writeShort(0) // info request count = 0
                out.flush()

                // Expect NBD_REP_INFO (NBD_INFO_EXPORT)
                assertEquals(0x0003e889045565a9L, input.readLong())
                assertEquals(7, input.readInt())
                assertEquals(3, input.readInt()) // NBD_REP_INFO
                assertEquals(12, input.readInt())
                assertEquals(0, input.readUnsignedShort()) // NBD_INFO_EXPORT
                assertEquals(payload.size.toLong(), input.readLong())
                assertEquals(3, input.readUnsignedShort()) // HAS_FLAGS | READ_ONLY

                // Expect NBD_REP_INFO (NBD_INFO_BLOCK_SIZE)
                assertEquals(0x0003e889045565a9L, input.readLong())
                assertEquals(7, input.readInt())
                assertEquals(3, input.readInt()) // NBD_REP_INFO
                assertEquals(14, input.readInt())
                assertEquals(3, input.readUnsignedShort()) // NBD_INFO_BLOCK_SIZE
                assertEquals(512, input.readInt())
                assertEquals(4096, input.readInt())
                assertEquals(4 * 1024 * 1024, input.readInt())

                // Expect NBD_REP_ACK
                assertEquals(0x0003e889045565a9L, input.readLong())
                assertEquals(7, input.readInt())
                assertEquals(1, input.readInt()) // NBD_REP_ACK
                assertEquals(0, input.readInt())

                // Transmission phase: NBD_CMD_READ 4096 bytes at offset 2048
                out.writeInt(0x25609513)
                out.writeShort(0)
                out.writeShort(0) // NBD_CMD_READ
                out.writeLong(42L)
                out.writeLong(2048L)
                out.writeInt(4096)
                out.flush()

                assertEquals(0x67446698, input.readInt()) // NBD_SIMPLE_REPLY_MAGIC
                assertEquals(0, input.readInt()) // error = 0
                assertEquals(42L, input.readLong())
                val received = ByteArray(4096)
                input.readFully(received)
                assertArrayEquals(payload.copyOfRange(2048, 2048 + 4096), received)

                // Transmission phase: NBD_CMD_WRITE -> rejected with EPERM (1)
                out.writeInt(0x25609513)
                out.writeShort(0)
                out.writeShort(1) // NBD_CMD_WRITE
                out.writeLong(99L)
                out.writeLong(0L)
                out.writeInt(4)
                out.writeInt(0x12345678)
                out.flush()

                assertEquals(0x67446698, input.readInt())
                assertEquals(1, input.readInt()) // EPERM
                assertEquals(99L, input.readLong())

                // Transmission phase: NBD_CMD_DISC
                out.writeInt(0x25609513)
                out.writeShort(0)
                out.writeShort(2) // NBD_CMD_DISC
                out.writeLong(100L)
                out.writeLong(0L)
                out.writeInt(0)
                out.flush()
            }
        } finally {
            server.close()
            scope.cancel()
            tmpIso.delete()
        }
    }
}
