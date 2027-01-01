# Changelog

What changes for you as a user, newest first. Every quarter gets a new animal; the number starts at 1 and goes up with each release in that quarter.

## Next release

### Fixed
- **Settings > System** had two rows about updates, and the one of Android did nothing useful. There is one row now, **System updates**: it shows the installed version and opens our page.
- **A clear message when GitHub asks you to wait.** GitHub answers a limited number of requests per hour for all devices in one home together. When they are used up, the page for updates and the one for Kiosk Satellite now say from what time it works again, instead of telling you to check the network.

## Agile Alpaca 5

### Fixed
- **Searching for a new version online works again.** The project has a new name, and because of that Agile Alpaca 2, 3 and 4 find the new version but refuse to download it. Install this one from a file once; after that the online search works.

### New
- **Kiosk Satellite shows who makes this Android version and where the guide is.** In the app, **About > System** now has the rows **Author** and **Documentation**. Tap one to open the page.

### Better
- **Two microphone settings that did nothing are gone from Kiosk Satellite.** **Capture mode** and **Capture format** have no effect on the microphone of this device, so the app no longer shows them. If you had changed them, they go back to the right values by themselves. **Echo cancellation** stays yours to switch.
- **The dashboard stays on when you use the microphone button or the camera slider.** With Kiosk Satellite they no longer turn the screen on or off, because the app takes care of the screen itself. This is set with **Allow everything it needs** in **Settings > System > Kiosk Satellite**. Do you use the app already? Tap that once more. An action that you chose yourself in **Settings > System > ThinkSmart buttons** stays, and without the app nothing changes.
- **The setup of Kiosk Satellite asks first whether the app may manage the device.** After **Install the official app** that question comes first, and then the one for the permissions. Say no and you get only the permissions, as before. Cancel the question for the permissions and nothing is done, whatever you answered to the first one. The question does not come when it is not possible, for example with an account on the device.

## Agile Alpaca 4

### Fixed
- **Wi-Fi comes back by itself while the screen is off.** After a restart of the router or a short loss of the network, the device stayed offline until somebody turned the screen on. It now looks for the network about once a minute.

### Better
- **Kiosk Satellite answers faster over the network while the screen is off.** Android ignores the request of the app to keep Wi-Fi awake. **Allow everything it needs** in **Settings > System > Kiosk Satellite** now makes it count. Do you use the app already? Tap that once more and restart the device.

## Agile Alpaca 3

### New
- **You see it when the microphone or the camera goes on or off.** Press the microphone button or move the camera slider, and a short message says "Microphone turned off" or "Camera turned on". It also shows above the lock screen and above a full-screen app, in the language of the device. If the button or slider also works as the power key, you see the message when it turns the screen on, not when it turns the screen off.

### Fixed
- After a change of user, Android no longer thinks that a switched-off microphone or camera is on.

## Agile Alpaca 2

### New
- **Updates over the network.** **Settings > System > System update** looks for a newer release when you tap it, shows what it found, downloads it after your OK and installs it. An interrupted download goes on where it was. Nothing is installed by itself. A zip that you put on the device yourself still works.
- **Kiosk Satellite sees our releases.** The app shows that there is a new version and can start the update, also from Home Assistant. Only the official app, or an app that manages the whole device, can do this.
- **Straight to your dashboard after a power cut.** Two new switches in **Settings > System > Kiosk Satellite**: start without a lock screen, and keep the screen on. Both are off until you choose them.

### Better
- **Louder microphone in Kiosk Satellite.** It was too quiet for the app; it now gets 12 dB more. Other apps keep the level they had. If it is too loud or too soft for you, change the microphone gain in the app.

### Good to know
- Agile Alpaca 1 cannot look for updates yet. Go to this version once with the zip: **Settings > System > Update from a file**.
- Without Kiosk Satellite on the device, nothing of the Kiosk Satellite parts runs. The device then does not look for updates by itself either.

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
