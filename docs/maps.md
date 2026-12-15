# Maps (go!)

The app in `maps/` (package `com.carter.maps`, shown in the launcher as **go!**) is turn-by-turn driving navigation for the flip phone, built on OpenStreetMap. It uses a soft, uncluttered map style; while driving, a car marker follows the road with the map turned to your heading, and spoken directions play over the car's Bluetooth audio.

## Using it

| Screen | Left soft key | OK | Right soft key | Other keys |
| --- | --- | --- | --- | --- |
| Map | search (type) | recentre on you | search (speak) | **hold `*`** to search by voice; tap `*` or `1` zooms out, `#`/`3` zoom in; D-pad pans |
| Search | back | choose result | speak (hold to talk) | type with T9; hold `*` in the text field for the keyboard's voice typing |
| Route preview | back | **go** | save / unsave trip | `0` runs a demo (simulated drive); D-pad pans, zoom keys |
| Driving | mute / unmute | overview ↔ follow | end | `0` turns the turn buzz on/off; Back leaves navigation running in the background |

### Saved trips

Press **save** on a route preview to keep that trip. It shows under **saved trips** in search (★, with drive time and distance). Opening it later uses the stored route and its saved map, so it works with no signal; **unsave** on its preview removes the trip and its map.

- The route starts where you were when you saved it. Starting somewhere else makes navigation reroute once, which needs data.
- On Wi-Fi the map along the route downloads right away. Saved on cellular, the trip is kept and its map downloads the next time the app opens on Wi-Fi.
- Saved trips and their maps are never removed automatically (unlike the last-3 previewed routes).
- Tested 2026-11-23: saved a 4.9 mi trip to Freedom Park on Wi-Fi, turned Wi-Fi and data off, restarted the app, opened the trip from search and started navigation. Route, map and turn directions all worked.

### Turn buzz

At each turn, with the "turn right now" voice prompt, the phone vibrates: **two short buzzes for right, one long for left**, nothing for keep-straight or slight bends. It's on by default. Press `0` while driving to turn it off or back on; the setting is kept for later drives, and the card shows "turn buzz off" while it's off. Timing is tested in `NavEngineTest.turnBuzzFiresOnceAtEachTurnWithItsFinalPrompt`.

### Outside screen

While navigating, the small outside screen (128 × 128 px) shows the next turn on black, following Apple Maps' glance screens (rules and thresholds in `nav/Glance.java`, tested in `GlanceTest`):

- **Arrow, distance, street** for the next turn.
- **"then ↰ Main St"** under it when the turn after comes within 1,000 ft, so back-to-back turns don't surprise you.
- **Arrival time** ("arrive 11:42 am") in place of the street when the next turn is more than 2 mi away.
- **Countdown bar** along the bottom that fills over the last 1,000 ft before a turn.
- **Arrival time**, small in the top-right ("12:08p"), whenever the second line shows a street instead.
- Text is sized in dp, not sp, so the phone's 130% font setting can't push it off the 128 px screen. The distance takes the largest size that fits beside the arrow; long street names glide back and forth.

Opening the flip mid-drive brings the driving screen back instead of the home screen.

It covers the Dumb Down launcher's clock until you arrive or end the drive, and stays lit the whole drive instead of dimming after a few seconds. Tested 2026-11-23 on a demo drive with the flip closed: the screen stayed on for the 15 s checked and updated every second.

It needs "display over other apps", which the phone can't grant from its own settings screen. After a fresh install, run:

```
adb shell appops set com.carter.maps SYSTEM_ALERT_WINDOW allow
```

Without it, navigation still works and the outside screen just keeps showing the clock (`adb logcat -s MapsCover` says why).

Guidance keeps running with the flip closed: it runs in a foreground service with its own notification. When you arrive it says so and returns to the map.

## Services

Everything works with no API keys. Two optional keys add business search (Google Places) and live traffic (TomTom); see [API keys](#api-keys).

| What | Service |
| --- | --- |
| Map tiles | [OpenFreeMap](https://openfreemap.org) vector tiles (OpenMapTiles schema) |
| Directions | FOSSGIS [Valhalla](https://valhalla1.openstreetmap.de) (`costing=auto`, miles, spoken-style instructions) |
| Traffic (optional) | [TomTom Routing API](https://developer.tomtom.com/routing-api/documentation) with `traffic=true` picks the path and arrival time; Valhalla `trace_route` (map matching) turns that path into the spoken turns |
| Search: street addresses | [US Census geocoder](https://geocoding.geo.census.gov) (free, no key), with your state appended from a Photon reverse lookup |
| Search: businesses and places | [Google Places API (New) Text Search](https://developers.google.com/maps/documentation/places/web-service/text-search) when a key is built in; otherwise komoot [Photon](https://photon.komoot.io), biased to your location. Photon is also the fallback if Google fails. |
| Voice input | the phone's on-device recognizer (`com.offlineinc.voicetotext`) |
| Voice output | Android TextToSpeech (the Piper voice, see [Voice](#voice)) on the navigation-guidance audio stream, so it plays over Bluetooth and briefly ducks music |

Photon, Valhalla and OpenFreeMap are community-run public servers. Usage here is light: one route request per trip and per reroute, and searches only after you pause typing.

## Home, work and recent places

The search screen opens with **home** and **work** at the top, so either one is a single press away. Saying "home", "take me home" or "go to work" when searching by voice goes straight there. Typed searches never jump, so typing "home depot" isn't cut off.

- **Setting them:** choose **set home** (or **set work**), search for the address, and select it. That saves it instead of starting a trip. To change one later, use **change home** or **change work** at the bottom of the search screen.
- **Recent:** the last 5 places you *started driving to*. Simulated demo drives and places you only looked at don't count. Home and work don't take up recent slots.
- Everything is stored in the `places` SharedPreferences: keys `home`, `work` and `recents`, each as JSON `{n, d, a, o}` (name, detail, lat, lon).

## Search

**Voice:** press **speak** (or hold `*` on the map) and say a place. The recording ends when you press **speak**, OK or `*` again, when you let go of a held key, or after 7 seconds at most. Then the phone transcribes it, which takes about 2–3 seconds, and the search runs.

Why the app ends the recording itself: the phone's recognizer (`com.offlineinc.voicetotext`, on-device Whisper) doesn't detect the end of speech. Tested 2026-11-23, a tapped **speak** recorded for 17 s with "Starbucks" said aloud and never returned anything. TT9's hold-`*` works only because it stops the recording on release. Fed only silence, the recognizer also crashed after about 22 s without telling the app, so search gives up after 30 s with "voice didn't answer". Whisper ends its text with punctuation ("Starbox."), which is stripped before searching.

Why three services: OpenStreetMap (Photon) is free but has gaps that matter here. Checked on 2026-11-23 near Charlotte:

- **House numbers:** for a real residential address, Photon returned only the street. The Census geocoder matched the house. A query that starts with a house number goes to Census first.
- **Small businesses:** "Auto Shop of the Carolinas" and "Franks Beer Shop" aren't in OpenStreetMap at all. Chains (Starbucks, Target, CVS) are. Google Places covers the gap.
- **Spoken numbers:** the recognizer writes "four thousand five hundred eight oak drive". `net/SpokenQuery` turns the leading house number into digits, and handles "forty five oh eight" and "four five oh eight" too. It's unit-tested in `SpokenQueryTest`.
- **Duplicates:** when Census matches a house, Google isn't asked. Google returned the same street address again, so every address used to show twice, and skipping it also saves a Places call.
- **503s:** Photon sometimes answers "Service Temporarily Unavailable" after a burst of queries. It is retried once.

## API keys

Both keys go in the repo-root `local.properties`, which git ignores, and are compiled into the APK. Rebuild and reinstall after adding or changing one. Save them in your password manager along with the [signing keys](../README.md#signing-keys).

```
sdk.dir=/Users/you/Library/Android/sdk
placesApiKey=AIza...
tomtom.key=...
```

### Google Places key (business search)

1. In [Google Cloud console](https://console.cloud.google.com), create a project, enable billing, and enable **Places API (New)**.
2. Create an API key and restrict it to **Places API (New)**. The key is compiled into the APK, so restrict it.
3. Add it to `local.properties` as `placesApiKey=AIza...`.
4. Rebuild and install. Each search asks only for name, address and location (`X-Goog-FieldMask`), which keeps calls in the Text Search Pro tier. Personal use should stay inside Google's monthly free allowance; set a budget alert in Cloud billing to be sure.

Without a key, search still works using Census and Photon only.

### TomTom key (live traffic)

1. Sign up at [developer.tomtom.com](https://developer.tomtom.com). The dashboard creates an API key for you. The free tier allows 2,500 routing requests a day, and no card is needed.
2. Add it to `local.properties` as `tomtom.key=...`.
3. Rebuild and install.

With a key, the route preview shows `+N min traffic` when traffic adds a minute or more. Without one, the app routes with Valhalla alone. A TomTom route response is a few tens of KB (gzip), sent once per trip and once per reroute.

## Data use

Map tiles are nearly all the data used: a route request is about 5 KB and a search about 2 KB. To keep cellular use down:

- MapLibre's speculative prefetch of extra zoom levels is off.
- While driving tilted, tiles toward the horizon use coarser detail (`setTileLod*`).
- When the map opens on Wi-Fi, any map save that was cut short (you left the app, or the phone closed it) carries on where it stopped.
- **On Wi-Fi**, the app quietly saves the map for about 25 km around you (up to 4 areas) and along any route you preview (last 3 routes). Driving in those areas then reads tiles from storage.
- Viewed tiles are kept in a 200 MB cache.
- Setting **home** or **work** on Wi-Fi also saves the map around it, so regular trips mostly read the map from storage.

Offline saving uses OpenFreeMap's hosted `liberty` style URL rather than the bundled `asset://style.json`. MapLibre can't download an offline region from an `asset://` style ("Unable to parse resourceUrl asset://style.json"), so before 2026-11-23 no area or route was ever saved. Both styles read the same `https://tiles.openfreemap.org/planet` tiles. Saved tiles are tied to OpenFreeMap's current planet build (for example `planet/20261115_080022_pt/...`). After OpenFreeMap publishes a new build and the app fetches it online, the old saved tiles stop being used until they are saved again.

### Saving the whole Charlotte metro

The automatic areas are only 50 km across. To save a larger box by hand (on Wi-Fi), force-stop the app and start it with a `save_box` of `west,south,east,north`:

```
adb shell am force-stop com.carter.maps
adb shell am start -n com.carter.maps/.MapActivity --es save_box "-81.25,34.85,-80.45,35.60"
adb logcat -s MapsOffline   # "box saved: N tiles, X KB" when done
```

That box runs from Gastonia to Concord/Monroe and from Rock Hill to Mooresville, about 73 × 83 km. Saved 2026-11-23 over office Wi-Fi in under a minute: 2,127 tiles, 63 MB. A saved box is never removed by the automatic area/route saving. Running the same command again resumes an unfinished download instead of starting over. Keep the app open until it finishes. MapLibre caps one saved region at 6,000 tiles, so a much larger box logs `tile limit` and stops.

Tip: preview a trip on Wi-Fi before leaving, and most of that drive needs no map data.

## Voice

The phone's built-in SVOX Pico voice is hard to understand in a car. Directions use the **Piper neural voice** (`en_US-lessac-medium`) through the offline sherpa-onnx TTS engine. Install it once:

1. Download the `armeabi-v7a` English `lessac-medium` engine APK from the [sherpa-onnx APK repo](https://huggingface.co/csukuangfj/sherpa-onnx-apk/tree/main/tts-engine-new).
2. Install it and make it the default engine:

   ```sh
   adb install -r ~/Downloads/<the-engine-apk-you-downloaded>.apk
   adb shell settings put secure tts_default_synth com.k2fsa.sherpa.onnx.tts.engine
   ```

Without it, the app uses whatever TTS engine is the default.

On this phone the Piper voice takes about twice real time to synthesize (4.7 s for a 2.5 s phrase), so speaking live would announce turns late. `Clips` therefore renders each phrase to a WAV ahead of time. The 12 distance prefixes ("In half a mile"), "Rerouting." and "You have arrived." are rendered when the app opens and kept. Each route's instructions (`NavEngine.phrases`) are rendered in driving order as soon as the preview appears, and again after a reroute. `Speaker` plays an early warning as the prefix clip followed by the instruction clip. Any phrase that isn't rendered yet is spoken live. Clips are rendered one at a time, because Android's TTS queue is shared with live speech. About 400 clips are kept in `files/voice/`.

## Code layout

- `nav/` (plain Java, unit-tested on the computer): `Route` (Valhalla JSON + polyline6 decode), `NavEngine` (snaps GPS to the route; next turn, distance and ETA; what to say and when; off-route detection; arrival), `Speech` (distance wording, Valhalla text cleanup), `Geo`.
- `NavService`: foreground service. GPS (or the simulated drive) → `NavEngine` → `Speaker` + UI. Reroutes after 5 s more than 50 m off route, at most every 10 s.
- `MapActivity`: MapLibre map, browse / preview / drive modes, car marker (`LocationComponent` in GPS render mode, which animates smoothly between fixes), route line, turn banner (`TurnArrowView`).
- `CoverScreen`: next turn on the outside screen (an overlay window on display 1, opened by `NavService`).
- `net/Router`: with a TomTom key, TomTom path → Valhalla `trace_route` → maneuver times scaled to TomTom's traffic-aware total (`Route.withTraffic`); falls back to plain Valhalla `/route` with no key or if either call fails. `net/GooglePlaces`, `net/Census`, `net/Photon`, `net/SpokenQuery`: search.
- `Clips`, `Speaker`: pre-rendered voice prompts (see [Voice](#voice)).
- `Trip`: saved trips (destination + raw Valhalla route JSON) in SharedPreferences.
- `SearchActivity`, `Place` (recents), `Offline` (Wi-Fi area/route saving), `Look` (styling; hides TCL's injected grey soft-key strip).
- `tools/make_style.py` generates `src/main/assets/style.json`; edit colours there.

Prompt timing: an early warning ("In half a mile, turn right onto Bay Street") at about 400 m in town, 650 m above 25 mph, and 1 mile at highway speed; the turn itself about 7 seconds before (at least 60 m); and a "Continue for…" line after turns that are followed by a long stretch.

## Known pitfalls

- **Holding a key repeats it.** Android sends repeated key-down events while a key is held. An early build opened a new voice search for every repeat of the held *speak* key, and each one grabbed the mic, so it flickered in and out. Soft-key repeats are now ignored.
- **This phone doesn't pass `*` repeats to apps.** An injected long-press of `*` arrived as just down + up. So tap-vs-hold on the map is decided with a 400 ms timer, not by waiting for a repeat.

## Building

This module uses Gradle (MapLibre comes from Maven Central). AGP 8.6 needs JDK 17–21, not Android Studio's bundled JDK 25:

```sh
brew install openjdk@21
export JAVA_HOME=/opt/homebrew/opt/openjdk@21/libexec/openjdk.jdk/Contents/Home
printf 'sdk.dir=%s\n' "$HOME/Library/Android/sdk" > local.properties   # once; add the API keys here too
# once: the app's signing key (or restore your saved one; see Signing keys in the README)
keytool -genkeypair -keystore maps/debug.keystore -storepass android -keypass android \
  -alias maps -keyalg RSA -keysize 2048 -validity 10000 -dname "CN=Maps"
./gradlew :maps:testDebugUnitTest    # navigation, traffic and spoken-address tests (includes a simulated drive)
./gradlew :maps:assembleRelease      # install this one: minified with R8
adb install -r maps/build/outputs/apk/release/maps-release.apk
adb shell pm grant com.carter.maps android.permission.ACCESS_FINE_LOCATION
adb shell pm grant com.carter.maps android.permission.RECORD_AUDIO
adb shell appops set com.carter.maps SYSTEM_ALERT_WINDOW allow   # outside screen
```

Both debug and release builds are signed with `maps/debug.keystore` (git-ignored). If that file is lost, the next build can't update the installed app; you have to uninstall first, which deletes recents, saved trips and saved map areas. Back it up (see [Signing keys](../README.md#signing-keys)).

**Install the release build on the phone.** R8 strips unused code: the APK goes from 12 to 9 MB, and memory with the map open (`adb shell dumpsys meminfo com.carter.maps`, measured 2026-11-23) drops from 80 to 63 MB total PSS. That's 21 MB of code instead of 34, and a 2.7 MB Java heap instead of 8.7. The phone has about 900 MB of RAM. The release build is signed with the same key, so it installs over a debug build.

The APK ships only `armeabi-v7a` native code (the T408DL is 32-bit), about 12 MB.
