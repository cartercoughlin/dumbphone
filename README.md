# Dumbphone toolkit

Everything needed to turn a **TCL Flip 2 (T408DL)** into a practical dumbphone that still keeps up with an iPhone-centred life: an app store, Spotify, voice reminders, turn-by-turn navigation, and outgoing calls that show your iPhone's number.

| App | Folder | What it does | Docs |
| --- | --- | --- | --- |
| Spotify wrapper | `spotify/` | A launcher icon that opens the real Spotify app, for launchers that hide it | [spotify-proxy.md](docs/spotify-proxy.md) |
| Reminders | `reminders/` | Say "call mom tomorrow at 5", and it rings at that time | [reminders.md](docs/reminders.md) |
| Maps (**go!**) | `maps/` | Turn-by-turn driving with spoken directions over Bluetooth, business search, live traffic, saved offline trips, and the next turn on the outside screen | [maps.md](docs/maps.md) |
| Bridge | `bridge/` | Calls from the flip phone show your iPhone's number, through a Twilio callback | [bridge.md](docs/bridge.md) |

This was built and tested on one rooted T408DL running Android 11 (240×320 screen, 32-bit `armeabi-v7a`, about 900 MB of RAM). Other TCL Flip models with similar names can run different software.

---

## Walkthrough

Follow these in order. Steps 1–4 are needed for everything; after that, set up only the apps you want.

### 0. What you need

- **The phone:** a TCL Flip 2 T408DL, **rooted with Magisk**. Root is only needed for a few conveniences: setting app preferences over adb, and Bridge setup. Rooting isn't covered here; the [jtechforums](https://jtechforums.org) TCL Flip community has guides.
- **The Dumb Down launcher** (Offline Inc.), installed per its own instructions. It provides the home screen, the T9 keyboard, **Smart Txt** (iMessage on the flip phone), and the **on-device voice recognizer** that Reminders and Maps use for speech input.
- **A Mac** (the build scripts assume macOS paths; see step 2 to override them), and a USB **data** cable. Some cables only charge.
- **For Bridge only:** an iPhone number and a Twilio account with a payment method.

Call forwarding from your iPhone and Smart Txt (iMessage) setup are handled by the company the phone comes from, so they aren't covered here.

### 1. Turn on USB debugging on the phone

1. Open **Settings → About phone**, then press **Build number** seven times until it says you're a developer.
2. Go back to **Settings → System → Developer options** (on some builds it's directly under **Settings**), and turn on **USB debugging**.
3. Plug the phone into the Mac. Open the flip; when **Allow USB debugging?** appears, tick **Always allow from this computer** and choose **OK**.

### 2. Set up the Mac

```sh
# adb and fastboot
brew install android-platform-tools

# JDK 21 for the Gradle builds (Spotify wrapper, Maps). AGP 8.6 can't run on JDK 25.
brew install openjdk@21

# only for running Bridge's Twilio Function tests
brew install node
```

Install **[Android Studio](https://developer.android.com/studio)**, open it once, and use **Settings → Languages & Frameworks → Android SDK** to install:

- **SDK Platforms:** Android API 35 (for Gradle builds) and Android API 37 (`android-37.0`, used by the no-Gradle builds)
- **SDK Tools:** Android SDK Build-Tools **36.0.0** and Android SDK Platform-Tools

Reminders and Bridge build without Gradle, and they use Android Studio's bundled JDK. If your SDK or JDK lives somewhere other than the macOS defaults, set `ANDROID_HOME` and `JDK` before running their `build.sh`.

### 3. Check the adb connection

```sh
adb devices -l                # the phone should show as "device", not "unauthorized"
adb shell getprop ro.product.model   # T408DL
adb shell su -c id            # uid=0(root) means root works; approve the Magisk prompt on the phone the first time
```

If more than one device is listed, choose one for every later command with `export ANDROID_SERIAL=<serial from adb devices>`.

Handy commands while setting up:

```sh
adb install -r some.apk                         # install or update an app
adb shell pm grant <package> <permission>       # grant a permission the keypad UI makes awkward to accept
adb shell appops set <package> SYSTEM_ALERT_WINDOW allow   # "display over other apps"
adb exec-out screencap -p > screen.png          # screenshot (open the flip first; closed gives a black image)
adb shell am start -a android.settings.MANAGE_APPLICATIONS_SETTINGS   # app list in Settings
adb logcat -b crash                             # why an app crashed
```

### 4. Get this repo

```sh
git clone https://github.com/cartercoughlin/dumbphone.git
cd dumbphone
echo "sdk.dir=$HOME/Library/Android/sdk" > local.properties    # git-ignored; Gradle reads it
export JAVA_HOME=/opt/homebrew/opt/openjdk@21/libexec/openjdk.jdk/Contents/Home   # for ./gradlew
```

### 5. Install Aurora Store (app store)

The phone has no Play Store. [Aurora Store](https://f-droid.org/packages/com.aurora.store/) installs Play Store apps anonymously, without a Google account.

1. Download the Aurora Store APK on the Mac from [F-Droid](https://f-droid.org/packages/com.aurora.store/) or the project's [GitLab releases](https://gitlab.com/AuroraOSS/AuroraStore/-/releases). Version 4.8.4 is the one tested here.
2. Install it:

   ```sh
   adb install ~/Downloads/AuroraStore-4.8.4.apk
   ```

3. Open Aurora Store from the launcher's **all** list and choose **Anonymous** login. Aurora is designed for touch screens, so some screens take a lot of D-pad presses. A mouse-cursor Magisk module such as DumbMouse helps, and so does `adb shell input text "spotify"` for typing searches from the Mac.
4. Install apps such as **Spotify**. If an app can't show its permission prompt properly on the keypad, grant permissions over adb instead. For example, for a door-access app that needs location:

   ```sh
   adb shell pm grant com.openpath.mobile android.permission.ACCESS_FINE_LOCATION
   adb shell pm grant com.openpath.mobile android.permission.ACCESS_BACKGROUND_LOCATION
   ```

### 6. Spotify wrapper

Some launchers hide the real Spotify app. The wrapper is a separate tiny app, labelled **Spotify**, that just opens the real one. Install Spotify from Aurora first.

```sh
./gradlew :spotify:assembleDebug
adb install -r spotify/build/outputs/apk/debug/spotify-debug.apk
```

Details: [docs/spotify-proxy.md](docs/spotify-proxy.md).

### 7. Reminders

```sh
cd reminders
./build.sh install    # runs the time-parser tests, builds, installs, grants microphone permission
cd ..
```

Open **reminders** from the launcher's **all** list, **hold `*`**, say something like "call mom tomorrow at 5", and let go. Details: [docs/reminders.md](docs/reminders.md).

### 8. Maps (go!)

Maps works with no accounts, but two optional API keys make it much better. Get them first, because they're compiled into the app:

| Key | What it adds | Where to get it | Cost |
| --- | --- | --- | --- |
| **Google Places** | Search for local businesses that aren't in OpenStreetMap | [Google Cloud console](https://console.cloud.google.com): new project → enable billing → enable **Places API (New)** → **APIs & Services → Credentials → Create credentials → API key**. Restrict the key to Places API (New). | Personal use fits in Google's monthly free allowance; set a budget alert |
| **TomTom** | Live traffic in routes and arrival times | Sign up at [developer.tomtom.com](https://developer.tomtom.com); the dashboard shows your key | Free tier: 2,500 routes a day, no card |

Add them to `local.properties` (git-ignored), next to `sdk.dir`:

```
placesApiKey=AIza...
tomtom.key=...
```

Save both keys in your password manager too. Then build and install:

```sh
# one-time: a signing key, so later builds install over earlier ones
# (or restore a saved one; see Signing keys below)
keytool -genkeypair -keystore maps/debug.keystore -storepass android -keypass android \
  -alias maps -keyalg RSA -keysize 2048 -validity 10000 -dname "CN=Maps"

./gradlew :maps:testDebugUnitTest :maps:assembleRelease    # release is smaller and uses less RAM
adb install -r maps/build/outputs/apk/release/maps-release.apk
adb shell pm grant com.carter.maps android.permission.ACCESS_FINE_LOCATION
adb shell pm grant com.carter.maps android.permission.RECORD_AUDIO
adb shell appops set com.carter.maps SYSTEM_ALERT_WINDOW allow   # next turn on the outside screen
```

Then:

- **Install a better voice:** the sherpa-onnx Piper TTS engine, set as the default. The built-in Pico voice is hard to understand in a car. See [Voice](docs/maps.md#voice).
- **Set home and work:** open **go!**, search, and choose **set home** / **set work**. Do it on Wi-Fi so the map around them is saved for offline use.

Everything else, including saved trips, offline map areas, the turn buzz and the key controls, is in [docs/maps.md](docs/maps.md).

### 9. Bridge (calls that show your iPhone number)

This one has the most setup: a Twilio account, a verified caller ID, a small Twilio Function, and then the app. Follow **[docs/bridge.md](docs/bridge.md)** step by step. In short:

1. Create a Twilio account and add a payment method.
2. Verify your iPhone number as a caller ID.
3. Create a Twilio Function from `bridge/twilio/callback.js`, with three environment variables, and deploy it.
4. Run `cd bridge && ./build.sh install`, then give the app the Function URL and secret.

---

## Troubleshooting

| Symptom | Cause and fix |
| --- | --- |
| Calls go straight to voicemail after the flip phone restarts | The phone can show LTE bars but stay "out of service" after a reboot. Turn airplane mode on, then off. Check under **Settings → About phone → Status**. |
| Texts to your iPhone number stop arriving on the flip | iOS restarts a locked iPhone after about 72 hours of not being unlocked. Until it's unlocked again, it can't relay. **Unlock the iPhone at least every 3 days.** |
| `adb devices` shows `unauthorized` | Open the flip and accept the USB debugging prompt. If no prompt appears, run `adb kill-server`, then unplug and replug the cable. |
| Smart Txt won't sign in, or something else in the launcher breaks | The vendor may already have a fix that your phone hasn't been offered. See [Diagnosing and updating the Dumb Down launcher](docs/vendor-updates.md). |
| Screenshots are black | The flip is closed or the screen is off. Open it. |
| `INSTALL_FAILED_UPDATE_INCOMPATIBLE` | The app was signed with a different key (for example, a fresh `debug.keystore`). Restore the saved key (see [Signing keys](#signing-keys)) and rebuild. Otherwise, run `adb uninstall <package>` and install again, which deletes the app's data. |
| A grey soft-key strip covers the bottom of an app | TCL firmware adds `android:id/decor_menu_bar` to every window. The apps here hide it; other apps can't be fixed this way. |
| A new app isn't on the home grid | The Dumb Down home grid can't be edited through its prefs file. Open new apps from the **all** list. |

## Repository layout

```
spotify/     Spotify launcher wrapper (Gradle)
reminders/   voice reminders (no Gradle: build.sh)
maps/        navigation (Gradle, MapLibre)
bridge/      iPhone-caller-ID calling (no Gradle: build.sh) + twilio/ Function and tests
scripts/     save-to-bitwarden.sh: back up signing keys
docs/        one page per app, plus vendor-updates.md (launcher fixes and versions)
```

Signing keys (`*.keystore`), `local.properties`, and build output are git-ignored. Never commit credentials, phone numbers, or Twilio secrets.

### Signing keys

Each app's `debug.keystore` must stay the same across builds. With a different key, you have to uninstall the app before a new build installs, and that deletes its data (saved reminders, map areas, Bridge settings). Reminders and Bridge create their key on the first build; Maps needs the `keytool` step in [step 8](#8-maps).

**Save each key somewhere safe after your first build**, such as a password manager. Store and key passwords are `android`, and the key alias is the app's folder name.

Example with Bitwarden: [`scripts/save-to-bitwarden.sh`](scripts/save-to-bitwarden.sh) saves each key as a secure note. A note holds the file as base64 text plus a checksum, and it doesn't need Bitwarden Premium. Install the CLI, then run the script from the repo root in a normal Terminal window, because it asks for your Bitwarden login:

```sh
brew install bitwarden-cli
scripts/save-to-bitwarden.sh \
  "Dumbphone signing key: Maps"      maps/debug.keystore      "alias maps, passwords android" \
  -- "Dumbphone signing key: Bridge"    bridge/debug.keystore    "alias bridge, passwords android" \
  -- "Dumbphone signing key: Reminders" reminders/debug.keystore "alias reminders, passwords android"
```

It skips notes that already exist and locks the vault when it's done.

To restore a key on a new Mac, open its note, copy only the base64 block, and then run this (Maps shown):

```sh
pbpaste | base64 -d > maps/debug.keystore && shasum -a 256 maps/debug.keystore   # compare with the SHA-256 in the note
```

Do this **before** the first build on a new machine, or the build scripts create a new, different key.
