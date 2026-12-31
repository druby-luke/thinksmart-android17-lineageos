# USB host mode on the Lenovo ThinkSmart View (CD-18781Y)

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
