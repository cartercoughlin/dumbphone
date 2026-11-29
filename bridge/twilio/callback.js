// Twilio Function: click-to-call callback for the flip phone.
//
// 1. The Bridge app POSTs { secret, to, name } here over HTTPS.
// 2. This rings the flip phone from your iPhone number (a Verified Caller ID, no Twilio number needed).
// 3. When you answer, you hear "press 1 to call <name>". Pressing 1 posts back here, and this dials
//    the person with your iPhone as caller ID. If voicemail picks up instead, nobody presses 1, so the
//    call just ends and the person is never dialed.
//
// Visibility: Public (the app calls it directly; the secret is the lock).
// Environment variables (Functions > Settings > Environment Variables):
//   DUMBPHONE_NUMBER  +1XXXXXXXXXX  the phone to ring
//   IPHONE_NUMBER     +1XXXXXXXXXX  caller ID for both legs (must be a Verified Caller ID)
//   BRIDGE_SECRET     long random string, same as in the app's setup

const crypto = require('crypto');

const NANP = /^[2-9]\d{2}[2-9]\d{6}$/;

function ten(raw) {
  let d = String(raw || '').replace(/\D/g, '');
  if (d.length === 11 && d.startsWith('1')) d = d.slice(1);
  return NANP.test(d) ? d : null;
}

function sameSecret(a, b) {
  const x = Buffer.from(String(a || '')), y = Buffer.from(String(b || ''));
  return x.length === y.length && crypto.timingSafeEqual(x, y);
}

function json(callback, status, body) {
  const r = new Twilio.Response();
  r.setStatusCode(status);
  r.appendHeader('Content-Type', 'application/json');
  r.setBody(body);
  return callback(null, r);
}

exports.handler = async function (context, event, callback) {
  const { DUMBPHONE_NUMBER, IPHONE_NUMBER, BRIDGE_SECRET } = context;
  if (!DUMBPHONE_NUMBER || !IPHONE_NUMBER || String(BRIDGE_SECRET || '').length < 16) {
    console.error('bridge: set DUMBPHONE_NUMBER, IPHONE_NUMBER and a BRIDGE_SECRET of 16+ characters');
    return json(callback, 500, { ok: false, error: 'not configured' });
  }

  // Step 3: Twilio posting back the "press 1" result, from inside the call this function created.
  if (event.step === 'connect') {
    const twiml = new Twilio.twiml.VoiceResponse();
    const to = ten(event.to);
    if (event.AccountSid !== context.ACCOUNT_SID || !to || event.Digits !== '1') {
      twiml.hangup();
      return callback(null, twiml);
    }
    twiml.dial({ callerId: IPHONE_NUMBER, timeLimit: 4 * 60 * 60 }).number('+1' + to);
    return callback(null, twiml);
  }

  // Step 1: the app asking for a call.
  if (!sameSecret(event.secret, BRIDGE_SECRET)) return json(callback, 403, { ok: false, error: 'bad secret' });
  const to = ten(event.to);
  if (!to) return json(callback, 400, { ok: false, error: 'us numbers only' });
  if ('+1' + to === DUMBPHONE_NUMBER || '+1' + to === IPHONE_NUMBER) return json(callback, 400, { ok: false, error: 'that is you' });

  const name = String(event.name || '').replace(/[^\p{L}\p{N} .'-]/gu, '').slice(0, 40);
  const spoken = name || to.split('').join(' ');
  const action = `https://${context.DOMAIN_NAME}${context.PATH}?step=connect&to=${to}`;

  const twiml = new Twilio.twiml.VoiceResponse();
  const g = twiml.gather({ numDigits: 1, timeout: 8, action, method: 'POST' });
  g.say(`Press 1 to call ${spoken}.`);
  g.pause({ length: 3 });
  g.say(`Press 1 to call ${spoken}.`);
  twiml.hangup();

  try {
    const call = await context.getTwilioClient().calls.create({
      to: DUMBPHONE_NUMBER,
      from: IPHONE_NUMBER,
      twiml: twiml.toString(),
      timeout: 25,
    });
    return json(callback, 200, { ok: true, sid: call.sid });
  } catch (e) {
    console.error('bridge: calls.create failed', e.message);
    return json(callback, 502, { ok: false, error: e.message });
  }
};
