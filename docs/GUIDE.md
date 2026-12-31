# Phone 1.5

A portrait Android voice dialer in Java. Minimum Android 8 (API 26). Built against and targeting Android 15 (API 35). No network permission or runtime libraries. Package `in.rkm.obsidian`.

## Install and test

1. Open the separate signed APK on your Android phone. If prompted, allow installation for the app opening the file, then turn that permission off again afterwards.
2. Launch Phone and tap **Set as default Phone app**. Use the system picker. Allow phone, contact, call history and notification access for the features you want. Check **Settings → Full-screen call access** on Android 14 and later.
3. Keep your original phone app installed. Use a second phone to test a normal incoming call with the screen locked, a missed call, an outgoing call, earpiece, speaker and proximity. Test any headset or second SIM you actually use. Don't use an emergency number for tests.
4. To switch back, open **Android Settings → Apps → Default apps → Phone app** and select your previous dialer. Menu names vary by manufacturer.

## Changes in 1.5

Answering from the call screen or notification clears the incoming controls immediately. If Telecom still reports ringing after three seconds the controls return. After connection a follow-up check clears any stale incoming card while preserving a real waiting call. The active call now has a separate ongoing notification. LiveCallService runs as a phoneCall foreground service for the duration of a non-ringing call. It requests immediate display, shows elapsed time once connected, opens Conversation on tap, and offers End call. A second incoming call can ring without removing the first call's notification. If starting the service is restricted, the app tries a standard notification with the same controls. Both paths respect Android notification settings.

After updating, make a normal test call, press Home, and pull down the notification shade. Check the timer, tap to return, minimize again and try End call. Repeat with an answered incoming call. If the notification is missing, open **Phone → ⋮ → Settings → Ongoing call notifications**. Enable app notifications and the Ongoing calls channel. The update preserves your previous channel settings. Android controls the status bar icon or chip and lock screen visibility.

## Changes in 1.4

Every caller avatar uses a black circle with transparent corners, including unknown numbers. The system may overlay a small phone badge. The tests check the circular boundary on A through Z, a Devanagari initial, a raw number, a private number and a conference.

## Changes in 1.3

Incoming and ongoing call notifications use a white uppercase initial on solid black. For example, Jiraya gets J. Numbers without a name use a question mark. Android controls the surrounding notification, including any app badge, controls and background.

## Changes in 1.2

- In **Settings → Caller ID and spam**, choose **Set as caller ID app**, then confirm in Android. This role is separate from the default phone app. Android 10 or later is required for the role picker.
- Tap a number’s info icon or long press it to mark it as spam. Labels stay on this device. Matching ignores common formatting but preserves the country prefix. By default these calls still ring. **Silence marked numbers** only affects matching incoming calls when the system sends them for screening. Carrier verification failures trigger a warning when the network supplies this information.
- In **Contacts → Add contact → Save to**, choose Device or an available SIM. If necessary, tap SIM to grant contact access or refresh the list. For existing device contacts, use **Copy to SIM** in details and explicitly pick a SIM. The app checks the selected subscription again before insertion and never redirects failed saves to another location.
- SIMs store a name and one phone number. The app checks size and capacity before writing. SIMs do not store email or company fields through this interface. If a device contact has the same number, the combined list displays the device contact once. Use the system SIM manager to check the separate SIM record.
- The default account and automatic contact synchronization can also be affected by Android and Google settings.

## Controls

- Recents groups calls by date. Tap a recent call to redial, the information icon for details or long press for actions. Contacts opens details on tap. Search accepts names and numbers.
- The three-dot menu opens new call, add contact, missed calls, blocked numbers, settings and about.
- Tap the green keypad. Hold zero for +, hold backspace to clear, or use the top clipboard button. Tap the call button with an empty number to recall the latest number. Tap it again to call.
- Settings includes SIM preference, tone and vibration controls, T9, quick replies, proximity control and VCF transfer. Export writes names and phone numbers only, one card per phone entry. New contacts default to the Android device account. Editing an existing device contact and VCF import still use a compatible installed Contacts app. Google contacts already synced into Android are included. On Android 12 and newer, the app can read and create SIM contacts using Android’s SIM phonebook provider. SIM storage availability depends on the phone and carrier. Exact repeated numbers within one contact are filtered. Review duplicate numbers in Settings to open matching entries for manual cleanup.
- During a voice call, use More for available audio routes and conference actions. Call waiting, hold, swap, Bluetooth, reply by SMS and merge depend on Telecom and your carrier. SMS replies can incur charges. Android handles special dial codes and emergency routing. No call recording, video rendering, cloud caller ID or online spam lookup.

## Code and data

Main owns the tabs, dialer, settings and detail screens. Screen contains shared Android views. Entry reads Contacts and CallLog. PhoneService is the system-bound InCallService. Conversation owns the lock-screen call UI. Control is a private receiver for notification actions.

Settings use private SharedPreferences. Contacts and history are read from Android providers, with no separate contact database. The system block list and call log are shared across dialers. Deleting history changes the system log. Exporting, sharing and copying move data outside this app. Android manages cellular calls, ringing, notifications and permission grants.

## Build

Use JDK 17, SDK platform 35 and build tools 35.0.0. Open this folder in Android Studio or run:

```sh
./gradlew testDebugUnitTest assembleDebug
```

The signed download was built with the standalone Linux script and the official Android SDK tools. It uses zip, keytool and Java. Set ANDROID_HOME to the SDK folder, then run:

```bash
read -rs -p 'Keystore password: ' STORE_PASS
export STORE_PASS
./build-apk.sh
unset STORE_PASS
```

The script generates a personal key at ~/.android/obsidian.p12 on first use. Back up that file privately. The supplied APK signing key is not distributed. Your own signed builds require switching your default phone app back and uninstalling the supplied build before first install. This resets app-specific preferences.

FlowTest uses Robolectric at API 35 and mocked calls. It does not establish carrier interoperability or confirm lock-screen behavior on a particular handset.

## Updating

Version 1.5 keeps the package ID and signing certificate of Obsidian 1.0. Install over the earlier APK. Grant Contacts permission when saving a contact.
