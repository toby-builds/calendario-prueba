// Hace de "Instinct": crea, modifica y borra un evento cifrado contra el servidor de la prueba.
// Con la contrasena abre el sobre de la contrasena (Argon2id) y saca la llave maestra, que es la
// que cifra los eventos. Es la custodia que se aprobo: Instinct guarda la llave maestra.
//
// Uso: node ci/escribir.mjs <contrasena> <crear|editar|borrar> [id]
// Entorno: SAL (sal de la contrasena, base64) y SOBRE (sobre de la contrasena, base64)
import crypto from 'node:crypto';
import { argon2id } from 'hash-wasm';

const ALFABETO = '0123456789ABCDEFGHJKMNPQRSTVWXYZ';
const [contrasena, modo, id] = process.argv.slice(2);
const BASE = 'http://127.0.0.1:8787';
const TOKEN = 'prueba';
// La app usa los bytes de la sal, que viajan en base64.
const sal = Buffer.from(process.env.SAL || '', 'base64');

if (!contrasena) {
  console.error('FALLO: falta la contrasena');
  process.exit(1);
}
if (sal.length < 16) {
  console.error('FALLO: falta la sal del telefono (SAL)');
  process.exit(1);
}

const sobre = process.env.SOBRE || '';
if (sobre.length < 40) {
  console.error('FALLO: falta el sobre de la contrasena (SOBRE)');
  process.exit(1);
}

const llaveSobre = Buffer.from(
  await argon2id({
    password: contrasena,
    salt: sal,
    parallelism: 2,
    iterations: 3,
    memorySize: 64 * 1024,
    hashLength: 32,
    outputType: 'binary',
  })
);

// Abre el sobre: iv (12) + cuerpo + etiqueta (16), con el formato como datos autenticados.
function desenvolver(texto, llave) {
  const bruto = Buffer.from(texto, 'base64');
  const iv = bruto.subarray(0, 12);
  const etiqueta = bruto.subarray(bruto.length - 16);
  const cuerpo = bruto.subarray(12, bruto.length - 16);
  const d = crypto.createDecipheriv('aes-256-gcm', llave, iv);
  d.setAAD(Buffer.from('calendario-cifrado-v1', 'utf8'));
  d.setAuthTag(etiqueta);
  return Buffer.concat([d.update(cuerpo), d.final()]);
}

let llave;
try {
  llave = desenvolver(sobre, llaveSobre);
} catch (e) {
  console.error('FALLO: no se pudo abrir el sobre de la contrasena (contrasena equivocada o sobre de otra version)');
  process.exit(1);
}
if (llave.length !== 32) {
  console.error('FALLO: la llave maestra no tiene 32 bytes');
  process.exit(1);
}
console.log('llave maestra abierta con la contrasena');

function cifrar(claro) {
  const iv = crypto.randomBytes(12);
  const c = crypto.createCipheriv('aes-256-gcm', llave, iv);
  // La app ata cada caja al formato con datos autenticados aparte: aqui igual.
  c.setAAD(Buffer.from('calendario-cifrado-v1', 'utf8'));
  const cuerpo = Buffer.concat([c.update(JSON.stringify(claro), 'utf8'), c.final()]);
  return Buffer.concat([iv, cuerpo, c.getAuthTag()]).toString('base64');
}

const ahora = Date.now();

if (modo === 'borrar') {
  const respuesta = await fetch(BASE + '/api/events/delete', {
    method: 'POST',
    headers: { authorization: 'Bearer ' + TOKEN, 'content-type': 'application/json' },
    body: JSON.stringify({ ids: [id] }),
  });
  const cuerpo = await respuesta.json();
  if (!respuesta.ok) {
    console.error('FALLO al borrar:', respuesta.status, JSON.stringify(cuerpo).slice(0, 200));
    process.exit(1);
  }
  console.log('borrado id=' + id + ' deleted=' + cuerpo.deleted);
  console.log(id);
  process.exit(0);
}

const claro = modo === 'editar'
  ? { startTS: ahora + 3600e3, endTS: ahora + 5400e3, title: 'Instinct edito este', location: 'Oficina', description: 'editado', category: 'Futbol', reminderMinutes: 15, flags: 0, scene: '' }
  : { startTS: ahora + 3600e3, endTS: ahora + 5400e3, title: 'Instinct creo este', location: 'Casa', description: 'creado desde fuera', category: 'Personal', reminderMinutes: 15, flags: 0, scene: '' };

const evento = { id: id || '', enc: cifrar(claro), deleted: false, updatedAt: ahora };
const respuesta = await fetch(BASE + '/api/events', {
  method: 'POST',
  headers: { authorization: 'Bearer ' + TOKEN, 'content-type': 'application/json' },
  body: JSON.stringify({ events: [evento] }),
});
const cuerpo = await respuesta.json();
if (!respuesta.ok) {
  console.error('FALLO al escribir:', respuesta.status, JSON.stringify(cuerpo).slice(0, 200));
  process.exit(1);
}
const guardado = cuerpo.events[0];
console.log('escrito', modo, 'id=' + guardado.id, 'cifrado=' + Boolean(guardado.enc), 'titulo_en_claro=' + JSON.stringify(guardado.title ?? null));
if (guardado.title) {
  console.error('FALLO: el servidor devolvio el titulo en claro');
  process.exit(1);
}
console.log(guardado.id);
