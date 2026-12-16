// Vuelve a dejar el calendario como estaba antes del cifrado, a partir de la copia del punto
// de regreso. Manda los eventos en claro, en tandas de 40, con el mismo formato que usa la app.
//
// Uso: node ci/restaurar.mjs <archivo-export.json>
// Entorno: SYNC_BASE_URL y SYNC_TOKEN (por defecto, el servidor de mentira de las pruebas).
//
// Se usa solo para volver atras: la app vieja no sabe leer los eventos cifrados, asi que antes
// de abrirla hay que dejar el servidor otra vez en claro.
const archivo = process.argv[2];
if (!archivo) {
  console.error('FALLO: falta el archivo del export');
  process.exit(1);
}
const BASE = (process.env.SYNC_BASE_URL || 'http://127.0.0.1:8787').replace(/\/$/, '');
const TOKEN = process.env.SYNC_TOKEN || 'prueba';

const datos = JSON.parse(await (await import('node:fs/promises')).readFile(archivo, 'utf8'));
const eventos = Array.isArray(datos) ? datos : datos.events;
if (!Array.isArray(eventos) || eventos.length === 0) {
  console.error('FALLO: el export no trae eventos');
  process.exit(1);
}

let subidos = 0;
let fallos = 0;
for (let i = 0; i < eventos.length; i += 40) {
  const tanda = eventos.slice(i, i + 40).map((e) => ({
    id: e.id,
    startTS: e.startTS,
    endTS: e.endTS,
    title: e.title ?? '',
    location: e.location ?? '',
    description: e.description ?? '',
    category: e.category ?? '',
    reminderMinutes: e.reminderMinutes ?? 0,
    flags: e.flags ?? 0,
    scene: e.scene ?? '',
    deleted: Boolean(e.deleted),
    updatedAt: e.updatedAt ?? Date.now(),
  }));
  const respuesta = await fetch(BASE + '/api/events', {
    method: 'POST',
    headers: { authorization: 'Bearer ' + TOKEN, 'content-type': 'application/json' },
    body: JSON.stringify({ events: tanda }),
  });
  if (!respuesta.ok) {
    fallos += tanda.length;
    console.error('FALLO en la tanda', i, respuesta.status, (await respuesta.text()).slice(0, 200));
  } else {
    subidos += tanda.length;
  }
  process.stdout.write(`\rrestaurados ${subidos} de ${eventos.length}`);
}
process.stdout.write('\n');
console.log('restauracion terminada: subidos=' + subidos + ' fallos=' + fallos);
if (fallos > 0 || subidos !== eventos.length) {
  process.exit(1);
}
