#!/usr/bin/env python3
"""
Fetches and packages a real Android ARM64 (aarch64 / Bionic) QEMU x86_64 runtime
from the official Termux aarch64 APT repository into this Android project:

  - app/src/main/jniLibs/arm64-v8a/libqemu_system_x86_64.so
  - app/src/main/jniLibs/arm64-v8a/lib*.so  (transitive DT_NEEDED Android Bionic libs)
  - app/src/main/assets/qemu-data/*         (PC BIOS, VGA BIOS, PXE ROMs, optional UEFI EDK2)

Why this script transforms shared library names:
  Android PackageManager ONLY packages and extracts files in jniLibs/arm64-v8a/
  matching `lib*.so`. Versioned SONAMEs like `libglib-2.0.so.0` or `libz.so.1`
  would otherwise be silently dropped by Android. This script:
    1. Resolves the exact DT_NEEDED dependency closure of `qemu-system-x86_64`.
    2. Normalizes versioned library names (e.g. `libglib-2.0.so.0` -> `libglib-2.0_0.so`).
    3. Rewrites DT_SONAME and DT_NEEDED references using `patchelf --page-size 16384`.
    4. Sets DT_RUNPATH to `$ORIGIN` so Android's /system/bin/linker64 resolves every
       bundled library directly from applicationInfo.nativeLibraryDir.
    5. Verifies AArch64 ELF architecture, /system/bin/linker64 interpreter, zero
       unresolved DT_NEEDED references, and strict `lib*.so` filenames.
"""

from __future__ import annotations

import argparse
import bz2
import gzip
import hashlib
import os
import re
import shutil
import subprocess
import sys
import tempfile
import urllib.error
import urllib.request
from pathlib import Path
from typing import Dict, Iterable, List, Optional, Set, Tuple

TERMUX_MIRRORS = [
    "https://packages.termux.dev/apt/termux-main",
    "https://mirrors.kernel.org/termux/apt/termux-main",
    "https://grimler.se/termux/termux-main",
    "https://mirror.fcix.net/termux/termux-main",
]

ROOT_PACKAGES = [
    "qemu-system-x86-64-headless",
    "qemu-common",
]

# Public Android NDK / Bionic libraries guaranteed in /system/lib64 on Android 7-16.
# NOTE: `libz.so` is intentionally kept here ONLY for exact `libz.so` references;
# Termux's `libz.so.1` is bundled separately as `libz_1.so` to avoid symbol mismatches.
ANDROID_SYSTEM_LIBS: Set[str] = {
    "libc.so",
    "libm.so",
    "libdl.so",
    "liblog.so",
    "libz.so",
    "libandroid.so",
    "libOpenSLES.so",
    "libEGL.so",
    "libGLESv1_CM.so",
    "libGLESv2.so",
    "libGLESv3.so",
    "libvulkan.so",
    "libaaudio.so",
    "libmediandk.so",
    "libjnigraphics.so",
    "libcamera2ndk.so",
    "libnativewindow.so",
    "libsync.so",
}

# Pure Termux meta/shell wrapper packages that never contain runtime .so libraries.
SKIP_DEPENDENCY_PACKAGES: Set[str] = {
    "bash",
    "dash",
    "termux-am",
    "termux-am-socket",
    "termux-exec",
    "termux-keyring",
    "termux-licenses",
    "termux-tools",
}

VALID_JNILIB_RE = re.compile(r"^lib[A-Za-z0-9._+-]+\.so$")
VERSIONED_SO_RE = re.compile(r"^(.+?)\.so\.([A-Za-z0-9._+-]+)$")

# Essential QEMU PC-BIOS / VGA / NIC / UEFI data files to ship in assets/qemu-data/
BIOS_INCLUDE_PATTERNS = (
    "bios.bin",
    "bios-256k.bin",
    "bios-microvm.bin",
    "qboot.rom",
    "kvmvapic.bin",
    "linuxboot.bin",
    "linuxboot_dma.bin",
    "multiboot.bin",
    "multiboot_dma.bin",
    "pvh.bin",
    "vgabios.bin",
    "vgabios-stdvga.bin",
    "vgabios-cirrus.bin",
    "vgabios-qxl.bin",
    "vgabios-virtio.bin",
    "vgabios-ramfb.bin",
    "vgabios-bochs-display.bin",
    "efi-e1000.rom",
    "efi-e1000e.rom",
    "efi-virtio.rom",
    "efi-rtl8139.rom",
    "efi-ne2k_pci.rom",
    "efi-pcnet.rom",
    "pxe-e1000.rom",
    "pxe-virtio.rom",
    "pxe-rtl8139.rom",
    "edk2-x86_64-code.fd",
    "edk2-i386-vars.fd",
    "edk2-x86_64-secure-code.fd",
)


def log(msg: str) -> None:
    print(f"[bundle_android_qemu] {msg}", flush=True)


def run_cmd(cmd: List[str], check: bool = True) -> subprocess.CompletedProcess:
    proc = subprocess.run(cmd, stdout=subprocess.PIPE, stderr=subprocess.PIPE, text=True)
    if check and proc.returncode != 0:
        raise RuntimeError(
            f"Command failed ({proc.returncode}): {' '.join(cmd)}\n"
            f"STDOUT:\n{proc.stdout}\nSTDERR:\n{proc.stderr}"
        )
    return proc


def check_host_tools() -> None:
    missing = [tool for tool in ("patchelf", "readelf", "dpkg-deb") if shutil.which(tool) is None]
    if missing:
        raise RuntimeError(
            f"Missing required host tools: {', '.join(missing)}. "
            "Install them with: sudo apt-get update && sudo apt-get install -y patchelf binutils dpkg"
        )


def download_bytes(url: str, timeout: int = 60) -> bytes:
    req = urllib.request.Request(
        url,
        headers={"User-Agent": "WINDROID-11-CI/1.0 (+https://github.com/akarshbantu58-hub/WINDROID-11)"},
    )
    with urllib.request.urlopen(req, timeout=timeout) as resp:
        return resp.read()


def download_file(url: str, dest: Path, expected_sha256: Optional[str] = None) -> None:
    if dest.exists() and expected_sha256:
        actual = hashlib.sha256(dest.read_bytes()).hexdigest()
        if actual.lower() == expected_sha256.lower():
            return
    dest.parent.mkdir(parents=True, exist_ok=True)
    tmp = dest.with_suffix(dest.suffix + ".tmp")
    req = urllib.request.Request(
        url,
        headers={"User-Agent": "WINDROID-11-CI/1.0 (+https://github.com/akarshbantu58-hub/WINDROID-11)"},
    )
    with urllib.request.urlopen(req, timeout=120) as resp, open(tmp, "wb") as out:
        shutil.copyfileobj(resp, out, length=256 * 1024)
    if expected_sha256:
        actual = hashlib.sha256(tmp.read_bytes()).hexdigest()
        if actual.lower() != expected_sha256.lower():
            tmp.unlink(missing_ok=True)
            raise RuntimeError(
                f"SHA-256 mismatch for {url}: expected {expected_sha256}, got {actual}"
            )
    tmp.replace(dest)


def fetch_packages_index() -> Tuple[str, str]:
    last_err: Optional[Exception] = None
    for mirror in TERMUX_MIRRORS:
        for rel in (
            "dists/stable/main/binary-aarch64/Packages.gz",
            "dists/stable/main/binary-aarch64/Packages",
        ):
            url = f"{mirror}/{rel}"
            try:
                log(f"Fetching Termux aarch64 package index: {url}")
                raw = download_bytes(url, timeout=60)
                text = gzip.decompress(raw).decode("utf-8", errors="replace") if rel.endswith(".gz") else raw.decode("utf-8", errors="replace")
                if "Package: qemu-system-x86-64-headless" in text:
                    log(f"Using Termux mirror: {mirror}")
                    return mirror, text
            except Exception as exc:
                last_err = exc
                log(f"Mirror probe failed ({url}): {exc}")
    raise RuntimeError(f"Unable to fetch Termux aarch64 Packages index from any mirror: {last_err}")


def parse_packages_index(text: str) -> Dict[str, Dict[str, str]]:
    packages: Dict[str, Dict[str, str]] = {}
    current: Dict[str, str] = {}
    last_key: Optional[str] = None

    for line in text.splitlines():
        if not line.strip():
            if "Package" in current:
                packages[current["Package"]] = current
            current = {}
            last_key = None
            continue
        if line.startswith((" ", "\t")) and last_key:
            current[last_key] += "\n" + line.strip()
        elif ":" in line:
            key, val = line.split(":", 1)
            key = key.strip()
            current[key] = val.strip()
            last_key = key

    if "Package" in current:
        packages[current["Package"]] = current
    return packages


def parse_depends(dep_field: str) -> List[str]:
    if not dep_field:
        return []
    result: List[str] = []
    for item in dep_field.split(","):
        # Pick the first alternative in `a | b`
        first_alt = item.split("|")[0].strip()
        if not first_alt:
            continue
        pkg_name = first_alt.split("(", 1)[0].strip()
        if pkg_name:
            result.append(pkg_name)
    return result


def resolve_closure(packages: Dict[str, Dict[str, str]], roots: Iterable[str]) -> List[str]:
    visited: Set[str] = set()
    ordered: List[str] = []
    queue: List[str] = list(roots)

    while queue:
        pkg = queue.pop(0)
        if pkg in visited or pkg in SKIP_DEPENDENCY_PACKAGES:
            continue
        if pkg not in packages:
            log(f"Warning: dependency '{pkg}' not in aarch64 index (may be virtual/arch-all), skipping.")
            continue
        visited.add(pkg)
        ordered.append(pkg)
        deps = parse_depends(packages[pkg].get("Depends", ""))
        for dep in deps:
            if dep not in visited and dep not in SKIP_DEPENDENCY_PACKAGES:
                queue.append(dep)
    return ordered


def normalize_soname_to_jnilib(needed_name: str, used_targets: Set[str]) -> str:
    """
    Maps any shared library name to a unique Android-compatible `lib*.so` filename.
    Examples:
      libglib-2.0.so.0  -> libglib-2.0_0.so
      libz.so.1         -> libz_1.so
      libbz2.so.1.0     -> libbz2_1_0.so
      libiconv.so       -> libiconv.so
    """
    if VALID_JNILIB_RE.match(needed_name) and needed_name not in ANDROID_SYSTEM_LIBS:
        candidate = needed_name
    else:
        m = VERSIONED_SO_RE.match(needed_name)
        if m:
            base, ver = m.group(1), m.group(2)
            ver_clean = re.sub(r"[^A-Za-z0-9]+", "_", ver).strip("_")
            if not base.startswith("lib"):
                base = "lib" + base
            candidate = f"{base}_{ver_clean}.so"
        else:
            stem = needed_name[:-3] if needed_name.endswith(".so") else needed_name
            stem = re.sub(r"[^A-Za-z0-9._+-]+", "_", stem)
            if not stem.startswith("lib"):
                stem = "lib" + stem
            candidate = f"{stem}.so"

    if candidate in ANDROID_SYSTEM_LIBS:
        candidate = candidate[:-3] + "_termux.so"

    if candidate not in used_targets:
        used_targets.add(candidate)
        return candidate

    idx = 2
    while True:
        alt = f"{candidate[:-3]}_{idx}.so"
        if alt not in used_targets and alt not in ANDROID_SYSTEM_LIBS:
            used_targets.add(alt)
            return alt
        idx += 1


def read_elf_needed(elf_path: Path) -> List[str]:
    proc = run_cmd(["readelf", "-d", str(elf_path)])
    needed: List[str] = []
    for line in proc.stdout.splitlines():
        if "(NEEDED)" in line:
            m = re.search(r"Shared library:\s*\[([^\]]+)\]", line)
            if m:
                needed.append(m.group(1))
    return needed


def read_elf_machine_and_interp(elf_path: Path) -> Tuple[str, Optional[str]]:
    hdr = run_cmd(["readelf", "-h", str(elf_path)]).stdout
    machine = ""
    for line in hdr.splitlines():
        if "Machine:" in line:
            machine = line.split(":", 1)[1].strip()
            break

    prog = run_cmd(["readelf", "-l", str(elf_path)]).stdout
    interp: Optional[str] = None
    m = re.search(r"Requesting program interpreter:\s*([^\]]+)\]", prog)
    if m:
        interp = m.group(1).strip()
    return machine, interp


def index_staged_libraries(usr_lib: Path) -> Dict[str, Path]:
    """
    Indexes all `.so` and `.so.*` files (including symlinks) under staged usr/lib
    mapping filename -> resolved real Path (top-level usr/lib takes precedence).
    """
    lib_map: Dict[str, Path] = {}
    if not usr_lib.exists():
        return lib_map

    def resolve_entry(entry: Path) -> Optional[Path]:
        target = entry
        hops = 0
        while target.is_symlink() and hops < 10:
            link_val = os.readlink(target)
            target = (target.parent / link_val) if not os.path.isabs(link_val) else Path(link_val)
            hops += 1
        return target if target.is_file() else None

    for entry in sorted(usr_lib.iterdir()):
        if ".so" not in entry.name:
            continue
        resolved = resolve_entry(entry)
        if resolved is not None:
            lib_map[entry.name] = resolved

    for entry in sorted(usr_lib.rglob("*.so*")):
        if entry.name in lib_map:
            continue
        resolved = resolve_entry(entry)
        if resolved is not None:
            lib_map[entry.name] = resolved
    return lib_map


def patchelf_supports_page_size() -> bool:
    proc = run_cmd(["patchelf", "--help"], check=False)
    return "--page-size" in (proc.stdout + proc.stderr)


def patch_elf_file(
    elf_path: Path,
    soname: Optional[str],
    rename_map: Dict[str, str],
    use_16k_page_size: bool,
) -> None:
    needed = read_elf_needed(elf_path)
    args: List[str] = ["patchelf"]
    if use_16k_page_size:
        args += ["--page-size", "16384"]
    if soname:
        args += ["--set-soname", soname]
    for dep in needed:
        new_dep = rename_map.get(dep)
        if new_dep and new_dep != dep:
            args += ["--replace-needed", dep, new_dep]
    args += ["--set-rpath", "$ORIGIN", str(elf_path)]
    run_cmd(args)


def bundle_qemu(
    project_root: Path,
    cache_dir: Path,
    dry_run: bool = False,
) -> None:
    check_host_tools()

    mirror, packages_text = fetch_packages_index()
    packages = parse_packages_index(packages_text)

    if "qemu-system-x86-64-headless" not in packages:
        raise RuntimeError("qemu-system-x86-64-headless not found in Termux aarch64 index.")

    pkg_list = resolve_closure(packages, ROOT_PACKAGES)
    log(
        f"Resolved {len(pkg_list)} Termux aarch64 packages for qemu-system-x86-64-headless "
        f"(version {packages['qemu-system-x86-64-headless'].get('Version', 'unknown')})."
    )
    if dry_run:
        log("Dry run complete; packages: " + ", ".join(pkg_list))
        return

    cache_dir.mkdir(parents=True, exist_ok=True)
    jni_out = project_root / "app" / "src" / "main" / "jniLibs" / "arm64-v8a"
    assets_out = project_root / "app" / "src" / "main" / "assets" / "qemu-data"

    with tempfile.TemporaryDirectory(prefix="windroid_qemu_") as tmp_str:
        stage_root = Path(tmp_str) / "stage"
        stage_root.mkdir(parents=True, exist_ok=True)

        for pkg in pkg_list:
            meta = packages[pkg]
            rel_filename = meta.get("Filename")
            if not rel_filename:
                continue
            deb_name = Path(rel_filename).name
            deb_path = cache_dir / deb_name
            sha256 = meta.get("SHA256")
            url = f"{mirror}/{rel_filename}"
            download_file(url, deb_path, expected_sha256=sha256)
            run_cmd(["dpkg-deb", "-x", str(deb_path), str(stage_root)])

        termux_usr = stage_root / "data" / "data" / "com.termux" / "files" / "usr"
        qemu_bin = termux_usr / "bin" / "qemu-system-x86_64"
        if not qemu_bin.is_file():
            raise RuntimeError(f"Expected QEMU binary not found in extracted packages: {qemu_bin}")

        machine, interp = read_elf_machine_and_interp(qemu_bin)
        log(f"Verified qemu-system-x86_64 ELF: Machine={machine}, Interpreter={interp}")
        if "AArch64" not in machine:
            raise RuntimeError(f"Unexpected ELF architecture for QEMU binary: {machine}")
        if interp != "/system/bin/linker64":
            raise RuntimeError(f"Unexpected ELF interpreter (not Android Bionic): {interp}")

        staged_libs = index_staged_libraries(termux_usr / "lib")
        log(f"Indexed {len(staged_libs)} shared library entries in staged Termux usr/lib.")

        # Walk exact DT_NEEDED transitive closure starting from qemu-system-x86_64
        needed_closure: Dict[str, Path] = {}
        missing_needed: Set[str] = set()
        queue: List[Path] = [qemu_bin]
        scanned_files: Set[Path] = set()

        while queue:
            current = queue.pop(0).resolve()
            if current in scanned_files:
                continue
            scanned_files.add(current)
            for dep in read_elf_needed(current):
                if dep in ANDROID_SYSTEM_LIBS:
                    continue
                if dep in needed_closure:
                    continue
                src = staged_libs.get(dep)
                if src is None:
                    missing_needed.add(dep)
                else:
                    needed_closure[dep] = src
                    queue.append(src)

        if missing_needed:
            raise RuntimeError(
                "Unresolved DT_NEEDED shared libraries for qemu-system-x86_64: "
                + ", ".join(sorted(missing_needed))
            )

        log(f"Exact transitive DT_NEEDED closure: {len(needed_closure)} libraries.")

        # Map each needed library name (and deduplicate by resolved real file path)
        used_targets: Set[str] = {"libqemu_system_x86_64.so"}
        realfile_to_target: Dict[Path, str] = {}
        needed_to_target: Dict[str, str] = {}

        for needed_name in sorted(needed_closure.keys()):
            real_path = needed_closure[needed_name].resolve()
            if real_path in realfile_to_target:
                needed_to_target[needed_name] = realfile_to_target[real_path]
            else:
                target_name = normalize_soname_to_jnilib(needed_name, used_targets)
                realfile_to_target[real_path] = target_name
                needed_to_target[needed_name] = target_name

        # Prepare clean output directories
        if jni_out.exists():
            shutil.rmtree(jni_out)
        jni_out.mkdir(parents=True, exist_ok=True)

        use_16k = patchelf_supports_page_size()
        log(f"patchelf --page-size 16384 enabled: {use_16k}")

        # Copy & patch main QEMU executable
        qemu_dest = jni_out / "libqemu_system_x86_64.so"
        shutil.copy2(qemu_bin, qemu_dest)
        os.chmod(qemu_dest, 0o755)
        patch_elf_file(qemu_dest, soname=None, rename_map=needed_to_target, use_16k_page_size=use_16k)

        # Copy & patch each unique shared library
        for real_path, target_name in sorted(realfile_to_target.items(), key=lambda kv: kv[1]):
            dest = jni_out / target_name
            shutil.copy2(real_path, dest)
            os.chmod(dest, 0o644)
            patch_elf_file(dest, soname=target_name, rename_map=needed_to_target, use_16k_page_size=use_16k)

        # Final strict verification pass over all packaged ELF files in jniLibs/arm64-v8a
        packaged_names = {p.name for p in jni_out.iterdir() if p.is_file()}
        for f in sorted(jni_out.iterdir()):
            if not VALID_JNILIB_RE.match(f.name):
                raise RuntimeError(f"Invalid Android jniLibs filename (would be ignored): {f.name}")
            m, _ = read_elf_machine_and_interp(f)
            if "AArch64" not in m:
                raise RuntimeError(f"Non-ARM64 ELF in jniLibs/arm64-v8a: {f.name} ({m})")
            for dep in read_elf_needed(f):
                if dep not in ANDROID_SYSTEM_LIBS and dep not in packaged_names:
                    raise RuntimeError(
                        f"Verification failed: {f.name} still references missing DT_NEEDED '{dep}'"
                    )

        total_jni_bytes = sum(f.stat().st_size for f in jni_out.iterdir() if f.is_file())
        qemu_version = packages["qemu-system-x86-64-headless"].get("Version", "unknown")
        log(
            f"Packaged {len(packaged_names)} verified AArch64 ELF binaries into {jni_out} "
            f"({total_jni_bytes / (1024 * 1024):.1f} MiB total)."
        )

        # Copy QEMU BIOS / VGA / NIC / EDK2 ROM data files into assets/qemu-data/
        qemu_share = termux_usr / "share" / "qemu"
        if assets_out.exists():
            shutil.rmtree(assets_out)
        assets_out.mkdir(parents=True, exist_ok=True)
        copied_roms = 0
        if qemu_share.is_dir():
            for name in BIOS_INCLUDE_PATTERNS:
                src = qemu_share / name
                src_bz2 = qemu_share / f"{name}.bz2"
                if src.is_file():
                    shutil.copy2(src, assets_out / name)
                    copied_roms += 1
                elif src_bz2.is_file():
                    (assets_out / name).write_bytes(bz2.decompress(src_bz2.read_bytes()))
                    copied_roms += 1
            # Also copy keymaps directory if present (small text files needed by VNC keyboard)
            keymaps_src = qemu_share / "keymaps"
            if keymaps_src.is_dir():
                shutil.copytree(keymaps_src, assets_out / "keymaps", dirs_exist_ok=True)
            total_rom_bytes = sum(
                f.stat().st_size for f in assets_out.rglob("*") if f.is_file()
            )
            log(
                f"Packaged {copied_roms} QEMU BIOS/firmware ROMs + keymaps into {assets_out} "
                f"({total_rom_bytes / (1024 * 1024):.1f} MiB total)."
            )
        else:
            log(f"Warning: {qemu_share} not found; relying on in-app firmware installer.")

        manifest_lines = [
            f"qemu_package=qemu-system-x86-64-headless",
            f"qemu_version={qemu_version}",
            f"abi=arm64-v8a",
            f"elf_count={len(packaged_names)}",
            f"rom_count={copied_roms}",
        ]
        (assets_out / "qemu_bundle_manifest.txt").write_text("\n".join(manifest_lines) + "\n", encoding="utf-8")


def main() -> int:
    parser = argparse.ArgumentParser(description="Bundle Android ARM64 QEMU into WINDROID-11 APK")
    parser.add_argument(
        "--project-root",
        type=Path,
        default=Path(__file__).resolve().parent.parent,
        help="Path to the Android project root directory",
    )
    parser.add_argument(
        "--cache-dir",
        type=Path,
        default=Path(".cache/termux-qemu-aarch64"),
        help="Directory to cache downloaded Termux .deb packages",
    )
    parser.add_argument(
        "--dry-run",
        action="store_true",
        help="Only resolve package metadata without downloading/extracting",
    )
    args = parser.parse_args()
    bundle_qemu(
        project_root=args.project_root.resolve(),
        cache_dir=(args.project_root / args.cache_dir).resolve()
        if not args.cache_dir.is_absolute()
        else args.cache_dir,
        dry_run=args.dry_run,
    )
    return 0


if __name__ == "__main__":
    sys.exit(main())
