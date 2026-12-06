package com.example.qemu

import com.example.model.AudioAdapter
import com.example.model.BootDevice
import com.example.model.FirmwareType
import com.example.model.GraphicsAdapter
import com.example.model.Machine
import com.example.model.VmConfig

data class QemuLaunchSpec(
    val binaryPath: String,
    val args: List<String>,
    val vncDisplayPort: Int,
    val qmpPort: Int,
) {
    val fullCommand: List<String> get() = listOf(binaryPath) + args
    val commandPreview: String get() = fullCommand.joinToString(" ") { arg ->
        if (arg.contains(" ")) "\"$arg\"" else arg
    }
}

object QemuCommandBuilder {

    const val DEFAULT_VNC_DISPLAY_INDEX = 1 // Port 5901
    const val DEFAULT_VNC_PORT = 5900 + DEFAULT_VNC_DISPLAY_INDEX
    const val DEFAULT_QMP_PORT = 4444

    /**
     * Builds an authentic `qemu-system-x86_64` invocation tailored for ARM64 Android hosts
     * running x86_64 guests via multi-threaded TCG software emulation.
     */
    fun build(
        binaryPath: String,
        config: VmConfig,
        isoResolvedPath: String?,
        ovmfCodePath: String?,
        ovmfVarsPath: String?,
        biosDataDir: String? = null,
        isAudioBackendAvailable: Boolean = true,
        vncDisplayIndex: Int = DEFAULT_VNC_DISPLAY_INDEX,
        qmpPort: Int = DEFAULT_QMP_PORT,
    ): QemuLaunchSpec {
        val args = mutableListOf<String>()

        if (!biosDataDir.isNullOrBlank()) {
            args += listOf("-L", biosDataDir)
        }

        // Machine type & TCG acceleration (x86_64 guest on ARM64 host)
        val machineType = if (config.firmware == FirmwareType.UEFI) "q35" else "pc"
        val tcgTbSizeMb = if (config.ramMb <= 1536) 64 else 128
        args += listOf(
            "-name", config.name.ifBlank { "WINDROID-11" },
            "-machine", "$machineType,usb=on",
            "-accel", "tcg,thread=multi,tb-size=$tcgTbSizeMb",
            "-cpu", "qemu64,+ssse3,+sse4.1,+sse4.2,+popcnt,+cx16,+lahf_lm,+x2apic",
            "-smp", "cores=${config.cpuCores.coerceIn(1, 8)},threads=1,sockets=1",
            "-m", "${config.ramMb.coerceIn(512, 8192)}M",
            "-rtc", "base=localtime,clock=host",
        )

        // Firmware: UEFI OVMF pflash when UEFI is selected and firmware files exist
        if (config.firmware == FirmwareType.UEFI && !ovmfCodePath.isNullOrBlank()) {
            args += listOf(
                "-drive", "if=pflash,format=raw,readonly=on,file=$ovmfCodePath",
            )
            if (!ovmfVarsPath.isNullOrBlank()) {
                args += listOf(
                    "-drive", "if=pflash,format=raw,file=$ovmfVarsPath",
                )
            }
        }

        // Primary Virtual Disk
        if (config.diskPath.isNotBlank()) {
            val fmt = if (config.diskFormat.equals("raw", ignoreCase = true)) "raw" else "qcow2"
            args += listOf(
                "-drive", "file=${config.diskPath},if=ide,index=0,media=disk,format=$fmt,cache=writeback",
            )
        }

        // Windows / OS ISO media (local path or loopback NBD bridge for Android SAF content:// URIs)
        if (!isoResolvedPath.isNullOrBlank()) {
            args += listOf(
                "-drive", "file=$isoResolvedPath,format=raw,if=ide,index=1,media=cdrom,readonly=on",
            )
        }

        // Boot device & interactive firmware menu
        val bootMenuFlag = if (config.bootDevice == BootDevice.BOOT_MENU) "on" else "on"
        args += listOf("-boot", "order=${config.bootDevice.qemuOrder},menu=$bootMenuFlag,splash-time=5000")

        // Graphics adapter
        when (config.graphics) {
            GraphicsAdapter.STD_VGA -> {
                args += listOf(
                    "-vga", "std",
                    "-global", "VGA.vgamem_mb=16",
                )
            }
            GraphicsAdapter.VIRTIO_GPU -> {
                args += listOf(
                    "-device", "virtio-vga,xres=${config.resolution.width},yres=${config.resolution.height}",
                )
            }
            GraphicsAdapter.RAMFB -> {
                args += listOf("-vga", "none", "-device", "ramfb")
            }
            GraphicsAdapter.QXL -> {
                args += listOf("-vga", "qxl")
            }
        }

        // USB controller & absolute tablet pointer for crisp touchscreen mouse control
        args += listOf(
            "-device", "qemu-xhci,id=xhci",
            "-device", "usb-kbd,bus=xhci.0",
            "-device", "usb-tablet,bus=xhci.0",
        )

        // Null-safe Virtual Audio via Machine.getSoundCard()
        val machine: Machine = config.toMachine(audioAvailable = isAudioBackendAvailable)
        val soundCard = Machine.safeGetSoundCard(machine)
        if (machine.hasActiveSoundCard() && soundCard != AudioAdapter.NONE.qemuSoundCard) {
            args += listOf("-audiodev", "none,id=snd0")
            when (soundCard) {
                "hda" -> args += listOf("-device", "ich9-intel-hda", "-device", "hda-duplex,audiodev=snd0")
                "ac97" -> args += listOf("-device", "AC97,audiodev=snd0")
                "sb16" -> args += listOf("-device", "sb16,audiodev=snd0")
            }
        }

        // Virtual Networking (user-mode SLIRP NAT)
        val nicDevice = config.networkAdapter.qemuDevice
        if (!nicDevice.isNullOrBlank()) {
            args += listOf(
                "-netdev", "user,id=net0",
                "-device", "$nicDevice,netdev=net0",
            )
        } else {
            args += listOf("-nic", "none")
        }

        // Framebuffer over loopback VNC (RFB 3.8) + QMP JSON-RPC control socket
        args += listOf(
            "-display", "none",
            "-vnc", "127.0.0.1:$vncDisplayIndex",
            "-qmp", "tcp:127.0.0.1:$qmpPort,server=on,wait=off",
            "-no-reboot",
        )

        return QemuLaunchSpec(
            binaryPath = binaryPath,
            args = args,
            vncDisplayPort = 5900 + vncDisplayIndex,
            qmpPort = qmpPort,
        )
    }
}
