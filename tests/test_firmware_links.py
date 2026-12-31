#!/usr/bin/env python3
"""Every private firmware file the kernel loads needs a link in /vendor/firmware that is built and installed."""
import re
import unittest
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
# The speech listener opens these two by their full path; the kernel never asks for them.
NOT_FOR_KERNEL = {
    "thinksmart/fluence/fluence_voiceplus_module.so.1",
    "thinksmart/fluence/mmecns_module.so.1",
}


class FirmwareLinks(unittest.TestCase):
    def test_every_file_has_an_installed_link(self):
        lines = (ROOT / "config/firmware-files.txt").read_text().splitlines()
        files = {line.split("#")[0].split()[-1] for line in lines if line.split("#")[0].strip()}
        links = {}
        for block in re.findall(r"install_symlink \{(.*?)\n\}", (ROOT / "firmware_links/Android.bp").read_text(), re.S):
            field = dict(re.findall(r'(\w+): "([^"]+)"', block))
            path = field["installed_location"].removeprefix("firmware/")
            self.assertEqual(field["symlink_target"], "/vendor/tsv_firmware/tsv/" + path)
            links[path] = field["name"]
        self.assertEqual(set(links), files - NOT_FOR_KERNEL)
        packages = set(re.findall(r"^\s+(tsv_firmware_\w+)", (ROOT / "device.mk").read_text(), re.M))
        self.assertEqual(packages, set(links.values()))


if __name__ == "__main__":
    unittest.main()
