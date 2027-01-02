# Install LineageOS 24 on the Lenovo ThinkSmart View (CD-18781Y)

For **Lenovo ThinkSmart View CD-18781Y with its stock partition layout** only.
Use EDL for all partition writes. lk2nd fastboot can identify the device or boot
RAM recovery, but its writes have reported success without completing.
**Do not unlock the stock bootloader**; this model's stock LK can crash.

## Before writing

Use a configured [bkerler/edl](https://github.com/bkerler/edl) installation and a
compatible Firehose programmer. Run the EDL commands from the image directory.
Verify the partition layout against the table below and the image files against
`SHA256SUMS` before writing. Stop on any mismatch. If needed, add
`--loader=/private/programmer.bin` to the `edl` commands.

### On a Mac

You can follow this guide on a Mac with [Homebrew](https://brew.sh). It was done once, on one device: a backup, the firmware
and a clean installation of Agile Alpaca 5, with an Apple M5 Pro, macOS 27.0.1, Python 3.12 and edl commit `2ce7cf2`.

Not tried on a Mac: an Intel model, and taking the firmware from Lenovo's stock package. In this installation it came from the
[vendor image of an older build](building.md#reuse-a-mixed-profile-vendor-image) on the same device.

Install the tools, and edl in its own directory:

```sh
brew install libusb python@3.12 e2fsprogs mtools coreutils findutils
git clone --recurse-submodules https://github.com/bkerler/edl ~/edl
"$(brew --prefix)/bin/python3.12" -m venv ~/edl/venv
grep -viE '^(capstone|keystone-engine)' ~/edl/requirements.txt > ~/edl/requirements-mac.txt
~/edl/venv/bin/pip install -r ~/edl/requirements-mac.txt
```

`capstone` and `keystone-engine` are optional and not needed here. edl commit `2ce7cf2` stops at the start with
`NameError: name 'ModuleType' is not defined` ([issue 848](https://github.com/bkerler/edl/issues/848)). If you see that, add
the missing import:

```sh
perl -pi -e 's/^import sys$/import sys\nfrom types import ModuleType/' ~/edl/edlclient/Library/Connection/seriallib.py
```

The scripts in this repository need the GNU versions of some commands. Run this in every new Terminal window; it also makes
`edl` work as it is written in this guide:

```sh
p=$(brew --prefix)/opt
export PATH="$p/coreutils/libexec/gnubin:$p/findutils/libexec/gnubin:$p/e2fsprogs/sbin:$p/e2fsprogs/bin:$p/python@3.12/libexec/bin:$PATH"
edl() { ~/edl/venv/bin/python ~/edl/edl.py "$@"; }
```

Good to know:

- Put the checkout in a directory without spaces in its path; a path with spaces was not tried.
- Keep the Mac on its charger, awake (`caffeinate -dims` in another window) and open while you write.
- The device does not show up in Finder. `edl printgpt` shows whether the Mac sees it.
- If the connection drops, edl may repeat `No such device` without stopping. Press Ctrl+C, put the device in EDL again and repeat
  the partition that was not finished.
- `edl reset` ends with `USBError(5, 'Input/Output Error')`, because the device leaves the bus. That is normal.

### Entering EDL

If the device is already running this port with USB debugging enabled:

```sh
adb reboot bootloader     # lk2nd fastboot
fastboot oem reboot-edl   # lk2nd -> Qualcomm EDL (05c6:9008)
```

`adb reboot edl` does not work on these builds; it boots normally. Let each
fastboot command finish: an interrupted command can leave lk2nd unresponsive
until the power is unplugged. The lk2nd menu also has an EDL entry, and the
button method still works: unplug power, hold both volume keys, plug power
back in.

### Back up the device

Keep original backups outside the image set, including GPT, OEM and persist.
Back up each partition before its first replacement:

```sh
edl r PARTITION /private/BACKUP.img
```

Leave GPT, aboot, persist, modem and other stock firmware partitions alone.
Do not restore another unit's OEM snapshot.

## Image set

| Image-set file | Physical partition | Role |
|---|---|---|
| `boot.img` | `boot`, 33,554,432 bytes | Complete boot image containing signed lk2nd and the Android payload |
| `system.img` | `system`, 1,610,612,736 bytes | Raw EROFS system, including product/system_ext |
| `vendor.img` | `vendor`, 402,653,184 bytes | Raw ext4 vendor |
| `userdata-wipe.img` | `userdata`, 4,290,223,616 bytes | Fresh Android sparse ext4 for `/data` |
| `cache-wipe.img` | `cache`, 132,120,576 bytes | Fresh Android sparse ext4 for `/cache` |
| `metadata-wipe.img` | `oem`, 104,857,600 bytes | Fresh Android sparse ext4 for `/metadata` |
| `recovery.img` | `recovery`, 33,554,432 bytes | Separately AVB1-signed recovery |

A [release](https://github.com/druby-luke/thinksmart-android17-lineageos/releases) has these images in the zip whose name ends in `-install`.
Unpack that one on the computer; the other zip is the update for a device that already runs a release. `EXPANDED.tsv` holds
the expanded sizes and checksums of the wipe images.

Use boot, system, and vendor images from the same build. The Android build's
bare `boot.img` is not a complete boot image and must not be written directly.

## Add the firmware

The images hold no firmware of Lenovo or Qualcomm that cannot be shared. Without it, Android has no graphics, sound,
Wi-Fi, Bluetooth or hardware video, so add it **before** the first start of these images. It stays there with every
later update; an update refuses to install when it is missing or damaged.

You need Linux or [a Mac](#on-a-mac) with `python3`, `e2fsprogs` and `mtools`, a checkout of this repository, and two files
that you get yourself:

- Lenovo's stock package `CD-18781Y.200628.084.zip` for this model (SHA-256:
  `4356762c02e6d74ee4bb0ef83c9e4dba910453bb5f14fa3ac9ed321ec4bfa686`). It has every file that is needed, whatever
  version your device came with. The [LineageOS 15.1 guide](https://github.com/pgale/lineage_15.1_Installation_TSV) uses it too.
- The speaker tuning `tas5728m_dsp_lenovo_cd-18781y.bin`; [building.md](building.md#assemble-from-stock-releases) says where it is.

Make a directory `private/` in the checkout and put both in it. The package has the vendor image in five pieces; the first commands
put them together. Run everything from the checkout, with the device in EDL, and stop at the first error:

```sh
unzip private/CD-18781Y.200628.084.zip '*/image/*' -d private
stock=private/CD-18781Y.200628.084/image
truncate -s 402653184 private/stock-vendor.img
for piece in 1:0 2:262344 3:266392 4:524288 5:528336; do
  dd if="$stock/vendor_${piece%:*}.img" of=private/stock-vendor.img bs=512 seek="${piece#*:}" conv=notrunc
done
tools/extract-firmware.sh --stock "$stock/NON-HLOS.bin" private/stock-vendor.img \
  private/tas5728m_dsp_lenovo_cd-18781y.bin private/firmware
python3 tools/extract-fluence.py --stock-dsp "$stock/adspso.bin" private/stock-vendor.img private/firmware
edl r resource private/resource.img
tools/add-firmware.sh private/resource.img private/firmware private/resource-new.img &&
  edl w resource private/resource-new.img
```

The tool only adds the directory `tsv/`; other files on the partition differ per device and stay as they are. Never format
this partition and never write the image of another device: for a second device, first move `resource.img` and
`resource-new.img` of the previous one away, then start at `edl r resource`.

Firmware from the `modem`, `vendor` and `dsp` partitions of your own device works only for some stock versions. Others have
older call tuning, and `extract-fluence.py` refuses it. The mix of two versions in [building.md](building.md#3-extract-firmware)
is accepted as well.

`--allow-unknown` accepts firmware of a release that is not in [the lists](../config/). It never accepts another
speaker tuning. Keep `resource.img` as the backup, and make it before the first start: Android repairs this file system
when the device was not shut down cleanly.

Is the firmware damaged, or do you want another release? The tool refuses an image that already has `tsv/`. Move
`resource-new.img` away (and `private/firmware` for another release), run it again with the `resource.img` you kept and write
the result.

## Clean installation

First [back up the device](#back-up-the-device) and [add the firmware](#add-the-firmware).

**A clean install erases user data, cache, and Android metadata.** Write the
three wipe images together. Use the supplied formatted images, not blank
partitions. The EDL writer must expand the sparse images and zero `DONT_CARE`
ranges; current bkerler/edl does this.

```sh
edl w system system.img
edl w vendor vendor.img
edl w userdata userdata-wipe.img
edl w cache cache-wipe.img
edl w oem metadata-wipe.img
edl w recovery recovery.img
edl w boot boot.img
```

The recovery is what installs [updates](#on-the-device-without-a-computer) later. It only accepts packages signed
with the key of the system it was made with, so take it from the same image set.

Then [verify the writes](#verify-the-writes) and leave EDL as described there. The section on updating is not for a first
installation.

## Updating without wiping data

Updates preserve userdata, cache, and the existing ext4 filesystem on OEM.
The prepared `boot.img` also writes lk2nd. Write only the three images below.

**The first update from a build that had the firmware in the vendor image** needs one step before that: read `vendor` and
`resource`, [extract the firmware](building.md#reuse-a-mixed-profile-vendor-image) and
[the Fluence files](building.md#add-the-private-fluence-firmware) from that vendor image and [add them](#add-the-firmware).
After writing the new vendor image they are gone from there, and Android starts without graphics, sound and Wi-Fi.

```sh
edl w system system.img
edl w vendor vendor.img
edl w boot boot.img
```

### On the device, without a computer

Devices that already have these images can install a signed update package in **Settings > System > System updates**: look
for a new release there, or put the zip on the device and choose it. (Agile Alpaca 2 to 5 have two
rows: choose **System update**. In Agile Alpaca 1 the page is called **Update from a file** and only takes a zip.) The device checks the package, restarts into recovery, checks the
firmware and only then writes. Do not unplug the power until Android is back. An update leaves the
recovery as it is.

The device only takes packages signed with the same key as the system on it. From a build with another key, such as one you
built yourself, a release needs a [clean installation](#clean-installation): Android does not accept the
apps and data of a system signed with another key. The installation also replaces the recovery, which checks the key as well.

**Never install a zip that `m otapackage` made.** It holds the bare `boot.img` of the Android build, without lk2nd. The
device then only starts again through EDL. The package needs the complete `boot.img` of 33,554,432 bytes.

## Recovery

Recovery is not needed for normal boot, but it is for updates from a file. Only flash a recovery image whose boot
behavior on this model has been confirmed, such as the one of a release:

```sh
edl w recovery recovery.img
```

Recovery factory reset formats `/metadata` (OEM) as well as data and cache.
Android recreates its metadata state on first boot.

## Verify the writes

Read each written partition back before rebooting:

```sh
edl r PARTITION /private/READBACK.img
```

An image can be shorter than its partition, so compare only the length of the image:

```sh
head -c BYTES /private/READBACK.img | sha256sum
```

For `boot`, `system`, `vendor`, `recovery` and `resource`, `BYTES` is the size of the file you wrote (`stat -c %s FILE`), and the
result has to equal the checksum of that file. For userdata, cache and metadata, the length and the checksum are
in `EXPANDED.tsv`; the files themselves are sparse and have another checksum.

Is everything equal? Then leave EDL with `edl reset`. The device starts Android.

## First boot

The first boot after a clean install or an update takes about one to two minutes
instead of about 30 seconds. Android continues compiling apps for a few minutes
after the UI appears.

Wi-Fi has occasionally failed to come up on the first boot after a clean
install. If Settings shows Wi-Fi off and it cannot be switched on, reboot once.
