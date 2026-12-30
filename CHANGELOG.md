# Changelog

What changes for you as a user, newest first. Every quarter gets a new animal; the number starts at 1 and goes up with each release in that quarter.

## Agile Alpaca 1

The first release, for the Lenovo ThinkSmart View CD-18781Y. LineageOS 24 (Android 17) in place of the Android 8.1 it came with.

Unofficial: not made, checked or supported by LineageOS, Lenovo, Google or Qualcomm. Use it at your own risk and [back up the device](docs/flashing.md#back-up-the-device) first.

### What works
- Screen, touch, tap to wake, brightness by the light sensor
- Wi-Fi, Bluetooth LE, speaker, microphones and camera
- Video in H.264, H.265, VP8 and VP9 played by the video hardware
- The mute button and the camera slider; choose in **Settings > System > ThinkSmart buttons** what they do

### Made for this device
- **Updates without a computer.** Put the zip on the device and choose **Settings > System > Update from a file**. The device checks the file before it writes anything, keeps your apps and settings, and tells you when an update was not installed.
- **Extra pages in Settings > System:** performance mode, the buttons, USB host mode for a keyboard, mouse or USB stick, and a page that installs and sets up Kiosk Satellite for a wall panel.
- **Easier to read.** Text and buttons are one step larger from the start. You can change it in **Settings > Display**.
- **Faster than the port this is based on.** Starting up, opening apps, scrolling and web pages were all measured and improved, mostly in the graphics driver.
- **More stable than the port this is based on.** Causes of a frozen picture, a missing camera after a restart and a hanging USB connection were found and fixed.

### Good to know
- **The firmware of Lenovo and Qualcomm is not included.** You add it once, before the first start: from Lenovo's stock package for this device, which you get yourself, plus one public file with the speaker tuning. [How](docs/flashing.md#add-the-firmware).
- The first installation needs a computer and erases the device. Later updates do not.
- There are no Google apps in it.
- An update cannot be undone on the device; going back needs a computer and erases it. Keep a backup of what matters to you.
- The device does not go into deep sleep; it is meant to stay on its power adapter.
- USB host mode needs a hub or adapter that supplies its own power. Read [the warning](README.md#usb-host-mode) first.
- This is a development build: the system is not protected against changes by someone who has the device in hand, and a computer you allow over USB debugging gets full access.
