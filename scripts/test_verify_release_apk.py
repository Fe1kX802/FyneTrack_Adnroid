import importlib.util
import pathlib
import struct
import unittest
import tempfile
import zipfile

spec = importlib.util.spec_from_file_location("verify", pathlib.Path(__file__).with_name("verify-release-apk.py"))
verify = importlib.util.module_from_spec(spec)
spec.loader.exec_module(verify)

def elf(align=16384, machine=183):
    header = bytearray(120)
    header[:6] = b"\x7fELF\x02\x01"
    struct.pack_into("<H", header, 18, machine)
    struct.pack_into("<Q", header, 32, 64)
    struct.pack_into("<HH", header, 54, 56, 1)
    struct.pack_into("<IIQQQQQQ", header, 64, 1, 5, 0, 0, 0, 120, 120, align)
    return bytes(header)

class VerifyReleaseTest(unittest.TestCase):
    def test_native_alignment(self):
        verify.check_elf(elf(), "native.so")
        for data in (elf(4096), elf(machine=62), b"bad"):
            with self.assertRaises(ValueError):
                verify.check_elf(data, "native.so")

    def test_qwen_packaging(self):
        with tempfile.TemporaryDirectory() as directory:
            p = pathlib.Path(directory) / "app.apk"
            with zipfile.ZipFile(p, "w") as archive:
                archive.writestr("lib/arm64-v8a/libllamakt.so", elf())
                archive.writestr("lib/arm64-v8a/libOpenCL.so", elf())
            verify.check_contents(p, "qwen")
            with self.assertRaises(ValueError):
                verify.check_contents(p, "standard")
            with zipfile.ZipFile(p, "a") as archive:
                archive.writestr("assets/model.gguf", b"no")
            with self.assertRaises(ValueError):
                verify.check_contents(p, "qwen")

    def test_release_identity(self):
        valid = "package: name='ru.ife1kx.fynetrack' versionCode='23500' versionName='2.3.5'\nsdkVersion:'29'\n"
        verify.check_badging(valid, "qwen", 23500, "2.3.5")
        verify.check_badging(valid.replace("sdkVersion:", "minSdkVersion:"), "qwen", 23500, "2.3.5")
        standard = valid.replace("sdkVersion:'29'", "minSdkVersion:'26'")
        verify.check_badging(standard, "standard", 23500, "2.3.5")
        for value in (valid + "application-debuggable\n", valid.replace("23500", "23501"), valid.replace("ru.ife1kx", "com.ife1kx"), valid.replace("'29'", "'26'"), valid + "minSdkVersion:'26'\n", valid.replace("sdkVersion:'29'\n", "")):
            with self.assertRaises(ValueError):
                verify.check_badging(value, "qwen", 23500, "2.3.5")

    def test_signing_fingerprint(self):
        digest = "AB" * 32
        self.assertEqual(verify.signer_digests(f"Signer #1 certificate SHA-256 digest: {digest}\n"), [digest.lower()])
        self.assertEqual(verify.normalize_digest(":".join(["AB"] * 32)), digest.lower())
        with self.assertRaises(ValueError):
            verify.normalize_digest("invalid")

if __name__ == "__main__":
    unittest.main()
