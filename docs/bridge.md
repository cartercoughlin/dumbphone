# Bridge

The app in `bridge/` (package `com.carter.bridge`) places calls from the flip phone that show your **iPhone's number** as the caller ID. It works through a Twilio callback, so you don't need to buy a Twilio phone number, and the flip phone doesn't have to pause-dial.

```
1. you pick "mom" ──HTTPS──▶ Twilio Function ──calls.create──▶ rings the flip phone (from: your iPhone number)
2. the app answers it; Twilio checks it's a person and not voicemail
3. Function ──<Dial callerId=iPhone>──▶ mom's phone shows your iPhone number
```

**Voicemail protection:** Twilio's answering machine detection (AMD) checks who answered. If the flip phone is off or the call goes to its voicemail, AMD recognises the greeting and hangs up, so the person is never dialed. When a person answers, saying "hi" or about 2 seconds of silence counts as you.

**Cost:** both legs are outbound Twilio calls, roughly 1.4¢ a minute each, plus about 0.75¢ a call for AMD. There's no monthly fee because no Twilio number is used.

---

## Part 1: Twilio setup

You'll collect three values along the way. Keep them in a note while you work:

| Value | Example | Where it comes from |
| --- | --- | --- |
| Flip phone number | `+15552001111` | Your flip phone's line, in E.164 format (`+1` and 10 digits) |
| iPhone number | `+15553002222` | The number people know you by |
| Secret | `9f2c…` (32 characters) | You generate it in step 4 |

### 1. Create the account and upgrade it

1. Sign up at [twilio.com/try-twilio](https://www.twilio.com/try-twilio) and verify your email address and phone.
2. **Upgrade the account** with the **Upgrade** button in the Console's trial banner (or from the billing page), and add a card. A trial account plays "this is a trial account" and waits for a key press before connecting, and that breaks the answering machine detection. A $20 top-up lasts a long time at these rates. Turning on auto-recharge is optional.

### 2. Verify your iPhone number as a caller ID

Twilio only lets you call *from* a number you own or have verified.

1. In the Console, go to **Phone Numbers → Manage → Verified Caller IDs** (use the search box at the top if it's not in the sidebar).
2. Choose **Add a new Caller ID**, enter the iPhone number, and choose **Call me** as the method.
3. Twilio shows a 6-digit code on screen and calls the iPhone. Answer and type the code. **Turn off forwarding to the flip phone first if you've set it up**, or the verification call rings the flip phone instead. Alternatively, answer it there and enter the code on the flip phone's keypad.

You do **not** need to buy a phone number.

### 3. Check voice geo permissions

Go to **Voice → Settings → Geo permissions** and make sure **United States & Canada** is enabled for calls (it usually is by default). Bridge refuses international numbers anyway.

### 4. Generate the secret

On the Mac:

```sh
openssl rand -hex 16
```

This prints 32 characters. Anyone who has both the Function URL and this secret can make your flip phone place calls billed to you, so keep it private.

### 5. Create the Function

1. Go to **Functions and Assets → Services** (under **Develop → Functions and Assets**) and choose **Create Service**. Name it `bridge`. The name becomes part of the URL.
2. In the service editor, choose **Add + → Add Function** and set the path to `/callback`.
3. Delete the sample code, paste in the whole of [`bridge/twilio/callback.js`](../bridge/twilio/callback.js), and choose **Save**.
4. Next to `/callback`, change the visibility from **Protected** to **Public**. The app calls the Function directly, and the secret protects it. A Protected function rejects the app's requests because they aren't signed by Twilio.
5. Under **Settings & More → Environment Variables**, add:

   | Key | Value |
   | --- | --- |
   | `DUMBPHONE_NUMBER` | the flip phone number, e.g. `+15552001111` |
   | `IPHONE_NUMBER` | the verified iPhone number, e.g. `+15553002222` |
   | `BRIDGE_SECRET` | the secret from step 4 |

   Leave **Add my Twilio Credentials (ACCOUNT_SID) and (AUTH_TOKEN) to ENV** ticked. The Function uses them to place the call.
6. Choose **Deploy All** and wait for "Deployed" in the log pane at the bottom.
7. Next to `/callback`, choose **⋮ → Copy URL**. It looks like `https://bridge-1234.twil.io/callback`.

### 6. Check the Function

From the Mac, send a wrong secret. This is safe because nothing gets dialed:

```sh
curl -s -X POST https://bridge-1234.twil.io/callback -d secret=wrong -d to=5552344567
# {"ok":false,"error":"bad secret"}
```

| Reply | Meaning |
| --- | --- |
| `bad secret` | Working: the Function is deployed and Public |
| `not configured` | An environment variable is missing, or the secret is shorter than 16 characters. Fix it and **Deploy All** again |
| an HTML page or `401` | The Function is still Protected |

To watch real calls, turn on **Enable live logs** at the bottom of the Function editor. Each call also appears under **Monitor → Logs → Calls**, along with the AMD result.

Whenever you change the code or the variables, choose **Deploy All** again. Changes aren't live until you deploy.

---

## Part 2: The app

### 7. Build and install

```sh
cd bridge
./build.sh install
```

This runs the phone-number tests, builds `Bridge.apk`, installs it, and grants the permissions it needs: contacts, phone state, call log, answer calls, and display over other apps.

### 8. Enter the URL and secret

Typing a 32-character secret on a T9 keypad is tedious, so set both over adb. This needs root. **Open Bridge once first**, so its data folder exists, then run this with your own URL and secret:

```sh
URL=https://bridge-1234.twil.io/callback
SECRET=paste-your-secret-here
cat > /tmp/bridge.xml <<XML
<?xml version='1.0' encoding='utf-8' standalone='yes' ?>
<map><string name="url">$URL</string><string name="secret">$SECRET</string></map>
XML
adb push /tmp/bridge.xml /sdcard/bridge.xml && rm /tmp/bridge.xml
adb shell su -c 'am force-stop com.carter.bridge; d=/data/data/com.carter.bridge; mkdir -p $d/shared_prefs; mv /sdcard/bridge.xml $d/shared_prefs/bridge.xml; chown -R $(stat -c %u:%g $d) $d/shared_prefs; restorecon -R $d/shared_prefs'
```

Without root, open **bridge**, press the left soft key (**setup**), type the URL and secret, and save.

### 9. First call

Call someone who's expecting it. Open **bridge**, type part of a name with T9 (or a 10-digit number), press down to the contact, and press OK. Within a few seconds the flip phone receives a call from your iPhone number. Bridge answers it automatically, and then you hear the other phone ringing. If nothing happens, check the live logs from step 6.

---

## Using it

| Screen | Left soft key | OK / call key | Right soft key |
| --- | --- | --- | --- |
| Home | setup | call the focused row or typed number | — |
| Calling | back | — | — |
| Setup | cancel | select | save |

**Recent** shows your last 8 Bridge calls. While a call is up, a panel across the top of the call screen and on the outer screen shows **the person you're calling and their number**, instead of your own iPhone contact.

How auto-answer works: for 60 seconds after a request, the app watches for a call from your iPhone number (a `PHONE_STATE` receiver in `Callback.java`). When that call rings, it answers it and draws the panel as an overlay window on both displays (`Overlay.java`). Keys and the flip still go to the call screen underneath, and the panel disappears when the call ends. Your contacts are never changed. The app learns your iPhone number from the Function's reply (`from`) and saves it as the `iphone` pref. To answer callbacks yourself instead, set the boolean pref `autoAnswer` to `false`.

## Things to know

- **Data:** starting a call needs mobile data or Wi-Fi. The call itself is an ordinary phone call.
- **Security:** the Function refuses short codes, international numbers, and calls to your own numbers. The answer step only dials when the request comes from your own Twilio account (`AccountSid`).
- **Limits:** US and Canada numbers only (NANP). Calls are capped at 4 hours.
- **Emergency and short codes** (911, 988, 611 and so on): dial them from the normal phone app. Bridge refuses them.
- **Incoming calls** aren't handled by Bridge. Forward your iPhone's calls to the flip phone (see the [README](../README.md#10-calls-and-texts-from-your-iphone-number)).

## Building and tests

Bridge builds without Gradle, like [Reminders](reminders.md): it uses Android SDK build-tools 36.0.0, platform `android-37.0`, and Android Studio's JDK. Set `ANDROID_HOME` or `JDK` if yours are elsewhere. `./build.sh` runs the number tests first; `./build.sh install` also installs the app. To test the Function against stubs of the Twilio runtime:

```sh
node bridge/twilio/test.js
```
