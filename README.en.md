# ToggleFullChargeForGalaxy

[한국어](README.md) | **English**

> This app was built with Claude, an AI assistant by Anthropic. Coding, building, and documentation were done together with Claude.

An app that mimics the Mac's "Charge to Full Now" feature on Galaxy devices. Tap the widget to temporarily turn off One UI Battery Protection (Maximum, 80%), and the original limit is restored once the battery is full or a set time has passed.

- No root required. Instead, the `WRITE_SECURE_SETTINGS` permission must be granted once via adb.
- Tested on: Galaxy S23, S26 (One UI 9), Galaxy Tab S8+ (One UI 8)
- The app is available in Korean, English, and Japanese. Choose the language from the menu (≡) → Languages... By default it follows the phone's language, and it uses English for other languages.

## Latest version: v2.3.1

- All notifications while unplugged now go to the "Charger detection" category: turn it off to see no notification while unplugged; it shows again when you connect a charger (including when the limit is lifted)
- Added a "Hide the notification while unplugged" button to the app: it opens the "Charger detection" category settings directly, and disappears once the category is off

See [CHANGELOG.en.md](CHANGELOG.en.md) for earlier versions, and get the APK from the [latest release](https://github.com/nunnoo58/ToggleFullChargeForGalaxy/releases/latest).

## Why I made this

I set an 80% charge limit on my devices because I was worried about battery wear. Then, on a long weekend trip, I forgot to lift the limit and set off at around 70%. By the time I got home, only 30–40% was left. The battery was not dead, but it was a level that could be a problem if anything came up.

## Who it's for

People who travel often but find power banks too heavy and want to get by on their phone battery, who set a charge limit out of fear of battery wear but forget to lift it and end up losing about 20% — people like the author of this app.

## Installation

Install the app and grant the permission from a PC using adb. The steps below use the Windows Command Prompt (CMD). All IP addresses, ports, and pairing codes in the examples are placeholders; enter the values shown on your phone's screen.

### 1. Download the tools

1. Download [Android SDK Platform-Tools](https://developer.android.com/tools/releases/platform-tools) and extract it anywhere. Example: `C:\platform-tools`
2. Download `ToggleFullChargeForGalaxy-v<version>.apk` from [Releases](../../releases) and put it in the same folder.
3. Open a Command Prompt in that folder. Typing `cmd` in File Explorer's address bar and pressing Enter opens it right there.

### 2. Connect the phone

First, turn on Developer options. Go to Settings → About phone → Software information and tap **Build number** 7 times until you see "Developer mode has been turned on."

Then connect using either a cable (2-1) or Wi-Fi (2-2). If you have a USB cable, the wired method is simpler.

#### 2-1. Connect with a USB cable

1. Go to Settings → Developer options and turn on **USB debugging**.
2. Connect the PC and phone with a USB cable. Charge-only cables do not carry data and will not work.
3. When the phone asks "Allow USB debugging?", check **Always allow from this computer** and tap Allow.
4. Check that the device appears in the list.

```
adb devices
List of devices attached
R3XXXXXXXXX      device
```

If it shows `unauthorized`, check the prompt on the phone. If the list is empty, check the cable and the USB debugging setting. Once connected, go to step 3.

#### 2-2. Connect over Wi-Fi

Go to Settings → Developer options and turn on **Wireless debugging**. The PC and phone must be on the **same Wi-Fi network**.

**Pair (once per device)**: On the phone, go to Wireless debugging → **Pair device with pairing code**. A screen like this appears:

```
Wi-Fi pairing code:  123456
IP address & Port:   192.168.xxx.xxx:xxxxx
```

On the PC, pair using the IP address and port shown, then enter the 6-digit code.

```
adb pair 192.168.xxx.xxx:xxxxx
Enter pairing code: 123456
Successfully paired to 192.168.xxx.xxx:xxxxx
```

**Connect**: After closing the pairing dialog, the main Wireless debugging screen shows a separate **IP address & Port**. This port is different from the pairing port.

```
IP address & Port:   192.168.xxx.xxx:xxxxx
```

Connect to this address and check that the device appears in the list.

```
adb connect 192.168.xxx.xxx:xxxxx
connected to 192.168.xxx.xxx:xxxxx

adb devices
List of devices attached
192.168.xxx.xxx:xxxxx      device
```

### 3. Check compatibility

```
adb shell getprop ro.build.version.oneui
90000

adb shell settings get global protect_battery
1
```

The first result is the One UI version (80000 is One UI 8, 90000 is One UI 9).

If the second result is `0`, `1`, `3`, or `4`, the app can be used. If it is `null`, the device does not have this setting and the app will not work.

### 4. Install and grant the permission

```
adb install -r ToggleFullChargeForGalaxy-v2.1.1.apk
Performing Streamed Install
Success

adb shell pm grant app.togglefullcharge android.permission.WRITE_SECURE_SETTINGS
```

The permission command prints nothing when it succeeds. Open the app, check that it shows "Permission: granted", and then add the widget to your home screen.

### Notes

- **After a reboot or a Wi-Fi change while connected over Wi-Fi**: Wireless debugging turns off. When you turn it back on, the connection port changes, so start again from the connect step in 2-2 using the newly shown address. You do not need to pair again.
- **With multiple devices connected**: If you see `error: more than one device/emulator`, specify the target with `-s` on every command.
  ```
  adb -s 192.168.xxx.xxx:xxxxx install -r ToggleFullChargeForGalaxy-v2.1.1.apk
  ```
  Alternatively, run `adb disconnect` to drop all existing connections and connect only one device.
- **Updating from 1.2 or earlier**: Starting with 1.3, the package name changed to `app.togglefullcharge`, so it does not install over the old app. Make sure the limit is restored in the old app (the widget shows 80%), uninstall the old app, then install the new version and grant the permission again. You will also need to add the widget again.
- **1.2 release removed**: Versions 1.2 and earlier were signed with a publicly known debug key, so anyone could build an APK signed with the same key that installs over the old app and inherits the permission granted via adb. The 1.2 release was removed because of this security issue. If you have 1.2 or earlier installed, uninstall it as described above and move to the latest version.
- **Updating**: Installing a new version over the old one with `adb install -r` keeps the permission. If you uninstalled the app and installed it again, run the permission command again.
- **If wireless pairing fails**: Networks that block device-to-device traffic, such as school or office Wi-Fi, may prevent connecting. In that case, connect the PC and phone to the same hotspot, or use the wired connection in 2-1.
- **Using PowerShell**: To run a program in the current folder, type `.\adb` instead of `adb`.
- **macOS**: The commands are the same. In Terminal, go to the platform-tools folder and run `./adb`.

## How it works

- The One UI Battery Protection setting is stored as the `protect_battery` value in `Settings.Global`.
  - 0 Off / 1 Maximum (`battery_protection_threshold`%) / 3 Basic / 4 Sleep time protection (One UI 9)
- When you tap the widget, the app saves the current value, sets `protect_battery` to 0, and a foreground service monitors the battery.
- The saved value is restored when any of the following happens:
  - Battery reaches 100% or the full-charge state is detected
  - The set time runs out (3 hours by default)
  - The charger stays disconnected for 15 seconds or more (optional)
  - The "Restore limit" button in the notification is tapped, or the widget or app button is tapped again
  - The device reboots
- An app that is not running cannot receive the charger connection signal, so when "Notify when a charger is connected" is on, a foreground service stays running to detect connections and disconnections. Android's scheduled jobs delay the charging state by up to 15 minutes, so they are not used. A running service must show a notification, so all notifications while unplugged go to the "Charger detection" category, and turning off just that category hides them.
- If Battery protection is set to Maximum with a 100% limit, there is nothing to lift, so the app does not lift it and asks you to lower the limit in Settings first.

## TODO

- [ ] Scheduled run test: the schedule is set again after a reboot (without opening the app)
- [ ] Scheduled run test: the schedule is set again after the time or time zone changes
- [ ] Charger notification test: the detection service starts automatically after a reboot (without opening the app)
- [ ] Charger notification test: the notification changes when a real cable is unplugged and plugged in

## Known limitations

- The "Restore if the charger is disconnected for 15 seconds or more" option waits 15 seconds after a disconnection before restoring. If the phone briefly shifts on a wireless charging pad and resumes charging within 15 seconds, the limit is not restored; if it stays off the pad longer, it is.
- For a few seconds right after an app update, the detection service has not started yet, so connecting a charger during that time does not change the notification.
- The timeout alarm runs without the exact alarm permission, so it may be a few minutes late. While charging, the app also checks on every battery status change.
- If you change Battery Protection directly in Settings while the limit is lifted, the value from just before lifting is written back when restoring.
- In v1.4.2 and earlier, entering an out-of-range maximum duration whose first digit is valid, such as 25, saves only the first digit (2). The screen shows 25 but 2 hours is applied, so enter a value from 1 to 24 only.

## Testing

Results checked on a Galaxy S26 (One UI 9, v1.4.1–2.3.0), a Galaxy S23 (One UI 9, v1.4.3–1.5, 2.1.2, 2.3.0–2.3.1), and a Galaxy Tab S8+ (One UI 8, v1.4.2, 2.1.2, 2.3.0). Charger disconnection and connection, 100% battery, and stalled charging were checked by simulating battery states with `adb shell dumpsys battery`.

### Done

- [x] Permission is kept after updating over the old version with adb (1.4 → 1.4.1)
- [x] Opening the About and Legal notices pages from the menu (≡), and the back button
- [x] Lifting the limit (`protect_battery` 0) and restoring it with the widget and the app button
- [x] Restores when 100% is detected
- [x] Stays lifted when the charger is reconnected within 15 seconds
- [x] Restores when the charger stays disconnected for 15 seconds or more (including with the screen off)
- [x] Stays lifted on disconnection when the unplug option is off
- [x] When charging stalls for more than 90 seconds while connected, the notification shows a hint to reconnect the cable; the hint disappears when charging resumes
- [x] Reboot while lifted: restores during boot before the phone is unlocked (v1.5, S23; v1.4.3 and earlier restore at the first unlock)
- [x] Force-stopping the app while lifted: restores when the app is opened again (stays lifted until then)
- [x] Stays lifted when the phone briefly shifts on a wireless charging pad
- [x] Restores when the set time runs out
- [x] Restores with the "Restore limit now" button in the notification
- [x] Compatibility check, installation, and permission grant on Galaxy Tab S8+ (One UI 8)
- [x] App messages without the permission (status line, adb command box, "No permission" toast)
- [x] Works with the notification permission denied
- [x] Entering 0 or an empty duration is ignored and the previous value is kept
- [x] Restores the original mode after lifting in the "Basic" and "Sleep time protection" modes
- [x] Tapping while Battery Protection is off shows "Battery Protection is already off"
- [x] Dark and light mode screens (main, About, Legal notices)
- [x] An out-of-range duration such as 25 reverts to the saved value with a message, and starting a full charge right after typing it uses the saved value (v1.4.3, S26 and S23)
- [x] On Galaxy S23 (One UI 9): removing the old app (1.1), installing v1.4.3, lifting and restoring, 100% detection, and the 15-second grace period
- [x] Without the permission, the widget shows a warning, and tapping it opens the app (S23)
- [x] Updating (1.4.3 → 1.5) keeps the duration, the unplug option, and an ongoing full charge (S23)
- [x] The notification permission is requested only once and not asked again after denial, relaunch, or a theme change (v1.5, S23)
- [x] The screen updates immediately right after starting a full charge and when Battery Protection is changed in Settings (v1.5, S23)
- [x] Switching between 한국어, English, and 日本語 from Languages... in the menu, and English is shown when the phone's language is French or Spanish (v2.0, S26)
- [x] Battery Protection mode names match the official One UI 9 names in Korean, English, and Japanese (v2.0, S26)
- [x] In English and Japanese, notifications (title, text, button, stalled-charging hint), toasts, the widget, Legal notices, and the no-permission screen are shown without being cut off (v2.0–2.1, S26)
- [x] Without the permission, the widget shows "NO / Permission" in English, "! / 권한 필요" in Korean, and "! / 権限が必要" in Japanese (v2.1, S26)
- [x] With limits of 85, 90, and 95%, the display is correct and the limit is kept after lifting and restoring (v2.1.1, S26)
- [x] With a 100% limit, lifting is blocked and the app, toast, and widget show a hint; toasts are not cut off in any of the three languages (v2.1.1, S26)
- [x] If the limit changes while the app is closed, tapping the widget acts on the current state and refreshes the widget (v2.1.1, S26)
- [x] Tapping the GitHub address on the About page opens the repository (v2.1.2, S26, S23, Tab S8+)
- [x] Scheduled run: lifts the limit on the set days and time with the screen off, then sets the next scheduled run automatically (v2.2.0, S26)
- [x] The days button shows Weekdays, Weekends, and Every day by name, and the days and time buttons are hidden when scheduling is off (v2.2.0, S26)
- [x] The schedule is kept after an update (install over the existing app) (v2.2.0, S26)
- [x] Connecting a charger changes the notification to "Limited to 80%" within 2 seconds; "Lift limit" lifts the limit, and while lifted "Restore limit" restores it (v2.3.0, S23)
- [x] Disconnecting returns it to "Waiting for a charger", and the connected state stays shown after restoring or updating while connected (v2.3.0, S23)
- [x] At 100% the notification has no button, and changing the limit in Settings updates the notification title right away (v2.3.0, S23)
- [x] With the "Charger detection" notification category off, the connection notification still appears and disappears when disconnected (v2.3.0, S23)
- [x] Turning off "Notify when a charger is connected" removes the detection service and notification, and turning it on starts them again right away (v2.3.0, S23)
- [x] Unplugging while the limit is lifted moves the notification to the "Charger detection" category, and reconnecting brings back the usual notification; there is always only one notification (v2.3.1, S23)
- [x] Turning off the category with the "Hide the notification while unplugged" button hides the button, shows no notification while unplugged (idle or lifted), and shows it again when connected (v2.3.1, S23)
- [x] With "Notify when a charger is connected" off, the notification while the limit is lifted stays shown after unplugging (v2.3.1, S23)
- [x] The app name is shown once, and status bar icons are dark in light mode (v1.5, S23)

## License and disclaimer

Starting with v1.5.1, this project is distributed under [CC BY-ND 4.0](LICENSE). You may copy and redistribute it unmodified, including for commercial purposes, as long as you give credit (the author NUNNOO58 and this repository). You may not distribute modified versions.

Versions 1.5 and earlier were released under the MIT License, and the MIT terms continue to apply to those versions.

This is an unofficial personal project and is not affiliated with Samsung Electronics or Apple. Samsung, Galaxy, and One UI are trademarks of Samsung Electronics, and Mac is a trademark of Apple Inc.; they are used in this repository only to describe compatible devices and features.

This software is provided "as is," without warranty of any kind. The author is not responsible for any problems arising from the use of this app, including reduced battery lifespan or device malfunction. Please use it at your own discretion. The English text of the [LICENSE](LICENSE) file is legally authoritative.

## Contributing

This repository does not accept pull requests. Please report bugs or send suggestions via [Issues](../../issues).
