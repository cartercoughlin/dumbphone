# Reminders

The app in `reminders/` (package `com.carter.reminders`) is a voice-first reminders app built for the flip phone's keypad and 240×320 screen. It follows the Dumb Down launcher's look: black background, bold lowercase text, a pale-yellow highlight on the focused row, and a soft-key bar.

## Using it

Open **reminders** from the launcher's **all** list.

| Screen | Left soft key | OK | Right soft key |
| --- | --- | --- | --- |
| List | type a reminder | open the focused row | speak a reminder (hold to talk) |
| Listening | cancel | done (stop and transcribe) | type instead (keeps what was heard) |
| New / edit | cancel | select | save |
| Ringing | snooze 10 min | select | done |

1. **Hold `*`**, say something like "call mom tomorrow at 5", and let go. Letting go ends the recording, the same as hold-`*` voice typing elsewhere on the phone. Holding the right soft key works the same way. After a quick tap of either key (or choosing **new reminder**), talk, then press OK (**done**) or `*`. Press **type** to switch to typing. Recording also stops on its own after 10 seconds. Transcribing takes about 2–3 seconds. On the new/edit screen, `*` goes to the T9 keyboard, so hold-`*` dictates into the text field.
2. On the confirm screen you can fix the text with T9. The **day**, **hour** and **minute** rows are a time selector: press ◀ ▶ to move by a day, an hour or 5 minutes. The line above them shows when the reminder rings and how far away that is.
3. Save. The list groups reminders under *today*, *tomorrow*, *this week* and *later*. Open one to edit or delete it.

When a reminder is due, the phone wakes and shows a full-screen ring screen. The sound plays through the alarm volume, and the phone vibrates every 10 seconds for a minute. Reminders are rescheduled after a reboot or an app update. Any that came due while the phone was off appear when it boots.

## How it works

- **Voice:** Android's `SpeechRecognizer`, which on this phone uses the Dumb Down on-device recognizer (`com.offlineinc.voicetotext`), the same one Smart Txt uses. No network is needed.
- **Understanding the time:** `Parser.java` is plain Java with no Android dependencies, so it is unit-tested on the computer. It handles phrases like "in 20 minutes", "in an hour", "tonight", "tomorrow morning", "friday at 9:30", "december 1st", "on the 3rd", "this weekend", "quarter past 6", and number words such as "five thirty". A bare "at 5" means 5 pm. If no time is heard, it uses the next hour and says so.
- **Alarms:** `AlarmManager.setAlarmClock` (exact, survives Doze), plus a high-importance notification with a full-screen intent that opens `RingActivity`.
- **Storage:** a JSON list in the app's SharedPreferences.
- **TCL quirk:** the firmware adds a grey soft-key strip (`android:id/decor_menu_bar`) to every window. `Ui.java` hides it and draws the app's own soft-key labels.

## Known pitfalls

- **The phone's recognizer never stops recording by itself.** `com.offlineinc.voicetotext` runs Whisper on the phone, and it has no end-of-speech detection. A tapped *speak* recorded until the screen closed and returned nothing; TT9's hold-`*` works only because it stops on release. The app ends the recording itself: on a second press, on release, or after 10 s. If the recognizer dies (fed only silence, it crashed after about 22 s), the app gives up after 30 s.
- **Whisper's text needs cleanup.** It wrote `>> Call Mom Tomorrow 5.`, with a speaker mark, no "at", and a trailing period. `Parser` strips `>>` and `[TAGS]`, and reads a bare number right after a day word ("tomorrow 5") as a time.
- **The ring screen crashed every due reminder** ("Reminders keeps stopping"), so tapping the notification did nothing. `Ui.screen` touched the window's insets before its decor view existed. It now creates the decor view first.

- **Holding a key repeats it.** Android sends repeated key-down events while a key is held. An early build acted on every repeat: holding *speak* went speak → type → save → speak in a loop, so the mic flickered and the app saved a pile of empty reminders. The key handlers in `MainActivity` and `RingActivity` now ignore repeats (`getRepeatCount() > 0`).

## Building

There is no Gradle; `build.sh` calls the Android SDK tools directly. You need the Android SDK (build-tools 36.0.0 and platform `android-37.0`) in `~/Library/Android/sdk`, and a JDK: Android Studio's bundled one, or `brew install openjdk@21`. Without Android Studio:

```sh
brew install openjdk@21 android-commandlinetools
JAVA_HOME=/opt/homebrew/opt/openjdk@21 sdkmanager --sdk_root=$HOME/Library/Android/sdk "build-tools;36.0.0" "platforms;android-37.0"
```

 The script runs the parser tests first.

```sh
cd reminders
./build.sh            # tests + Reminders.apk
./build.sh install    # also installs over adb and grants the microphone permission
```

If more than one adb device is listed, set `ANDROID_SERIAL` first. The signing key (`debug.keystore`) is created on the first build and is git-ignored. Installing a build signed with a different key requires uninstalling first, and that deletes saved reminders.

To run only the parser tests:

```sh
JDK="/Applications/Android Studio.app/Contents/jbr/Contents/Home"
"$JDK/bin/javac" -d /tmp/rt reminders/src/com/carter/reminders/Parser.java reminders/test/ParserTest.java
"$JDK/bin/java" -cp /tmp/rt ParserTest
```

The Dumb Down home grid isn't controlled by `grid_apps` in `launcher_prefs.xml`. Editing it had no effect, so the app lives in the **all** list.
