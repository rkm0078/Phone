# Phone

An AMOLED Android dialer with contacts, recent calls and in-call controls.

**Android 8+** · Java · `in.rkm.obsidian` · v1.5

> Phone uses sensitive phone, call history and contact permissions. Some features require the Android default dialer role. Keep your original dialer installed. Test with a normal call on a spare device before relying on the app. Carrier behavior and lock-screen notifications need physical-device testing.

[Release notes](https://github.com/rkm0078/Phone/releases/tag/v1.5) · [Phone-1.5.apk](https://github.com/rkm0078/Phone/releases/download/v1.5/Phone-1.5.apk) · [SHA256SUMS](https://github.com/rkm0078/Phone/releases/download/v1.5/SHA256SUMS)

## Screenshots

| Recent calls | Dial pad | Active call |
| :---: | :---: | :---: |
| <img src="docs/screenshots/recents.png" alt="Recent calls" width="235"> | <img src="docs/screenshots/keypad.png" alt="Dial pad" width="235"> | <img src="docs/screenshots/active.png" alt="Active call" width="235"> |

| Contacts | Incoming call |
| :---: | :---: |
| <img src="docs/screenshots/contacts.png" alt="Contacts" width="235"> | <img src="docs/screenshots/incoming.png" alt="Incoming call" width="235"> |

These screens were rendered from the app with simulated data.

## Features

- Find contacts by name or number, use T9 dialing and review recent or missed calls.
- Answer, hold or end a call and change audio routes. Android Telecom and the carrier determine which controls are available.
- Save a contact to the device or an available SIM. Mark unwanted numbers locally and optionally silence them.

## Build and test

Open the project in Android Studio with JDK 17 and Android SDK 35. On Linux or macOS, run

```sh
./gradlew testDebugUnitTest assembleDebug
```

The debug APK is written to `app/build/outputs/apk/debug/`. The release attachment uses a development signing certificate. Signing keys are excluded.

23 tests passed in a simulated Android 15 environment. The tests do not verify physical-device behavior.

[Usage and implementation notes](docs/GUIDE.md) · [Release information](RELEASE.md)
