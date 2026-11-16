# Spotify Proxy

This small Android app appears as `Spotify` with package ID
`com.carter.spotifyproxy`. Opening it launches the separately installed
`com.spotify.music` app. It does not include, modify, or re-sign Spotify, so
Spotify remains independently updatable through Aurora.

Build with Android Studio or Gradle after installing Android SDK Platform 35.
The generated APK must be installed over ADB on the TCL Flip 2. If Dumb.co's
launcher filters by exact package ID, the new package should appear; if it
filters by app label, plan entitlement, or target activity, it may still hide it.
