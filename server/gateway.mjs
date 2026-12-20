// Single-process, one-shopper demonstration. Only the ticket holder can spend
// a session. Restart for the next shopper. Production needs durable limits and
// your own merchant authentication service.
import {createServer} from 'node:http';
import {randomBytes, timingSafeEqual} from 'node:crypto';
import {pathToFileURL} from 'node:url';

export function gateway({key, ticket, send = fetch, now = Date.now}) {
  if (!/^ik_live_[A-Za-z0-9_-]{43}$/.test(key) || !/^[A-F0-9]{16}$/.test(ticket))
    throw Error('A server credential and a one-use ticket are required.');
  const ends = now() + 300_000;
  let attempts = 0, reserved, pending;
  return createServer({requestTimeout: 10_000, headersTimeout: 5_000}, async (req, res) => {
    const reply = (status, data = '{}') => {
      res.writeHead(status, {'Content-Type': 'application/json', 'Cache-Control': 'no-store'});
      res.end(data);
    };
    if (req.method !== 'POST' || req.url !== '/sessions') return reply(404);
    if (req.headers.origin || req.headers.cookie || now() >= ends) return reply(403);
    if (attempts >= 8) return reply(429);
    const auth = Buffer.from(req.headers.authorization || '');
    const expected = Buffer.from('Bearer ' + ticket);
    if (auth.length !== expected.length || !timingSafeEqual(auth, expected)) {
      attempts++;
      return reply(401);
    }
    const id = req.headers['idempotency-key'];
    if (!/^[a-f0-9]{8}-(?:[a-f0-9]{4}-){3}[a-f0-9]{12}$/i.test(id || '')) return reply(400);
    if (req.headers['content-type']?.split(';')[0] !== 'application/json') return reply(415);
    try {
      const chunks = [];
      let bytes = 0;
      for await (const chunk of req) {
        bytes += chunk.length;
        if (bytes > 256) return reply(413);
        chunks.push(chunk);
      }
      const body = JSON.parse(Buffer.concat(chunks).toString());
      if (body?.model !== 'mirror-1' || Object.keys(body).length !== 1) return reply(400);
    } catch { return reply(400); }
    if (now() >= ends) return reply(403);
    if (reserved && reserved !== id) return reply(409);
    if (attempts++ >= 8) return reply(429);
    reserved = id;
    // Bind retries to one immutable request UUID before crossing the network.
    try {
      pending ??= (async () => {
        const upstream = await send('https://api.ikawn.com/v1/sessions', {
          method: 'POST', redirect: 'error', signal: AbortSignal.timeout(20_000),
          headers: {Authorization: 'Bearer ' + key, 'Idempotency-Key': id, 'Content-Type': 'application/json'},
          body: JSON.stringify({capability: 'tryon', model: 'mirror-1', resolution: '720p', queue: true})
        });
        if (!upstream.ok) throw Error('Session creation failed');
        const data = await upstream.text();
        const session = JSON.parse(data);
        if (!session?.id || !session.session_token || data.includes(key)) throw Error('Invalid response');
        return [upstream.status, data];
      })().finally(() => { pending = undefined; });
      const [status, data] = await pending;
      reply(status, data);
    } catch { reply(502); }
  });
}

if (process.argv[1] && import.meta.url === pathToFileURL(process.argv[1]).href) {
  if (!process.stdout.isTTY) throw Error('Run in a private terminal with output logging disabled.');
  const ticket = randomBytes(8).toString('hex').toUpperCase();
  const server = gateway({key: process.env.IKAWN_API_KEY, ticket});
  server.listen(8787, '127.0.0.1', () => {
    console.log('One store session on loopback port 8787. Code expires in five minutes.');
    console.log(ticket);
  });
  setTimeout(() => server.close(), 300_000).unref();
}
