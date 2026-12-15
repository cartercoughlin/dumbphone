# Bridge

The app in `bridge/` (package `com.carter.bridge`) places calls from the flip phone that show your **iPhone's number** as caller ID. It uses a Twilio callback, so you don't need a Twilio phone number and the flip phone never has to pause-dial.

```
1. pick "mom" ──HTTPS──▶ Twilio Function ──calls.create──▶ rings the flip phone (from: iPhone number)
2. you answer; Twilio checks it's you and not voicemail
3. Function ──<Dial callerId=iPhone>──▶ mom's phone shows your iPhone number
```

Twilio's answering machine detection (AMD) protects against voicemail. If the flip phone is off or you miss the call, your voicemail answers. AMD recognises the greeting and hangs up, so the person is never dialed. When you answer, say "hi" or just wait: about 2 seconds of silence also counts as you. AMD adds about 0.75¢ a call.

## One-time setup

1. **Twilio account.** Sign up, add a payment method (trial accounts can only call verified numbers), and add your iPhone number under **Phone Numbers → Verified Caller IDs**. Twilio calls the iPhone with a code. You don't need to buy a number.
2. **Function.** Go to **Functions and Assets → Services → Create service**. Add a function at `/callback`, paste in [`bridge/twilio/callback.js`](../bridge/twilio/callback.js), and set it to **Public**, because the app calls it directly and the secret is the lock. Under **Environment Variables**, add:
   - `DUMBPHONE_NUMBER`: the flip phone's number, as `+1XXXXXXXXXX`
   - `IPHONE_NUMBER`: the verified iPhone number, as `+1XXXXXXXXXX`
   - `BRIDGE_SECRET`: a random string of 16 or more characters, for example from `openssl rand -hex 16`

   Leave **Add my Twilio Credentials (ACCOUNT_SID) and (AUTH_TOKEN) to ENV** checked; the function uses them for `calls.create`. Then **Deploy all** and copy the function's URL, e.g. `https://bridge-1234.twil.io/callback`.
3. **Install.** Run `cd bridge && ./build.sh install`. This also grants the contacts permission.
4. **App setup.** Open **bridge** from the launcher's **all** list. Enter the function URL and the secret (T9 typing a 32-character secret is tedious, so see the tip below), then save.

Tip: to avoid typing the secret on the keypad, set it over adb after installing and opening the app once. This needs root, which this phone has through Magisk:

```sh
cat > /tmp/bridge.xml <<XML
<?xml version='1.0' encoding='utf-8' standalone='yes' ?>
<map><string name="url">https://bridge-1234.twil.io/callback</string><string name="secret">YOUR_SECRET</string></map>
XML
adb push /tmp/bridge.xml /sdcard/bridge.xml && rm /tmp/bridge.xml
adb shell su -c 'am force-stop com.carter.bridge; d=/data/data/com.carter.bridge; mkdir -p $d/shared_prefs; mv /sdcard/bridge.xml $d/shared_prefs/bridge.xml; chown -R $(stat -c %u:%g $d) $d/shared_prefs; restorecon -R $d/shared_prefs'
```

## Using it

| Screen | Left soft key | OK / call key | Right soft key |
| --- | --- | --- | --- |
| Home | setup | call focused row or typed number | — |
| Calling | back | — | — |
| Setup | cancel | select | save |

Type a name with T9 to filter contacts, or type a 10-digit number. Press down to move into the list. **Recent** shows your last 8 bridge calls. After you pick someone, the callback arrives within a few seconds. The app **answers it for you**, and after about 2 seconds of silence (answering machine detection) you hear it ringing them. While the call is up, a panel across the top of the call screen and on the outer screen shows **the person you're calling and their number** (for example `Mom` and `(865) 555-1234`), instead of your own contact.

How that works: for 60 seconds after a request, the app watches for a call from your iPhone number (PHONE_STATE receiver, `Callback.java`). When that call rings, it answers it and draws the panel as an overlay window on both displays (`Overlay.java`). Keys and the flip still go to the call screen underneath. The panel goes away when the call ends. Contacts are never changed. Your iPhone number comes back in the Function's reply (`from`) and is saved in the app's prefs as `iphone`. To answer callbacks yourself, set the boolean pref `autoAnswer` to false.

## Things to know

- **Cost:** both legs are outbound Twilio calls, roughly 1.4¢ a minute each. There's no monthly number fee.
- **Data:** starting a call needs mobile data or Wi-Fi. The call itself is a normal phone call.
- **Security:** anyone with the URL and the secret can make Twilio ring your flip phone and then dial out once you answer, so keep the secret private. The function refuses short codes, international numbers, and your own numbers. The answer callback only dials when the request comes from your own Twilio account (`AccountSid`).
- **Limits:** US and Canada numbers only (NANP). Calls are capped at 4 hours.
- **Emergency and short codes** (911, 988, 611 and so on): dial them from the normal phone app.

## Building and tests

Build the same way as [Reminders](reminders.md): no Gradle, with the Android SDK build-tools 36.0.0, `android-37.0`, and Android Studio's JDK. `./build.sh` runs the number tests first. To test the Function against stubs of the Twilio runtime:

```sh
node bridge/twilio/test.js
```
