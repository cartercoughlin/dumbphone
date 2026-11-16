# Spotify launcher proxy

The Android app in `app/` appears as **Spotify** and uses package ID `com.carter.spotifyproxy`. Its launcher activity attempts to start `com.spotify.music.MainActivity` in the separately installed Spotify app, then closes. If the launch fails, it displays a short error message. It does not include, modify, or re-sign Spotify; Spotify remains separately updatable.

Build using Android Studio or Gradle with Android SDK Platform 35 and Android Gradle Plugin 8.6.1. The project requires access to Google's Maven repository, Maven Central, and the Gradle plugin portal. Install the generated APK over ADB on the phone; ensure Spotify itself is installed first.

```sh
adb devices -l
adb install -r path/to/spotify-proxy.apk
```

The proxy provides a different package ID for launchers that filter the real Spotify package. It may not help if the launcher filters by app label, plan entitlement, or target activity. The proxy does not provide Android Auto integration on its own.
