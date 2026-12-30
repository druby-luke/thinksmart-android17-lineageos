#
# SPDX-License-Identifier: Apache-2.0
#

"""Extra step of the update package: stop before the first write when the private firmware is not on the device."""

import os

import common

# device.mk puts both files in the vendor image
FILES = ("VENDOR/bin/check-firmware.sh", "VENDOR/etc/firmware-files.txt")


def FullOTA_Assertions(info):
    for name in FILES:
        with open(os.path.join(common.OPTIONS.input_tmp, name), "rb") as f:
            common.ZipWriteStr(info.output_zip, "firmware-check/" + os.path.basename(name), f.read())
    info.script.Print("Checking the firmware on this device...")
    info.script.AppendExtra('''package_extract_dir("firmware-check", "/tmp/firmware-check");
run_program("/system/bin/sh", "/tmp/firmware-check/check-firmware.sh", "/tmp/firmware-check/firmware-files.txt") == "0" ||
  abort("This device does not have the firmware files this update needs. Nothing was changed. See docs/flashing.md.");''')


def IncrementalOTA_Assertions(info):
    raise common.ExternalError("only full update packages: this one would not check the firmware on the device")
