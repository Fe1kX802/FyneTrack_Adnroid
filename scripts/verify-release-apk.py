#!/usr/bin/env python3
"""Fail closed on wrong APK identity, native packaging or production signature."""
import argparse
import hashlib
import pathlib
import re
import struct
import subprocess
import zipfile

PACKAGE = "ru.ife1kx.fynetrack"
PAGE_SIZE = 16384

def require(condition, message):
    if not condition:
        raise ValueError(message)

def command(*args):
    return subprocess.check_output([str(a) for a in args], text=True, stderr=subprocess.STDOUT)

def check_elf(data, name):
    """ELF64 ARM64 PT_LOAD segments must support 16 KiB memory pages."""
    require(len(data) >= 64 and data[:6] == b"\x7fELF\x02\x01", f"{name}: expected little-endian ELF64")
    require(struct.unpack_from("<H", data, 18)[0] == 183, f"{name}: not AArch64")
    offset = struct.unpack_from("<Q", data, 32)[0]
    entry_size, count = struct.unpack_from("<HH", data, 54)
    require(entry_size >= 56 and count > 0 and offset + entry_size * count <= len(data), f"{name}: invalid program headers")
    loads = 0
    for i in range(count):
        fields = struct.unpack_from("<IIQQQQQQ", data, offset + i * entry_size)
        if fields[0] == 1:  # PT_LOAD
            loads += 1
            file_offset, vaddr, alignment = fields[2], fields[3], fields[7]
            require(alignment >= PAGE_SIZE and file_offset % PAGE_SIZE == vaddr % PAGE_SIZE,
                    f"{name}: PT_LOAD does not support 16 KiB pages (alignment {alignment})")
    require(loads > 0, f"{name}: no PT_LOAD segments")

def check_contents(apk, flavor):
    with zipfile.ZipFile(apk) as archive:
        require(archive.testzip() is None, f"{apk}: corrupt ZIP entry")
        names = archive.namelist()
        require(not any(n.lower().endswith(".gguf") for n in names), "GGUF model must be downloaded, not bundled")
        libs = [n for n in names if re.fullmatch(r"lib/[^/]+/[^/]+\.so", n)]
        if flavor == "qwen":
            for lib in ("libllamakt.so", "libOpenCL.so"):
                require(f"lib/arm64-v8a/{lib}" in libs, f"Missing required runtime library: {lib}")
            require(all(n.startswith("lib/arm64-v8a/") for n in libs), "Unexpected native ABI in Qwen APK")
            for name in libs:
                check_elf(archive.read(name), name)
        else:
            require(not any(n.endswith(("/libllamakt.so", "/libOpenCL.so")) for n in libs),
                    "Standard APK contains Qwen runtime")

def check_badging(badging, flavor, version_code, version_name):
    package = next((line for line in badging.splitlines() if line.startswith("package:")), "")
    fields = dict(re.findall(r"(\w+)='([^']*)'", package))
    require(fields.get("name") == PACKAGE, f"Wrong package: {fields}")
    require(fields.get("versionCode") == str(version_code), f"Wrong versionCode: {fields}")
    require(fields.get("versionName") == version_name, f"Wrong versionName: {fields}")
    minimum = "29" if flavor == "qwen" else "26"
    # Build Tools 36 use minSdkVersion; earlier aapt2 uses sdkVersion.
    # Require exactly one value so conflicting declarations cannot pass.
    sdk_values = re.findall(r"^(?:minSdkVersion|sdkVersion):'([^']+)'\s*$", badging, re.M)
    require(sdk_values == [minimum], f"Wrong minSdk: expected {minimum}, got {sdk_values}")
    require(not any(line.strip() == "application-debuggable" for line in badging.splitlines()), "Debuggable APK is not a release")

def normalize_digest(digest):
    digest = digest.replace(":", "").strip().lower()
    require(bool(re.fullmatch(r"[a-f0-9]{64}", digest)), "Expected a SHA-256 certificate fingerprint (64 hex digits)")
    return digest

def signer_digests(output):
    return [normalize_digest(v) for v in re.findall(r"^Signer #\d+ certificate SHA-256 digest: ([0-9A-Fa-f:]+)\s*$", output, re.M)]

def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--apk", type=pathlib.Path, required=True)
    parser.add_argument("--flavor", choices=("standard", "qwen"), required=True)
    parser.add_argument("--build-tools", type=pathlib.Path, required=True)
    parser.add_argument("--version-code", type=int, required=True)
    parser.add_argument("--version-name", required=True)
    group = parser.add_mutually_exclusive_group(required=True)
    group.add_argument("--unsigned-candidate", action="store_true", help="Check packaging only, not production signing")
    group.add_argument("--certificate-sha256", help="Fingerprint of existing production certificate")
    args = parser.parse_args()
    check_contents(args.apk, args.flavor)
    check_badging(command(args.build_tools / "aapt2", "dump", "badging", args.apk), args.flavor, args.version_code, args.version_name)
    command(args.build_tools / "zipalign", "-c", "-P", "16", "4", args.apk)
    if args.certificate_sha256 is not None:
        actual = signer_digests(command(args.build_tools / "apksigner", "verify", "--print-certs", args.apk))
        expected = normalize_digest(args.certificate_sha256)
        require(actual == [expected], f"Production certificate mismatch: {actual}")
        print(f"PASS: production signature {expected}")
    else:
        print("PASS: unsigned candidate packaging only; NOT signed for production")
    digest = hashlib.sha256()
    with args.apk.open("rb") as f:
        for chunk in iter(lambda: f.read(1024 * 1024), b""):
            digest.update(chunk)
    print(f"SHA256 {digest.hexdigest()}  {args.apk}")
    print(f"PASS: {args.flavor} package, version, native libraries and ZIP alignment")

if __name__ == "__main__":
    try:
        main()
    except (ValueError, OSError, zipfile.BadZipFile, subprocess.CalledProcessError) as error:
        raise SystemExit(f"APK verification FAILED: {error}")
