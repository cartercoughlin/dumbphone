# TCL Flip 2: device notes and Android Auto

These notes record work performed on November 16, 2026. They describe one
device, not a guarantee for every TCL Flip 2.

## Device and current status

- Model: T408DL (`Gflip6_TF`), Android 11, 32-bit `armeabi-v7a`.
- Root: Magisk 30.7; USB debugging and ADB work. Existing Magisk modules
  `DumbMouse` and `disable_favorite_contacts_key` were left in place.
- microG: `microg_no_sigspoof` Magisk module v1.23, with microG Services
  0.3.15.250932, microG Companion, and GSFProxy installed as system apps.
- Android Auto: `aa4mg` Magisk module 0.6.4 supplies system stub
  1.2.534620; Android Auto 17.2.662633 is installed as an update with
  `com.android.vending` recorded as its installer. XLauncher Unlocked is
  installed; its optional Xposed module is not enabled.
- The phone booted successfully after both modules were installed, before the
  Android Auto update. The update was then recognized; a subsequent reboot was
  not verified.
  A car connection, navigation, audio, and app permissions have **not** been
  verified. Launching Android Auto settings via XLauncher Classic returned to
  XLauncher; the reason is unresolved. Google Maps was not installed when last
  checked. A working APK installation alone does not establish car support.

Google device registration and Cloud Messaging were enabled in microG. Its
self-check showed the system signature and the installed microG Services
signature checks passing; device registration produced a check-in ID. Cloud
Messaging's switch was on, but a connected state was not independently verified.
microG and Android Auto were added to the device-idle whitelist and their
`RUN_ANY_IN_BACKGROUND` app-op was allowed. The microG module's Action script
was run; its Android 13 notification permission failed on Android 11, while the
other reported supported permissions were granted. Android Auto's requested
runtime permissions had not yet been granted during the last check.

## Earlier phone setup

On the Mac, Android platform tools were installed with Homebrew, the phone was
checked over ADB, and Aurora Store 4.8.4 was installed from a downloaded APK:

```sh
brew install android-platform-tools
adb devices
adb install /Users/cartercoughlin/Downloads/AuroraStore-4.8.4.apk
```

For another setup, replace the APK path with the location of the downloaded
file. Accept the USB debugging authorization prompt on the phone if needed.
The installed application settings screen can be opened with:

```sh
adb shell am start -W -a android.settings.MANAGE_APPLICATIONS_SETTINGS
```

For Avigilon Alta (`com.openpath.mobile`), the following location permissions
were granted over ADB:

```sh
adb shell pm grant com.openpath.mobile android.permission.ACCESS_COARSE_LOCATION
adb shell pm grant com.openpath.mobile android.permission.ACCESS_FINE_LOCATION
adb shell pm grant com.openpath.mobile android.permission.ACCESS_BACKGROUND_LOCATION
```

The app must be installed and request these permissions for the commands to
work. [PhoneTrack on F-Droid](https://f-droid.org/en/packages/com.gideontek.phonetrack/)
was also noted as a relevant app; its installation and configuration are not
documented here.

## Android Auto installation history

1. The phone was already rooted and ADB-authorized. The existing Google Play
   Services, Google Services Framework, and Play Store package names were absent.
2. Installed the [microG no-signature-spoofing Magisk module](https://github.com/IsHacker003/microg_no_sigspoof),
   systemless v1.23. Its bundled GmsCore identifies itself as
   0.3.15.250932 and contains ARMv7 libraries. It uses modified system APKs
   with copied signature blocks; these are not normally installable as user
   apps. This approach did not require installing LSPosed or FakeGApps.
3. The first reboot entered repeated Android system-server crashes. Logcat
   identified `com.google.android.gms` and the missing privileged-permission
   whitelist entry `android.permission.INTERACT_ACROSS_USERS`. ADB root was
   still available. Added the following entry **inside the GmsCore block** in
   `/data/adb/modules/microg_no_sigspoof/system/product/etc/permissions/privapp-permissions-microg.xml`:

   ```xml
   <deny-permission name="android.permission.INTERACT_ACROSS_USERS"/>
   ```

   After reboot, Android booted normally and microG's self-check showed the
   signature checks passing. This is a local compatibility change: updating or
   reinstalling the microG module may replace it and cause the crash to recur.
4. Ran the module's Action script, enabled device registration and Cloud
   Messaging in microG settings, and applied the background settings above.
5. Downloaded [aa4mg](https://github.com/sn-00-x/aa4mg), built its source
   archive as a Magisk module, and installed it. Installer defaults excluded the
   fake Maps, Speech Services, and Search stubs and included XLauncher Unlocked.
   After reboot, both the Android Auto stub and XLauncher packages appeared.
6. Installed the [Android Auto 17.2.662633 ARMv7 Android 10+ bundle](https://www.apkmirror.com/apk/google-inc/android-auto/android-auto-17-2-6626-release/android-auto-17-2-662633-release-2-android-apk-download/)
   using `adb install-multiple -r -i com.android.vending` with the base APK,
   ARMv7 split, English split, and xhdpi/xxhdpi/xxxhdpi splits. The base and
   ARM split verified with the same signing certificate; its SHA-256 fingerprint
   was `1ca8dcc0bed3cbd872d2cb791200c0292ca9975768a82d676b8b424fb65b5295`.
   The APK bundle was extracted on the Mac; APKMirror Installer was not needed.

The procedure was informed by this [community TCL Flip 2 guide](https://jtechforums.org/t/microg-and-android-auto-on-the-tcl-flip-2-go/8291)
and the [aa4mg upstream instructions](https://github.com/sn-00-x/aa4mg). Our
microG installation differs from the guide's LSPosed/FakeGApps approach, so
the guide's reported success does not prove this particular combination works.

## Next steps

1. Confirm the phone still boots and that both modules are present. The update
   and stub should both appear in the package details:

   ```sh
   adb devices -l
   adb shell getprop sys.boot_completed
   adb shell dumpsys package com.google.android.projection.gearhead | grep -E 'versionName|installerPackageName'
   adb shell su -c 'ls /data/adb/modules'
   ```

   A module directory can exist even when disabled or marked for removal; also
   check for `disable` and `remove` marker files in each module directory, or
   inspect its state in Magisk.

2. Connect to a compatible car using a USB **data** cable and follow setup
   prompts. Grant the permissions needed for the features the user wants.
   Record the exact error if the car does not connect. Investigate the settings
   screen returning to XLauncher, and verify microG Cloud Messaging status.
3. Determine whether real Maps, Speech Services, Search, or the optional
   XLauncher Xposed module are needed for the desired features. The community
   guide reports needing additional dependencies, but they have not been
   installed or tested here. Fake stubs do not provide real navigation or speech.

## Recovery and removal

**Do not disable or remove `aa4mg` while the Android Auto update is installed.**
Its maintainer warns that losing the privileged stub with the update still
present can prevent boot. First uninstall Android Auto's updates, verify only
the system stub remains, and only then remove the module and reboot. The phone's
app-info UI may not expose the usual menu; verify a suitable device-specific
removal method before attempting it. See [upstream removal instructions](https://github.com/sn-00-x/aa4mg#uninstall).

If Android fails during startup, keep USB connected and inspect `adb logcat -b
crash`. ADB access during startup is not guaranteed. If a newly installed
Magisk module must be disabled, target that module when possible. The community
guide's `magisk --remove-modules` emergency command removes **all** Magisk
modules, including the user's pre-existing modules; it is a last resort, not a
routine troubleshooting step. Do not factory-reset or modify boot partitions
without a suitable recovery plan and backup.

## Mac DNS observation

The Mac had an active route and could resolve names through direct DNS queries,
but normal hostname resolution failed in the session and `scutil --dns`
reported no configuration. HTTPS worked with a known address. Downloads from
GitHub succeeded with `curl --doh-url https://cloudflare-dns.com/dns-query
--resolve cloudflare-dns.com:443:1.1.1.1`, without changing system DNS settings.
This observation may be specific to that session; APKMirror rejected automated
access and the Android Auto bundle was downloaded manually in a browser.
