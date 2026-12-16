// Hace de "Instinct": crea y modifica un evento cifrado contra el servidor de la prueba,
// con la misma llave que el emulador. Comprueba el camino completo: llave en mano,
// bloque cerrado en el servidor, y la app lo lee y lo pinta.
//
// Uso: node ci/escribir.mjs <codigo> <crear|editar> <id>
import crypto from 'node:crypto';

const ALFABETO = '0123456789ABCDEFGHJKMNPQRSTVWXYZ';
const [codigo, modo, id] = process.argv.slice(2);
const BASE = 'http://127.0.0.1:8787';
const TOKEN = 'prueba';

function llaveDe(texto) {
  let buffer = 0;
  let bits = 0;
  const salida = [];
  for (const letra of texto.toUpperCase().replace(/[^0-9A-Z]/g, '')) {
    const valor = ALFABETO.indexOf(letra);
    if (valor < 0) continue;
    buffer = (buffer << 5) | valor;
    bits += 5;
    if (bits >= 8) {
      bits -= 8;
      salida.push((buffer >> bits) & 0xff);
    }
  }
  return Buffer.from(salida.slice(0, 32));
}

function cifrar(llave, claro) {
  const iv = crypto.randomBytes(12);
  const cifrador = crypto.createCipheriv('aes-256-gcm', llave, iv);
  const cuerpo = Buffer.concat([cifrador.update(JSON.stringify(claro), 'utf8'), cifrador.final()]);
  return Buffer.concat([iv, cuerpo, cifrador.getAuthTag()]).toString('base64');
}

const llave = llaveDe(codigo);
const ahora = Date.now();

// Borrar desde fuera: se manda el id y el servidor deja una lapida, sin contenido.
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

const evento = { id: id || '', enc: cifrar(llave, claro), deleted: false, updatedAt: ahora };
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
// El servidor no puede devolver el titulo: lo unico que hay es el bloque.
if (guardado.title) {
  console.error('FALLO: el servidor devolvio el titulo en claro');
  process.exit(1);
}
console.log(guardado.id);
