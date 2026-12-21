// API del calendario: eventos de una sola persona.
// El contenido de cada evento viaja y se guarda CIFRADO con la llave del telefono: aqui no
// hay llave ni forma de leerlo. En claro solo quedan el id, la fecha de cambio y la lapida.
// Las copias viejas sin cifrar se siguen aceptando y sirven para volver atras.
// Auth: Authorization: Bearer <API_TOKEN> (secreto del worker).

import { enviarAviso } from './fcm.js';

const JSON_HEADERS = { 'content-type': 'application/json; charset=utf-8' };

function json(data, status = 200) {
  return new Response(JSON.stringify(data), { status, headers: JSON_HEADERS });
}

function bearer(request) {
  const h = request.headers.get('authorization') || '';
  return h.toLowerCase().startsWith('bearer ') ? h.slice(7).trim() : '';
}

function authorized(request, env) {
  const expected = env && env.API_TOKEN;
  const got = bearer(request);
  return Boolean(expected) && got.length > 0 && got === expected;
}

export function toWire(row) {
  const base = { id: row.id, deleted: row.deleted, updatedAt: row.updated_at };
  if (row.enc) {
    return { ...base, enc: row.enc };
  }
  return {
    ...base,
    startTS: row.start_ts,
    endTS: row.end_ts,
    title: row.title,
    location: row.location,
    description: row.description,
    category: row.category,
    reminderMinutes: row.reminder_minutes,
    flags: row.flags,
    scene: row.scene || '',
  };
}

function cleanEvent(input, now) {
  if (!input || typeof input !== 'object') return null;
  const id = typeof input.id === 'string' && input.id.length > 0 ? input.id.slice(0, 64) : crypto.randomUUID();
  const enc = typeof input.enc === 'string' ? input.enc.trim() : '';
  if (enc) {
    // Bloque cifrado en base64. El servidor no lo lee ni lo comprueba: solo lo guarda.
    // Si llega cifrado, las columnas de texto se vacian: no queda copia en claro.
    if (enc.length > 20000 || !/^[A-Za-z0-9+/]+={0,2}$/.test(enc)) return null;
    return {
      id,
      enc,
      start_ts: 0,
      end_ts: 0,
      title: '',
      location: '',
      description: '',
      category: '',
      reminder_minutes: 0,
      flags: 0,
      scene: '',
      deleted: input.deleted ? 1 : 0,
      updated_at: now,
    };
  }
  const start = Number(input.startTS);
  const end = Number(input.endTS);
  if (!Number.isFinite(start) || !Number.isFinite(end) || end < start) return null;
  const reminder = Number.isFinite(Number(input.reminderMinutes)) ? Number(input.reminderMinutes) : 15;
  return {
    id,
    enc: null,
    start_ts: Math.trunc(start),
    end_ts: Math.trunc(end),
    title: String(input.title ?? '').slice(0, 500),
    location: String(input.location ?? '').slice(0, 300),
    description: String(input.description ?? '').slice(0, 4000),
    category: String(input.category ?? '').slice(0, 40),
    reminder_minutes: Math.max(-1, Math.min(10080, Math.trunc(reminder))), // -1 = sin recordatorio
    flags: Number.isFinite(Number(input.flags)) ? Math.trunc(Number(input.flags)) : 0,
    scene: String(input.scene ?? '').slice(0, 64),
    deleted: input.deleted ? 1 : 0,
    updated_at: now,
  };
}

// Rastro del canal: apunta cuando el telefono se engancha y cuando se suelta.
// Se guarda 3 dias y se limpia solo, para no crecer.
async function logCanal(db, kind, ua) {
  if (!db) return;
  const now = Date.now();
  try {
    await db.prepare('INSERT INTO sync_log (ts, path, since_ts, ua, app_version, filas) VALUES (?,?,?,?,?,?)')
      .bind(now, kind, 0, String(ua || '').slice(0, 120), '', 0).run();
    await db.prepare('DELETE FROM sync_log WHERE ts < ?').bind(now - 3 * 24 * 60 * 60 * 1000).run();
  } catch (e) {
    // si el rastro falla, la conexion sigue igual
  }
}

// Aviso inmediato a las apps conectadas: el Durable Object reparte el cambio por WebSocket.
async function notify(env, events) {
  if (!env || !env.HUB) return;
  try {
    const id = env.HUB.idFromName('calendario');
    // El aviso lleva el cambio dentro: la app lo aplica sin preguntar nada.
    await env.HUB.get(id).fetch('https://hub/notify', {
      method: 'POST',
      headers: { 'content-type': 'application/json' },
      body: JSON.stringify({ events: Array.isArray(events) ? events : [] }),
    });
  } catch (e) {
    // si el aviso falla, la app igual lo ve al abrir
  }
}

const SQL_SINCE = 'SELECT * FROM events WHERE updated_at > ? ORDER BY updated_at ASC LIMIT 500';
const SQL_UPSERT = `INSERT INTO events (id, start_ts, end_ts, title, location, description, category, reminder_minutes, flags, scene, deleted, updated_at, created_at, enc)
VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
ON CONFLICT(id) DO UPDATE SET start_ts = excluded.start_ts, end_ts = excluded.end_ts, title = excluded.title,
  location = excluded.location, description = excluded.description, category = excluded.category,
  reminder_minutes = excluded.reminder_minutes, flags = excluded.flags, scene = excluded.scene, deleted = excluded.deleted,
  updated_at = excluded.updated_at, enc = excluded.enc`;
const SQL_TOMBSTONE = 'UPDATE events SET deleted = 1, updated_at = ? WHERE id = ?';

async function listSince(env, since) {
  const { results } = await env.DB.prepare(SQL_SINCE).bind(since).all();
  return (results || []).map(toWire);
}

async function upsert(env, rows, now) {
  for (const r of rows) {
    await env.DB.prepare(SQL_UPSERT)
      .bind(r.id, r.start_ts, r.end_ts, r.title, r.location, r.description, r.category,
            r.reminder_minutes, r.flags, r.scene, r.deleted, r.updated_at, now, r.enc ?? null)
      .run();
  }
}

async function tombstone(env, ids, now) {
  for (const id of ids) {
    await env.DB.prepare(SQL_TOMBSTONE).bind(now, id).run();
  }
}

export default {
  async fetch(request, env) {
    const url = new URL(request.url);
    const path = url.pathname.replace(/\/+$/, '');

    // Descarga de la app: publica, sin token (igual que la pagina de descargas).
    if (request.method === 'GET' && path.startsWith('/apk/')) {
      const name = path.slice('/apk/'.length);
      if (!/^[a-z0-9.\-]+\.apk$/i.test(name)) {
        return json({ error: 'bad_name' }, 400);
      }
      if (!env.APK) {
        return json({ error: 'sin_bucket' }, 500);
      }
      const object = await env.APK.get('apk/' + name);
      if (!object) {
        return json({ error: 'no_encontrado' }, 404);
      }
      return new Response(object.body, {
        headers: {
          'content-type': 'application/vnd.android.package-archive',
          'content-disposition': 'attachment; filename="' + name + '"',
          'cache-control': 'no-store',
        },
      });
    }

    if (path === '/api/ping') {
      return json({ ok: true, service: 'calendario-api' });
    }
    if (!authorized(request, env)) {
      return json({ error: 'unauthorized' }, 401);
    }

    const now = Date.now();

    // Conexión viva: mientras la app está abierta no pregunta nada, solo escucha.
    if (request.method === 'GET' && path === '/api/ws') {
      if ((request.headers.get('Upgrade') || '').toLowerCase() !== 'websocket') {
        return json({ error: 'expected_websocket' }, 426);
      }
      const id = env.HUB.idFromName('calendario');
      return env.HUB.get(id).fetch(request);
    }

    // Aviso de caida de la app: se guarda y se responde rapido, la app esta muriendo.
    if (request.method === 'POST' && path === '/api/crash') {
      let body;
      try {
        body = await request.json();
      } catch {
        return json({ error: 'bad_json' }, 400);
      }
      const texto = String(body?.texto || '').slice(0, 8000);
      const version = String(body?.version || request.headers.get('x-app-version') || '').slice(0, 40);
      try {
        await env.DB.prepare('CREATE TABLE IF NOT EXISTS crash_log (id INTEGER PRIMARY KEY AUTOINCREMENT, ts INTEGER, version TEXT, texto TEXT)').run();
        await env.DB.prepare('INSERT INTO crash_log (ts, version, texto) VALUES (?,?,?)').bind(now, version, texto).run();
      } catch (e) {
        return json({ error: 'store_failed', detalle: String(e).slice(0, 200) }, 500);
      }
      return json({ ok: true });
    }

    // Aviso suelto a los telefonos por Firebase (el despertador de Google).
    // Se puede llamar sin evento: sirve para probar que el aviso llega al telefono.
    if (request.method === 'POST' && path === '/api/aviso') {
      let body;
      try {
        body = await request.json();
      } catch {
        return json({ error: 'bad_json' }, 400);
      }
      const resultado = await enviarAviso(env, {
        tema: body?.tema,
        titulo: body?.titulo,
        cuerpo: body?.cuerpo,
        datos: body?.datos,
      });
      if (!resultado.ok) {
        return json({ ok: false, error: resultado.error }, 502);
      }
      return json({ ok: true, id: resultado.id, tema: resultado.tema });
    }

    // Los sobres de la llave maestra (contrasena y codigo) viajan con los datos: sin ellos un
    // telefono nuevo no podria abrir nada. Van cifrados; el servidor no puede leerlos.
    if (path === '/api/clave') {
      if (request.method === 'GET') {
        try {
          const fila = await env.DB.prepare('SELECT datos FROM clave WHERE id = ?').bind('calendario').first();
          return json({ datos: fila ? fila.datos : null });
        } catch (e) {
          // Todavia no hay tabla: es que nadie ha puesto contrasena en ningun telefono.
          return json({ datos: null });
        }
      }
      if (request.method === 'PUT') {
        let cuerpo;
        try {
          cuerpo = await request.json();
        } catch {
          return json({ error: 'bad_json' }, 400);
        }
        const datos = typeof cuerpo?.datos === 'string' ? cuerpo.datos : '';
        if (!datos) {
          return json({ error: 'sin_datos' }, 400);
        }
        await env.DB.prepare('CREATE TABLE IF NOT EXISTS clave (id TEXT PRIMARY KEY, datos TEXT, actualizado INTEGER)').run();
        await env.DB.prepare('INSERT INTO clave (id, datos, actualizado) VALUES (?,?,?) ON CONFLICT(id) DO UPDATE SET datos = excluded.datos, actualizado = excluded.actualizado')
          .bind('calendario', datos, Date.now()).run();
        return json({ ok: true });
      }
      return json({ error: 'metodo' }, 405);
    }

    if (request.method === 'GET' && path === '/api/events') {
      const since = Number(url.searchParams.get('since') || 0);
      const events = await listSince(env, Number.isFinite(since) ? since : 0);
      // Rastro para poder auditar quien pide y con que cursor (una fila por peticion).
      try {
        await env.DB.prepare('INSERT INTO sync_log (ts, path, since_ts, ua, app_version, filas) VALUES (?,?,?,?,?,?)')
          .bind(now, 'events', since,
                String(request.headers.get('user-agent') || '').slice(0, 120),
                String(request.headers.get('x-app-version') || '').slice(0, 40),
                events.length)
          .run();
      } catch (e) {
        // si el rastro falla, la peticion sigue igual
      }
      return json({ now, events });
    }

    if (request.method === 'POST' && path === '/api/events') {
      let body;
      try {
        body = await request.json();
      } catch {
        return json({ error: 'bad_json' }, 400);
      }
      const incoming = Array.isArray(body?.events) ? body.events : [];
      const rows = incoming.map((e) => cleanEvent(e, now)).filter(Boolean);
      if (rows.length === 0) {
        return json({ error: 'no_events', now, events: [] }, 400);
      }
      await upsert(env, rows, now);
      const wire = rows.map((r) => toWire({ ...r, created_at: now }));
      await notify(env, wire);
      // Despierta los telefonos por Firebase. Sin la llave puesta el aviso no sale y el
      // evento se ve igual al abrir la app (o en la bajada de los 15 minutos).
      try {
        await enviarAviso(env, { datos: { eventos: JSON.stringify(wire) } });
      } catch (e) {
        // sin llave o sin red: el guardado ya quedo hecho
      }
      return json({ now, events: wire });
    }

    if (request.method === 'POST' && path === '/api/events/delete') {
      let body;
      try {
        body = await request.json();
      } catch {
        return json({ error: 'bad_json' }, 400);
      }
      const ids = (Array.isArray(body?.ids) ? body.ids : []).filter((i) => typeof i === 'string' && i.length > 0);
      if (ids.length === 0) {
        return json({ error: 'no_ids', now }, 400);
      }
      await tombstone(env, ids, now);
      const lapidas = ids.map((id) => ({ id, deleted: true, updatedAt: now }));
      await notify(env, lapidas);
      // El telefono se entera del borrado por Firebase, igual que de un evento nuevo.
      try {
        await enviarAviso(env, { datos: { eventos: JSON.stringify(lapidas) } });
      } catch (e) {
        // sin llave o sin red: el borrado ya quedo hecho en la base
      }
      return json({ now, deleted: ids.length });
    }

    // Recordatorios: el telefono no habla con el servidor de Recordatorios ni lleva su llave.
    // Este worker hace de puerta: lee los cambios, marca hecho (borra) y pasa a la proxima fecha.
    if (path === '/api/recordatorios' || path.startsWith('/api/recordatorios/')) {
      const base = String(env.REMINDERS_URL || '').replace(/\/+$/, '');
      const token = String(env.REMINDERS_TOKEN || '');
      if (!base || !token) {
        return json({ error: 'sin_recordatorios' }, 503);
      }
      const resto = path.slice('/api/recordatorios'.length);
      const destino = base + '/recordatorios' + resto + (url.search || '');
      const cabeceras = { Authorization: 'Bearer ' + token };
      const init = { method: request.method, headers: cabeceras };
      if (request.method !== 'GET' && request.method !== 'HEAD') {
        init.body = await request.text();
        cabeceras['Content-Type'] = 'application/json; charset=utf-8';
        const llave = request.headers.get('Idempotency-Key');
        if (llave) {
          cabeceras['Idempotency-Key'] = llave;
        }
      }
      const respuesta = await fetch(destino, init);
      const texto = await respuesta.text();
      return new Response(texto, {
        status: respuesta.status,
        headers: { 'Content-Type': 'application/json; charset=utf-8' },
      });
    }

    return json({ error: 'not_found' }, 404);
  },
};

// Hub de conexiones: no guarda datos, solo avisa cuando algo cambia.
export class Hub {
  constructor(state, env) {
    this.state = state;
    this.env = env;
    // El "ping" se responde solo, sin despertar al objeto (no gasta duración).
    try {
      this.state.setWebSocketAutoResponse(new WebSocketRequestResponsePair('ping', 'pong'));
    } catch (e) {
      // versiones sin auto-respuesta: se contesta en webSocketMessage
    }
  }

  async fetch(request) {
    const url = new URL(request.url);

    if (url.pathname.endsWith('/ws')) {
      const pair = new WebSocketPair();
      const client = pair[0];
      const server = pair[1];
      this.state.acceptWebSocket(server);
      try {
        this.state.waitUntil(logCanal(this.env?.DB, 'ws_open', request.headers.get('user-agent')));
      } catch (e) {
        // sin waitUntil: se apunta sin esperar
        logCanal(this.env?.DB, 'ws_open', request.headers.get('user-agent'));
      }
      try {
        server.send(JSON.stringify({ type: 'hello', at: Date.now() }));
      } catch (e) {
        // si ya no hay conexión, se cae sola
      }
      return new Response(null, { status: 101, webSocket: client });
    }

    if (url.pathname.endsWith('/notify')) {
      const sockets = this.state.getWebSockets();
      let payload = { events: [] };
      try {
        payload = await request.json();
      } catch (e) {
        // aviso sin cuerpo: se queda como "cambió" a secas
      }
      const events = Array.isArray(payload?.events) ? payload.events : [];
      const msg = JSON.stringify({ type: 'changed', at: Date.now(), events });
      let sent = 0;
      for (const ws of sockets) {
        try {
          ws.send(msg);
          sent++;
        } catch (e) {
          // conexión muerta: la limpia el runtime
        }
      }
      return json({ ok: true, clients: sockets.length, sent });
    }

    if (url.pathname.endsWith('/stat')) {
      return json({ clients: this.state.getWebSockets().length });
    }

    return json({ error: 'not_found' }, 404);
  }

  async webSocketMessage(ws, message) {
    if (message === 'ping') {
      try {
        ws.send('pong');
      } catch (e) {
        // nada
      }
    }
  }

  async webSocketClose(ws, code, reason) {
    logCanal(this.env?.DB, 'ws_close', '');
    try {
      ws.close(code, 'bye');
    } catch (e) {
      // nada
    }
  }

  async webSocketError(ws) {
    logCanal(this.env?.DB, 'ws_close', '');
    try {
      ws.close(1011, 'error');
    } catch (e) {
      // nada
    }
  }
}

export { SQL_SINCE, SQL_UPSERT, SQL_TOMBSTONE, cleanEvent, authorized };
