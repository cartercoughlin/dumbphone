// Runs callback.js against stubs for the Twilio runtime: node bridge/twilio/test.js
const assert = require('assert');

class VR {
  constructor() { this.v = []; }
  hangup() { this.v.push(['hangup']); }
  gather(o) { const g = ['gather', o, []]; this.v.push(g); return { say: s => g[2].push(['say', s]), pause: p => g[2].push(['pause', p]) }; }
  dial(o) { const d = ['dial', o, []]; this.v.push(d); return { number: n => d[2].push(n) }; }
  toString() { return JSON.stringify(this.v); }
}
class Resp { setStatusCode(s) { this.status = s; } appendHeader() {} setBody(b) { this.body = b; } }
global.Twilio = { twiml: { VoiceResponse: VR }, Response: Resp };
const { handler } = require('./callback.js');

const created = [];
const ctx = {
  DUMBPHONE_NUMBER: '+15552001111', IPHONE_NUMBER: '+15553002222', BRIDGE_SECRET: 'abcdefghijklmnopqrstuvwx',
  ACCOUNT_SID: 'AC123', DOMAIN_NAME: 'bridge-1234.twil.io', PATH: '/callback',
  getTwilioClient: () => ({ calls: { create: async p => { created.push(p); return { sid: 'CA1' }; } } }),
};
const run = async (ev, c = ctx) => { let out; await handler(c, ev, (e, r) => (out = r)); return out; };
const secret = ctx.BRIDGE_SECRET;

(async () => {
  assert.equal((await run({ secret, to: '5552344567' }, { ...ctx, BRIDGE_SECRET: 'short' })).status, 500, 'weak secret');
  assert.equal((await run({ secret: 'nope', to: '5552344567' })).status, 403, 'bad secret');
  assert.equal((await run({ to: '5552344567' })).status, 403, 'no secret');
  assert.equal((await run({ secret, to: '911' })).status, 400, 'short code');
  assert.equal((await run({ secret, to: '+44 20 7946 0958' })).status, 400, 'international');
  assert.equal((await run({ secret, to: '5552001111' })).status, 400, 'calling yourself');
  assert.equal(created.length, 0, 'nothing dialed yet');

  const ok = await run({ secret, to: '(555) 234-4567', name: 'Mom <script>' });
  assert.equal(ok.status, 200); assert.deepEqual(ok.body, { ok: true, sid: 'CA1' });
  const p = created[0];
  assert.equal(p.to, '+15552001111'); assert.equal(p.from, '+15553002222');
  const tw = JSON.parse(p.twiml);
  assert.equal(tw[0][1].action, 'https://bridge-1234.twil.io/callback?step=connect&to=5552344567');
  assert.deepEqual(tw[0][2][0], ['say', 'Press 1 to call Mom script.']);
  assert.deepEqual(tw[1], ['hangup'], 'no answer → hang up');

  const step = { step: 'connect', to: '5552344567', AccountSid: 'AC123' };
  const dial = (await run({ ...step, Digits: '1' })).v[0];
  assert.equal(dial[0], 'dial'); assert.equal(dial[1].callerId, '+15553002222'); assert.deepEqual(dial[2], ['+15552344567']);
  assert.equal((await run({ ...step, Digits: '2' })).v[0][0], 'hangup', 'wrong key');
  assert.equal((await run({ ...step })).v[0][0], 'hangup', 'no key (voicemail)');
  assert.equal((await run({ ...step, Digits: '1', AccountSid: 'ACother' })).v[0][0], 'hangup', 'other account');
  console.log('callback function tests passed');
})().catch(e => { console.error(e); process.exit(1); });
