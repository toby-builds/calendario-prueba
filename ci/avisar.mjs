// Prueba del perro guardian sin imitar a nadie: el evento se crea cifrado en el servidor de
// prueba y el aviso lo manda el Worker de verdad, con su credencial de Firebase, por su
// endpoint /api/aviso. El Worker no toca la base de Toby: solo manda el aviso al tema.
//
// Uso: node ci/avisar.mjs <codigo>
// Entorno: WORKER_URL, WORKER_TOKEN, TEMA (por defecto calendario-prueba)
import crypto from 'node:crypto';

const ALFABETO = '0123456789ABCDEFGHJKMNPQRSTVWXYZ';
const codigo = process.argv[2];
const BASE = 'http://127.0.0.1:8787';
const worker = (process.env.WORKER_URL || '').replace(/\/$/, '');
const token = process.env.WORKER_TOKEN || '';
const tema = process.env.TEMA || 'calendario-prueba';

if (!worker || !token) {
  console.error('FALLO: faltan WORKER_URL o WORKER_TOKEN');
  process.exit(1);
}

function llaveDe(texto) {
  let buffer = 0, bits = 0;
  const salida = [];
  for (const letra of texto.toUpperCase().replace(/[^0-9A-Z]/g, '')) {
    const valor = ALFABETO.indexOf(letra);
    if (valor < 0) continue;
    buffer = (buffer << 5) | valor;
    bits += 5;
    if (bits >= 8) { bits -= 8; salida.push((buffer >> bits) & 0xff); }
  }
  return Buffer.from(salida.slice(0, 32));
}

function cifrar(llave, claro) {
  const iv = crypto.randomBytes(12);
  const c = crypto.createCipheriv('aes-256-gcm', llave, iv);
  const cuerpo = Buffer.concat([c.update(JSON.stringify(claro), 'utf8'), c.final()]);
  return Buffer.concat([iv, cuerpo, c.getAuthTag()]).toString('base64');
}

const llave = llaveDe(codigo);
const ahora = Date.now();
const claro = { startTS: ahora + 7200e3, endTS: ahora + 9000e3, title: 'Aviso del perro guardian', location: 'Casa', description: 'llego por Firebase', category: 'Personal', reminderMinutes: 15, flags: 0, scene: '' };

const creado = await fetch(BASE + '/api/events', {
  method: 'POST',
  headers: { authorization: 'Bearer prueba', 'content-type': 'application/json' },
  body: JSON.stringify({ events: [{ id: '', enc: cifrar(llave, claro), deleted: false, updatedAt: ahora }] }),
});
if (!creado.ok) { console.error('FALLO al crear el evento:', creado.status); process.exit(1); }
const guardado = (await creado.json()).events[0];
console.log('evento cifrado en el servidor id=' + guardado.id + ' titulo_en_claro=' + JSON.stringify(guardado.title ?? null));

const aviso = await fetch(worker + '/api/aviso', {
  method: 'POST',
  headers: { authorization: 'Bearer ' + token, 'content-type': 'application/json' },
  body: JSON.stringify({ tema, datos: { eventos: JSON.stringify([guardado]) } }),
});
const texto = await aviso.text();
if (!aviso.ok) { console.error('FALLO: el Worker no mando el aviso:', aviso.status, texto.slice(0, 300)); process.exit(1); }
console.log('aviso del Worker: ' + texto.slice(0, 200));
console.log(guardado.id);
