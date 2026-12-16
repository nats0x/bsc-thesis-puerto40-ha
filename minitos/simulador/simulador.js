// Simulator of the mini-TOS API without Oracle or Kafka
// Usage: node simulador.js <static folder> <datos.json> [port]
// Test modes: GET /__modo?bd=caida|ok&kafka=0|1|2&vacio=0|1&buzon=0|1&red=caida|ok&sinbuques=0|1
// Test actions: GET /__modo?p5=conmutar, /__modo?p5parar=1, /__modo?fallida=1, /__modo?fijar=1
'use strict';
const http = require('http');
const fs = require('fs');
const path = require('path');

const ESTATICO = process.argv[2];
const DATOS = process.argv[3];
const PUERTO = process.argv[4] || '8080';

const SEGUNDO = 1000;
const MINUTO = 60 * SEGUNDO;
const HORA = 60 * MINUTO;
const LONGITUD_MUELLE = 700;
const BLOQUES = 'ABCDEFGH';
const BAHIAS = 20;
const FILAS = 6;
const ALTURAS = 5;
const LETRAS = 'ABCDEFGHIJKLMNOPQRSTUVWXYZ';
const VALORES = [10, 12, 13, 14, 15, 16, 17, 18, 19, 20, 21, 23, 24, 25, 26, 27, 28, 29, 30, 31, 32, 34, 35, 36, 37, 38];
const ERROR_BD = 'ORA-12541: Cannot connect. No listener at host tos-db.tfg.local port 1521';
const ERROR_KAFKA = 'Timed out waiting for a node assignment. Call: describeCluster';
const TIPOS_DE_FICHERO = {
  '.html': 'text/html; charset=utf-8',
  '.css': 'text/css; charset=utf-8',
  '.js': 'text/javascript; charset=utf-8',
  '.svg': 'image/svg+xml',
  '.png': 'image/png',
  '.woff2': 'font/woff2',
  '.txt': 'text/plain; charset=utf-8',
};

// Error of a request, with the HTTP status of the response
class Fallo extends Error {
  constructor(estado, mensaje) {
    super(mensaje);
    this.estado = estado;
  }
}

// State of the simulator
const INICIO = Date.now();
const modo = { bd: 'ok', kafka: 2, vacio: 0, buzon: 1, red: 'ok', sinbuques: 0 };
const datos = leerDatos(DATOS);
let turno = 0;
let ordenes = [];
let secuencia = 184300;
let edi = { mensajes: [], rechazos: [] };
const p5 = { activa: false, servidor: null, inicio: null, tx: [], abiertas: ['TOSCDB1', 'TOSCDB2'], pausaHasta: 0, n: 0 };
const p7 = {
  activa: false,
  cerrada: true,
  servidor: 'app02',
  inicio: Date.now() - 9 * MINUTO,
  confirmados: 2412,
  fallidos: 3,
  hueco: 9300,
  actualizado: Date.now() - 4 * MINUTO,
  paradaPedida: 0,
  verificacion: {
    instante: Date.now() - 3.5 * MINUTO,
    leidos: 2412,
    distintos: 2412,
    repetidos: 0,
    perdidos: 0,
    detalle: 'La serie del 1 al 2412 está completa y sin repetidos.',
  },
};
const huella = { filas: 3215, hash: '6904077122411', historia: [] };
huella.historia.push({ instante: Date.now() - 26 * HORA, existe: true, filas: huella.filas, hash: huella.hash, servidor: 'app01' });

// Returns the demo data with named fields
function leerDatos(fichero) {
  const crudo = JSON.parse(fs.readFileSync(fichero, 'utf8'));
  const leidos = { buques: [], escalas: [], gruas: [], contenedores: [] };
  for (let i = 0; i < crudo.buques.length; i++) {
    const b = crudo.buques[i];
    leidos.buques.push({ id: b[0], nombre: b[1], naviera: b[3] });
  }
  for (let i = 0; i < crudo.escalas.length; i++) {
    const e = crudo.escalas[i];
    leidos.escalas.push({
      id: e[0], buqueId: e[1], viaje: e[2], desdeMetro: e[3], hastaMetro: e[4],
      horasAtraque: e[5], horasSalida: e[6], movPrevistos: e[7], movHechos: e[8],
    });
  }
  for (let i = 0; i < crudo.gruas.length; i++) {
    const g = crudo.gruas[i];
    leidos.gruas.push({ nombre: g[0], posicionMetro: g[1], estado: g[2], escalaId: g[3] });
  }
  for (let i = 0; i < crudo.contenedores.length; i++) {
    const c = crudo.contenedores[i];
    leidos.contenedores.push({
      codigo: c[0], tipo: c[1], pesoKg: c[2], puertoDescarga: c[3], bloque: c[4],
      escalaId: c[5], bahia: c[6], fila: c[7], altura: c[8],
    });
  }
  return leidos;
}

// Returns the vessel with an identifier
function buscarBuque(id) {
  for (let i = 0; i < datos.buques.length; i++) {
    if (datos.buques[i].id === id) {
      return datos.buques[i];
    }
  }
  return null;
}

// Returns the container with a code, or null if it is not in the terminal
function buscarContenedor(codigo) {
  for (let i = 0; i < datos.contenedores.length; i++) {
    if (datos.contenedores[i].codigo === codigo) {
      return datos.contenedores[i];
    }
  }
  return null;
}

// Returns the check digit of a container code (same rule as Iso6346.digitoDeControl)
function digitoDeControl(codigo) {
  let suma = 0;
  let peso = 1;
  for (let i = 0; i < 10; i++) {
    const c = codigo.charAt(i);
    let valor;
    if (c >= '0' && c <= '9') {
      valor = Number(c);
    } else {
      valor = VALORES[LETRAS.indexOf(c)];
    }
    suma = suma + valor * peso;
    peso = peso * 2;
  }
  return suma % 11 % 10;
}

// Returns whether a container code is valid (same rule as Iso6346.valido)
function codigoValido(codigo) {
  if (!/^[A-Z]{3}[UJZ][0-9]{7}$/.test(codigo)) {
    return false;
  }
  return digitoDeControl(codigo) === Number(codigo.charAt(10));
}

// Returns whether a container is 40 or 45 feet long (same rule as Estiba.esLargo)
function esLargo(tipo) {
  return tipo.charAt(0) === '4' || tipo.charAt(0) === 'L';
}

// Returns the TEU of a container (same rule as Estiba.teu)
function teu(tipo) {
  if (esLargo(tipo)) {
    return 2;
  }
  return 1;
}

// Returns a number written with two digits
function dosCifras(numero) {
  if (numero < 10) {
    return '0' + numero;
  }
  return String(numero);
}

// Returns the ISO 9711 position of a container (same rule as Estiba.posicion)
function posicion(seccion, fila, altura, filas, tipo) {
  let bahia = 4 * seccion - 3;
  if (esLargo(tipo)) {
    bahia = bahia + 1;
  }
  let filaIso;
  if (filas % 2 === 1) {
    const centro = (filas + 1) / 2;
    if (fila === centro) {
      filaIso = 0;
    } else if (fila > centro) {
      filaIso = 2 * (fila - centro) - 1;
    } else {
      filaIso = 2 * (centro - fila);
    }
  } else {
    const mitad = filas / 2;
    if (fila > mitad) {
      filaIso = 2 * (fila - mitad) - 1;
    } else {
      filaIso = 2 * (mitad - fila + 1);
    }
  }
  return dosCifras(bahia) + dosCifras(filaIso) + dosCifras(80 + 2 * altura);
}

// Returns the block with fewer containers (same rule as Patio.bloqueMenosOcupado)
function bloqueMenosOcupado() {
  const ocupados = {};
  for (let i = 0; i < BLOQUES.length; i++) {
    ocupados[BLOQUES.charAt(i)] = 0;
  }
  for (let i = 0; i < datos.contenedores.length; i++) {
    const bloque = datos.contenedores[i].bloque;
    if (bloque) {
      ocupados[bloque]++;
    }
  }
  let elegido = BLOQUES.charAt(0);
  for (let i = 1; i < BLOQUES.length; i++) {
    const bloque = BLOQUES.charAt(i);
    if (ocupados[bloque] < ocupados[elegido]) {
      elegido = bloque;
    }
  }
  return elegido;
}

// Returns the yard crane that serves a block
function gruaDelBloque(bloque) {
  if ('ABC'.indexOf(bloque) >= 0) {
    return 'ASC01';
  }
  if ('DEF'.indexOf(bloque) >= 0) {
    return 'ASC02';
  }
  return 'ASC03';
}

// Returns the discharges confirmed for a call
function descargasConfirmadas(escalaId) {
  let cuantas = 0;
  for (let i = 0; i < ordenes.length; i++) {
    const o = ordenes[i];
    if (o.estado === 'CONFIRMADA' && o.movimiento === 'DESCARGA' && o.escala === escalaId) {
      cuantas++;
    }
  }
  return cuantas;
}

// Returns the calls with their times and state
function escalas() {
  const ahora = Date.now();
  const lista = [];
  for (let i = 0; i < datos.escalas.length; i++) {
    const e = datos.escalas[i];
    const buque = buscarBuque(e.buqueId);
    let atraque = INICIO + e.horasAtraque * HORA;
    const salida = INICIO + e.horasSalida * HORA;
    if (modo.sinbuques && atraque < ahora) {
      atraque = ahora + 2 * HORA;
    }
    let estado = 'TERMINADA';
    if (ahora < atraque) {
      estado = 'PREVISTA';
    } else if (ahora < salida) {
      estado = 'EN_OPERACION';
    }
    lista.push({
      id: e.id,
      buque: buque.nombre,
      naviera: buque.naviera,
      viaje: e.viaje,
      desdeMetro: e.desdeMetro,
      hastaMetro: e.hastaMetro,
      atraque: atraque,
      salida: salida,
      movPrevistos: e.movPrevistos,
      movHechos: Math.min(e.movPrevistos, e.movHechos + descargasConfirmadas(e.id)),
      estado: estado,
    });
  }
  return lista;
}

// Adds a work order in a given state
function nuevaOrden(codigo, movimiento, hace, estado, servidor) {
  const contenedor = buscarContenedor(codigo);
  let bloque = contenedor.bloque;
  if (!bloque) {
    bloque = bloqueMenosOcupado();
  }
  const creada = Date.now() - hace;
  secuencia++;
  const orden = {
    numero: secuencia,
    contenedor: codigo,
    movimiento: movimiento,
    bloque: bloque,
    equipo: null,
    estado: 'PENDIENTE',
    creada: creada,
    enviada: null,
    confirmada: null,
    servidor: servidor,
    escala: contenedor.escalaId,
    fija: false,
  };
  if (estado !== 'PENDIENTE') {
    orden.estado = 'ENVIADA';
    orden.enviada = creada + 700;
  }
  if (estado === 'CONFIRMADA' || estado === 'FALLIDA') {
    orden.estado = estado;
    orden.equipo = gruaDelBloque(bloque);
    orden.confirmada = creada + 2900 + (orden.numero % 3) * SEGUNDO;
  }
  if (hace > 0 && (estado === 'PENDIENTE' || estado === 'ENVIADA')) {
    orden.fija = true;
  }
  ordenes.unshift(orden);
  return orden;
}

// Returns an order as the real API does
function ordenParaLaApi(orden) {
  return {
    numero: orden.numero,
    contenedor: orden.contenedor,
    movimiento: orden.movimiento,
    bloque: orden.bloque,
    equipo: orden.equipo,
    estado: orden.estado,
    creada: orden.creada,
    enviada: orden.enviada,
    confirmada: orden.confirmada,
    servidor: orden.servidor,
  };
}

// Adds the fifteen orders shown when the simulator starts
function sembrarOrdenes() {
  ordenes = [];
  secuencia = 184300;

  const aBordo = [];
  const enPatio = [];
  let vistosEnPatio = 0;
  for (let i = 0; i < datos.contenedores.length; i++) {
    const c = datos.contenedores[i];
    if (c.escalaId === 1 && c.puertoDescarga === 'ESTFG' && aBordo.length < 9) {
      aBordo.push(c.codigo);
    }
    if (c.bloque) {
      if (vistosEnPatio % 211 === 0 && enPatio.length < 9) {
        enPatio.push(c.codigo);
      }
      vistosEnPatio++;
    }
  }

  const plan = [
    { codigo: aBordo[0], movimiento: 'DESCARGA', hace: 41 * MINUTO, estado: 'CONFIRMADA', servidor: 'app01' },
    { codigo: enPatio[0], movimiento: 'CARGA', hace: 39 * MINUTO, estado: 'CONFIRMADA', servidor: 'app02' },
    { codigo: aBordo[1], movimiento: 'DESCARGA', hace: 36 * MINUTO, estado: 'CONFIRMADA', servidor: 'app01' },
    { codigo: enPatio[1], movimiento: 'TRASLADO', hace: 33 * MINUTO, estado: 'CONFIRMADA', servidor: 'app02' },
    { codigo: aBordo[2], movimiento: 'DESCARGA', hace: 30 * MINUTO, estado: 'CONFIRMADA', servidor: 'app02' },
    { codigo: enPatio[2], movimiento: 'CARGA', hace: 26 * MINUTO, estado: 'FALLIDA', servidor: 'app01' },
    { codigo: aBordo[3], movimiento: 'DESCARGA', hace: 21 * MINUTO, estado: 'CONFIRMADA', servidor: 'app01' },
    { codigo: enPatio[3], movimiento: 'CARGA', hace: 17 * MINUTO, estado: 'CONFIRMADA', servidor: 'app02' },
    { codigo: aBordo[4], movimiento: 'DESCARGA', hace: 12 * MINUTO, estado: 'CONFIRMADA', servidor: 'app02' },
    { codigo: enPatio[4], movimiento: 'TRASLADO', hace: 9 * MINUTO, estado: 'CONFIRMADA', servidor: 'app01' },
    { codigo: aBordo[5], movimiento: 'DESCARGA', hace: 6 * MINUTO, estado: 'CONFIRMADA', servidor: 'app01' },
    { codigo: enPatio[5], movimiento: 'CARGA', hace: 3 * MINUTO, estado: 'CONFIRMADA', servidor: 'app02' },
    { codigo: aBordo[6], movimiento: 'DESCARGA', hace: 40 * SEGUNDO, estado: 'ENVIADA', servidor: 'app01' },
    { codigo: enPatio[6], movimiento: 'CARGA', hace: 22 * SEGUNDO, estado: 'ENVIADA', servidor: 'app02' },
    { codigo: aBordo[7], movimiento: 'DESCARGA', hace: 4 * SEGUNDO, estado: 'PENDIENTE', servidor: 'app01' },
  ];
  for (let i = 0; i < plan.length; i++) {
    nuevaOrden(plan[i].codigo, plan[i].movimiento, plan[i].hace, plan[i].estado, plan[i].servidor);
  }
}

// Moves the orders forward
function avanzarOrdenes() {
  const ahora = Date.now();
  const kafkaResponde = modo.kafka > 0;
  for (let i = 0; i < ordenes.length; i++) {
    const orden = ordenes[i];
    if (orden.fija || !kafkaResponde) {
      continue;
    }
    const edad = ahora - orden.creada;
    if (orden.estado === 'PENDIENTE' && edad > 900) {
      orden.estado = 'ENVIADA';
      orden.enviada = ahora;
    }
    if (orden.estado === 'ENVIADA' && edad > 3200 + (orden.numero % 3) * SEGUNDO) {
      orden.estado = 'CONFIRMADA';
      orden.confirmada = ahora;
      orden.equipo = gruaDelBloque(orden.bloque);
    }
  }
}

// Adds the initial EDI messages and rejections
function sembrarEdi() {
  edi = { mensajes: [], rechazos: [] };
  const viajes = ['ATX2611', 'MDA2608', 'CBP2614', 'IDT2615'];
  for (let i = 0; i < 23; i++) {
    const viaje = viajes[i % 4];
    let emisor = 'NAVIERA1';
    if (i % 5 === 3) {
      emisor = 'ALBORANSHP';
    }
    let tipo = 'COPRAR';
    if (i % 7 === 5) {
      tipo = 'BAPLIE';
    }
    let servidor = 'app01';
    if (i % 2 === 1) {
      servidor = 'app02';
    }
    const numero = String(i + 1).padStart(3, '0');
    edi.mensajes.unshift({
      id: i + 1,
      emisor: emisor,
      referencia: String(37 + i).padStart(6, '0'),
      tipo: tipo,
      fichero: tipo.toLowerCase() + '-' + viaje.toLowerCase() + '-' + numero + '.edi',
      contenedores: 12 + (i * 37) % 140,
      viaje: viaje,
      recibido: Date.now() - (23 - i) * 11 * MINUTO - 20 * SEGUNDO,
      servidor: servidor,
    });
  }
  edi.rechazos.push({
    fichero: 'coprar-atx2611-reenvio.edi',
    emisor: 'NAVIERA1',
    referencia: '000041',
    motivo: 'Duplicado del intercambio 000041 de NAVIERA1, registrado con el fichero coprar-atx2611-005.edi',
    instante: Date.now() - 95 * MINUTO,
    servidor: 'app02',
  });
  edi.rechazos.push({
    fichero: 'manifiesto.edi',
    emisor: null,
    referencia: null,
    motivo: 'Formato no válido: falta el segmento UNB',
    instante: Date.now() - 3.2 * HORA,
    servidor: 'app01',
  });
}

// Returns the instance that serves a transaction
function instanciaDeLaTransaccion(n) {
  const posicion = (n * 7 + Math.floor(n / 4)) % p5.abiertas.length;
  return p5.abiertas[posicion];
}

// Adds 310 transactions with one outage
function sembrarP5() {
  p5.tx = [];
  p5.abiertas = ['TOSCDB1', 'TOSCDB2'];
  const inicio = Date.now() - 170 * SEGUNDO;
  let instante = inicio;
  for (let n = 1; n <= 310; n++) {
    if (n === 240) {
      instante = instante + 13400;
      p5.abiertas = ['TOSCDB2'];
    }
    p5.tx.push({ n: n, instante: instante, instancia: instanciaDeLaTransaccion(n), servidor: 'app01' });
    instante = instante + 500 + (n % 7);
  }
  p5.n = 310;
  p5.inicio = inicio;
  p5.servidor = 'app01';
  p5.activa = true;
}

// Adds one transaction of the generator
function avanzarP5() {
  if (!p5.activa || modo.bd !== 'ok' || Date.now() < p5.pausaHasta) {
    return;
  }
  p5.n++;
  p5.tx.push({ n: p5.n, instante: Date.now(), instancia: instanciaDeLaTransaccion(p5.n), servidor: p5.servidor });
  if (p5.n >= 20000) {
    p5.activa = false;
  }
}

// Returns the result of the P5 test, as PruebaP5.estado does
function estadoP5() {
  const tx = p5.tx;
  let mayorIntervalo = 0;
  let mayorIntervaloEn = 0;
  const porInstancia = {};
  for (let i = 0; i < tx.length; i++) {
    const nombre = tx[i].instancia;
    if (!porInstancia[nombre]) {
      porInstancia[nombre] = { instancia: nombre, transacciones: 0, ultimoNumero: 0, ultimoInstante: 0 };
    }
    porInstancia[nombre].transacciones++;
    porInstancia[nombre].ultimoNumero = tx[i].n;
    porInstancia[nombre].ultimoInstante = tx[i].instante;
    if (i > 0 && tx[i].instante - tx[i - 1].instante > mayorIntervalo) {
      mayorIntervalo = tx[i].instante - tx[i - 1].instante;
      mayorIntervaloEn = tx[i].n;
    }
  }
  const nombres = Object.keys(porInstancia).sort();
  const instancias = [];
  for (let i = 0; i < nombres.length; i++) {
    instancias.push(porInstancia[nombres[i]]);
  }

  let primero = 0;
  let ultimo = 0;
  let faltan = 0;
  if (tx.length > 0) {
    primero = tx[0].n;
    ultimo = tx[tx.length - 1].n;
    faltan = ultimo - primero + 1 - tx.length;
  }
  const ultimas = [];
  for (let i = tx.length - 1; i >= 0 && ultimas.length < 120; i--) {
    ultimas.push(tx[i]);
  }
  return {
    activa: p5.activa,
    servidor: p5.servidor,
    inicio: p5.inicio,
    total: tx.length,
    primero: primero,
    ultimo: ultimo,
    faltan: faltan,
    mayorIntervaloMs: mayorIntervalo,
    mayorIntervaloEn: mayorIntervaloEn,
    instancias: instancias,
    ultimas: ultimas,
  };
}

// Moves the P7 sequence forward
function avanzarP7() {
  if (!p7.activa && !p7.cerrada && Date.now() - p7.paradaPedida > 900) {
    p7.cerrada = true;
    p7.actualizado = Date.now();
  }
  if (!p7.activa) {
    return;
  }
  if (modo.kafka === 0) {
    p7.fallidos++;
    return;
  }
  p7.confirmados = p7.confirmados + 10;
  p7.actualizado = Date.now();
  if (p7.hueco < 100) {
    p7.hueco = 104;
  }
}

// Returns the state of the P7 test, as PruebaP7.estado does
function estadoP7() {
  return {
    activa: p7.activa,
    cerrada: p7.cerrada,
    servidor: p7.servidor,
    inicio: p7.inicio,
    confirmados: p7.confirmados,
    fallidos: p7.fallidos,
    mayorIntervaloMs: p7.hueco,
    actualizado: p7.actualizado,
    verificacion: p7.verificacion,
  };
}

// GET /api/estado
function apiEstado(servidor) {
  const ahora = Date.now();
  const bdCaida = modo.bd !== 'ok';
  const brokers = [];
  if (modo.kafka >= 2) {
    brokers.push('kaf01.tfg.local');
  }
  if (modo.kafka >= 1) {
    brokers.push('kaf02.tfg.local');
  }
  let instancia = 'TOSCDB2';
  let nodo = 'rac02';
  if (servidor === 'app01') {
    instancia = 'TOSCDB1';
    nodo = 'rac01';
  }
  let errorBd = null;
  if (bdCaida) {
    errorBd = ERROR_BD;
  }
  let errorKafka = null;
  if (brokers.length === 0) {
    errorKafka = ERROR_KAFKA;
  }
  return {
    servidor: servidor,
    hora: ahora,
    baseDatos: {
      disponible: !bdCaida,
      instancia: instancia,
      nodo: nodo,
      servicio: 'TOSAPP',
      error: errorBd,
      comprobado: ahora - 800,
    },
    kafka: {
      disponible: brokers.length > 0,
      brokers: brokers,
      esperados: 2,
      error: errorKafka,
      comprobado: ahora - 2100,
    },
    buzon: { disponible: Boolean(modo.buzon), ruta: '/mnt/edi', enEntrada: 0, enCurso: 0 },
  };
}

// GET /api/muelle
function apiMuelle() {
  const ahora = Date.now();
  const todas = escalas();

  const gruas = [];
  for (let i = 0; i < datos.gruas.length; i++) {
    const g = datos.gruas[i];
    if (modo.sinbuques) {
      gruas.push({ nombre: g.nombre, posicionMetro: g.posicionMetro, estado: 'LIBRE', escalaId: null });
    } else {
      gruas.push({ nombre: g.nombre, posicionMetro: g.posicionMetro, estado: g.estado, escalaId: g.escalaId });
    }
  }

  const visibles = [];
  let atracados = 0;
  let previstos = 0;
  let hechos = 0;
  let metrosOcupados = 0;
  let horasDeGrua = 0;
  for (let i = 0; i < todas.length; i++) {
    const e = todas[i];
    if (e.salida >= ahora - 12 * HORA && e.atraque <= ahora + 48 * HORA) {
      visibles.push(e);
    }
    if (e.estado === 'EN_OPERACION') {
      let gruasDeLaEscala = 0;
      for (let j = 0; j < gruas.length; j++) {
        if (gruas[j].escalaId === e.id) {
          gruasDeLaEscala++;
        }
      }
      atracados++;
      previstos = previstos + e.movPrevistos;
      hechos = hechos + e.movHechos;
      metrosOcupados = metrosOcupados + e.hastaMetro - e.desdeMetro;
      horasDeGrua = horasDeGrua + Math.max(0, (ahora - e.atraque) / HORA) * gruasDeLaEscala;
    }
  }
  let asignadas = 0;
  for (let i = 0; i < gruas.length; i++) {
    if (gruas[i].escalaId !== null) {
      asignadas++;
    }
  }
  let productividad = 0;
  if (horasDeGrua > 0) {
    productividad = Math.round(hechos / horasDeGrua);
  }
  let sinConfirmar = 0;
  if (!modo.vacio) {
    for (let i = 0; i < ordenes.length; i++) {
      if (ordenes[i].estado === 'PENDIENTE' || ordenes[i].estado === 'ENVIADA') {
        sinConfirmar++;
      }
    }
  }
  return {
    ahora: ahora,
    longitudMuelle: LONGITUD_MUELLE,
    escalas: visibles,
    gruas: gruas,
    indicadores: {
      buquesAtracados: atracados,
      ocupacionMuelle: Math.floor(metrosOcupados * 100 / LONGITUD_MUELLE),
      movimientosPrevistos: previstos,
      movimientosHechos: hechos,
      movimientosHoraGrua: productividad,
      gruasAsignadas: asignadas,
      gruasTotales: gruas.length,
      ordenesSinConfirmar: sinConfirmar,
    },
  };
}

// GET /api/patio
function apiPatio() {
  const bloques = [];
  for (let b = 0; b < BLOQUES.length; b++) {
    const pilas = [];
    for (let bahia = 0; bahia < BAHIAS; bahia++) {
      const filas = [];
      for (let fila = 0; fila < FILAS; fila++) {
        const pila = [];
        for (let altura = 0; altura < ALTURAS; altura++) {
          pila.push(null);
        }
        filas.push(pila);
      }
      pilas.push(filas);
    }
    bloques.push({
      bloque: BLOQUES.charAt(b), bahias: BAHIAS, filas: FILAS, alturaMaxima: ALTURAS,
      contenedores: 0, teu: 0, pilas: pilas,
    });
  }

  let total = 0;
  let totalTeu = 0;
  if (!modo.vacio) {
    for (let i = 0; i < datos.contenedores.length; i++) {
      const c = datos.contenedores[i];
      if (c.bloque) {
        const bloque = bloques[BLOQUES.indexOf(c.bloque)];
        bloque.pilas[c.bahia - 1][c.fila - 1][c.altura - 1] = c.codigo.substring(0, 4);
        bloque.contenedores++;
        bloque.teu = bloque.teu + teu(c.tipo);
        total++;
        totalTeu = totalTeu + teu(c.tipo);
      }
    }
  }
  return {
    contenedores: total,
    teu: totalTeu,
    capacidad: BLOQUES.length * BAHIAS * FILAS * ALTURAS,
    bloques: bloques,
  };
}

// Compares two containers by bay, row and tier
function compararPorSitio(a, b) {
  if (a.bahia !== b.bahia) {
    return a.bahia - b.bahia;
  }
  if (a.fila !== b.fila) {
    return a.fila - b.fila;
  }
  return a.altura - b.altura;
}

// Compares two ports: first the one with more containers, then by code
function compararPuertos(a, b) {
  if (a.contenedores !== b.contenedores) {
    return b.contenedores - a.contenedores;
  }
  if (a.puerto < b.puerto) {
    return -1;
  }
  if (a.puerto > b.puerto) {
    return 1;
  }
  return 0;
}

// GET /api/escalas/{id}/plano
function apiPlano(numero) {
  const id = Number(numero);
  let escala = null;
  const todas = escalas();
  for (let i = 0; i < todas.length; i++) {
    if (todas[i].id === id) {
      escala = todas[i];
    }
  }
  if (escala === null) {
    throw new Fallo(404, 'No existe la escala ' + numero + '.');
  }

  const contenedores = [];
  for (let i = 0; i < datos.contenedores.length; i++) {
    const c = datos.contenedores[i];
    if (c.escalaId === id) {
      contenedores.push({
        codigo: c.codigo, bahia: c.bahia, fila: c.fila, altura: c.altura,
        puertoDescarga: c.puertoDescarga, tipo: c.tipo, pesoKg: c.pesoKg, teu: teu(c.tipo),
      });
    }
  }
  contenedores.sort(compararPorSitio);

  let bahias = 1;
  let filas = 1;
  let alturas = 1;
  let totalTeu = 0;
  const porPuerto = {};
  for (let i = 0; i < contenedores.length; i++) {
    const c = contenedores[i];
    bahias = Math.max(bahias, c.bahia);
    filas = Math.max(filas, c.fila);
    alturas = Math.max(alturas, c.altura);
    totalTeu = totalTeu + c.teu;
    if (!porPuerto[c.puertoDescarga]) {
      porPuerto[c.puertoDescarga] = { puerto: c.puertoDescarga, contenedores: 0 };
    }
    porPuerto[c.puertoDescarga].contenedores++;
  }
  for (let i = 0; i < contenedores.length; i++) {
    const c = contenedores[i];
    c.posicion = posicion(c.bahia, c.fila, c.altura, filas, c.tipo);
  }
  const puertos = Object.values(porPuerto);
  puertos.sort(compararPuertos);

  return {
    escala: escala,
    bahias: bahias,
    filas: filas,
    alturas: alturas,
    teu: totalTeu,
    contenedores: contenedores,
    puertos: puertos,
  };
}

// GET /api/ordenes
function apiOrdenes() {
  const resumen = { pendientes: 0, enviadas: 0, confirmadas: 0, fallidas: 0 };
  const ultimas = [];
  if (!modo.vacio) {
    for (let i = 0; i < ordenes.length; i++) {
      const orden = ordenes[i];
      if (orden.estado === 'PENDIENTE') {
        resumen.pendientes++;
      } else if (orden.estado === 'ENVIADA') {
        resumen.enviadas++;
      } else if (orden.estado === 'CONFIRMADA') {
        resumen.confirmadas++;
      } else if (orden.estado === 'FALLIDA') {
        resumen.fallidas++;
      }
      if (ultimas.length < 50) {
        ultimas.push(ordenParaLaApi(orden));
      }
    }
  }
  return { resumen: resumen, ordenes: ultimas };
}

// POST /api/ordenes
function apiCrearOrden(cuerpo, servidor) {
  let codigo = '';
  let movimiento = '';
  if (cuerpo && cuerpo.contenedor) {
    codigo = String(cuerpo.contenedor).toUpperCase().replace(/[ -]/g, '');
  }
  if (cuerpo && cuerpo.movimiento) {
    movimiento = String(cuerpo.movimiento).trim().toUpperCase();
  }
  if (!codigoValido(codigo)) {
    throw new Fallo(400, 'El código de contenedor no cumple ISO 6346. '
      + 'Revisa las cuatro letras, las seis cifras y el dígito de control.');
  }
  if (movimiento !== 'DESCARGA' && movimiento !== 'CARGA' && movimiento !== 'TRASLADO') {
    throw new Fallo(400, 'El movimiento debe ser DESCARGA, CARGA o TRASLADO.');
  }
  const contenedor = buscarContenedor(codigo);
  if (contenedor === null) {
    throw new Fallo(404, 'El contenedor ' + codigo + ' no está en la terminal.');
  }
  const aBordo = Boolean(contenedor.escalaId);
  if (aBordo && movimiento !== 'DESCARGA') {
    throw new Fallo(409, 'El contenedor ' + codigo + ' está a bordo. Solo admite una orden de descarga.');
  }
  if (!aBordo && movimiento === 'DESCARGA') {
    throw new Fallo(409, 'El contenedor ' + codigo + ' ya está en el patio. Admite una orden de carga o de traslado.');
  }
  return ordenParaLaApi(nuevaOrden(codigo, movimiento, 0, 'PENDIENTE', servidor));
}

// GET /api/edi
function apiEdi() {
  let mensajes = edi.mensajes;
  let rechazos = edi.rechazos;
  if (modo.vacio) {
    mensajes = [];
    rechazos = [];
  }
  const cuenta = {};
  for (let i = 0; i < mensajes.length; i++) {
    const servidor = mensajes[i].servidor;
    if (!cuenta[servidor]) {
      cuenta[servidor] = 0;
    }
    cuenta[servidor]++;
  }
  const servidores = Object.keys(cuenta).sort();
  const porServidor = [];
  for (let i = 0; i < servidores.length; i++) {
    porServidor.push({ servidor: servidores[i], mensajes: cuenta[servidores[i]] });
  }
  return {
    resumen: {
      registrados: mensajes.length,
      rechazados: rechazos.length,
      enEntrada: 0,
      enCurso: 0,
      porServidor: porServidor,
    },
    mensajes: mensajes.slice(0, 50),
    rechazos: rechazos.slice(0, 50),
  };
}

// GET and POST /api/pruebas/p5
function apiP5(metodo, cuerpo, servidor) {
  if (metodo === 'POST') {
    let accion = null;
    if (cuerpo) {
      accion = cuerpo.accion;
    }
    if (accion === 'iniciar') {
      if (p5.activa) {
        throw new Fallo(409, 'El generador ya está en marcha.');
      }
      if (p5.tx.length > 0) {
        throw new Fallo(409, 'La tabla guarda la serie anterior. Vacíala antes de iniciar otra.');
      }
      p5.activa = true;
      p5.servidor = servidor;
      p5.inicio = Date.now();
    } else if (accion === 'parar') {
      p5.activa = false;
    } else if (accion === 'vaciar') {
      if (p5.activa) {
        throw new Fallo(409, 'El generador está en marcha. Páralo antes de vaciar la tabla.');
      }
      p5.tx = [];
      p5.n = 0;
    } else {
      throw new Fallo(400, 'La acción debe ser iniciar, parar o vaciar.');
    }
  }
  if (modo.vacio) {
    return {
      activa: false, servidor: null, inicio: null, total: 0, primero: 0, ultimo: 0, faltan: 0,
      mayorIntervaloMs: 0, mayorIntervaloEn: 0, instancias: [], ultimas: [],
    };
  }
  return estadoP5();
}

// GET and POST /api/pruebas/p7
function apiP7(metodo, cuerpo, servidor) {
  if (metodo === 'POST') {
    let accion = null;
    if (cuerpo) {
      accion = cuerpo.accion;
    }
    if (accion === 'iniciar') {
      if (p7.activa) {
        throw new Fallo(409, 'La secuencia ya está en marcha.');
      }
      p7.activa = true;
      p7.cerrada = false;
      p7.servidor = servidor;
      p7.inicio = Date.now();
      p7.confirmados = 0;
      p7.fallidos = 0;
      p7.hueco = 0;
      p7.actualizado = Date.now();
      p7.verificacion = null;
    } else if (accion === 'parar') {
      p7.activa = false;
      p7.paradaPedida = Date.now();
    } else if (accion === 'verificar') {
      if (p7.activa) {
        throw new Fallo(409, 'La secuencia está en marcha. Párala antes de verificar.');
      }
      if (!p7.inicio) {
        throw new Fallo(409, 'Todavía no se ha ejecutado ninguna secuencia.');
      }
      if (!p7.cerrada) {
        throw new Fallo(409, 'El productor está guardando su último recuento. Repite la verificación en unos segundos.');
      }
      if (modo.kafka === 0) {
        throw new Fallo(503, 'No se ha podido leer el topic pruebas.secuencia. Failed to construct kafka consumer');
      }
      p7.verificacion = {
        instante: Date.now(),
        leidos: p7.confirmados,
        distintos: p7.confirmados,
        repetidos: 0,
        perdidos: 0,
        detalle: 'La serie del 1 al ' + p7.confirmados + ' está completa y sin repetidos.',
      };
    } else {
      throw new Fallo(400, 'La acción debe ser iniciar, parar o verificar.');
    }
  }
  if (modo.vacio) {
    return {
      activa: false, cerrada: false, servidor: null, inicio: null, confirmados: 0, fallidos: 0,
      mayorIntervaloMs: 0, actualizado: null, verificacion: null,
    };
  }
  return estadoP7();
}

// GET /api/pruebas/p11
function apiP11(servidor) {
  let anteriores = huella.historia;
  if (modo.vacio) {
    anteriores = [];
  }
  return {
    actual: { instante: Date.now(), existe: true, filas: huella.filas, hash: huella.hash, servidor: servidor },
    anteriores: anteriores,
  };
}

// Returns the answer to an API request
function api(ruta, metodo, cuerpo, servidor) {
  if (ruta === '/api/estado') {
    return { estado: 200, cuerpo: apiEstado(servidor) };
  }
  if (modo.bd !== 'ok') {
    throw new Fallo(503, 'La base de datos no responde. ' + ERROR_BD);
  }
  if (ruta === '/api/muelle') {
    return { estado: 200, cuerpo: apiMuelle() };
  }
  if (ruta === '/api/patio') {
    return { estado: 200, cuerpo: apiPatio() };
  }
  const plano = /^\/api\/escalas\/(\d+)\/plano$/.exec(ruta);
  if (plano !== null) {
    return { estado: 200, cuerpo: apiPlano(plano[1]) };
  }
  if (ruta === '/api/ordenes' && metodo === 'GET') {
    return { estado: 200, cuerpo: apiOrdenes() };
  }
  if (ruta === '/api/ordenes' && metodo === 'POST') {
    return { estado: 201, cuerpo: apiCrearOrden(cuerpo, servidor) };
  }
  if (ruta === '/api/edi') {
    return { estado: 200, cuerpo: apiEdi() };
  }
  if (ruta === '/api/pruebas/p5') {
    return { estado: 200, cuerpo: apiP5(metodo, cuerpo, servidor) };
  }
  if (ruta === '/api/pruebas/p7') {
    return { estado: 200, cuerpo: apiP7(metodo, cuerpo, servidor) };
  }
  if (ruta === '/api/pruebas/p11') {
    return { estado: 200, cuerpo: apiP11(servidor) };
  }
  throw new Fallo(404, 'No existe.');
}

// Changes the test modes
function cambiarModo(parametros) {
  const pares = Array.from(parametros.entries());
  for (let i = 0; i < pares.length; i++) {
    const clave = pares[i][0];
    const valor = pares[i][1];
    if (clave === 'p5' && valor === 'conmutar') {
      p5.pausaHasta = Date.now() + 14 * SEGUNDO;
      if (p5.abiertas.length === 2 || p5.abiertas[0] === 'TOSCDB1') {
        p5.abiertas = ['TOSCDB2'];
      } else {
        p5.abiertas = ['TOSCDB1'];
      }
    } else if (clave === 'fallida') {
      for (let j = 0; j < ordenes.length; j++) {
        if (ordenes[j].estado !== 'CONFIRMADA') {
          ordenes[j].estado = 'FALLIDA';
          ordenes[j].fija = true;
          break;
        }
      }
    } else if (clave === 'fijar') {
      for (let j = 0; j < ordenes.length; j++) {
        ordenes[j].fija = true;
      }
    } else if (clave === 'p5parar') {
      p5.activa = false;
    } else if (clave in modo) {
      if (/^\d+$/.test(valor)) {
        modo[clave] = Number(valor);
      } else {
        modo[clave] = valor;
      }
    }
  }
}

// Answers an API request
function responderApi(ruta, metodo, texto, servidor, res) {
  let estado = 200;
  let salida;
  try {
    if (ruta === '/actuator/health/liveness') {
      salida = { status: 'UP' };
    } else {
      let cuerpo = null;
      if (texto) {
        try {
          cuerpo = JSON.parse(texto);
        } catch (e) {
          throw new Fallo(400, 'La petición no se entiende.');
        }
      }
      const respuesta = api(ruta, metodo, cuerpo, servidor);
      estado = respuesta.estado;
      salida = respuesta.cuerpo;
    }
  } catch (e) {
    if (e instanceof Fallo) {
      estado = e.estado;
      salida = { error: e.message };
    } else {
      console.error(e);
      estado = 500;
      salida = { error: 'Error interno del simulador.' };
    }
  }
  res.writeHead(estado, { 'Content-Type': 'application/json', 'X-Servidor': servidor });
  res.end(JSON.stringify(salida));
}

// Sends a static file of the web interface
function responderFichero(ruta, servidor, res) {
  let nombre = 'index.html';
  if (ruta !== '/') {
    nombre = decodeURIComponent(ruta);
  }
  const fichero = path.resolve(path.join(ESTATICO, nombre));
  if (!fichero.startsWith(path.resolve(ESTATICO))) {
    res.writeHead(403);
    res.end();
    return;
  }
  fs.readFile(fichero, function (error, contenido) {
    if (error) {
      res.writeHead(404, { 'Content-Type': 'text/plain' });
      res.end('No existe');
      return;
    }
    const tipo = TIPOS_DE_FICHERO[path.extname(fichero)] || 'application/octet-stream';
    res.writeHead(200, { 'Content-Type': tipo, 'X-Servidor': servidor, 'Cache-Control': 'no-store' });
    res.end(contenido);
  });
}

// Serves a request as app01 or app02 in turns
function atender(req, res) {
  const url = new URL(req.url, 'http://x');
  const ruta = url.pathname;
  let servidor = 'app01';
  if (turno % 2 === 1) {
    servidor = 'app02';
  }
  turno++;

  if (ruta === '/__modo') {
    cambiarModo(url.searchParams);
    res.writeHead(200, { 'Content-Type': 'application/json' });
    res.end(JSON.stringify(modo));
    return;
  }
  if (ruta.startsWith('/api/') || ruta.startsWith('/actuator/')) {
    if (modo.red === 'caida') {
      req.socket.destroy();
      return;
    }
    let texto = '';
    req.on('data', function (trozo) {
      texto = texto + trozo;
    });
    req.on('end', function () {
      responderApi(ruta, req.method, texto, servidor, res);
    });
    return;
  }
  responderFichero(ruta, servidor, res);
}

sembrarOrdenes();
sembrarEdi();
sembrarP5();
setInterval(function () {
  avanzarOrdenes();
  avanzarP5();
}, 500);
setInterval(avanzarP7, SEGUNDO);
http.createServer(atender).listen(Number(PUERTO), '127.0.0.1', function () {
  console.log('Simulador en http://127.0.0.1:' + PUERTO);
});