# Diagnosing and updating the Dumb Down launcher

The launcher, including Smart Txt, is made by Offline Inc. and developed in public at [github.com/Offline-DC](https://github.com/Offline-DC). When something in it breaks, the vendor may already have an issue, a fix or a newer release there. Releases roll out to a few percent of phones first, so a fix can exist before the phone offers it.

Needs `gh` (`brew install gh`, then `gh auth login`), adb, and root for reading the logs.

## Where things are

| Repo | What's in it |
| --- | --- |
| [`dumb-down-launcher`](https://github.com/Offline-DC/dumb-down-launcher) | **Releases:** the launcher APKs. Smart Txt ships inside them |
| [`matrix-app`](https://github.com/Offline-DC/matrix-app) | Messaging code (Smart Txt, Signal, Google Messages), and the most useful **issues** |
| [`apple-private-apis`](https://github.com/Offline-DC/apple-private-apis) | Apple sign-in code used by Smart Txt |
| [`dumbtt9`](https://github.com/Offline-DC/dumbtt9) | T9 keyboard releases |
| [`voicetotextapp`](https://github.com/Offline-DC/voicetotextapp) | Voice recognizer releases |

## 1. Get the real error from the phone

The message on screen is often cut short. Smart Txt keeps its own logs:

```sh
F=/data/data/com.offlineinc.dumbdownlauncher/files
adb shell "su -c 'tail -20 $F/smarttxt-events.txt'"              # one line per event
adb shell "su -c 'tail -80 $F/smarttxt-logs/current.log'"        # full detail
adb shell dumpsys package com.offlineinc.dumbdownlauncher | grep -E 'versionName|versionCode'
```

These logs can contain phone numbers and email addresses. Remove them before posting a log anywhere.

In `smarttxt-events.txt`, `REGISTER_OK` is a successful sign-in, `REGISTER_FAIL` is a failed one with the reason, and `REGISTER_TERMINAL` means Apple ended the registration and you have to sign in again.

## 2. Search the vendor's repos

Search for a distinctive part of the error, such as an endpoint or error code:

```sh
gh search issues --owner Offline-DC "GsService2"
gh issue view 55 -R Offline-DC/matrix-app --comments
gh search commits --owner Offline-DC "CFNetwork"
```

Then look at what changed recently. A new fix may have a commit but no issue:

```sh
gh api 'repos/Offline-DC/matrix-app/commits?per_page=10' \
  -q '.[] | .commit.author.date + " " + .sha[0:7] + " " + (.commit.message | split("\n")[0])'
```

For Apple sign-in errors, search all of GitHub too. Other unofficial Apple clients, such as [xtool](https://github.com/xtool-org/xtool/issues), hit the same problems.

## 3. Compare versions

```sh
gh release list -R Offline-DC/dumb-down-launcher --limit 10
gh release view -R Offline-DC/dumb-down-launcher      # latest stable
```

The release notes give the `version_code`, the APK's `sha256` and the `rollout_percent`. Compare `version_code` with the phone's `versionCode`. Releases marked `beta` are a separate channel, with an APK named `dumb-down-launcher-beta.apk`.

The launcher's source isn't in its repo, only its releases, and the release notes don't list changes. Compare the release time with the time of the fix's commit, and check the APK itself if you can (see the example below).

## 4. Install it

Try **updates** in the launcher's **all** list first. If the phone isn't offered the version yet, install it over adb.

```sh
mkdir -p ~/dumbdown-apks && cd ~/dumbdown-apks

# keep a copy of the installed version
P=$(adb shell pm path com.offlineinc.dumbdownlauncher | cut -d: -f2 | tr -d '\r')
adb exec-out "su -c 'cat $P'" > installed.apk

# download, and compare the hash with sha256= in the release notes
gh release download v7.23.0 -R Offline-DC/dumb-down-launcher -p dumb-down-launcher.apk --clobber
shasum -a 256 dumb-down-launcher.apk

# install over the existing app; this keeps its data
adb install -r -i com.offlineinc.dumbdownlauncher dumb-down-launcher.apk
```

- **Don't uninstall the launcher to get past an error.** That erases its data, including Smart Txt messages and sign-in. If Android reports a signature mismatch, stop: the APK isn't signed with the same key as the installed app.
- `-i` keeps the launcher recorded as its own installer, as it is after a normal update.
- Android normally refuses to install an older version over a newer one, so going back to `installed.apk` may not be simple.

Afterwards, check that the home screen opens and look at `smarttxt-events.txt` again.

## Example: Smart Txt sign-in failure, 2026-12-27

- **Symptom:** Smart Txt signed itself out (`REGISTER_TERMINAL`, error 6005), then every sign-in failed on v7.18.1.
- **Log:** `login_email_pass … gsa.apple.com/grandslam/GsService2 … Connection reset by peer (os error 104)`. The connection was dropped, with no wrong-password error (those show codes such as `-20970` or `-22406`).
- **Ruled out:** the network. Ordinary requests to the same Apple server worked over the phone's cellular connection.
- **Found:** [matrix-app#55](https://github.com/Offline-DC/matrix-app/issues/55), a related sign-in problem, and then [commit b58b32e](https://github.com/Offline-DC/matrix-app/commit/b58b32e), "Update CFNetwork version", made that evening. Smart Txt had been giving Apple an old client version. v7.23.0 came out 25 minutes after the commit, at a 5% rollout.
- **Checked that the APK had the change:**

  ```sh
  unzip -p dumb-down-launcher.apk lib/armeabi-v7a/libsmarttxt_ffi.so | strings | grep -o 'CFNetwork/[0-9.]* Darwin/[0-9.]*'
  # CFNetwork/3896.200.41 Darwin/27.2.0   (not in v7.18.1)
  ```

- **Result:** sign-in worked on the first logged attempt after installing v7.23.0. Why Apple ended the registration in the first place is unknown.
