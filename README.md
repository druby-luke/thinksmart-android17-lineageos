<p>
  <a href="https://github.com/druby-luke/thinksmart-android17-lineageos/releases/latest"><img alt="Latest release" src="https://img.shields.io/github/v/release/druby-luke/thinksmart-android17-lineageos?label=release"></a>
  <img alt="Android 17" src="https://img.shields.io/badge/Android-17-34a853">
  <img alt="Device: CD-18781Y" src="https://img.shields.io/badge/device-CD--18781Y-555">
  <a href="LICENSE"><img alt="License: Apache 2.0" src="https://img.shields.io/badge/license-Apache--2.0-blue"></a>
</p>

<p align="center">
  <img src="docs/images/thinksmart-view-android-small.png" alt="Drawing of a ThinkSmart View with the Android robot on its screen" width="240">
</p>

# LineageOS 24 (Android 17) for the Lenovo ThinkSmart View (CD-18781Y)

<p>
<a href="https://kiosksatellite.com">
  <picture>
    <source media="(prefers-color-scheme: dark)" srcset="https://raw.githubusercontent.com/jxlarrea/kiosk-satellite/main/assets/badges/works-with-kiosk-satellite-dark.svg">
    <img alt="Works with Kiosk Satellite" src="https://raw.githubusercontent.com/jxlarrea/kiosk-satellite/main/assets/badges/works-with-kiosk-satellite.svg" height="56">
  </picture>
</a>
</p>

An unofficial custom ROM that turns the Lenovo ThinkSmart View, the 8 inch smart display made for Microsoft Teams, into an
up-to-date Android 17 tablet, in place of the Android 8.1 it came with. Use it as an ordinary tablet, a Home Assistant wall
panel or a full kiosk.

**[Download](https://github.com/druby-luke/thinksmart-android17-lineageos/releases/latest)** ·
**[Install guide](docs/flashing.md)** ·
**[What's new](CHANGELOG.md)**

## Support this project

This ROM is free. If it gave your ThinkSmart View a second life, you can support the work:

<p>
  <a href="https://ko-fi.com/drubyluke"><img alt="Support me on Ko-fi" src="https://img.shields.io/badge/Ko--fi-support-ff5e5b?logo=kofi&logoColor=white" height="32"></a>
  <a href="https://paypal.me/LukeSmolders"><img alt="Donate with PayPal" src="https://img.shields.io/badge/PayPal-donate-00457c?logo=paypal&logoColor=white" height="32"></a>
</p>

Donations are optional. They do not buy support or a warranty.

> [!CAUTION]
> ## You can brick your device. You do this at your own risk.
>
> **We are not responsible for anything that happens to your device or your data.** That includes a bricked or damaged
> device, lost data, a lost warranty, and anything else that follows from installing, updating or using this software.
> There is no warranty and no guaranteed support.
>
> - **Only for the Lenovo ThinkSmart View CD-18781Y.** Never install it on another model.
> - **The first installation erases everything on the device.**
> - **[Back up your own device](docs/flashing.md#back-up-the-device) before you write anything**, and keep that backup.
>   Some data exists only on your device. A backup of another device cannot replace it.
> - **Do not unlock the stock bootloader.** On this model that can make it crash.
> - **Do not unplug the power** during an installation or an update.
>
> Read the whole [install guide](docs/flashing.md) first. If a step is not clear to you, do not start.

This is an unofficial project. It is not made, checked or supported by LineageOS, Lenovo, Google, Qualcomm or the maker
of Kiosk Satellite.

## What works on the ThinkSmart View

| Part | State |
|---|---|
| **Works** | Screen, touch, tap to wake, Wi-Fi, speaker, microphones, camera, light, proximity and motion sensors |
| **Bluetooth** | Bluetooth LE scanning |
| **Video in hardware** | H.264, H.265 (Main), VP8 and VP9 (Profile 0); see the [codec limits](config/media_codecs_c2.xml) |
| **With conditions** | [USB host mode](#usb-host-mode) for a keyboard, mouse or Ethernet adapter |
| **Does not work** | Deep sleep: the screen goes off, but the device stays on. Keep it on its power adapter |
| **Not included** | Google apps, printing, and the [firmware of Lenovo and Qualcomm](#install-lineageos-on-the-thinksmart-view) |

## Made for this device

You find these in **Settings > System**:

- **System updates:** look for a new release and install it, or choose a zip file. No computer needed.
- **ThinkSmart buttons:** let the microphone button and the camera slider also turn the screen on and off.
- **Performance:** keep the processor at its top speed.
- **USB host mode:** use the USB port for a keyboard, mouse or Ethernet adapter.
- **Kiosk Satellite:** install the app and set it up, [if you want it](#kiosk-satellite).

Animations are off from the start, because they cost a lot of speed on this hardware. Automatic rotation is off too. You can
turn both on in Settings.

## Download the ROM

Ready-made releases are on the [releases page](https://github.com/druby-luke/thinksmart-android17-lineageos/releases). Every quarter has
its own animal, with a number that goes up: Agile Alpaca 1, Agile Alpaca 2, and so on. The [changelog](CHANGELOG.md) tells
what changed for you.

| File | When you need it |
|---|---|
| `thinksmart-view-…-install.zip` | The first installation, with a computer |
| `thinksmart-view-….zip` | Updating a device that already runs one of our releases |
| `thinksmart-view-…-sources.tar`, `PROJECTS.txt` | Source code of the parts whose licence asks for it, and the exact revisions |
| `SHA256SUMS` | Checking your download |

## Install LineageOS on the ThinkSmart View

The first installation needs a computer with Linux or [macOS](docs/flashing.md#on-a-mac) and a USB cable, and
**erases the device**. The **[install guide](docs/flashing.md)** has every command. In short:

1. Read the guide from start to end.
2. Download the `-install.zip` and check it against `SHA256SUMS`.
3. Put the device in EDL mode and [make a backup](docs/flashing.md#back-up-the-device).
4. [Add the firmware](docs/flashing.md#add-the-firmware). We may not share the files of Lenovo and Qualcomm, so you get them
   yourself, once. **Without them there is no picture, sound, Wi-Fi or Bluetooth.**
5. [Write the images](docs/flashing.md#clean-installation), [verify them](docs/flashing.md#verify-the-writes) and start the device.

## Update

Open **Settings > System > System updates > Look for a new version**. Your apps, data and settings stay, and the device is back in
about 3 minutes. Leave the power connected. Nothing is installed by itself.

- **On Agile Alpaca 2, 3 and 4** the search does not find new releases since this project got its new name. Download the update
  zip once and choose it on the same page.
- **On Agile Alpaca 2 to 5** there are two rows: choose **System update**, not **System updates**.
- **On Agile Alpaca 1** the page is called **Update from a file**: download the update zip and choose it there.
- **On a build from someone else, or one you made yourself,** you need a clean installation once, because it has another
  signing key.
- **Never install a zip that `m otapackage` made.** The device then only starts again through EDL.

## Kiosk Satellite

[Kiosk Satellite](https://kiosksatellite.com) turns the device into a wall panel and voice satellite for Home Assistant.
It is optional: the app is not in our images, and without it nothing of this runs.

**Settings > System > Kiosk Satellite** can:

- download the official app from its own GitHub page, check the signature and install it;
- give the app every permission it needs in one go;
- make the app the manager of a freshly erased device, if it is only a kiosk;
- start without a lock screen after a power cut, and keep the screen on.

The app knows [what this device has](config/kiosk-satellite-rom.json), shows our new releases and can install them, also from
Home Assistant.

Kiosk Satellite is made by [jxlarrea](https://github.com/jxlarrea/kiosk-satellite), not by us. It is free for personal,
non-commercial use under its own licence.

## USB host mode

> [!WARNING]
> **A wrong hub or cable can damage the device.** Some pins of the USB-C port go straight to the processor. A USB-C hub or
> cable that puts voltage on them (VCONN) may break it. The port also cannot supply power, so you need a hub or adapter that
> feeds 5 V back to it.

Read [the USB host page](docs/usb-host.md) before you connect anything. It also lists what was tested.

## Questions

### Can I upgrade from LineageOS 15.1?
Yes, with a [first installation](#install-lineageos-on-the-thinksmart-view) from a computer. That erases the device.

### Can I use it for Home Assistant?
Yes. Open your dashboard in a browser or an app, or use [Kiosk Satellite](#kiosk-satellite) for a wall panel with voice control.

### Does it have Google Play?
No, there are no Google apps in it.

### Can I go back to the original software?
That needs a computer, the backup of your own device and Lenovo's stock package, and it erases the device. An update cannot be
undone on the device itself.

### Do I need Home Assistant or Kiosk Satellite?
No. Without them it is an ordinary Android tablet.

### Is it secure?
It has the security fixes that LineageOS had when the release was built. It is a development build: verified boot is off, so
someone who has the device in hand can change the system. A computer that you allow over USB debugging gets full access.

### Something crashed. What do you need to know?
See [crash logs](docs/crash-logs.md) for what to collect.

## For developers

This is a fork of [salaman/tsv-lineage](https://github.com/salaman/tsv-lineage), with a mainline Linux 7.3 kernel for the
msm8953 and the open Mesa graphics driver. Compared to that port, this one adds the releases and updates, the settings pages
above, and fixes and speed improvements, mostly in the graphics driver and the kernel.

- [Build the images yourself](docs/building.md) with the standard `repo`, `lunch` and `m` tools.
- [`patches/`](patches/) has every change by Android project, and the [locked manifest](manifests/locked.xml) pins all sources.
- [`config/`](config/) and [`kconfigs/`](kconfigs/) hold the runtime and kernel configuration.
- Device-specific code: [settings pages](tsvsettings/), [buttons](buttons/), [health HAL](health/),
  [Fluence audio](audio/fluence/README.md) and [GPU watchdog](watchdog/).

## Credits and licence

Built on the work of salaman, LineageOS, the msm8953-mainline kernel, Mesa and [many others](CREDITS.md).

Our own code and documentation are under the [Apache License 2.0](LICENSE). Code of others, including the contents of the
patches, keeps its own licence. This licence gives no right to share the firmware of Lenovo or Qualcomm. LineageOS is a trademark
of LineageOS LLC; Lenovo and ThinkSmart are trademarks of Lenovo.
