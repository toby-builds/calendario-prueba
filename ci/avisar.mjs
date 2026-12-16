// Manda un aviso real de Firebase, como lo hace el Worker, para probar el perro guardian.
// Uso: node ci/avisar.mjs <codigo>   (con FCM_SERVICE_ACCOUNT en el entorno)
import crypto from 'node:crypto';

const ALFABETO = '0123456789ABCDEFGHJKMNPQRSTVWXYZ';
const codigo = process.argv[2];
const BASE = 'http://127.0.0.1:8787';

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

const crudo = process.env.FCM_SERVICE_ACCOUNT;
if (!crudo) { console.error('FALLO: falta FCM_SERVICE_ACCOUNT'); process.exit(1); }
const cuenta = JSON.parse(crudo);
const llave = llaveDe(codigo);
const ahora = Date.now();
const claro = { startTS: ahora + 7200e3, endTS: ahora + 9000e3, title: 'Aviso del perro guardian', location: 'Casa', description: 'llego por Firebase', category: 'Personal', reminderMinutes: 15, flags: 0, scene: '' };

// 1) el evento entra al servidor cifrado, igual que si lo mandara Instinct
const cuerpo = await fetch(BASE + '/api/events', {
  method: 'POST',
  headers: { authorization: 'Bearer prueba', 'content-type': 'application/json' },
  body: JSON.stringify({ events: [{ id: '', enc: cifrar(llave, claro), deleted: false, updatedAt: ahora }] }),
});
if (!cuerpo.ok) { console.error('FALLO al crear el evento:', cuerpo.status); process.exit(1); }
const guardado = (await cuerpo.json()).events[0];
console.log('evento cifrado en el servidor id=' + guardado.id + ' titulo_en_claro=' + JSON.stringify(guardado.title ?? null));

// 2) el aviso, con el mismo formato que usa el Worker: datos, sin bloque notification
const b64url = (b) => Buffer.from(b).toString('base64').replace(/\+/g, '-').replace(/\//g, '_').replace(/=+$/, '');
const cabecera = b64url(JSON.stringify({ alg: 'RS256', typ: 'JWT' }));
const reclamos = b64url(JSON.stringify({
  iss: cuenta.client_email,
  scope: 'https://www.googleapis.com/auth/firebase.messaging',
  aud: 'https://oauth2.googleapis.com/token',
  iat: Math.floor(ahora / 1000),
  exp: Math.floor(ahora / 1000) + 3600,
}));
const firma = b64url(crypto.createSign('RSA-SHA256').update(cabecera + '.' + reclamos).sign(cuenta.private_key));
const tokenResp = await fetch('https://oauth2.googleapis.com/token', {
  method: 'POST',
  headers: { 'content-type': 'application/x-www-form-urlencoded' },
  body: 'grant_type=urn:ietf:params:oauth:grant-type:jwt-bearer&assertion=' + encodeURIComponent(cabecera + '.' + reclamos + '.' + firma),
});
if (!tokenResp.ok) { console.error('FALLO al pedir el token de Google:', tokenResp.status, (await tokenResp.text()).slice(0, 200)); process.exit(1); }
const token = (await tokenResp.json()).access_token;

const envio = await fetch('https://fcm.googleapis.com/v1/projects/' + cuenta.project_id + '/messages:send', {
  method: 'POST',
  headers: { authorization: 'Bearer ' + token, 'content-type': 'application/json; charset=utf-8' },
  body: JSON.stringify({ message: { topic: 'calendario', data: { eventos: JSON.stringify([guardado]) }, android: { priority: 'high', ttl: '3600s' } } }),
});
const texto = await envio.text();
if (!envio.ok) { console.error('FALLO al mandar el aviso:', envio.status, texto.slice(0, 300)); process.exit(1); }
console.log('aviso enviado: ' + texto.slice(0, 120));
console.log(guardado.id);
