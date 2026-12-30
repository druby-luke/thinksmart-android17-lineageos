> **Fork by [druby-luke](https://github.com/druby-luke), branch `b64`.** Based on [salaman/tsv-lineage](https://github.com/salaman/tsv-lineage) `main` c16e311 (includes upstream's hardware UBWC on Adreno 506, QSEED2 RGB scaling, VP8/VP9 decode and the merged PRs up to #37), with LineageOS 24.0 locked at 2026-12-05 (the December 2026 security fixes LineageOS had merged by then; the displayed patch level stays 2026-11-01 until LineageOS bumps it). Changes compared to upstream:
> - **Upstream UBWC measured** (upstream fe4486d; since c16e311 enabled by the driver itself when the kernel reports the A506 UBWC mode, no property): same build, UBWC on vs off: WebView test page +16 % fps (page rate +12 %), GPU time per frame 12-30 % lower, app launches 3-5 % faster, display output pixel-identical. Upstream kernel patches come first (up to 0078 and 0080); ours are 0079 and 0081-0086 (0082 backs GEM objects with a huge-page tmpfs mount, 0086 fixes that mount helper's failure path; 0085 fixes the HS400 re-tune on sdhci-msm, which failed with or without CQE; with CQE that cost writes after a data error).
> - **Open PRs at salaman, review versions** (each also on its own `pr/<name>-v2` branch): Mesa `0024` (small colour-restore batches in sysmem, A506 only, #27), `0025` (Gallium HUD on Android, #28), `0026` (UBWC for internal RGBA8 render targets, #29), `0027` (BO sub-allocation heaps, #31), `0028` (submit thread, #32); kernel `0079` (CPU latency request while the GPU is powered, value from the board DT `qcom,pm-qos-active-latency`, #30), `0081` + `0085` (eMMC CQE on the msm8953 SDCC v4 and the HS400 re-tune fix, #38), `0082` + `0086` (huge-page tmpfs for GEM objects, #41); kconfig `CONFIG_CGROUP_FAVOR_DYNMODS=y` (no RCU grace period on cgroup_mutex during app start, #44); frameworks/base `0002` and `dalvik.vm.usap_pool_enabled=true` (USAP pool, #40).
> - **LineageOS lock 2026-12-05** (offered upstream as PR #23): `manifests/locked.xml` regenerated (86 projects moved). Two upstream patches dropped because LineageOS fixed the same thing (ffmpeg codec xml, unanchored flash LED rule); the others rebased.
> - **Mic-mute button and camera slider as power button**, configurable in Settings > System > ThinkSmart buttons: `buttons/tsv-buttons` service (uinput KEY_POWER, EPOLLWAKEUP), `tsvsettings/`, `sepolicy/tsv_buttons.te`, kernel patch `0083` (gpio-keys `wakeup-source`). Opening the slider no longer launches the camera app.
> - **Adreno 506 on a single GPU ring** (kernel `0084`, no preemption) against CP opcode lockups (PR #11 closed upstream; kept here).
> - **Hardware composer**: layers that no plane can take are composed on the GPU on their own instead of the whole frame (drm_hwcomposer `0007`). The QSEED2 scaler is upstream's (kernel 0075-0077, drm_hwcomposer 0005/0006).
> - **Memory and I/O**: MGLRU on, BFQ I/O scheduler for the eMMC (background I/O priorities take effect), a few unused desktop kernel features off (`kconfigs/thinksmart.config`, `config/init.thinksmart.rc`).
> - **Settings in single pane in portrait**, two-pane only in landscape. (PR #6)
> - **Remove animations on by default** (Settings > Accessibility; applied once at first boot by ThinkSmartSettings, the user can turn animations back on), **no blur** (`ro.surface_flinger.supports_background_blur=0`)
> - **Performance mode** (Settings > ThinkSmart and a Quick Settings tile): CPU kept at its top clock with the performance governor; off = schedutil.
> - **Auto-rotate off by default**, **Aperture** camera app added, **LineageOS Updater removed** (no OTA server), **print service off** (`android.software.print` not declared, print apps not built; PR #20, kept in this kiosk fork only)
> - `system_server` and Settings compiled with `speed` at build time, `pm.dexopt.install=speed`; `pstore.compress=none` on the kernel command line

# ThinkSmart View: mainline LineageOS

An unofficial LineageOS 24.0 (Android 17) port for the Lenovo ThinkSmart View
CD-18781Y, using the msm8953-mainline Linux 7.3 development kernel. It builds
with Android's standard `repo`, `lunch`, and `m` tools.

## Status

The experimental userdebug build boots to the Android UI with root ADB.
Verified boot is disabled. SELinux is enforcing, with the inherited
`su` and `backuptool` domains permissive.

Working hardware:

- Display, backlight, touchscreen, and single-tap wake
- GPU acceleration, camera, and hardware video decoding (H.264, H.265 Main,
  VP8, and VP9 Profile 0; see the [codec limits](config/media_codecs_c2.xml))
- Wi-Fi and Bluetooth LE scanning
- Audio playback and microphone capture
- Ambient light, proximity, accelerometer, and thermal sensors
- RTC and internal storage

USB host mode is a manual switch and needs external 5 V, see [below](#usb-host-mode).
Full system suspend does not work.

## USB host mode

`persist.sys.tsv.usb_host` switches the USB-C port under the rubber foot from device to host, for
keyboards, mice and common Ethernet adapters. It is off by default, survives a restart and is
applied once Android has booted:

```sh
adb shell setprop persist.sys.tsv.usb_host 1   # 0 returns to device mode
```

- The same switch is in Settings > System > USB host mode.
- The board has no ID or CC detection, so the port cannot switch by itself.
- The port **cannot supply power**. Use a powered hub, or an OTG adapter with a power input,
  that puts 5 V on the port's VBUS. Many powered hubs do not feed 5 V back to the host port.
- The power source must leave D+/D- alone. A FNIRSI FNB58 tester passed no data while it was
  powered externally, so nothing was detected.
- **Risk of damage:** CC (A5/B5) and SBU (A8/B8) are wired to the SoC's UART. Hubs or cables that
  put voltage on them (VCONN) may damage it; see the
  [postmarketOS wiki](https://wiki.postmarketos.org/wiki/Lenovo_ThinkSmart_View_(lenovo-cd-18781y)#USB_OTG).
- USB adb is unavailable in host mode; use wireless debugging. Recovery always uses device mode.
- Android drops Wi-Fi once Ethernet is the default network, so adb must use the Ethernet address.
- Tested: a low-speed keyboard, a full-speed mouse, an RTL8153 gigabit adapter with a built-in hub
  (DHCP and ping, throughput not measured) and a TP-Link 7-port hub. A mouse behind the TP-Link hub
  failed to enumerate (errors -32 and -71); the cause is unknown.
- USB audio, cameras, Wi-Fi, Bluetooth and mobile data adapters are not set up.

## Download

[Releases of this fork](https://github.com/druby-luke/tsv-lineage/releases) hold a signed update zip, the images for a first
installation and the source code of the parts whose licence asks for it. The [changelog](CHANGELOG.md) tells what is new.
The firmware of Lenovo and Qualcomm is not in there: [you add it yourself, once](docs/flashing.md#add-the-firmware).

This is unofficial: not made, checked or supported by LineageOS, Lenovo, Google or Qualcomm. Use it at your own risk, only on
the CD-18781Y, and [back up the device](docs/flashing.md#back-up-the-device) first.

## Build and install

- [Build the images](docs/building.md). Proprietary firmware is not included.
- [Install over EDL](docs/flashing.md), and later update from a zip file in the settings of the device.
  Never install a zip that `m otapackage` made: it has no lk2nd, and the device then only starts again through EDL.
  The same page looks for a newer release of this fork and installs it. Nothing is installed by itself.

There's also an [experimental web-based EDL flasher](https://tsv.chrs.pw/)
([source code](https://github.com/salaman/tsv-flasher)).

## Kiosk Satellite

<a href="https://kiosksatellite.com">
  <picture>
    <source media="(prefers-color-scheme: dark)" srcset="https://raw.githubusercontent.com/jxlarrea/kiosk-satellite/main/assets/badges/works-with-kiosk-satellite-dark.svg">
    <img alt="Works with Kiosk Satellite" src="https://raw.githubusercontent.com/jxlarrea/kiosk-satellite/main/assets/badges/works-with-kiosk-satellite.svg" height="56">
  </picture>
</a>

[Kiosk Satellite](https://kiosksatellite.com) turns the device into a wall panel and voice satellite for Home Assistant.
It is optional: the app is not in the images, and without it nothing of this runs.

- **Settings > System > Kiosk Satellite** downloads the official app from its own GitHub page, checks the signature and installs it.
  The same page gives it the rights it needs, makes it the owner of a freshly wiped device if you want that, and has switches to
  start without a lock screen and to keep the screen on.
- [`config/kiosk-satellite-rom.json`](config/kiosk-satellite-rom.json) tells the app what this device is and has.
- The app shows a new release of this fork and can start the update.

The app is not ours. It is free for personal, non-commercial use under its own licence.

## Repository contents

- The root `*.mk` files and `Android.bp` define the Android device build.
  [`config/`](config/) holds runtime configuration and firmware checksums.
- The [locked manifest](manifests/locked.xml) pins the Android and kernel
  sources. [`patches/`](patches/) holds patch queues by Android project path.
  [`kconfigs/`](kconfigs/) and the `upstream/xiaomi-mainline` submodule supply
  kernel configuration.
- Device-specific code includes the [batteryless health HAL](health/),
  [Fluence audio](audio/fluence/README.md), and the [GPU watchdog](watchdog/).
  See [crash logs](docs/crash-logs.md) for what to collect after a reboot.

## Source credits and licensing

Patch mailboxes record authorship, source references, base revisions and local
adaptations. Preserve upstream authors and signoffs when rebasing.

| Material | Source / licensing |
|---|---|
| TAS5782M codec and RCA converter | Felix Kaechele's support for the kernel's `tas2781` driver; source references in the kernel patch headers and [tools/README.md](tools/README.md) |
| Xiaomi kernel configuration | [android_device_xiaomi_mi89xx-mainline](https://github.com/LineageOS/android_device_xiaomi_mi89xx-mainline); pinned by the Git submodule; upstream notices apply |
| ath10k firmware encoder | Origin and ISC license in [tools/README.md](tools/README.md) and the script's original notice |
| libcamera and Android camera adapter | [Upstream libcamera](https://github.com/libcamera-org/libcamera), [TI Android integration](https://git.ti.com/cgit/android/external-libcamera/), and [Alessandro Fontana's Android fixes](https://github.com/alessandro-fontana/android_external_libcamera); original source notices retained |
| Android AIDL provider and GPU build integration | [Raspberry Vanilla](https://github.com/raspberry-vanilla/android_external_libcamera) and [haretic](https://github.com/haretic/android_external_libcamera); original source notices retained |
| S5KC505A helper, LSC/statistics and calibration conversion | Mei Tao's work distributed by [rickx/ubuntu-thinksmart](https://github.com/rickx/ubuntu-thinksmart/tree/6f5b14928a873d171e1deddb5edbdc6967c86aa2/sources/camera) and [jethac's Lenovo sensor-library decode](https://github.com/jethac/lenovo-thinksmart-view/blob/fe9c0a58a1a2b7c4893f2ff76ff5c0b90206d458/streams/camera/s5kc505a-sensor-lib-decode.txt); detailed provenance and limitations in the sensor patch; no proprietary-library redistribution rights asserted |

Unless otherwise noted, independently authored integration code, support scripts
and documentation are licensed under the [Apache License, Version 2.0](LICENSE).
Third-party code and derived modifications, including patch contents, retain
their applicable upstream licenses and notices. GPL text is in
[LICENSES/GPL-2.0.txt](LICENSES/GPL-2.0.txt). This license does not grant rights
to redistribute proprietary firmware.
