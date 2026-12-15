# Spotify wrapper

The app in `spotify/` appears in the launcher as **Spotify**, with the package ID `com.carter.spotifyproxy`. When you open it, it starts `com.spotify.music.MainActivity` in the real Spotify app and closes itself. If Spotify can't be launched, for example because it isn't installed, it shows a short error message.

The wrapper doesn't include, modify, or re-sign Spotify, so Spotify still updates normally from Aurora Store.

## Why

Some launchers filter the real Spotify package out of their app list. The wrapper has a different package ID, so it shows up. It won't help if a launcher filters by app label, or if the Spotify account's plan blocks the app.

## Build and install

Install Spotify from Aurora Store first. From the repo root, with `JAVA_HOME` pointing at JDK 21 and `local.properties` in place (see the [README](../README.md#4-get-this-repo)):

```sh
./gradlew :spotify:assembleDebug
adb install -r spotify/build/outputs/apk/debug/spotify-debug.apk
```

It needs Android SDK Platform 35 and Android Gradle Plugin 8.6.1. Gradle downloads AGP from Google's Maven repository.
