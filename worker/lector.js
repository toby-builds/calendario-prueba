/**
 * Lector de capturas v2.
 *
 * Recibe una imagen (o solo su texto) y devuelve los eventos que hay en ella.
 * Reglas: un afiche es un evento; el titulo no es una etiqueta; la hora va en 24 h;
 * la hora de fin solo si esta escrita; nada inventado.
 *
 * Rutas:
 *   POST /leer     cuerpo = imagen (jpeg/png)      -> mira la imagen
 *   POST /ordenar  cuerpo = {"texto": "..."}       -> ordena el texto del OCR
 */

const REGLAS = `Eres el lector de imagenes de una app de calendario. Recibes una imagen (o el texto que se leyo de ella) y devuelves los eventos que hay.

Reglas:
1. Mira todo antes de responder. Puede ser un afiche, un papel escrito a mano, una programacion impresa, una captura de pantalla o la foto de una pizarra.
2. Un afiche o un aviso suele ser UN evento. Una programacion o una lista puede traer varios.
3. El titulo es lo que la persona diria al contarlo, no una etiqueta del cartel. Nunca "FECHA", "HORA", "LUGAR", "DIRECCION", "INFORMES" ni "PRECIO".
4. La fecha y la hora salen solo de lo que esta escrito.
5. La hora de fin SOLO se pone si la imagen la dice. Nunca supongas una duracion.
6. El lugar es el valor que acompana a LUGAR / DIRECCION / SEDE, sin la etiqueta.
7. Si un dato no aparece, dejalo vacio. Mejor vacio que inventado.
8. No escribas nombres propios que no esten en la imagen.
9. La hora va en 24 horas, de 00:00 a 23:59: "2:00 p. m." o "2 de la tarde" se escribe 14:00.
9b. Si la fecha no dice el ano, usa el ano de hoy. Hoy es \${HOY}. Nunca inventes un ano viejo.
10. Devuelve SOLO el JSON, sin explicaciones ni texto alrededor.

Formato exacto:
{"eventos":[{"titulo":"","fecha":"AAAA-MM-DD","hora_inicio":"HH:MM","hora_fin":"","lugar":"","todo_el_dia":false}]}`;

function reglas() {
  const hoy = new Date().toISOString().slice(0, 10);
  return REGLAS.replace("${HOY}", hoy);
}

const CORS = {
  "Access-Control-Allow-Origin": "*",
  "Access-Control-Allow-Headers": "Authorization, Content-Type",
  "Access-Control-Allow-Methods": "POST, OPTIONS",
};

function responder(cuerpo, codigo = 200) {
  return new Response(JSON.stringify(cuerpo), {
    status: codigo,
    headers: { "Content-Type": "application/json; charset=utf-8", ...CORS },
  });
}

function aMinutos(hora) {
  if (!hora || typeof hora !== "string") return null;
  const t = hora.trim().toLowerCase().replace("a. m.", "am").replace("p. m.", "pm").replace("a.m.", "am").replace("p.m.", "pm");
  const m = t.match(/(\d{1,2})(?:[:h.](\d{1,2}))?/);
  if (!m) return null;
  let h = parseInt(m[1], 10);
  const min = m[2] ? parseInt(m[2], 10) : 0;
  const resto = t.slice(m[0].length);
  const tarde = /pm|tarde/.test(resto);
  const noche = /noche/.test(resto);
  const manana = /am|manana|mañana|madrugada/.test(resto);
  if (!isFinite(h) || h < 0 || h > 23 || min < 0 || min > 59) return null;
  if ((tarde || noche) && manana) return null;
  if (h > 12 && (tarde || noche || manana)) return null;
  if (tarde && h >= 1 && h <= 11) h += 12;
  else if (noche && h >= 6 && h <= 11) h += 12;
  else if (noche && h === 12) h = 0;
  else if (manana && h === 12) h = 0;
  return h * 60 + min;
}

function aHHMM(minutos) {
  if (minutos === null) return "";
  const h = Math.floor(minutos / 60);
  const m = minutos % 60;
  return String(h).padStart(2, "0") + ":" + String(m).padStart(2, "0");
}

function limpiarEvento(e) {
  const titulo = String(e.titulo || e.t || "").trim().replace(/\s+/g, " ");
  let fecha = String(e.fecha || e.f || "").trim();
  if (!/^\d{4}-\d{2}-\d{2}$/.test(fecha)) {
    fecha = "";
  } else {
    // Un ano pasado casi siempre es el modelo rellenando: un afiche o una programacion que se
    // comparte es para lo que viene. Se pasa al ano de hoy sin tocar el dia ni el mes.
    // Un afiche o una programacion que se comparte es para lo que viene: si la fecha ya paso,
    // se pasa al ano siguiente sin tocar el dia ni el mes.
    const hoy = new Date().toISOString().slice(0, 10);
    let anio = parseInt(fecha.slice(0, 4), 10);
    while (fecha < hoy) {
      anio += 1;
      fecha = anio + fecha.slice(4);
    }
  }
  const inicioMin = aMinutos(String(e.hora_inicio || e.i || ""));
  const finMin = aMinutos(String(e.hora_fin || e.fin || ""));
  const lugar = String(e.lugar || e.l || "").trim().replace(/\s+/g, " ");
  const todoElDia = e.todo_el_dia === true || inicioMin === null;
  // Sin hora de inicio no hay hora de fin: no se inventa una duracion.
  const finValido = !todoElDia && finMin !== null && inicioMin !== null && finMin > inicioMin;
  return {
    titulo,
    fecha,
    hora_inicio: todoElDia ? "" : aHHMM(inicioMin),
    hora_fin: finValido ? aHHMM(finMin) : "",
    lugar,
    todo_el_dia: todoElDia,
  };
}

function leerJson(texto) {
  if (!texto) return [];
  // El modelo a veces devuelve ya el objeto en vez de una cadena.
  if (typeof texto === "object") {
    const lista0 = Array.isArray(texto.eventos) ? texto.eventos : Array.isArray(texto.e) ? texto.e : [];
    return lista0.map(limpiarEvento).filter((x) => x.titulo || x.fecha);
  }
  let limpio = String(texto).trim();
  const valla = limpio.match(/```(?:json)?\s*([\s\S]*?)```/);
  if (valla) limpio = valla[1].trim();
  const abre = limpio.indexOf("{");
  const cierra = limpio.lastIndexOf("}");
  if (abre < 0 || cierra <= abre) return [];
  try {
    const d = JSON.parse(limpio.slice(abre, cierra + 1));
    const lista = Array.isArray(d.eventos) ? d.eventos : Array.isArray(d.e) ? d.e : [];
    return lista.map(limpiarEvento).filter((x) => x.titulo || x.fecha);
  } catch (e) {
    return [];
  }
}

async function conTexto(env, texto) {
  const salida = await env.AI.run("@cf/mistralai/mistral-small-3.1-24b-instruct", {
    messages: [
      { role: "system", content: reglas() },
      { role: "user", content: "Texto leido de la imagen:\n" + texto },
    ],
    max_tokens: 700,
  });
  return { crudo: salida.response || "", eventos: leerJson(salida.response) };
}

function aBase64(bytes) {
  let s = "";
  for (let i = 0; i < bytes.length; i += 8192) {
    s += String.fromCharCode.apply(null, bytes.subarray(i, i + 8192));
  }
  return btoa(s);
}

async function conImagen(env, bytes, tipo) {
  const datos = "data:" + (tipo || "image/jpeg") + ";base64," + aBase64(bytes);
  const salida = await env.AI.run("@cf/mistralai/mistral-small-3.1-24b-instruct", {
    messages: [
      {
        role: "user",
        content: [
          { type: "text", text: reglas() },
          { type: "image_url", image_url: { url: datos } },
        ],
      },
    ],
    max_tokens: 700,
  });
  return { crudo: salida.response || "", eventos: leerJson(salida.response) };
}

export default {
  async fetch(request, env) {
    const url = new URL(request.url);
    if (request.method === "OPTIONS") {
      return new Response(null, { status: 204, headers: CORS });
    }
    if (request.method !== "POST") {
      return responder({ error: "usa POST", rutas: ["/leer", "/ordenar"] }, 405);
    }
    const inicio = Date.now();
    try {
      if (url.pathname === "/leer") {
        const bytes = new Uint8Array(await request.arrayBuffer());
        if (bytes.length < 100) return responder({ error: "imagen vacia", eventos: [] }, 400);
        const r = await conImagen(env, bytes, request.headers.get('Content-Type'));
        return responder({ eventos: r.eventos, crudo: r.crudo, ms_modelo: Date.now() - inicio, ms_total: Date.now() - inicio });
      }
      if (url.pathname === "/ordenar") {
        const cuerpo = await request.json().catch(() => ({}));
        const texto = String(cuerpo.texto || "").trim();
        if (!texto) return responder({ error: "texto vacio", eventos: [] }, 400);
        const r = await conTexto(env, texto);
        return responder({ eventos: r.eventos, crudo: r.crudo, ms_modelo: Date.now() - inicio, ms_total: Date.now() - inicio });
      }
      return responder({ error: "ruta desconocida", rutas: ["/leer", "/ordenar"] }, 404);
    } catch (e) {
      return responder({ error: String(e && e.message ? e.message : e), eventos: [] }, 500);
    }
  },
};
