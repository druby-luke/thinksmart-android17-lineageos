import hashlib
import shutil
import subprocess
import tempfile
import unittest
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
SPEAKER = "qcom/msm8953/lenovo/cd-18781y/tas5782mRCA1.bin"


def sha(path):
    return hashlib.sha256(path.read_bytes()).hexdigest()


@unittest.skipUnless(shutil.which("mkfs.ext4") and shutil.which("debugfs"), "needs e2fsprogs")
class AddFirmwareTest(unittest.TestCase):
    """tools/add-firmware.sh with made-up firmware and a made-up partition."""

    def setUp(self):
        directory = tempfile.TemporaryDirectory(prefix="tsv-add-firmware-")
        self.addCleanup(directory.cleanup)
        self.tmp = Path(directory.name)
        self.tree = self.tmp / "tree"
        (self.tree / "tools").mkdir(parents=True)
        (self.tree / "config").mkdir()
        # the real tool, for a small partition
        text = (ROOT / "tools/add-firmware.sh").read_text()
        self.assertIn("== 373293056 ]]", text)
        (self.tree / "tools/add-firmware.sh").write_text(text.replace("== 373293056 ]]", "== 8388608 ]]"))
        shutil.copy(ROOT / "config/check-firmware.sh", self.tree / "config")
        self.firmware = self.tmp / "firmware"
        device, speech = ("adsp.mdt", SPEAKER), ("thinksmart/fluence/a.bin",)
        for name in device + speech:
            path = self.firmware / name
            path.parent.mkdir(parents=True, exist_ok=True)
            path.write_text("text of " + name)
        for target, group in (("firmware-test.sha256", device), ("fluence.sha256", speech)):
            (self.tree / "config" / target).write_text("".join(f"{sha(self.firmware / n)}  {n}\n" for n in group))
        (self.tree / "config/firmware-files.txt").write_text("".join(n + "\n" for n in device + speech))
        maker = self.tmp / "maker"
        (maker / "dir").mkdir(parents=True)
        (maker / "one.txt").write_text("of the maker")
        (maker / "dir/two.bin").write_bytes(bytes(range(256)) * 50)
        self.image = self.tmp / "resource.img"
        subprocess.run(["mkfs.ext4", "-q", "-O", "^orphan_file", "-d", str(maker), str(self.image), "8M"], check=True, capture_output=True)
        self.before = sha(self.image)
        self.output = self.tmp / "new.img"

    def run_tool(self, *options, image=None, output=None):
        return subprocess.run(["bash", str(self.tree / "tools/add-firmware.sh"), *options, str(image or self.image),
                               str(self.firmware), str(output or self.output)], capture_output=True, text=True)

    def cat(self, path):
        return subprocess.run(["debugfs", "-R", f"cat {path}", str(self.output)], capture_output=True).stdout

    def refused(self, result, text):
        self.assertNotEqual(result.returncode, 0, result.stdout)
        self.assertIn(text, result.stderr)
        self.assertFalse(self.output.exists())
        self.assertEqual(sha(self.image), self.before)

    def test_adds_and_keeps_the_rest(self):
        result = self.run_tool()
        self.assertEqual(result.returncode, 0, result.stdout + result.stderr)
        self.assertIn("all 2 other files are unchanged", result.stdout)
        self.assertEqual(self.cat("/tsv/" + SPEAKER), b"text of " + SPEAKER.encode())
        self.assertEqual(self.cat("/dir/two.bin"), bytes(range(256)) * 50)
        self.assertEqual(len(self.cat("/tsv/SHA256SUMS").splitlines()), 3)
        self.assertEqual(sha(self.image), self.before)
        again = self.run_tool(image=self.output, output=self.tmp / "again.img")
        self.assertNotEqual(again.returncode, 0)
        self.assertIn("a directory tsv", again.stderr)

    def test_unknown_firmware_only_when_allowed(self):
        (self.firmware / "adsp.mdt").write_text("another release")
        self.refused(self.run_tool(), "not a complete known release")
        self.assertEqual(self.run_tool("--allow-unknown").returncode, 0)

    def test_missing_file_and_wrong_speech_firmware(self):
        (self.firmware / "thinksmart/fluence/a.bin").write_text("other")
        self.refused(self.run_tool("--allow-unknown"), "speech firmware")
        (self.firmware / "thinksmart/fluence/a.bin").write_text("text of thinksmart/fluence/a.bin")
        (self.firmware / "adsp.mdt").unlink()
        self.refused(self.run_tool("--allow-unknown"), "missing or empty")

    def test_never_another_speaker_tuning(self):
        (self.firmware / SPEAKER).write_text("another tuning")
        self.refused(self.run_tool(), "not a complete known release")
        self.refused(self.run_tool("--allow-unknown"), "speaker tuning")

    def test_missing_folder_is_not_called_unknown(self):
        shutil.rmtree(self.firmware)
        self.firmware.mkdir()
        result = self.run_tool()
        self.refused(result, "missing or empty")
        self.assertNotIn("--allow-unknown", result.stderr)

    def test_folders_with_a_space(self):
        self.firmware = self.firmware.rename(self.tmp / "my firmware")
        folder = self.tmp / "my images"
        folder.mkdir()
        result = self.run_tool(output=folder / "new.img")
        self.assertEqual(result.returncode, 0, result.stdout + result.stderr)

    def test_image_of_another_partition(self):
        other = self.tmp / "persist.img"
        subprocess.run(["mkfs.ext4", "-q", str(other), "4M"], check=True, capture_output=True)
        self.refused(self.run_tool(image=other), "not the size")

    def test_no_room(self):
        (self.firmware / "adsp.mdt").write_bytes(bytes(range(256)) * 40000)
        self.refused(self.run_tool("--allow-unknown"), "STOPPED")

    def test_not_ext4(self):
        self.refused(self.run_tool(image=self.firmware / "adsp.mdt"), "not an ext4 image")


if __name__ == "__main__":
    unittest.main()
