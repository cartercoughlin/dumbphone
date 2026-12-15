# Maps

The app in `maps/` (package `com.carter.maps`) is turn-by-turn driving navigation for the flip phone, built on OpenStreetMap. It uses a soft, uncluttered map style; while driving, a car marker follows the road with the map turned to your heading, and spoken directions play over the car's Bluetooth audio.

## Using it

| Screen | Left soft key | OK | Right soft key | Other keys |
| --- | --- | --- | --- | --- |
| Map | search (type) | recentre on you | search (speak) | D-pad pans; `*`/`1` zoom out, `#`/`3` zoom in |
| Search | back | choose result | speak | type with T9 |
| Route preview | back | **go** | demo (simulated drive) | D-pad pans, zoom keys |
| Driving | mute / unmute | overview ↔ follow | end | Back leaves navigation running in the background |

Guidance keeps running with the flip closed: it runs in a foreground service with its own notification. When you arrive it says so and returns to the map.

## Services (free; only the optional traffic needs a key)

| What | Service |
| --- | --- |
| Map tiles | [OpenFreeMap](https://openfreemap.org) vector tiles (OpenMapTiles schema) |
| Directions | FOSSGIS [Valhalla](https://valhalla1.openstreetmap.de) (`costing=auto`, miles, spoken-style instructions) |
| Traffic (optional) | [TomTom Routing API](https://developer.tomtom.com/routing-api/documentation) with `traffic=true` picks the path and arrival time; Valhalla `trace_route` (map matching) turns that path into the spoken turns |
| Search | komoot [Photon](https://photon.komoot.io), biased to your location |
| Voice input | the phone's on-device recognizer (`com.offlineinc.voicetotext`) |
| Voice output | Android TextToSpeech on the navigation-guidance audio stream (plays over Bluetooth and briefly ducks music) |

These are community-run public servers. Usage here is light: one route request per trip and per reroute, and searches only after you pause typing.

## Data use

Map tiles are nearly all the data used: a route request is about 5 KB and a search about 2 KB. To keep cellular use down:

- MapLibre's speculative prefetch of extra zoom levels is off.
- While driving tilted, tiles toward the horizon use coarser detail (`setTileLod*`).
- **On Wi-Fi**, the app quietly saves the map for about 25 km around you (up to 4 areas) and along any route you preview (last 3 routes). Driving in those areas then reads tiles from storage.
- Viewed tiles are kept in a 200 MB cache.

Tip: preview a trip on Wi-Fi before leaving, and most of that drive needs no map data.

## Code layout

- `net/Router`: with a TomTom key, TomTom path → Valhalla `trace_route` → maneuver times scaled to TomTom's traffic-aware total (`Route.withTraffic`); falls back to plain Valhalla `/route` if there's no key or either call fails. Preview shows `+N min traffic` when the delay is a minute or more. Reroutes use the same path and send your heading.
- `nav/` (plain Java, unit-tested on the computer): `Route` (Valhalla JSON + polyline6 decode), `NavEngine` (snaps GPS to the route; next turn, distance and ETA; what to say and when; off-route detection; arrival), `Speech` (distance wording, Valhalla text cleanup), `Geo`.
- `NavService`: foreground service. GPS (or the simulated drive) → `NavEngine` → `Speaker` + UI. Reroutes after 5 s more than 50 m off route, at most every 10 s.
- `MapActivity`: MapLibre map, browse / preview / drive modes, car marker (`LocationComponent` in GPS render mode, which animates smoothly between fixes), route line, turn banner (`TurnArrowView`).
- `SearchActivity`, `Place` (recents), `Offline` (Wi-Fi area/route saving), `Look` (styling; hides TCL's injected grey soft-key strip).
- `tools/make_style.py` generates `src/main/assets/style.json`; edit colours there.

Prompt timing: an early warning ("In half a mile, turn right onto Bay Street") at about 400 m in town, 650 m above 25 mph, and 1 mile at highway speed; the turn itself about 7 seconds before (at least 60 m); and a "Continue for…" line after turns that are followed by a long stretch.

## Building

This module uses Gradle (MapLibre comes from Maven Central). AGP 8.6 needs JDK 17–21, not Android Studio's bundled JDK 25:

```sh
brew install openjdk@21
# one-time signing key, so every build installs over the last one (git-ignored: back it up)
keytool -genkeypair -keystore maps/debug.keystore -storepass android -keypass android \
  -alias maps -keyalg RSA -keysize 2048 -validity 10000 -dname "CN=Maps"
export JAVA_HOME=/opt/homebrew/opt/openjdk@21/libexec/openjdk.jdk/Contents/Home
./gradlew :maps:testDebugUnitTest      # navigation tests (includes a simulated drive)
./gradlew :maps:assembleDebug
adb install -r maps/build/outputs/apk/debug/maps-debug.apk
adb shell pm grant com.carter.maps android.permission.ACCESS_FINE_LOCATION
adb shell pm grant com.carter.maps android.permission.RECORD_AUDIO
```

The APK ships only `armeabi-v7a` native code (the T408DL is 32-bit), about 12 MB.

## Traffic (TomTom)

1. Sign up at [developer.tomtom.com](https://developer.tomtom.com). The dashboard creates an API key for you. The free tier allows 2,500 routing requests a day, with no card needed.
2. Add `tomtom.key=YOUR_KEY` to `local.properties` in the repo root. That file is git-ignored.
3. Rebuild with `./gradlew :maps:assembleDebug` and install.

Without a key the app routes with Valhalla as before. A TomTom route response is a few tens of KB (gzip), sent once per trip and once per reroute.

## Voice

The phone's built-in SVOX Pico voice is hard to understand in a car. Directions use the **Piper neural voice** (`en_US-lessac-medium`) via the offline sherpa-onnx TTS engine (`com.k2fsa.sherpa.onnx.tts.engine`). It's installed from the armeabi-v7a APK in the [sherpa-onnx APK repo](https://huggingface.co/csukuangfj/sherpa-onnx-apk/tree/main/tts-engine-new) and set as the default engine with `adb shell settings put secure tts_default_synth com.k2fsa.sherpa.onnx.tts.engine`. Without it the app uses whatever engine is the default.

On this phone the voice takes about 2× real time to synthesize (4.7 s for a 2.5 s phrase), so speaking live would announce turns late. `Clips` therefore renders each phrase to a WAV ahead of time. The 12 distance prefixes ("In half a mile"), "Rerouting." and "You have arrived." are rendered when the app opens and kept. Each route's instructions (`NavEngine.phrases`) are rendered in driving order as soon as the preview appears, and again after a reroute. `Speaker` plays an early warning as the prefix clip followed by the instruction clip. Any phrase that isn't rendered yet is spoken live. Clips are rendered one at a time, because Android's TTS queue is shared with live speech. About 400 clips are kept in `files/voice/`.
