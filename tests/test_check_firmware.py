import hashlib
import subprocess
import tempfile
import unittest
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
CHECK = ROOT / "config/check-firmware.sh"


def names(path):
    return sorted(line.split()[-1] for line in path.read_text().splitlines())


class CheckFirmwareTest(unittest.TestCase):
    """config/check-firmware.sh with made-up files."""

    def setUp(self):
        directory = tempfile.TemporaryDirectory(prefix="tsv-check-firmware-")
        self.addCleanup(directory.cleanup)
        self.files = Path(directory.name) / "files"
        self.list = Path(directory.name) / "firmware-files.txt"
        self.names = ("adsp.b00", "adsp.mdt", "qca/nvm.bin")
        self.list.write_text("".join(n + "\n" for n in self.names))
        for n in self.names:
            self.put(n, "text of " + n)
        self.sums = self.files / "SHA256SUMS"
        self.sums.write_text("".join(
            f"{hashlib.sha256((self.files / n).read_bytes()).hexdigest()}  {n}\n" for n in self.names))

    def put(self, name, text):
        path = self.files / name
        path.parent.mkdir(parents=True, exist_ok=True)
        path.write_text(text)

    def check(self, good, text):
        r = subprocess.run(["sh", str(CHECK), str(self.list), str(self.files)], capture_output=True, text=True)
        self.assertEqual(r.returncode == 0, good, r.stdout + r.stderr)
        self.assertIn(text, r.stdout)

    def test_good(self):
        self.check(True, "3 checked, 0 bad")

    def test_missing(self):
        (self.files / "adsp.mdt").unlink()
        self.check(False, "missing or different: adsp.mdt")

    def test_changed(self):
        self.put("adsp.mdt", "text of adsp.mdu")
        self.check(False, "missing or different: adsp.mdt")

    def test_two_files_swapped(self):
        self.put("adsp.b00", "text of adsp.mdt")
        self.put("adsp.mdt", "text of adsp.b00")
        self.check(False, "3 checked, 2 bad")

    def test_empty_file_that_is_in_the_sums(self):
        self.put("adsp.mdt", "")
        self.sums.write_text(self.sums.read_text() + f"{hashlib.sha256(b'').hexdigest()}  adsp.mdt\n")
        self.check(False, "missing or different: adsp.mdt")

    def test_file_that_is_not_in_the_sums(self):
        self.sums.write_text("".join(self.sums.read_text().splitlines(True)[1:]))
        self.check(False, "missing or different: adsp.b00")

    def test_no_sums_no_folder_empty_list(self):
        self.sums.unlink()
        self.check(False, "no firmware list on this device")
        self.files = self.files / "nothing"
        self.check(False, "3 checked, 3 bad")
        self.list.write_text("")
        self.check(False, "0 checked")

    def test_real_lists_have_the_names_of_firmware_files(self):
        config = ROOT / "config"
        releases = list(config.glob("firmware-*.sha256"))
        self.assertGreater(len(releases), 1)
        for release in releases:
            self.assertEqual(sorted(names(release) + names(config / "fluence.sha256")), names(config / "firmware-files.txt"))


if __name__ == "__main__":
    unittest.main()
