package com.example

import android.view.KeyEvent
import com.example.diagnostics.CrashReporter
import com.example.model.AudioAdapter
import com.example.model.BootDevice
import com.example.model.FirmwareType
import com.example.model.HostHardwareInfo
import com.example.model.NetworkAdapter
import com.example.model.VmConfig
import com.example.qemu.HostHardwareInspector
import com.example.qemu.IsoInspector
import com.example.qemu.PcKeyMapper
import com.example.qemu.QemuCommandBuilder
import com.example.qemu.VirtualDiskManager
import com.example.qemu.VmConfigValidator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder

class QemuEngineUnitTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private fun galaxyTabA9Hardware(): HostHardwareInfo = HostHardwareInfo(
        deviceModel = "Samsung SM-X110",
        androidVersion = "Android 16 (API 36)",
        sdkInt = 36,
        primaryAbi = "arm64-v8a",
        supportedAbis = listOf("arm64-v8a"),
        isArm64Host = true,
        cpuCores = 8,
        totalRamMb = 4096,
        availableRamMb = 1850,
        recommendedMaxVmRamMb = 2048,
        safeDefaultVmRamMb = 1536,
        totalStorageBytes = 64L * 1024L * 1024L * 1024L,
        freeStorageBytes = 24L * 1024L * 1024L * 1024L,
        isLowMemoryDevice = true,
    )

    @Test
    fun `safe RAM bounds protect 4GB Galaxy Tab A9 from OOM`() {
        val (defaultRam, maxRam) = HostHardwareInspector.computeSafeRamBounds(4096)
        assertEquals(1536, defaultRam)
        assertTrue("Max RAM ($maxRam) should stay <= 2176 MB on 4 GB device", maxRam in 1536..2176)
        assertTrue(defaultRam <= maxRam)
    }

    @Test
    fun `validator blocks excessive RAM allocation above host ceiling`() {
        val diskFile = tempFolder.newFile("win11.qcow2")
        val cfg = VmConfig(
            name = "Win11 Test",
            cpuCores = 2,
            ramMb = 3584,
            diskSizeGb = 24,
            diskPath = diskFile.absolutePath,
            bootDevice = BootDevice.DISK_FIRST,
        )
        val result = VmConfigValidator.validate(cfg, galaxyTabA9Hardware(), null, isoCurrentlyReadable = false)
        assertFalse(result.isValid)
        assertTrue(result.blockingIssues.any { it.field == "RAM" })
    }

    @Test
    fun `validator allows safe 4GB Tab A9 configuration with existing disk and readable ISO`() {
        val diskFile = tempFolder.newFile("win11_safe.qcow2")
        val cfg = VmConfig(
            name = "Windows 11 Lite x64",
            cpuCores = 2,
            ramMb = 1536,
            diskSizeGb = 24,
            diskPath = diskFile.absolutePath,
            bootDevice = BootDevice.CDROM_FIRST,
            isoUri = "content://com.android.externalstorage.documents/document/win11.iso",
            isoFormatValid = true,
        )
        val result = VmConfigValidator.validate(cfg, galaxyTabA9Hardware(), null, isoCurrentlyReadable = true)
        assertTrue("Expected valid config, blockers=${result.blockingIssues}", result.isValid)
    }

    @Test
    fun `QemuCommandBuilder produces valid x86_64 TCG UEFI launch arguments`() {
        val cfg = VmConfig(
            name = "Win11 Lite",
            cpuCores = 2,
            ramMb = 1536,
            diskPath = "/data/files/disks/win11.qcow2",
            diskFormat = "qcow2",
            firmware = FirmwareType.UEFI,
            audioAdapter = AudioAdapter.INTEL_HDA,
            networkAdapter = NetworkAdapter.USER_E1000,
        )
        val spec = QemuCommandBuilder.build(
            binaryPath = "/data/app/lib/arm64/libqemu_system_x86_64.so",
            config = cfg,
            isoResolvedPath = "/proc/self/fd/42",
            ovmfCodePath = "/data/files/firmware/OVMF_CODE.fd",
            ovmfVarsPath = "/data/files/firmware/OVMF_VARS_vm_1.fd",
        )
        val cmd = spec.commandPreview
        assertTrue(cmd.contains("-machine q35,usb=on"))
        assertTrue(cmd.contains("-accel tcg,thread=multi"))
        assertTrue(cmd.contains("-m 1536M"))
        assertTrue(cmd.contains("OVMF_CODE.fd"))
        assertTrue(cmd.contains("file=/proc/self/fd/42"))
        assertTrue(cmd.contains("usb-tablet"))
        assertTrue(cmd.contains("ich9-intel-hda"))
        assertTrue(cmd.contains("e1000,netdev=net0"))
        assertTrue(cmd.contains("-vnc 127.0.0.1:1"))
        assertTrue(cmd.contains("-qmp tcp:127.0.0.1:4444"))
    }

    @Test
    fun `QemuCommandBuilder includes -L biosDataDir when online firmware pack is installed`() {
        val cfg = VmConfig(
            name = "Win11 Online Firmware",
            cpuCores = 2,
            ramMb = 1536,
            diskPath = "/data/files/disks/win11.qcow2",
        )
        val spec = QemuCommandBuilder.build(
            binaryPath = "/data/app/lib/arm64/libqemu_system_x86_64.so",
            config = cfg,
            isoResolvedPath = null,
            ovmfCodePath = "/data/files/firmware/OVMF_CODE.fd",
            ovmfVarsPath = "/data/files/firmware/OVMF_VARS_vm_1.fd",
            biosDataDir = "/data/files/qemu-data",
        )
        assertTrue(spec.commandPreview.contains("-L /data/files/qemu-data"))
    }

    @Test
    fun `VirtualDiskManager writes valid QCOW2 v3 sparse header`() {
        val file = File(tempFolder.root, "test_sparse.qcow2")
        val targetBytes = 24L * 1024L * 1024L * 1024L
        VirtualDiskManager.writeMinimalQcow2V3(file, targetBytes)

        assertTrue(file.exists())
        assertEquals(256L * 1024L, file.length()) // 256 KiB sparse footprint

        val header = ByteBuffer.wrap(file.readBytes().copyOfRange(0, 104)).order(ByteOrder.BIG_ENDIAN)
        assertEquals(0x514649FB, header.int) // QFI\xfb magic
        assertEquals(3, header.int)          // QCOW2 v3
        header.long // backing offset
        header.int  // backing size
        assertEquals(16, header.int)         // 64 KiB clusters
        assertEquals(targetBytes, header.long)
    }

    @Test
    fun `IsoInspector detects ISO-9660 and UDF volume signatures`() {
        val probe = ByteArray(36000)
        "CD001".toByteArray(Charsets.US_ASCII).copyInto(probe, 32769)
        "NSR02".toByteArray(Charsets.US_ASCII).copyInto(probe, 34817)
        val result = IsoInspector.detectIsoSignature(probe)
        assertTrue(result.isReadable)
        assertTrue(result.isValid)
        assertTrue(result.signatureType.contains("UDF"))
    }

    @Test
    fun `PcKeyMapper maps UEFI function keys and external keyboard codes`() {
        assertEquals("f2", PcKeyMapper.fromAndroidKeyCode(KeyEvent.KEYCODE_F2)?.qKeyCode)
        assertEquals("f12", PcKeyMapper.fromAndroidKeyCode(KeyEvent.KEYCODE_F12)?.qKeyCode)
        assertEquals("meta_l", PcKeyMapper.fromAndroidKeyCode(KeyEvent.KEYCODE_META_LEFT)?.qKeyCode)
        assertEquals("ret", PcKeyMapper.fromAndroidKeyCode(KeyEvent.KEYCODE_ENTER)?.qKeyCode)
        assertNotNull(PcKeyMapper.allKeys["esc"])
        assertNotNull(PcKeyMapper.allKeys["del"])
    }

    @Test
    fun `CrashReporter redacts private storage paths and SAF URIs`() {
        val raw = "Failed opening content://com.android.externalstorage/win11.iso at /storage/emulated/0/Download/secret.iso"
        val redacted = CrashReporter.redactSensitivePaths(raw)
        assertFalse(redacted.contains("secret.iso"))
        assertFalse(redacted.contains("content://"))
        assertTrue(redacted.contains("<redacted-saf-uri>"))
        assertTrue(redacted.contains("<redacted-storage-path>"))
    }
}
