// Web interface of the mini-TOS
// Server text is never written as HTML
'use strict';
(() => {
  const PUERTO_TERMINAL = 'ESTFG';
  const PUERTOS = {
    ESTFG: 'esta terminal', EGPSD: 'Port Said', MAPTM: 'Tánger Med', NLRTM: 'Róterdam', ITGIT: 'Gioia Tauro',
    GRPIR: 'El Pireo', SGSIN: 'Singapur', CNSHA: 'Shanghái', USNYC: 'Nueva York',
  };
  // Label colours of movements and states
  const MOVIMIENTOS = { DESCARGA: ['Descarga', 'azul'], CARGA: ['Carga', 'turquesa'], TRASLADO: ['Traslado', 'morado'] };
  const ESTADOS_ORDEN = {
    PENDIENTE: ['pendiente', 'gris', 'Pendiente'],
    ENVIADA: ['curso', 'azul', 'En el ECS'],
    CONFIRMADA: ['bien', 'verde', 'Confirmada'],
    FALLIDA: ['mal', 'rojo', 'Fallida'],
  };
  // Label colour of each EDIFACT type
  const TIPOS_EDI = { COPRAR: 'azul', BAPLIE: 'turquesa', COARRI: 'morado', CODECO: 'verde' };
  const ESTADOS_ESCALA = { PREVISTA: ['Prevista', 'gris'], EN_OPERACION: ['En operación', 'verde'], TERMINADA: ['Terminada', 'gris'] };
  // Colour of each container owner
  const PROPIETARIOS = { ALBU: '#dc631e', ATXU: '#0b9bb5', CTBU: '#973023', LVFU: '#a61b86', TFGU: '#2f55c8' };
  const COLOR_OTRO = '#7b8494';
  const AZUL = '#000078';
  // Colour of each port of discharge
  const COLOR_PUERTO = { ESTFG: '#2f55c8', EGPSD: '#dc631e', MAPTM: '#0b9bb5', NLRTM: '#973023', GRPIR: '#a61b86', ITGIT: '#e0b000' };
  const colorDePuerto = codigo => COLOR_PUERTO[codigo] || COLOR_OTRO;
  // Colours of the instances and servers
  const COLOR_INSTANCIA = [AZUL, '#0b9bb5'];
  const COLOR_SERVIDOR = ['#2f55c8', '#a61b86'];
  const SVG = 'http://www.w3.org/2000/svg';
  // Non-breaking space
  const ESPACIO = ' ';

  function poner(e, atributos, hijos) {
    const nombres = Object.keys(atributos || {});
    for (let i = 0; i < nombres.length; i++) {
      const nombre = nombres[i];
      const valor = atributos[nombre];
      if (valor === null || valor === undefined || valor === false) continue;
      if (nombre.startsWith('on')) e.addEventListener(nombre.slice(2), valor);
      else e.setAttribute(nombre, valor === true ? '' : valor);
    }
    const lista = hijos.flat(Infinity);
    for (let i = 0; i < lista.length; i++) {
      const hijo = lista[i];
      if (hijo === null || hijo === undefined || hijo === false) continue;
      e.append(hijo.nodeType ? hijo : document.createTextNode(String(hijo)));
    }
    return e;
  }
  const h = (etiqueta, atributos, ...hijos) => poner(document.createElement(etiqueta), atributos, hijos);
  const s = (etiqueta, atributos, ...hijos) => poner(document.createElementNS(SVG, etiqueta), atributos, hijos);
  const icono = (nombre, clase) =>
    s('svg', { class: 'icono' + (clase ? ' ' + clase : ''), 'aria-hidden': 'true', focusable: 'false' },
      s('use', { href: '#i-' + nombre }));

  const num = n => (n === null || n === undefined ? 'sin dato'
    : String(Math.round(n)).replace(/\B(?=(\d{3})+(?!\d))/g, ESPACIO));
  const dec = (n, cifras = 1) => (n === null || n === undefined ? 'sin dato' : n.toFixed(cifras).replace('.', ','));
  const fHora = new Intl.DateTimeFormat('es-ES', { hour: '2-digit', minute: '2-digit' });
  const fHoraSeg = new Intl.DateTimeFormat('es-ES', { hour: '2-digit', minute: '2-digit', second: '2-digit' });
  const fDia = new Intl.DateTimeFormat('es-ES', { weekday: 'short', day: 'numeric', month: 'short' });
  // Dates come in milliseconds since 1970
  const fecha = ms => new Date(ms);
  const hora = ms => (ms ? fHora.format(fecha(ms)) : 'sin dato');
  const horaSeg = ms => (ms ? fHoraSeg.format(fecha(ms)) : 'sin dato');
  const dia = ms => fDia.format(fecha(ms)).replace(',', '');
  const esHoy = ms => fecha(ms).toDateString() === new Date().toDateString();
  const momento = ms => (!ms ? 'sin dato' : esHoy(ms) ? horaSeg(ms) : `${dia(ms)}, ${hora(ms)}`);
  const puerto = codigo => (PUERTOS[codigo] ? `${PUERTOS[codigo]} (${codigo})` : codigo);

  function tipoDeContenedor(tipo) {
    const largo = { 2: '20 pies', 4: '40 pies', L: '45 pies' }[tipo[0]] || '';
    const alto = tipo[1] === '5' ? ' de cubo alto' : '';
    const uso = { G: 'carga general', R: 'frigorífico', T: 'cisterna', U: 'techo abierto', P: 'plataforma' }[tipo[2]] || '';
    return [largo + alto, uso].filter(Boolean).join(', ');
  }

  // Answers received from each server
  const respuestas = new Map();
  // Last requests with their server
  const peticiones = [];
  const reparto = { fallidas: 0, mayorCorte: 0, inicioCorte: 0 };

  // Logs a request for the P6 test
  function anotarPeticion(servidor) {
    const ahora = Date.now();
    peticiones.push({ instante: ahora, servidor });
    if (peticiones.length > 400) peticiones.shift();
    if (servidor) {
      respuestas.set(servidor, (respuestas.get(servidor) || 0) + 1);
      if (reparto.inicioCorte) reparto.mayorCorte = Math.max(reparto.mayorCorte, ahora - reparto.inicioCorte);
      reparto.inicioCorte = 0;
    } else {
      reparto.fallidas++;
      if (!reparto.inicioCorte) reparto.inicioCorte = ahora;
    }
  }

  async function api(ruta, cuerpo, espera = 8000) {
    const control = new AbortController();
    const limite = setTimeout(() => control.abort(), espera);
    try {
      const r = await fetch(ruta, {
        method: cuerpo ? 'POST' : 'GET',
        headers: cuerpo ? { 'Content-Type': 'application/json' } : {},
        body: cuerpo ? JSON.stringify(cuerpo) : undefined,
        cache: 'no-store',
        signal: control.signal,
      });
      let datos = null;
      try { datos = await r.json(); } catch (e) { datos = null; }
      const servidor = r.headers.get('X-Servidor');
      anotarPeticion(servidor);
      if (r.ok && datos !== null) return { ok: true, datos, servidor };
      const error = (datos && datos.error) || (r.status >= 502 && r.status <= 504
        ? `Ningún servidor de aplicación atiende la petición (código ${r.status}).`
        : `El servidor ha respondido con el código ${r.status}.`);
      return { ok: false, codigo: r.status, error, servidor };
    } catch (e) {
      anotarPeticion(null);
      return { ok: false, codigo: 0, error: 'El mini-TOS no responde.' };
    } finally {
      clearTimeout(limite);
    }
  }

  // Returns a card with a title
  function panel(titulo, opciones, ...contenido) {
    const o = opciones || {};
    return h('section', { class: 'panel' + (o.clase ? ' ' + o.clase : '') },
      h('header', null,
        h('div', null, h('h2', null, titulo), o.nota ? h('p', { class: 'nota' }, o.nota) : null),
        o.extremo ? h('div', { class: 'extremo' }, o.extremo) : null),
      h('div', { class: 'cuerpo' }, contenido));
  }

  function aviso(clase, texto, extra) {
    const nombre = clase === 'error' ? 'mal' : clase === 'bien' ? 'bien' : 'info';
    return h('div', { class: 'aviso aviso-' + clase, role: clase === 'error' ? 'alert' : 'status' },
      icono(nombre), h('p', null, texto, extra ? [' ', extra] : null));
  }

  // Returns the result of a check
  function veredicto(clase, texto) {
    const nombre = clase === 'error' ? 'mal' : clase === 'bien' ? 'bien' : 'info';
    return h('p', { class: 'aviso aviso-' + clase }, icono(nombre), h('span', null, texto));
  }

  function estado(nombreIcono, clase, texto) {
    return h('span', { class: 'estado estado-' + clase }, icono(nombreIcono), texto);
  }

  function etiqueta(color, texto, nombreIcono) {
    return h('span', { class: 'etiqueta etiqueta-' + color }, nombreIcono ? icono(nombreIcono) : null, texto);
  }

  function tabla(columnas, filas, vacio) {
    if (!filas.length) return h('p', { class: 'vacio' }, vacio);
    return h('div', { class: 'tabla-ancha' }, h('table', null,
      h('thead', null, h('tr', null, columnas.map(c => h('th', { scope: 'col', class: c.clase }, c.titulo)))),
      h('tbody', null, filas.map(f => h('tr', null, columnas.map(c => h('td', { class: c.clase }, c.valor(f))))))));
  }

  // Returns a figure with its label
  function cifra(rotulo, valor, detalle) {
    return h('div', null, h('dt', null, rotulo), h('dd', { class: 'valor' }, valor),
      detalle ? h('dd', { class: 'detalle' }, detalle) : null);
  }
  const sinCifra = texto => h('span', { class: 'sin-cifra' }, texto || 'sin dato');

  // Draws the indicator cards of a view
  function indicadores(elemento, lista) {
    elemento.replaceChildren(...lista.map(([rotulo, valor, detalle]) => {
      const tarjeta = cifra(rotulo, valor, detalle);
      tarjeta.className = 'indicador';
      return tarjeta;
    }));
  }

  function frases(elemento, lista) {
    elemento.replaceChildren(...lista.filter(Boolean).map(f => h('li', null, f)));
  }

  // Draws an element only if its data change
  const pintados = new WeakMap();
  function pintar(elemento, datos, construir) {
    const firma = String(JSON.stringify(datos));
    if (pintados.get(elemento) === firma) return false;
    pintados.set(elemento, firma);
    elemento.replaceChildren(...[construir()].flat(Infinity));
    return true;
  }

  // Returns the loading text of a card
  const espera = () => h('p', { class: 'vacio espera' }, 'Cargando.');

  // Returns the alert area of a view
  function zonaDeAvisos() {
    const zona = h('div', { class: 'avisos' });
    let actual = null;
    zona.mostrar = texto => {
      if (texto) {
        const esperas = document.querySelectorAll('main .espera');
        for (let i = 0; i < esperas.length; i++) esperas[i].textContent = 'Sin datos.';
      }
      if (texto === actual) return;
      actual = texto;
      zona.replaceChildren(...(texto ? [aviso('error', texto)] : []));
    };
    return zona;
  }

  const globo = document.getElementById('globo');
  function mostrarGlobo(elemento, punto) {
    globo.textContent = elemento.getAttribute('data-globo');
    globo.hidden = false;
    const caja = elemento.getBoundingClientRect();
    const g = globo.getBoundingClientRect();
    let x = punto ? punto.x + 14 : caja.left + caja.width / 2 - g.width / 2;
    let y = punto ? punto.y + 16 : caja.bottom + 8;
    x = Math.max(8, Math.min(x, window.innerWidth - g.width - 8));
    if (y + g.height > window.innerHeight - 8) y = (punto ? punto.y : caja.top) - g.height - 10;
    globo.style.left = x + 'px';
    globo.style.top = Math.max(8, y) + 'px';
  }
  const conGlobo = evento => (evento.target instanceof Element ? evento.target.closest('[data-globo]') : null);
  document.addEventListener('pointermove', e => {
    const elemento = e.pointerType === 'mouse' ? conGlobo(e) : null;
    if (elemento) mostrarGlobo(elemento, { x: e.clientX, y: e.clientY });
    else if (e.pointerType === 'mouse') globo.hidden = true;
  });
  document.addEventListener('focusin', e => { const el = conGlobo(e); if (el) mostrarGlobo(el); });
  document.addEventListener('focusout', () => { globo.hidden = true; });
  document.addEventListener('keydown', e => { if (e.key === 'Escape') globo.hidden = true; });
  window.addEventListener('scroll', () => { globo.hidden = true; }, { passive: true });

  function mezclar(color, otro, parte) {
    const canal = (c, i) => parseInt(c.slice(1 + 2 * i, 3 + 2 * i), 16);
    return '#' + [0, 1, 2].map(i => Math.round(canal(color, i) * (1 - parte) + canal(otro, i) * parte)
      .toString(16).padStart(2, '0')).join('');
  }
  const tonos = new Map();
  function tonosDe(propietario) {
    const clave = PROPIETARIOS[propietario] ? propietario : 'OTRO';
    if (!tonos.has(clave)) {
      const base = PROPIETARIOS[propietario] || COLOR_OTRO;
      tonos.set(clave, { clave, base, techo: mezclar(base, '#ffffff', 0.34), lado: mezclar(base, '#000000', 0.3), borde: mezclar(base, '#000000', 0.48) });
    }
    return tonos.get(clave);
  }

  // Relief of the container plates
  const definiciones = s('defs');
  const conChapa = Object.keys(PROPIETARIOS).concat('OTRO');
  for (let i = 0; i < conChapa.length; i++) {
    const t = tonosDe(conChapa[i]);
    definiciones.append(s('pattern', { id: 'chapa-' + t.clave, width: 4, height: 4, patternUnits: 'userSpaceOnUse' },
      s('rect', { width: 4, height: 4, fill: t.base }), s('rect', { width: 1, height: 4, fill: t.lado, opacity: 0.5 })));
  }
  // Pattern of the stretches without answer
  definiciones.append(s('pattern', { id: 'trama-corte', width: 6, height: 6, patternUnits: 'userSpaceOnUse', patternTransform: 'rotate(45)' },
    s('rect', { width: 6, height: 6, fill: '#ffd7d9' }), s('rect', { width: 2.2, height: 6, fill: '#da1e28' })));
  document.querySelector('.simbolos').append(definiciones);

  // Draws a container in perspective
  function contenedor(padre, x, y, m, propietario, conTecho, conLateral, texto) {
    const t = tonosDe(propietario);
    const ancho = m.w - m.hueco;
    const g = s('g', { class: 'cont', 'data-globo': texto || null, stroke: t.borde, 'stroke-width': 0.6, 'stroke-linejoin': 'round' });
    if (conLateral) g.append(s('path', { d: `M${x + ancho} ${y}l${m.dx} ${-m.dy}v${m.h}l${-m.dx} ${m.dy}z`, fill: t.lado }));
    if (conTecho) g.append(s('path', { d: `M${x} ${y}l${m.dx} ${-m.dy}h${ancho}l${-m.dx} ${m.dy}z`, fill: t.techo }));
    g.append(s('rect', { x, y, width: ancho, height: m.h, fill: m.chapa ? `url(#chapa-${t.clave})` : t.base }));
    padre.append(g);
  }

  const alturaDe = pila => pila.filter(Boolean).length;

  // Draws a grid of stacks from back to front
  function apilar(padre, pilas, x0, yBase, m, rotulo) {
    const filas = pilas[0] ? pilas[0].length : 0;
    for (let f = filas; f >= 1; f--) {
      for (let b = 1; b <= pilas.length; b++) {
        const pila = pilas[b - 1][f - 1];
        const altura = alturaDe(pila);
        const vecina = b < pilas.length ? alturaDe(pilas[b][f - 1]) : 0;
        for (let a = 1; a <= altura; a++) {
          contenedor(padre, x0 + (b - 1) * m.w + (f - 1) * m.dx, yBase - (f - 1) * m.dy - a * m.h, m,
            pila[a - 1], a === altura, a > vecina, rotulo ? rotulo(b, f, a, pila[a - 1]) : null);
        }
      }
    }
  }

  function leyendaPropietarios(cuenta) {
    const m = { w: 22, h: 9, dx: 4, dy: 3, hueco: 0, chapa: true };
    return Object.keys(PROPIETARIOS).map(p => {
      const dibujo = s('svg', { width: 28, height: 14, 'aria-hidden': 'true' });
      contenedor(dibujo, 1, 4, m, p, true, true);
      return h('li', null, dibujo, p, cuenta ? h('b', null, num(cuenta[p] || 0)) : null);
    });
  }

  const ACERO = '#4b566b';
  const ACERO_CLARO = '#98a2b5';

  function dibujarGrua(svg, g, xc, yq, enBuque) {
    const libre = g.escalaId === null || g.escalaId === undefined;
    const fx = 9, fy = 7;
    const yv = yq - 132;
    const linea = (x1, y1, x2, y2, color, ancho) => s('line', { x1, y1, x2, y2, stroke: color, 'stroke-width': ancho, 'stroke-linecap': 'square' });
    const grupo = s('g', {
      class: 'grua',
      'data-globo': `Grúa ${g.nombre}\n${libre ? 'Libre' : 'Trabajando' + (enBuque ? ' en ' + enBuque.buque : '')}\nMetro ${g.posicionMetro} del muelle`,
    });
    grupo.append(linea(xc - 22 + fx, yq - fy, xc - 22 + fx, yv - fy, ACERO_CLARO, 2.4), linea(xc + 22 + fx, yq - fy, xc + 22 + fx, yv - fy, ACERO_CLARO, 2.4),
      linea(xc - 22 + fx, yv - fy, xc + 22 + fx, yv - fy, ACERO_CLARO, 3), linea(xc - 22 + fx, yq - fy - 26, xc + 22 + fx, yq - fy - 26, ACERO_CLARO, 2));
    grupo.append(s('rect', { x: xc - 13 + fx, y: yv - fy - 14, width: 30, height: 13, fill: '#e3e7ee', stroke: ACERO, 'stroke-width': 1 }));
    const cima = { x: xc + 2, y: yv - 42 };
    const punta = libre ? { x: xc - 15, y: yv - 66 } : { x: xc - 34, y: yv + 27 };
    const cola = { x: xc + 2 * fx, y: yv - 2 * fy };
    grupo.append(linea(cima.x, cima.y, punta.x, punta.y, ACERO, 1.2), linea(cima.x, cima.y, cola.x, cola.y, ACERO, 1.2),
      linea(cola.x, cola.y, xc, yv, ACERO, 4), linea(xc, yv, punta.x, punta.y, ACERO, 4));
    if (!libre) {
      const cx = xc - 20, cy = yv + 16, yb = yq - 96;
      const m = { w: 26, h: 8, dx: 2.6, dy: 2.1, hueco: 0, chapa: true };
      grupo.append(linea(cx - 6, cy, cx - 6, yb, ACERO, 0.8), linea(cx + 6, cy, cx + 6, yb, ACERO, 0.8),
        s('rect', { x: cx - 5, y: cy - 4, width: 10, height: 5, fill: ACERO }), linea(cx - 12, yb, cx + 12, yb, ACERO, 2.4));
      contenedor(grupo, cx - 13, yb + 2, m, Object.keys(PROPIETARIOS)[g.nombre.charCodeAt(g.nombre.length - 1) % 5], true, true);
    }
    grupo.append(linea(xc - 22, yv, xc - 22 + fx, yv - fy, ACERO, 2.4), linea(xc + 22, yv, xc + 22 + fx, yv - fy, ACERO, 2.4),
      linea(xc - 22, yq, xc - 22, yv, ACERO, 3.2), linea(xc + 22, yq, xc + 22, yv, ACERO, 3.2),
      linea(xc - 24, yv, xc + 24, yv, ACERO, 4.4), linea(xc - 22, yq - 26, xc + 22, yq - 26, ACERO, 2.4),
      linea(xc - 22, yv, cima.x, cima.y, ACERO, 2), linea(xc + 22, yv, cima.x, cima.y, ACERO, 2));
    grupo.append(s('text', { class: 'rotulo-grua', x: libre ? punta.x + 4 : cima.x, y: (libre ? punta.y : cima.y) - 8, 'text-anchor': 'middle' },
      libre ? g.nombre + ', libre' : g.nombre));
    svg.append(grupo);
  }

  function dibujarBuque(svg, e, plano, x0, x1, yw) {
    const yd = yw - 30;
    const movimientos = `${num(e.movHechos)} de ${num(e.movPrevistos)} movimientos`;
    const enlace = s('a', {
      class: 'buque', href: '#/plano/' + e.id,
      'aria-label': `${e.buque}, viaje ${e.viaje}, atracado del metro ${e.desdeMetro} al ${e.hastaMetro}. ${movimientos}. Abrir su plano de carga.`,
      'data-globo': `${e.buque}, de ${e.naviera}\nViaje ${e.viaje}\nAtraque ${dia(e.atraque)}, ${hora(e.atraque)}\nSalida ${dia(e.salida)}, ${hora(e.salida)}\nMuelle del metro ${e.desdeMetro} al ${e.hastaMetro}\n${movimientos}`,
    });
    const filas = plano ? plano.filas : 6;
    const m = { w: 0, h: 9, dx: 2.6, dy: 2.1, hueco: 2, chapa: true };
    const fondoX = filas * m.dx, fondoY = filas * m.dy;
    const casco = `M${x0 + 12} ${yw}L${x0 + 2} ${yd + 8}V${yd}H${x1 - 74}l6 -7H${x1 - 2}Q${x1 - 7} ${yw - 9} ${x1 - 36} ${yw}Z`;
    const recorte = 'casco-' + e.id;
    enlace.append(s('path', { d: `M${x0 + 2} ${yd}l${fondoX} ${-fondoY}H${x1 - 74 + fondoX}l${-fondoX} ${fondoY}z`, fill: '#3d3d94' }),
      s('clipPath', { id: recorte }, s('path', { d: casco })),
      s('path', { class: 'casco', d: casco, fill: AZUL, stroke: AZUL, 'stroke-width': 1, 'stroke-linejoin': 'round' }),
      s('rect', { x: x0, y: yw - 5, width: x1 - x0, height: 5, fill: '#b23a2b', 'clip-path': `url(#${recorte})` }),
      s('text', { class: 'naviera', x: x0 + (x1 - x0) * 0.52, y: yd + 20, 'text-anchor': 'middle' }, e.naviera.toUpperCase()));
    const xp = x0 + 40;
    enlace.append(s('rect', { x: x0 + 16, y: yd - 40, width: 15, height: 40, fill: AZUL }),
      s('rect', { x: x0 + 16, y: yd - 34, width: 15, height: 6, fill: '#73edff' }),
      s('path', { d: `M${xp + 46} ${yd - 54}l8 -6v54l-8 6z`, fill: '#c9cfda' }),
      s('path', { d: `M${xp} ${yd - 54}l8 -6h46l-8 6z`, fill: '#ffffff', stroke: '#c9cfda', 'stroke-width': 0.6 }),
      s('rect', { x: xp, y: yd - 54, width: 46, height: 54, fill: '#f4f6f9', stroke: '#c9cfda', 'stroke-width': 0.6 }),
      s('rect', { x: xp - 7, y: yd - 64, width: 60, height: 10, fill: '#f4f6f9', stroke: '#c9cfda', 'stroke-width': 0.6 }),
      s('rect', { x: xp - 4, y: yd - 61, width: 54, height: 3.4, fill: '#1c2340' }),
      s('path', { d: `M${xp + 23} ${yd - 64}v-18m-7 6h14`, stroke: ACERO, 'stroke-width': 1.4, fill: 'none' }));
    for (let piso = 1; piso <= 5; piso++) {
      enlace.append(s('line', { x1: xp + 5, x2: xp + 41, y1: yd - 54 + piso * 9, y2: yd - 54 + piso * 9, stroke: '#1c2340', 'stroke-width': 2, 'stroke-dasharray': '3 2.4' }));
    }
    if (plano && plano.contenedores.length) {
      const desde = xp + 46 + 20, hasta = x1 - 74 - 6;
      m.w = Math.max(10, Math.min(40, Math.floor((hasta - desde) / plano.bahias)));
      const pilas = Array.from({ length: plano.bahias }, () => Array.from({ length: plano.filas }, () => []));
      for (let i = 0; i < plano.contenedores.length; i++) {
        const c = plano.contenedores[i];
        pilas[c.bahia - 1][c.fila - 1][c.altura - 1] = c.codigo.slice(0, 4);
      }
      const carga = s('g');
      apilar(carga, pilas, desde + (hasta - desde - m.w * plano.bahias) / 2, yd, m);
      enlace.append(carga);
    }
    svg.append(enlace,
      s('text', { class: 'rotulo-buque', x: x0 + 12, y: yw + 19 }, e.buque),
      s('text', { class: 'rotulo-viaje', x: x0 + 12, y: yw + 36 }, `${e.viaje}, ${movimientos}`));
  }

  function dibujarMuelle(cont, muelle, planos) {
    const ancho = Math.max(880, Math.floor(cont.clientWidth));
    const alto = 318, margen = 36;
    const yw = 244, yq = yw - 12;
    const x = metros => margen + metros / muelle.longitudMuelle * (ancho - 2 * margen);
    const atracados = muelle.escalas.filter(e => e.estado === 'EN_OPERACION');
    const svg = s('svg', {
      width: ancho, height: alto, viewBox: `0 0 ${ancho} ${alto}`, role: 'group',
      'aria-label': `Muelle de ${muelle.longitudMuelle} metros visto desde el mar, con ${atracados.length === 1 ? 'un buque atracado' : atracados.length + ' buques atracados'} y ${muelle.gruas.length} grúas.`,
    });
    svg.append(s('rect', { x: 0, y: yw, width: ancho, height: 44, fill: '#d9f8ff' }));
    for (let i = 0; i < ancho / 46; i++) {
      const ox = (i * 131) % ancho, oy = yw + 9 + (i * 17) % 30;
      svg.append(s('line', { x1: ox, x2: ox + 16, y1: oy, y2: oy, stroke: '#a8e8f6', 'stroke-width': 1.2 }));
    }
    const yr = yw + 44;
    svg.append(s('line', { x1: x(0), x2: x(muelle.longitudMuelle), y1: yr, y2: yr, stroke: '#8d93a1' }));
    for (let metros = 0; metros <= muelle.longitudMuelle; metros += 50) {
      const cien = metros % 100 === 0;
      svg.append(s('line', { x1: x(metros), x2: x(metros), y1: yr, y2: yr + (cien ? 7 : 4), stroke: '#8d93a1' }));
      if (cien) svg.append(s('text', { class: 'metros', x: x(metros), y: yr + 21, 'text-anchor': 'middle' }, metros === muelle.longitudMuelle ? `${metros} m` : metros));
    }
    svg.append(s('rect', { x: 0, y: yq - 8, width: ancho, height: 8, fill: '#e3e7ee' }),
      s('rect', { x: 0, y: yq, width: ancho, height: yw - yq, fill: '#aab2c0' }),
      s('rect', { x: 0, y: yq, width: ancho, height: 2, fill: '#7d8798' }));
    for (let metros = 10; metros < muelle.longitudMuelle; metros += 20) {
      svg.append(s('rect', { x: x(metros) - 1.5, y: yq + 3, width: 3, height: 7, fill: '#5c6578' }));
    }
    const escalaDe = id => muelle.escalas.find(e => e.id === id);
    const anterior = new Map();
    const gruas = muelle.gruas.slice().sort((a, b) => a.posicionMetro - b.posicionMetro);
    for (let i = 0; i < gruas.length; i++) {
      const g = gruas[i];
      const e = escalaDe(g.escalaId);
      let xc = x(g.posicionMetro);
      if (e) {
        xc = Math.min(Math.max(xc, x(e.desdeMetro) + 170), x(e.hastaMetro) - 75);
        if (anterior.has(e.id)) xc = Math.max(xc, anterior.get(e.id) + 58);
        anterior.set(e.id, xc);
      }
      dibujarGrua(svg, g, xc, yq, e);
    }
    for (let i = 0; i < atracados.length; i++) {
      const e = atracados[i];
      dibujarBuque(svg, e, planos.get(e.id), x(e.desdeMetro), x(e.hastaMetro), yw);
    }
    if (!atracados.length) {
      svg.append(s('text', { class: 'sin-buques', x: ancho / 2, y: yw + 26, 'text-anchor': 'middle' }, 'No hay buques atracados.'));
    }
    cont.replaceChildren(svg);
  }

  function dibujarBloque(figura, b) {
    const hueco = figura.querySelector('div');
    const ancho = Math.max(240, Math.floor(hueco.clientWidth));
    const w = Math.max(9, Math.min(34, Math.floor((ancho - 6) / (b.bahias + b.filas * 0.22))));
    const m = { w, h: Math.max(4, Math.round(w * 0.42)), dx: w * 0.22, dy: w * 0.17, hueco: 1, chapa: w >= 20 };
    const fondoX = b.filas * m.dx, fondoY = b.filas * m.dy;
    const alto = Math.ceil(b.alturaMaxima * m.h + fondoY + 24);
    const x0 = 2, yBase = alto - 18;
    const svg = s('svg', {
      width: ancho, height: alto, viewBox: `0 0 ${ancho} ${alto}`, role: 'img',
      'aria-label': `Bloque ${b.bloque}, con ${num(b.contenedores)} contenedores apilados en ${b.bahias} bahías y ${b.filas} filas.`,
    });
    svg.append(s('path', { d: `M${x0} ${yBase}h${b.bahias * m.w}l${fondoX} ${-fondoY}h${-b.bahias * m.w}z`, fill: '#f1f3f6', stroke: '#cfd5df' }));
    const marcas = [1, 5, 10, 15, 20];
    for (let i = 0; i < marcas.length; i++) {
      const n = marcas[i];
      if (n <= b.bahias) svg.append(s('text', { x: x0 + (n - 0.5) * m.w, y: yBase + 13, 'text-anchor': 'middle' }, n));
    }
    apilar(svg, b.pilas, x0, yBase, m, (bahia, fila, altura, propietario) =>
      `Bloque ${b.bloque}, bahía ${bahia}, fila ${fila}, altura ${altura}\nContenedor de ${propietario}`);
    hueco.replaceChildren(svg);
  }

  const columnasOrden = {
    numero: { titulo: 'Orden', valor: o => o.numero },
    contenedor: { titulo: 'Contenedor', valor: o => h('span', { class: 'codigo' }, o.contenedor) },
    movimiento: {
      titulo: 'Movimiento',
      valor: o => (MOVIMIENTOS[o.movimiento] ? etiqueta(MOVIMIENTOS[o.movimiento][1], MOVIMIENTOS[o.movimiento][0]) : o.movimiento),
    },
    bloque: { titulo: 'Bloque', valor: o => o.bloque },
    equipo: { titulo: 'Equipo', valor: o => o.equipo || h('span', { class: 'tenue' }, 'sin asignar') },
    estado: {
      titulo: 'Estado',
      valor: o => (ESTADOS_ORDEN[o.estado] ? etiqueta(ESTADOS_ORDEN[o.estado][1], ESTADOS_ORDEN[o.estado][2], ESTADOS_ORDEN[o.estado][0]) : o.estado),
    },
    creada: { titulo: 'Creada', clase: 'sin-salto', valor: o => momento(o.creada) },
    confirmacion: {
      titulo: 'Confirmación', clase: 'sin-salto',
      valor: o => (o.confirmada ? `en ${dec((o.confirmada - o.creada) / 1000)} s` : h('span', { class: 'tenue' }, 'sin confirmar')),
    },
    servidor: { titulo: 'Servidor', valor: o => o.servidor },
  };
  const columnas = (...nombres) => nombres.map(n => columnasOrden[n]);

  function vistaMuelle(raiz) {
    const avisos = zonaDeAvisos();
    const cifras = h('dl', { class: 'indicadores' });
    const escena = h('div', { class: 'escena' }, espera());
    const escalas = h('div', null, espera());
    const ultimas = h('div', null, espera());
    const notaMuelle = h('span');
    const notaPatio = h('span');
    const bloques = h('div', { class: 'bloques' }, espera());
    const leyendaPatio = h('ul', { class: 'leyenda', 'aria-label': 'Contenedores del patio por propietario' });
    raiz.append(avisos, cifras,
      panel('Línea de atraque', {
        nota: notaMuelle,
        extremo: h('ul', { class: 'leyenda', 'aria-label': 'Color de los contenedores según su propietario' }, leyendaPropietarios()),
      }, escena),
      panel('Patio', { nota: notaPatio, extremo: leyendaPatio }, bloques),
      panel('Escalas', { clase: 'panel-tabla' }, escalas),
      panel('Últimas órdenes de trabajo', { clase: 'panel-tabla' }, ultimas));

    let muelle = null;
    let patio = null;
    let huellaMuelle = '';
    let huellaPatio = '';
    let vuelta = 0;
    const planos = new Map();
    const figuras = new Map();
    let anchoEscena = 0;
    let anchoPatio = 0;

    function pintarEscena() {
      if (muelle) dibujarMuelle(escena, muelle, planos);
      anchoEscena = escena.clientWidth;
    }
    function pintarPatio() {
      if (!patio) return;
      const esperas = bloques.querySelectorAll('.espera');
      for (let i = 0; i < esperas.length; i++) esperas[i].remove();
      for (let i = 0; i < patio.bloques.length; i++) {
        const b = patio.bloques[i];
        if (!figuras.has(b.bloque)) {
          const figura = h('figure', { class: 'bloque' }, h('figcaption', null, h('b', null, 'Bloque ' + b.bloque), h('span')), h('div'));
          figuras.set(b.bloque, figura);
          bloques.append(figura);
        }
        const figura = figuras.get(b.bloque);
        figura.querySelector('span').textContent = `${num(b.contenedores)} contenedores`;
        dibujarBloque(figura, b);
      }
      anchoPatio = bloques.clientWidth;
    }
    const observador = new ResizeObserver(() => {
      if (escena.clientWidth !== anchoEscena) pintarEscena();
      if (bloques.clientWidth !== anchoPatio) pintarPatio();
    });
    observador.observe(escena);
    observador.observe(bloques);

    return {
      intervalo: 5000,
      desmontar: () => observador.disconnect(),
      async refrescar(vigente) {
        const [m, o, p] = await Promise.all([api('/api/muelle'), api('/api/ordenes'),
          vuelta++ % 6 === 0 ? api('/api/patio') : null]);
        if (!vigente()) return;
        avisos.mostrar(m.ok ? null : m.error);
        if (p && p.ok) patio = p.datos;
        if (m.ok) {
          muelle = m.datos;
          const i = muelle.indicadores;
          indicadores(cifras, [
            ['Buques atracados', num(i.buquesAtracados), `ocupan el ${num(i.ocupacionMuelle)}${ESPACIO}% del muelle`],
            ['Movimientos hechos', num(i.movimientosHechos), `de ${num(i.movimientosPrevistos)} previstos`],
            ['Grúas trabajando', num(i.gruasAsignadas), `${num(i.movimientosHoraGrua)} movimientos/h por grúa`],
            ['Ocupación del patio', patio ? `${Math.round(100 * patio.contenedores / patio.capacidad)}${ESPACIO}%` : sinCifra(),
              patio ? `${num(patio.teu)} TEU en el patio` : null],
            ['Órdenes sin confirmar', num(i.ordenesSinConfirmar), 'pendientes o en el ECS'],
          ]);
          notaMuelle.textContent = `${num(muelle.longitudMuelle)} m de línea de atraque y ${num(muelle.gruas.length)} grúas STS`;
          const atracados = muelle.escalas.filter(e => e.estado === 'EN_OPERACION');
          const faltan = atracados.filter(e => !planos.has(e.id) || vuelta % 6 === 1);
          const recibidos = await Promise.all(faltan.map(e => api(`/api/escalas/${e.id}/plano`)));
          if (!vigente()) return;
          for (let n = 0; n < recibidos.length; n++) {
            if (recibidos[n].ok) planos.set(faltan[n].id, recibidos[n].datos);
          }
          const huella = JSON.stringify([muelle.escalas, muelle.gruas, [...planos].map(([id, x]) => [id, x.contenedores.length])]);
          if (huella !== huellaMuelle) {
            huellaMuelle = huella;
            pintarEscena();
          }
          pintar(escalas, muelle.escalas, () => tabla([
            { titulo: 'Buque', valor: e => h('a', { href: '#/plano/' + e.id }, e.buque) },
            { titulo: 'Viaje', valor: e => e.viaje },
            { titulo: 'Estado', valor: e => etiqueta(ESTADOS_ESCALA[e.estado][1], ESTADOS_ESCALA[e.estado][0]) },
            { titulo: 'Atraque', clase: 'sin-salto', valor: e => `${dia(e.atraque)}, ${hora(e.atraque)}` },
            { titulo: 'Salida', clase: 'sin-salto', valor: e => `${dia(e.salida)}, ${hora(e.salida)}` },
            { titulo: 'Muelle', clase: 'sin-salto', valor: e => `${e.desdeMetro} a ${e.hastaMetro} m` },
            { titulo: 'Movimientos', clase: 'num sin-salto', valor: e => `${num(e.movHechos)} de ${num(e.movPrevistos)}` },
          ], muelle.escalas, 'No hay escalas.'));
        }
        if (p && p.ok) {
          notaPatio.textContent = `${num(patio.contenedores)} contenedores, el ${Math.round(100 * patio.contenedores / patio.capacidad)}${ESPACIO}% de la capacidad`;
          const huella = JSON.stringify(patio.bloques);
          if (huella !== huellaPatio) {
            huellaPatio = huella;
            const cuenta = {};
            for (let b = 0; b < patio.bloques.length; b++) {
              const pilas = patio.bloques[b].pilas;
              for (let bahia = 0; bahia < pilas.length; bahia++) {
                for (let fila = 0; fila < pilas[bahia].length; fila++) {
                  for (let altura = 0; altura < pilas[bahia][fila].length; altura++) {
                    const propietario = pilas[bahia][fila][altura];
                    if (propietario) cuenta[propietario] = (cuenta[propietario] || 0) + 1;
                  }
                }
              }
            }
            leyendaPatio.replaceChildren(...leyendaPropietarios(cuenta));
            pintarPatio();
          }
        }
        if (o.ok) {
          const cinco = o.datos.ordenes.slice(0, 5);
          pintar(ultimas, cinco, () => tabla(columnas('numero', 'contenedor', 'movimiento', 'bloque', 'equipo', 'estado', 'creada', 'servidor'),
            cinco, 'Todavía no hay órdenes de trabajo.'));
        }
      },
    };
  }

  function vistaPlano(raiz, argumento) {
    let escalaId = /^\d+$/.test(argumento || '') ? Number(argumento) : null;
    let elegido = null;
    let filtro = null;
    let plano = null;
    const avisos = zonaDeAvisos();
    const nombre = h('span', null, 'Bahías del buque');
    const nota = h('span');
    const pestanas = h('nav', { class: 'pestanas', 'aria-label': 'Escalas' });
    const bahias = h('div', { class: 'bahias' }, espera());
    const puertos = h('ul', { class: 'puertos' });
    const ficha = h('div', { class: 'ficha' });
    const resultado = h('div', { 'aria-live': 'polite' });
    raiz.append(avisos,
      h('div', { class: 'rejilla-plano' },
        h('section', { class: 'panel' },
          h('header', null, h('div', null, h('h2', null, nombre), h('p', { class: 'nota' }, nota))),
          pestanas,
          h('div', { class: 'cuerpo' }, bahias)),
        h('div', { class: 'plano-lado' },
          panel('Puertos de descarga', { clase: 'panel-tabla' }, puertos),
          panel('Contenedor', null, ficha, resultado))));

    function pintarFicha() {
      if (!elegido) {
        ficha.replaceChildren(h('p', { class: 'tenue' }, 'Elige un contenedor del plano.'));
        return;
      }
      const c = elegido;
      const boton = h('button', { class: 'boton boton-primario', type: 'button' }, 'Ordenar la descarga');
      boton.addEventListener('click', async () => {
        boton.disabled = true;
        const r = await api('/api/ordenes', { contenedor: c.codigo, movimiento: 'DESCARGA' });
        boton.disabled = false;
        resultado.replaceChildren(r.ok
          ? aviso('bien', `Orden ${r.datos.numero} creada para ${c.codigo}.`, h('a', { href: '#/ordenes' }, 'Ver las órdenes'))
          : aviso('error', r.error));
      });
      ficha.replaceChildren(h('dl', null,
        h('dt', null, 'Código'), h('dd', { class: 'codigo' }, c.codigo),
        h('dt', null, 'Tipo'), h('dd', null, `${c.tipo}, ${tipoDeContenedor(c.tipo)}`),
        h('dt', null, 'Peso'), h('dd', null, `${dec(c.pesoKg / 1000)} t`),
        h('dt', null, 'Descarga'), h('dd', null, puerto(c.puertoDescarga)),
        h('dt', null, 'Posición'), h('dd', null, `Bahía ${c.bahia}, fila ${c.fila}, altura ${c.altura}`)), boton);
    }

    function pintarPlano() {
      const p = plano;
      const total = p.contenedores.length;
      const aqui = p.contenedores.filter(c => c.puertoDescarga === PUERTO_TERMINAL).length;
      nombre.textContent = `${p.escala.buque}, viaje ${p.escala.viaje}`;
      nota.textContent = total ? `${num(total)} contenedores a bordo (${num(p.teu)} TEU), ${num(aqui)} para esta terminal` : '';
      if (!total) {
        bahias.replaceChildren(h('p', { class: 'vacio' }, `${p.escala.buque} no tiene contenedores a bordo.`));
        puertos.replaceChildren(h('li', { class: 'tenue' }, 'Sin contenedores a bordo.'));
        return;
      }
      const sitio = new Map(p.contenedores.map(c => [`${c.bahia}-${c.fila}-${c.altura}`, c]));
      const lista = [];
      for (let b = 1; b <= p.bahias; b++) {
        const celdas = h('div', { class: 'celdas', style: `--filas:${p.filas}` });
        for (let a = p.alturas; a >= 1; a--) {
          for (let f = 1; f <= p.filas; f++) {
            const c = sitio.get(`${b}-${f}-${a}`);
            if (!c) { celdas.append(h('span', { class: 'hueco' })); continue; }
            const celda = h('button', {
              type: 'button',
              class: 'celda' + (filtro && filtro !== c.puertoDescarga ? ' atenuada' : ''),
              style: '--color:' + colorDePuerto(c.puertoDescarga),
              'aria-pressed': elegido && elegido.codigo === c.codigo ? 'true' : 'false',
              'aria-label': `${c.codigo}, descarga en ${puerto(c.puertoDescarga)}, posición ${c.posicion}`,
              'data-globo': `${c.codigo}\nDescarga en ${puerto(c.puertoDescarga)}\n${c.tipo}, VGM ${dec(c.pesoKg / 1000)} t\nPosición ${c.posicion} (bahía, fila, altura)`,
            });
            celda.addEventListener('click', () => {
              elegido = c;
              resultado.replaceChildren();
              const pulsadas = bahias.querySelectorAll('.celda[aria-pressed="true"]');
              for (let i = 0; i < pulsadas.length; i++) pulsadas[i].setAttribute('aria-pressed', 'false');
              celda.setAttribute('aria-pressed', 'true');
              pintarFicha();
            });
            celdas.append(celda);
          }
        }
        const seccion = s('svg', { class: 'casco-seccion', viewBox: '0 0 200 24', preserveAspectRatio: 'none', 'aria-hidden': 'true' },
          s('path', { d: 'M0 0H200V7Q200 24 170 24H30Q0 24 0 7Z', fill: AZUL }));
        lista.push(h('section', { class: 'bahia' }, h('h3', null, 'Bahía ' + b), celdas, seccion));
      }
      bahias.replaceChildren(...lista);
      puertos.replaceChildren(...p.puertos.map(x => {
        const boton = h('button', { type: 'button', 'data-puerto': x.puerto, 'aria-pressed': filtro === x.puerto ? 'true' : 'false' },
          h('i', { style: '--color:' + colorDePuerto(x.puerto) }),
          h('span', null, h('b', null, x.puerto.slice(2)), ' ', x.puerto === PUERTO_TERMINAL ? 'Esta terminal' : (PUERTOS[x.puerto] || x.puerto)),
          h('span', { class: 'cuenta' }, num(x.contenedores)));
        boton.addEventListener('click', () => {
          filtro = filtro === x.puerto ? null : x.puerto;
          pintarPlano();
          const nuevo = puertos.querySelector(`button[data-puerto="${x.puerto}"]`);
          if (nuevo) nuevo.focus();
        });
        return h('li', null, boton);
      }));
    }

    pintarFicha();
    return {
      intervalo: 15000,
      async refrescar(vigente) {
        const m = await api('/api/muelle');
        if (!vigente()) return;
        if (!m.ok) { avisos.mostrar(m.error); return; }
        const escalas = m.datos.escalas;
        if (escalaId === null && escalas.length) {
          escalaId = (escalas.find(e => e.estado === 'EN_OPERACION') || escalas[0]).id;
          history.replaceState(null, '', '#/plano/' + escalaId);
        }
        pintar(pestanas, [escalas.map(e => [e.id, e.buque]), escalaId], () => escalas.map(e => h('a', {
          href: '#/plano/' + e.id, 'aria-current': e.id === escalaId ? 'true' : null,
        }, e.buque)));
        if (escalaId === null) {
          avisos.mostrar(null);
          bahias.replaceChildren(h('p', { class: 'vacio' }, 'No hay escalas.'));
          return;
        }
        const r = await api(`/api/escalas/${escalaId}/plano`);
        if (!vigente()) return;
        avisos.mostrar(r.ok ? null : r.error);
        if (!r.ok) return;
        const cambia = !plano || JSON.stringify(plano.contenedores) !== JSON.stringify(r.datos.contenedores);
        plano = r.datos;
        if (cambia) pintarPlano();
      },
    };
  }

  function vistaOrdenes(raiz) {
    const avisos = zonaDeAvisos();
    const recuento = h('ul', { class: 'recuento', 'aria-label': 'Órdenes por estado' });
    const lista = h('div', null, espera());
    const resultado = h('div', { 'aria-live': 'polite' });
    const codigo = h('input', { id: 'orden-contenedor', name: 'contenedor', type: 'text', maxlength: 13, size: 16,
      autocomplete: 'off', spellcheck: 'false', required: true, placeholder: 'TFGU1000136' });
    const movimiento = h('select', { id: 'orden-movimiento', name: 'movimiento' },
      Object.entries(MOVIMIENTOS).map(([valor, [texto]]) => h('option', { value: valor }, texto)));
    const enviar = h('button', { class: 'boton boton-primario', type: 'submit' }, 'Crear la orden');
    const formulario = h('form', { class: 'formulario', novalidate: true },
      h('div', { class: 'campo' }, h('label', { for: 'orden-contenedor' }, 'Contenedor (ISO 6346)'), codigo),
      h('div', { class: 'campo' }, h('label', { for: 'orden-movimiento' }, 'Movimiento'), movimiento),
      enviar);
    let refrescarYa = () => {};
    formulario.addEventListener('submit', async e => {
      e.preventDefault();
      const valor = codigo.value.toUpperCase().replace(/[^A-Z0-9]/g, '');
      if (!valor) {
        resultado.replaceChildren(aviso('error', 'Escribe el código del contenedor.'));
        codigo.focus();
        return;
      }
      enviar.disabled = true;
      const r = await api('/api/ordenes', { contenedor: valor, movimiento: movimiento.value });
      enviar.disabled = false;
      if (r.ok) {
        resultado.replaceChildren(aviso('bien', `Orden ${r.datos.numero} creada para ${r.datos.contenedor}.`));
        codigo.value = '';
        refrescarYa();
      } else {
        resultado.replaceChildren(aviso('error', r.error));
        codigo.focus();
      }
    });
    raiz.append(avisos,
      panel('Nueva orden', { nota: 'Se guarda en TOSDB y se publica en el topic tos.ordenes' }, formulario, resultado),
      panel('Últimas órdenes', { clase: 'panel-tabla', extremo: recuento }, lista));

    return {
      intervalo: 2000,
      alRefrescar(f) { refrescarYa = f; },
      async refrescar(vigente) {
        const r = await api('/api/ordenes');
        if (!vigente()) return;
        avisos.mostrar(r.ok ? null : r.error);
        if (!r.ok) return;
        const c = r.datos.resumen;
        frases(recuento, [
          [h('b', null, num(c.pendientes)), c.pendientes === 1 ? ' pendiente de enviar' : ' pendientes de enviar'],
          [h('b', null, num(c.enviadas)), ' en el ECS'],
          [h('b', null, num(c.confirmadas)), c.confirmadas === 1 ? ' confirmada' : ' confirmadas'],
          [h('b', null, num(c.fallidas)), c.fallidas === 1 ? ' fallida' : ' fallidas'],
        ]);
        pintar(lista, r.datos.ordenes, () => tabla(
          columnas('numero', 'contenedor', 'movimiento', 'bloque', 'equipo', 'estado', 'creada', 'confirmacion', 'servidor'),
          r.datos.ordenes, 'Todavía no hay órdenes de trabajo.'));
      },
    };
  }

  function vistaEdi(raiz) {
    const avisos = zonaDeAvisos();
    const cifras = h('dl', { class: 'indicadores' });
    const mensajes = h('div', null, espera());
    const rechazos = h('div', null, espera());
    raiz.append(avisos, cifras,
      panel('Mensajes registrados', { clase: 'panel-tabla', nota: 'Cada intercambio se registra una sola vez' }, mensajes),
      panel('Ficheros rechazados', { clase: 'panel-tabla', nota: 'Duplicados y ficheros que no son válidos' }, rechazos));
    return {
      intervalo: 3000,
      async refrescar(vigente) {
        const r = await api('/api/edi');
        if (!vigente()) return;
        avisos.mostrar(r.ok ? null : r.error);
        if (!r.ok) return;
        const c = r.datos.resumen;
        indicadores(cifras, [
          ['Mensajes registrados', num(c.registrados),
            c.porServidor.length ? c.porServidor.map(x => `${num(x.mensajes)} por ${x.servidor}`).join(' y ') : null],
          ['Ficheros rechazados', num(c.rechazados), null],
          ['En la carpeta de entrada', num(c.enEntrada), 'pendientes de procesar'],
          ['En curso', num(c.enCurso), 'reservados por un servidor'],
        ]);
        pintar(mensajes, r.datos.mensajes, () => tabla([
          { titulo: 'Recibido', clase: 'sin-salto', valor: m => momento(m.recibido) },
          { titulo: 'Referencia', valor: m => h('span', { class: 'codigo' }, m.referencia) },
          { titulo: 'Emisor', valor: m => m.emisor },
          { titulo: 'Tipo', valor: m => etiqueta(TIPOS_EDI[m.tipo] || 'gris', m.tipo) },
          { titulo: 'Viaje', valor: m => m.viaje || h('span', { class: 'tenue' }, 'sin viaje') },
          { titulo: 'Contenedores', clase: 'num', valor: m => num(m.contenedores) },
          { titulo: 'Fichero', valor: m => h('span', { class: 'codigo' }, m.fichero) },
          { titulo: 'Servidor', valor: m => m.servidor },
        ], r.datos.mensajes, 'El buzón no ha recibido mensajes.'));
        pintar(rechazos, r.datos.rechazos, () => tabla([
          { titulo: 'Instante', clase: 'sin-salto', valor: x => momento(x.instante) },
          { titulo: 'Fichero', valor: x => h('span', { class: 'codigo' }, x.fichero) },
          { titulo: 'Motivo', valor: x => x.motivo },
          { titulo: 'Servidor', valor: x => x.servidor },
        ], r.datos.rechazos, 'Ningún fichero rechazado.'));
      },
    };
  }

  const TRAMA = 'url(#trama-corte)';
  // Colour of an instance or server by its number
  const colorPorNumero = (nombre, colores) => colores[Number((/(\d+)$/.exec(nombre) || [])[1]) - 1] || COLOR_OTRO;

  // Draws the strip of the P5 test
  function dibujarTiraP5(cont, p5, ahora) {
    const ancho = Math.max(260, Math.floor(cont.clientWidth));
    const arriba = 20, alto = 36;
    const ultimas = p5.ultimas;
    const fin = p5.activa || !ultimas.length ? ahora : ultimas[0].instante;
    const ventana = Math.max(60000, ultimas.length ? fin - ultimas[ultimas.length - 1].instante : 0);
    const x = t => 1 + (1 - (fin - t) / ventana) * (ancho - 2);
    const svg = s('svg', {
      width: ancho, height: arriba + alto + 20, viewBox: `0 0 ${ancho} ${arriba + alto + 20}`, role: 'img',
      'aria-label': 'Últimas transacciones de la serie, con el color de la instancia que atendió cada una.',
    });
    svg.append(s('rect', { x: 0, y: arriba, width: ancho, height: alto, fill: '#f2f4f8' }));
    const corte = (desde, hasta) => {
      const xa = x(desde) + 2.5, xb = x(hasta) - 2.5;
      if (xb - xa < 2) return;
      svg.append(s('rect', { x: xa, y: arriba, width: xb - xa, height: alto, fill: TRAMA }),
        s('text', { class: 'corte-texto', x: (xa + xb) / 2, y: arriba - 6, 'text-anchor': 'middle' }, `${dec((hasta - desde) / 1000)}${ESPACIO}s`));
    };
    const recientes = ultimas.filter(t => fin - t.instante <= ventana).sort((a, b) => a.n - b.n);
    for (let i = 0; i < recientes.length; i++) {
      const t = recientes[i];
      const anterior = recientes[i - 1];
      if (anterior && t.instante - anterior.instante >= 2000) corte(anterior.instante, t.instante);
      svg.append(s('rect', {
        x: x(t.instante) - 1.25, y: arriba, width: 2.5, height: alto, fill: colorPorNumero(t.instancia, COLOR_INSTANCIA),
        'data-globo': `Transacción ${num(t.n)}\n${horaSeg(t.instante)}\nInstancia ${t.instancia}, desde ${t.servidor}`,
      }));
    }
    const ultima = recientes[recientes.length - 1];
    if (p5.activa && ultima && fin - ultima.instante >= 2000) corte(ultima.instante, fin);
    const marcas = ancho < 460 ? 3 : 5;
    for (let k = 0; k <= marcas; k++) {
      const t = fin - k * ventana / marcas;
      svg.append(s('text', { x: x(t), y: arriba + alto + 15, 'text-anchor': k === 0 ? 'end' : k === marcas ? 'start' : 'middle' }, horaSeg(t)));
    }
    cont.replaceChildren(svg);
  }

  // Draws the strip of the P6 test
  function dibujarTiraP6(cont) {
    const ancho = Math.max(260, Math.floor(cont.clientWidth));
    const arriba = 4, alto = 36, paso = 5;
    const ultimas = peticiones.slice(-Math.floor(ancho / paso));
    const svg = s('svg', {
      width: ancho, height: arriba + alto + 20, viewBox: `0 0 ${ancho} ${arriba + alto + 20}`, role: 'img',
      'aria-label': 'Últimas peticiones de esta página, con el color del servidor que atendió cada una.',
    });
    svg.append(s('rect', { x: 0, y: arriba, width: ancho, height: alto, fill: '#f2f4f8' }));
    for (let i = 0; i < ultimas.length; i++) {
      const p = ultimas[i];
      svg.append(s('rect', {
        x: i * paso, y: arriba, width: paso - 1, height: alto, fill: p.servidor ? colorPorNumero(p.servidor, COLOR_SERVIDOR) : TRAMA,
        'data-globo': `${horaSeg(p.instante)}\n${p.servidor ? 'Atendida por ' + p.servidor : 'Sin respuesta'}`,
      }));
    }
    if (ultimas.length) {
      svg.append(s('text', { x: 0, y: arriba + alto + 15 }, horaSeg(ultimas[0].instante)),
        s('text', { x: ancho, y: arriba + alto + 15, 'text-anchor': 'end' }, horaSeg(ultimas[ultimas.length - 1].instante)));
    }
    cont.replaceChildren(svg);
  }

  function vistaPruebas(raiz) {
    const avisos = zonaDeAvisos();
    const cuerpoPlataforma = h('div', null, espera());
    const p5 = { espera: espera(), estado: h('p', { class: 'situacion' }), botones: h('div', { class: 'botones' }),
      mensaje: h('div', { class: 'mensaje-accion', 'aria-live': 'polite' }), datos: h('dl', { class: 'cifras' }),
      tira: h('div', { class: 'tira' }), leyenda: h('ul', { class: 'leyenda' }), resultado: h('div') };
    const p6 = { datos: h('dl', { class: 'cifras' }), tira: h('div', { class: 'tira' }), leyenda: h('ul', { class: 'leyenda' }), resultado: h('div') };
    const p7 = { espera: espera(), estado: h('p', { class: 'situacion' }), botones: h('div', { class: 'botones' }),
      mensaje: h('div', { class: 'mensaje-accion', 'aria-live': 'polite' }), datos: h('dl', { class: 'cifras' }), verificacion: h('div') };
    const p11 = { espera: espera(), actual: h('dl', { class: 'cifras' }), anteriores: h('div') };
    const subtabla = h('div', { class: 'subtabla', hidden: true }, h('h3', null, 'Huellas anteriores'), p11.anteriores);
    const servidores = new Map();
    let desfase = 0;
    let ultimoP5 = null;
    let ultimoP7 = null;
    let pedirConfirmacion = false;
    let verificando = false;
    let refrescarYa = () => {};

    async function accion(prueba, nombre, destino) {
      const r = await api('/api/pruebas/' + prueba, { accion: nombre }, nombre === 'verificar' ? 90000 : 8000);
      destino.replaceChildren(...(r.ok ? [] : [aviso('error', r.error)]));
      refrescarYa();
    }
    const boton = (clase, nombreIcono, texto, alPulsar, desactivado) => {
      const b = h('button', { class: 'boton ' + clase, type: 'button', disabled: desactivado }, nombreIcono && icono(nombreIcono), texto);
      b.addEventListener('click', alPulsar);
      return b;
    };
    function pintarBotones(cont, firma, construir) {
      const conFoco = cont.contains(document.activeElement);
      if (pintar(cont, firma, construir) && conFoco) {
        const primero = cont.querySelector('button:not([disabled])');
        if (primero) primero.focus();
      }
    }

    raiz.append(avisos,
      panel('Plataforma', { clase: 'panel-tabla', nota: 'Lo que comunica cada servidor de aplicación' }, cuerpoPlataforma),
      h('div', { class: 'mitades' },
        panel('P5. Continuidad de la base de datos', { nota: 'Una transacción numerada cada 0,5 s', extremo: p5.botones },
          p5.espera, p5.estado, p5.mensaje, p5.datos, p5.tira, p5.leyenda, p5.resultado),
        panel('P6. Balanceo entre los servidores', { nota: 'Peticiones de esta página y servidor que atiende cada una' },
          p6.datos, p6.tira, p6.leyenda, p6.resultado)),
      h('div', { class: 'mitades' },
        panel('P7. Durabilidad de la mensajería', { nota: 'Un mensaje numerado cada 0,1 s, con acks=all', extremo: p7.botones },
          p7.espera, p7.estado, p7.mensaje, p7.datos, p7.verificacion),
        panel('P11. Recuperación de datos', { nota: 'Filas y suma de ORA_HASH de la tabla CONTENEDOR' },
          p11.espera, p11.actual, subtabla)));

    function pintarPlataforma() {
      const nombres = [...servidores.keys()].sort();
      if (!nombres.length) {
        cuerpoPlataforma.replaceChildren(h('p', { class: 'vacio' }, 'Ningún servidor responde.'));
        return;
      }
      const callado = nombre => Math.round((Date.now() - servidores.get(nombre).recibido) / 1000);
      const celda = (nombre, contenido) => h('td', null,
        callado(nombre) > 6 ? h('span', { class: 'tenue' }, 'sin dato') : contenido(servidores.get(nombre).estado));
      const fila = (titulo, contenido) => h('tr', null, h('th', { scope: 'row' }, titulo), nombres.map(n => celda(n, contenido)));
      const viejo = (parte, e) => parte.comprobado && e.hora - parte.comprobado > 15000;
      cuerpoPlataforma.replaceChildren(h('div', { class: 'tabla-ancha' }, h('table', { class: 'plataforma' },
        h('thead', null, h('tr', null, h('th', null), nombres.map(n => h('th', { scope: 'col' }, n)))),
        h('tbody', null,
          h('tr', null, h('th', { scope: 'row' }, 'Servidor'), nombres.map(n => h('td', null, callado(n) > 6
            ? estado('mal', 'mal', `Sin respuesta desde hace ${callado(n)} s`) : estado('bien', 'bien', 'Responde')))),
          fila('Base de datos', e => (e.baseDatos.disponible && !viejo(e.baseDatos, e)
            ? [estado('bien', 'bien', `${e.baseDatos.instancia} en ${e.baseDatos.nodo}`), h('small', null, `Servicio ${e.baseDatos.servicio}`)]
            : [estado('mal', 'mal', 'No responde'), h('small', null, e.baseDatos.error || `Última instancia: ${e.baseDatos.instancia}`)])),
          fila('Kafka', e => {
            const k = e.kafka;
            if (!k.disponible || viejo(k, e)) return [estado('mal', 'mal', 'No responde'), h('small', null, k.error || '')];
            const completo = k.brokers.length >= k.esperados;
            return [estado(completo ? 'bien' : 'aviso', completo ? 'bien' : 'aviso', `${k.brokers.length} de ${k.esperados} brokers`),
              h('small', null, k.brokers.join(' y '))];
          }),
          fila('Buzón EDI', e => (e.buzon.disponible
            ? [estado('bien', 'bien', `${e.buzon.ruta} accesible`), h('small', null, `${num(e.buzon.enEntrada)} en entrada y ${num(e.buzon.enCurso)} en curso`)]
            : [estado('mal', 'mal', `${e.buzon.ruta} sin acceso`)])),
          h('tr', null, h('th', { scope: 'row' }, 'Respuestas'), nombres.map(n => h('td', null, num(respuestas.get(n) || 0))))))));
    }

    function pintarP5(d) {
      ultimoP5 = d;
      p5.espera.remove();
      pintar(p5.estado, [d.activa, d.servidor, d.inicio, d.total > 0], () => (d.activa
        ? estado('curso', 'curso', `En marcha en ${d.servidor} desde las ${horaSeg(d.inicio)}`)
        : estado('pendiente', 'neutro', d.total ? 'Parada' : 'Sin ejecutar')));
      if (d.activa || !d.total) pedirConfirmacion = false;
      pintarBotones(p5.botones, [d.activa, d.total > 0, pedirConfirmacion, pedirConfirmacion ? d.total : 0], () => (pedirConfirmacion
        ? [h('span', null, `¿Borrar las ${num(d.total)} transacciones?`),
          boton('boton-discreto', null, 'Cancelar', () => { pedirConfirmacion = false; pintarP5(ultimoP5); }),
          boton('boton-peligro', null, 'Sí, vaciar la tabla', () => { pedirConfirmacion = false; accion('p5', 'vaciar', p5.mensaje); })]
        : [d.activa ? boton('', 'parar', 'Parar', () => accion('p5', 'parar', p5.mensaje))
          : boton('boton-primario', 'iniciar', 'Iniciar', () => accion('p5', 'iniciar', p5.mensaje), d.total > 0),
        boton('boton-discreto', 'vaciar', 'Vaciar la tabla', () => { pedirConfirmacion = true; pintarP5(ultimoP5); }, d.activa || !d.total)]));
      p5.datos.replaceChildren(
        cifra('Transacciones', num(d.total), d.total ? `del ${num(d.primero)} al ${num(d.ultimo)}` : null),
        cifra('Números que faltan', num(d.faltan)),
        cifra('Mayor intervalo entre dos seguidas', d.total > 1 ? `${dec(d.mayorIntervaloMs / 1000)}${ESPACIO}s` : sinCifra(),
          d.total > 1 ? `antes de la ${num(d.mayorIntervaloEn)}` : null));
      if (d.instancias.length) dibujarTiraP5(p5.tira, d, Date.now() + desfase); else p5.tira.replaceChildren();
      pintar(p5.leyenda, d.instancias, () => (!d.instancias.length ? [] : [
        ...d.instancias.map(x => h('li', null, h('i', { style: '--color:' + colorPorNumero(x.instancia, COLOR_INSTANCIA) }),
          h('span', null, 'Atendidas por ', x.instancia, ' ', h('b', null, num(x.transacciones)), `, última a las ${horaSeg(x.ultimoInstante)}`))),
        h('li', null, h('i', { class: 'trama' }), 'Sin confirmaciones')]));
      pintar(p5.resultado, [d.total, d.primero, d.ultimo, d.faltan], () => (!d.total ? [] : [veredicto(d.faltan === 0 ? 'bien' : 'error', d.faltan === 0
        ? `Serie del ${num(d.primero)} al ${num(d.ultimo)} completa. No falta ninguna transacción.`
        : `${d.faltan === 1 ? 'Falta 1 número' : 'Faltan ' + num(d.faltan) + ' números'} entre el ${num(d.primero)} y el ${num(d.ultimo)}.`)]));
    }

    function pintarP6() {
      const nombres = [...respuestas.keys()].sort();
      const corte = Math.max(reparto.mayorCorte, reparto.inicioCorte ? Date.now() - reparto.inicioCorte : 0);
      p6.datos.replaceChildren(
        ...(nombres.length ? nombres.map(n => cifra('Respuestas de ' + n, num(respuestas.get(n)))) : [cifra('Respuestas', '0')]),
        cifra('Peticiones fallidas', num(reparto.fallidas)),
        cifra('Mayor corte', `${dec(corte / 1000)}${ESPACIO}s`));
      dibujarTiraP6(p6.tira);
      pintar(p6.leyenda, nombres, () => [
        ...nombres.map(n => h('li', null, h('i', { style: '--color:' + colorPorNumero(n, COLOR_SERVIDOR) }), n)),
        h('li', null, h('i', { class: 'trama' }), 'Sin respuesta')]);
      pintar(p6.resultado, [peticiones.length > 0, reparto.fallidas, Math.round(corte / 100)], () => (!peticiones.length ? []
        : [reparto.fallidas === 0 ? veredicto('bien', 'Todas las peticiones han tenido respuesta.')
          : veredicto('info', `${reparto.fallidas === 1 ? '1 petición' : num(reparto.fallidas) + ' peticiones'} sin respuesta. El mayor corte ha durado ${dec(corte / 1000)} s.`)]));
    }

    function pintarP7(d) {
      ultimoP7 = d;
      p7.espera.remove();
      const cerrando = !d.activa && d.inicio && !d.cerrada;
      pintar(p7.estado, [d.activa, d.servidor, d.inicio, cerrando], () => (d.activa
        ? estado('curso', 'curso', `En marcha en ${d.servidor} desde las ${horaSeg(d.inicio)}`)
        : estado('pendiente', 'neutro', !d.inicio ? 'Sin ejecutar' : cerrando ? 'Parando' : `Parada. La ejecutó ${d.servidor}`)));
      pintarBotones(p7.botones, [d.activa, !d.inicio, verificando], () => [
        d.activa ? boton('', 'parar', 'Parar', () => accion('p7', 'parar', p7.mensaje))
          : boton('boton-primario', 'iniciar', 'Iniciar', () => accion('p7', 'iniciar', p7.mensaje)),
        boton('', 'verificar', verificando ? 'Verificando' : 'Verificar la serie', async () => {
          verificando = true;
          pintarP7(ultimoP7);
          await accion('p7', 'verificar', p7.mensaje);
          verificando = false;
          pintarP7(ultimoP7);
        }, d.activa || !d.inicio || verificando)]);
      p7.datos.replaceChildren(
        cifra('Mensajes confirmados', num(d.confirmados)),
        cifra('Intentos sin confirmar', num(d.fallidos)),
        cifra('Mayor intervalo entre dos confirmaciones', d.confirmados > 1 ? `${dec(d.mayorIntervaloMs / 1000)}${ESPACIO}s` : sinCifra()));
      pintar(p7.verificacion, d.verificacion, () => {
        const v = d.verificacion;
        if (!v) return [];
        return [h('h3', null, `Verificación de las ${horaSeg(v.instante)}`),
          veredicto(v.perdidos === 0 ? 'bien' : 'error', v.detalle),
          h('dl', { class: 'cifras cifras-menores' },
            cifra('Mensajes leídos del topic', num(v.leidos)), cifra('Números distintos', num(v.distintos)),
            cifra('Repetidos', num(v.repetidos)), cifra('Confirmados que faltan', num(v.perdidos)))];
      });
    }

    function pintarP11(d) {
      const a = d.actual;
      p11.espera.remove();
      subtabla.hidden = false;
      const huella = cifra('Huella', a.existe ? a.hash : sinCifra('sin huella'));
      huella.className = 'doble';
      p11.actual.replaceChildren(cifra('Contenedores', a.existe ? num(a.filas) : sinCifra('la tabla no existe')), huella);
      pintar(p11.anteriores, d.anteriores, () => tabla([
        { titulo: 'Registrada', clase: 'sin-salto', valor: x => `${dia(x.instante)}, ${horaSeg(x.instante)}` },
        { titulo: 'Contenedores', clase: 'num', valor: x => (x.existe ? num(x.filas) : 'sin tabla') },
        { titulo: 'Huella', valor: x => h('span', { class: 'huella' }, x.existe ? x.hash : 'sin huella') },
        { titulo: 'Servidor', valor: x => x.servidor },
      ], d.anteriores, 'Todavía no hay huellas registradas.'));
    }

    return {
      intervalo: 1000,
      alRefrescar(f) { refrescarYa = f; },
      redibujar: () => {
        if (ultimoP5 && ultimoP5.instancias.length) dibujarTiraP5(p5.tira, ultimoP5, Date.now() + desfase);
        dibujarTiraP6(p6.tira);
      },
      async refrescar(vigente) {
        const antes = Date.now();
        const [e, e2, a, b, c] = await Promise.all([api('/api/estado'), api('/api/estado'), api('/api/pruebas/p5'),
          api('/api/pruebas/p7'), api('/api/pruebas/p11')]);
        if (!vigente()) return;
        const estados = [e, e2];
        for (let i = 0; i < estados.length; i++) {
          const r = estados[i];
          if (!r.ok) continue;
          servidores.set(r.datos.servidor, { estado: r.datos, recibido: Date.now() });
          desfase = r.datos.hora - (antes + Date.now()) / 2;
        }
        pintarPlataforma();
        pintarP6();
        const fallo = [a, b, c].find(r => !r.ok);
        avisos.mostrar(fallo ? fallo.error : null);
        if (a.ok) pintarP5(a.datos);
        if (b.ok) pintarP7(b.datos);
        if (c.ok) pintarP11(c.datos);
      },
    };
  }

  const VISTAS = {
    muelle: ['Muelle', vistaMuelle],
    plano: ['Plano de carga', vistaPlano],
    ordenes: ['Órdenes de trabajo', vistaOrdenes],
    edi: ['Mensajes EDI', vistaEdi],
    pruebas: ['Pruebas de alta disponibilidad', vistaPruebas],
  };
  const principal = document.getElementById('contenido');
  let actual = null;
  let turno = 0;
  let temporizador = null;

  function navegar() {
    const [nombre, argumento] = location.hash.replace(/^#\/?/, '').split('/');
    const clave = VISTAS[nombre] ? nombre : 'muelle';
    const [titulo, crear] = VISTAS[clave];
    if (actual && actual.desmontar) actual.desmontar();
    clearTimeout(temporizador);
    globo.hidden = true;
    const mio = ++turno;
    document.title = `${titulo} | mini-TOS`;
    const entradas = document.querySelectorAll('.menu a');
    for (let i = 0; i < entradas.length; i++) {
      const a = entradas[i];
      if (a.dataset.vista !== clave) {
        a.removeAttribute('aria-current');
        continue;
      }
      a.setAttribute('aria-current', 'page');
      const banda = a.parentElement;
      if (banda.scrollWidth > banda.clientWidth) banda.scrollLeft = Math.max(0, a.offsetLeft - 16);
    }
    principal.replaceChildren(h('div', { class: 'titulo' }, h('h1', null, titulo)));
    actual = crear(principal, argumento);
    const vigente = () => mio === turno;
    const ciclo = async () => {
      clearTimeout(temporizador);
      if (!vigente()) return;
      try { await actual.refrescar(vigente); } catch (e) { console.error(e); }
      if (vigente() && !document.hidden) temporizador = setTimeout(ciclo, actual.intervalo);
    };
    if (actual.alRefrescar) actual.alRefrescar(ciclo);
    actual.reanudar = ciclo;
    ciclo();
  }

  window.addEventListener('hashchange', () => { navegar(); principal.focus({ preventScroll: true }); window.scrollTo(0, 0); });
  // Skip link to the content
  document.querySelector('.salto').addEventListener('click', e => { e.preventDefault(); principal.focus(); });
  document.addEventListener('visibilitychange', () => { if (!document.hidden && actual) actual.reanudar(); });
  if (document.fonts && document.fonts.ready) {
    document.fonts.ready.then(() => { if (actual && actual.redibujar) actual.redibujar(); });
  }

  const reloj = document.getElementById('reloj');
  const darLaHora = () => { reloj.textContent = fHoraSeg.format(new Date()); };
  darLaHora();
  setInterval(darLaHora, 1000);

  navegar();
})();