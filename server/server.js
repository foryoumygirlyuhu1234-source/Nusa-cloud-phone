const express = require('express'), Docker = require('dockerode'), jwt = require('jsonwebtoken');
const bcrypt = require('bcryptjs'), fs = require('fs'), crypto = require('crypto');
const helmet = require('helmet'), rateLimit = require('express-rate-limit');
const docker = new Docker();
const SECRET = process.env.JWT_SECRET || (()=>{throw new Error('Set JWT_SECRET')})();
const HOST = process.env.PUBLIC_HOST || 'localhost';
const MIDTRANS_KEY = process.env.MIDTRANS_SERVER_KEY || '';
const IMAGE = process.env.ANDROID_IMAGE || 'redroid/redroid:13.0.0-latest';
const DB_FILE = process.env.DB_FILE || './db.json';
const PLANS = {
  free:    { maxDevices: 1, ramMB: 2048, storageGB: 8,  width: 720,  height: 1280, dpi: 320, hoursPerDay: 3 },
  premium: { maxDevices: 5, ramMB: 6144, storageGB: 64, width: 1080, height: 1920, dpi: 420, hoursPerDay: 24 }};
let db = fs.existsSync(DB_FILE) ? JSON.parse(fs.readFileSync(DB_FILE)) : { users: [], devices: [] };
const save = () => fs.writeFileSync(DB_FILE, JSON.stringify(db, null, 2));
const app = express();
app.use(helmet()); app.use(express.json());
app.use(rateLimit({ windowMs: 60000, max: 120 }));

const auth = (req, res, next) => {
  try { req.user = db.users.find(u => u.id === jwt.verify((req.headers.authorization||'').replace('Bearer ',''), SECRET).sub);
        if (!req.user) throw 0; next(); } catch { res.status(401).json({ error: 'unauthorized' }); }
};
const token = u => jwt.sign({ sub: u.id }, SECRET, { expiresIn: '7d' });

app.post('/auth/register', (req, res) => {
  const { email, password } = req.body || {};
  if (!email || !password || password.length < 8) return res.status(400).json({ error: 'email/password (min 8) wajib' });
  if (db.users.find(u => u.email === email)) return res.status(409).json({ error: 'email terdaftar' });
  const u = { id: crypto.randomUUID(), email, hash: bcrypt.hashSync(password, 10), plan: 'free' };
  db.users.push(u); save(); res.json({ token: token(u), plan: u.plan });
});
app.post('/auth/login', (req, res) => {
  const u = db.users.find(x => x.email === req.body?.email);
  if (!u || !bcrypt.compareSync(req.body?.password || '', u.hash)) return res.status(401).json({ error: 'login gagal' });
  res.json({ token: token(u), plan: u.plan });
});

const view = d => ({ id: d.id, name: d.name, status: d.status, android: d.android, ramMB: d.ramMB, storageGB: d.storageGB,
  resolution: `${d.width}x${d.height}`, startedAt: d.startedAt, usedSeconds: d.usedSeconds || 0 });
const mine = (req, id) => db.devices.find(d => d.id === id && d.owner === req.user.id);

app.get('/devices', auth, (req, res) => res.json({ plan: req.user.plan, limits: PLANS[req.user.plan],
  devices: db.devices.filter(d => d.owner === req.user.id).map(view) }));

app.post('/devices', auth, (req, res) => {
  const p = PLANS[req.user.plan];
  if (db.devices.filter(d => d.owner === req.user.id).length >= p.maxDevices)
    return res.status(403).json({ error: 'Batas perangkat tercapai. Upgrade ke Premium.' });
  const id = crypto.randomUUID().slice(0, 8);
  const d = { id, owner: req.user.id, name: req.body?.name || `Nusa-${id}`, status: 'offline', android: '13',
    ramMB: p.ramMB, storageGB: p.storageGB, width: p.width, height: p.height, dpi: p.dpi,
    adbPort: 5600 + db.devices.length, usedSeconds: 0 };
  db.devices.push(d); save(); res.json(view(d));
});

async function runContainer(d) {
  const name = `nusa-${d.id}`;
  try { await docker.getContainer(name).remove({ force: true }); } catch {}
  const c = await docker.createContainer({ name, Image: IMAGE, Tty: true,
    Cmd: ['androidboot.redroid_width=' + d.width, 'androidboot.redroid_height=' + d.height,
          'androidboot.redroid_dpi=' + d.dpi, 'androidboot.redroid_gpu_mode=guest'],
    HostConfig: { Privileged: true, Memory: d.ramMB * 1024 * 1024, Binds: [`nusa-data-${d.id}:/data`],
      PortBindings: { '5555/tcp': [{ HostIp: '127.0.0.1', HostPort: String(d.adbPort) }] } },
    ExposedPorts: { '5555/tcp': {} } });
  await c.start();
}
const stopContainer = async d => { try { await docker.getContainer(`nusa-${d.id}`).stop({ t: 5 }); } catch {} };
const tally = d => { if (d.startedAt) d.usedSeconds += Math.floor((Date.now() - d.startedAt) / 1000); d.startedAt = null; };

app.post('/devices/:id/start', auth, async (req, res) => {
  const d = mine(req, req.params.id); if (!d) return res.sendStatus(404);
  if (d.usedSeconds / 3600 >= PLANS[req.user.plan].hoursPerDay) return res.status(403).json({ error: 'Kuota durasi habis' });
  d.status = 'starting'; save(); res.json(view(d));
  try { await runContainer(d); d.status = 'online'; d.startedAt = Date.now(); } catch (e) { d.status = 'offline'; console.error(e); }
  save();
});
app.post('/devices/:id/stop', auth, async (req, res) => {
  const d = mine(req, req.params.id); if (!d) return res.sendStatus(404);
  await stopContainer(d); tally(d); d.status = 'offline'; save(); res.json(view(d));
});
app.post('/devices/:id/restart', auth, async (req, res) => {
  const d = mine(req, req.params.id); if (!d) return res.sendStatus(404);
  try { await docker.getContainer(`nusa-${d.id}`).restart(); d.status = 'online'; } catch { return res.status(500).json({ error: 'restart gagal' }); }
  save(); res.json(view(d));
});
app.get('/devices/:id/stream', auth, (req, res) => {
  const d = mine(req, req.params.id); if (!d) return res.sendStatus(404);
  if (d.status !== 'online') return res.status(409).json({ error: 'Perangkat belum online' });
  const udid = `host.docker.internal:${d.adbPort}`;
  const ws = encodeURIComponent(`wss://${HOST}/stream/?action=proxy-adb&remote=tcp:8886&udid=${udid}`);
  res.json({ url: `https://${HOST}/stream/#!action=stream&udid=${udid}&player=mse&ws=${ws}` });
});
app.post('/billing/webhook', (req, res) => {
  const { order_id, status_code, gross_amount, signature_key, transaction_status } = req.body || {};
  const sig = crypto.createHash('sha512').update(order_id + status_code + gross_amount + MIDTRANS_KEY).digest('hex');
  if (!MIDTRANS_KEY || sig !== signature_key) return res.sendStatus(403);
  const u = db.users.find(x => x.id === String(order_id).split('_')[0]);
  if (u && ['settlement', 'capture'].includes(transaction_status)) { u.plan = 'premium'; save(); }
  res.sendStatus(200);
});
app.listen(process.env.PORT || 3000, () => console.log('NUSA server siap'));
