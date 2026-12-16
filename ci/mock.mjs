// Servidor de mentira para la prueba de cifrado: usa el worker de verdad
// (worker/index.js) con una base en memoria y veinte eventos inventados.
// No toca el calendario de nadie. Escucha en 8787; el emulador lo ve en 10.0.2.2:8787.
import http from 'node:http';
import worker, { SQL_SINCE, SQL_UPSERT, SQL_TOMBSTONE } from '../worker/index.js';

const filas = new Map();
// Los sobres de la llave (contrasena y codigo) tambien viven en el servidor.
let claveGuardada = null;
const db = {
  prepare(sql) {
    // El worker a veces llama prepare(sql).run() sin bind, y a veces .bind(...).run():
    // las dos formas tienen que existir.
    const conArgumentos = (a) => ({
      async run() {
        if (sql === SQL_UPSERT) {
          const [id, start_ts, end_ts, title, location, description, category, reminder_minutes, flags, scene, deleted, updated_at, created_at, enc] = a;
          filas.set(id, { id, start_ts, end_ts, title, location, description, category, reminder_minutes, flags, scene, deleted, updated_at, created_at, enc });
        } else if (sql.startsWith('INSERT INTO clave')) {
          claveGuardada = a[1];
        } else if (sql === SQL_TOMBSTONE) {
          const [updated_at, id] = a;
          const f = filas.get(id);
          if (f) { f.deleted = 1; f.updated_at = updated_at; }
        }
        return { ok: true };
      },
      async first() {
        if (sql.startsWith('SELECT datos FROM clave')) {
          return claveGuardada ? { datos: claveGuardada } : null;
        }
        return null;
      },
      async all() {
        const since = a[0];
        const results = [...filas.values()]
          .filter((f) => f.updated_at > since)
          .sort((x, y) => x.updated_at - y.updated_at)
          .slice(0, 500);
        return { results };
      },
    });
    const directo = conArgumentos([]);
    return {
      bind: (...a) => conArgumentos(a),
      run: () => directo.run(),
      first: () => directo.first(),
      all: () => directo.all(),
    };
  },
};

const env = {
  API_TOKEN: 'prueba',
  DB: db,
  // El telefono abre un WebSocket al arrancar: el hub de mentira contesta 426 y no se cae.
  HUB: {
    idFromName: () => 'x',
    get: () => ({
      fetch: async () => new Response('sin websocket en la prueba', { status: 426 }),
    }),
  },
};

const base = Date.now();
const semilla = Array.from({ length: 20 }, (_, i) => ({
  id: 'semilla-' + String(i + 1).padStart(2, '0'),
  startTS: base + (i + 1) * 3600 * 1000,
  endTS: base + (i + 1) * 3600 * 1000 + 1800 * 1000,
  title: 'Prueba ' + String(i + 1).padStart(2, '0'),
  location: 'Lugar ' + (i + 1),
  description: 'nota ' + (i + 1),
  category: ['Futbol', 'Salud', 'Finanzas'][i % 3],
  reminderMinutes: 15,
  flags: 0,
  scene: '',
}));

const servidor = http.createServer(async (req, res) => {
  const url = new URL(req.url, 'http://127.0.0.1:8787');
  if (url.pathname === '/_debug/rows') {
    res.writeHead(200, { 'content-type': 'application/json' });
    res.end(JSON.stringify([...filas.values()]));
    return;
  }
  if (url.pathname === '/_debug/health') {
    res.writeHead(200, { 'content-type': 'application/json' });
    res.end(JSON.stringify({ ok: true, filas: filas.size }));
    return;
  }
  const cuerpo = await new Promise((listo) => {
    const trozos = [];
    req.on('data', (c) => trozos.push(c));
    req.on('end', () => listo(Buffer.concat(trozos)));
  });
  const pedido = new Request('http://127.0.0.1:8787' + req.url, {
    method: req.method,
    headers: req.headers,
    body: ['GET', 'HEAD'].includes(req.method) ? undefined : cuerpo,
  });
  try {
    const respuesta = await worker.fetch(pedido, env);
    console.log(new Date().toISOString().slice(11, 19), req.method, req.url, '->', respuesta?.status, (cuerpo || '').toString().slice(0, 80).replace(/\n/g, ' '));
    const cabeceras = {};
    if (respuesta && respuesta.headers && typeof respuesta.headers.forEach === 'function') {
      respuesta.headers.forEach((valor, nombre) => { cabeceras[nombre] = valor; });
    }
    res.writeHead(respuesta?.status || 500, cabeceras);
    res.end(Buffer.from(await respuesta.arrayBuffer()));
  } catch (error) {
    // Una peticion rara no puede tumbar el servidor de la prueba.
    console.error('mock fallo en', req.method, req.url, String(error).slice(0, 200));
    res.writeHead(500, { 'content-type': 'application/json' });
    res.end(JSON.stringify({ error: 'mock' }));
  }
});

servidor.listen(8787, '127.0.0.1', async () => {
  const r = await worker.fetch(
    new Request('http://127.0.0.1:8787/api/events', {
      method: 'POST',
      headers: { authorization: 'Bearer prueba', 'content-type': 'application/json' },
      body: JSON.stringify({ events: semilla }),
    }),
    env
  );
  console.log('mock escuchando en 8787, siembra', r.status, 'filas', filas.size);
});
