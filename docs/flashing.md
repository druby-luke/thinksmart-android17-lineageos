# Flashing the ThinkSmart View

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

Use boot, system, and vendor images from the same build. The Android build's
bare `boot.img` is not a complete boot image and must not be written directly.

## Add the firmware

The images hold no firmware of Lenovo or Qualcomm that cannot be shared. Without it, Android has no graphics, sound,
Wi-Fi, Bluetooth or hardware video, so add it **before** the first start of these images. It stays there with every
later update; an update refuses to install when it is missing or damaged.

First [extract the firmware](building.md#3-extract-firmware), from the backup of your own device if you can. Then put it
on the `resource` partition. The tool only adds the directory `tsv/`; other files on the partition differ per device and
stay as they are. Never format this partition and never write the image of another device.
Run the tool from a checkout of this repository.

```sh
edl r resource /private/resource.img
tools/add-firmware.sh /private/resource.img /private/firmware /private/resource-new.img
edl w resource /private/resource-new.img
```

`--allow-unknown` accepts firmware of a release that is not in [the lists](../config/). It never accepts another
speaker tuning. Keep `resource.img` as the backup, and make it before the first start: Android repairs this file system
when the device was not shut down cleanly.

Is the firmware damaged, or do you want another release? The tool refuses an image that already has `tsv/`. Run it again
with the `resource.img` you kept and write the result.

## Clean installation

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
edl w boot boot.img
```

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

### From a file, without a computer

Devices that already have these images can install a signed update package: put the zip on the device and choose
**Settings > System > Update from a file**. The device checks the package, restarts into recovery, checks the
firmware and only then writes. Do not unplug the power until Android is back.

**Never install a zip that `m otapackage` made.** It holds the bare `boot.img` of the Android build, without lk2nd. The
device then only starts again through EDL. The package needs the complete `boot.img` of 33,554,432 bytes.

## Optional recovery

Recovery is not needed for normal boot. Only flash a recovery image whose boot
behavior on this model has been confirmed:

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

Compare raw-image readback hashes against `SHA256SUMS`.
For userdata, cache, and metadata, hash only the expanded lengths recorded in
the image set and compare against the expanded hashes, not the sparse-file
hashes. The userdata partition has an unwritten tail beyond its filesystem.

## First boot

The first boot after a clean install or an update takes about one to two minutes
instead of about 30 seconds. Android continues compiling apps for a few minutes
after the UI appears.

Wi-Fi has occasionally failed to come up on the first boot after a clean
install. If Settings shows Wi-Fi off and it cannot be switched on, reboot once.
