import test from 'node:test';
import assert from 'node:assert/strict';
import {randomUUID,randomBytes} from 'node:crypto';
import {gateway} from './gateway.mjs';

async function fixture(t, send) {
  const key = 'ik_live_' + randomBytes(32).toString('base64url');
  const ticket = randomBytes(8).toString('hex').toUpperCase();
  const id = randomUUID();
  let clock = 0;
  const calls = [];
  const server = gateway({key, ticket, now: () => clock, send: async (url, init) => {
    calls.push(init);
    assert.equal(url, 'https://api.ikawn.com/v1/sessions');
    assert.ok(init.headers.Authorization === 'Bearer ' + key);
    assert.equal(init.headers['Idempotency-Key'], id);
    return send ? send(key) : Response.json({id, session_token: 'synthetic', status: 'queued'}, {status: 202});
  }});
  await new Promise(resolve => server.listen(0, '127.0.0.1', resolve));
  t.after(() => server.close());
  const submit = (headers = {}, input = {model: 'mirror-1'}) =>
    fetch('http://127.0.0.1:' + server.address().port + '/sessions', {
      method: 'POST', headers: {'Content-Type': 'application/json', Authorization: 'Bearer ' + ticket,
        'Idempotency-Key': id, ...headers}, body: JSON.stringify(input)
    });
  return {calls, submit, expire: () => clock = 300001};
}

test('no session on unauthorized, browser, invalid, oversized or expired requests',async t => {
  const {calls, submit, expire} = await fixture(t);
  assert.equal((await submit({Authorization: 'Bearer wrong'})).status, 401);
  assert.equal((await submit({Origin: 'https://example.org'})).status, 403);
  assert.equal((await submit({}, {model:'mirror-1', credits: 20})).status, 400);
  assert.equal((await submit({}, 'x'.repeat(257))).status, 413);
  assert.equal((await submit({'Idempotency-Key': 'test'})).status, 400);
  expire();
  assert.equal((await submit()).status, 403);
  assert.equal(calls.length, 0);
});
test('preserves queued responses and binds retries to one UUID', async t => {
  const {calls,submit} = await fixture(t);
  const result = await submit();
  assert.equal(result.headers.get('cache-control'), 'no-store');
  assert.equal(result.status, 202);
  assert.equal((await result.json()).status, 'queued');
  assert.equal((await submit({'Idempotency-Key':randomUUID()})).status,409);
  assert.equal((await submit()).status,202);
  assert.equal(calls.length,2);
  assert.equal(calls[0].body,calls[1].body);
});
test('suppresses upstream errors and credential echoes', async t => {
  for (const send of [k => new Response(k,{status:500}), k => Response.json({id:'x',session_token:k})]) {
    const {submit} = await fixture(t,send);
    const res = await submit();
    assert.equal(res.status,502);
    assert.equal(await res.text(),'{}');
  }
});
test('limits attempts', async t => {
  const {submit} = await fixture(t);
  for(let i=0;i<8;i++) await submit({Authorization:'Bearer wrong'});
  assert.equal((await submit()).status,429);
});
