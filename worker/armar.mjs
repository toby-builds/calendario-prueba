// Arma el modulo unico que se sube a Cloudflare: fcm.js + index.js, sin imports.
// Cloudflare recibe un solo archivo; el repo se queda con dos, que es como se mantiene.
import { readFileSync, writeFileSync } from 'node:fs';
const dir = new URL('.', import.meta.url).pathname;
const fcm = readFileSync(dir + 'fcm.js', 'utf8')
  .replace('export async function enviarAviso(', 'async function enviarAviso(');
const api = readFileSync(dir + 'index.js', 'utf8')
  .replace("import { enviarAviso } from './fcm.js';\n\n", '');
writeFileSync('/tmp/desplegar.js', fcm + '\n' + api);
console.log('listo /tmp/desplegar.js', (fcm + api).length, 'bytes');
