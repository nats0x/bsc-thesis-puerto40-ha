#!/usr/bin/env python3
"""ECS simulado: reparte las órdenes de Kafka entre las grúas y publica las confirmaciones"""

import json
import logging
import os
import signal
import socket
import time
from collections import OrderedDict
from concurrent.futures import ThreadPoolExecutor

from confluent_kafka import Consumer, KafkaError, Producer

BROKERS = os.environ.get("ECS_BROKERS", "kaf01.tfg.local:9092,kaf02.tfg.local:9092")
TOPIC_ORDENES = "tos.ordenes"
TOPIC_CONFIRMACIONES = "ecs.confirmaciones"

# Grúa, dirección y bloques del patio que atiende.
GRUAS = OrderedDict([
    ("ASC01", ("10.40.30.31", "ABC")),
    ("ASC02", ("10.40.30.32", "DEF")),
    ("ASC03", ("10.40.30.33", "GH")),
])
PUERTO = int(os.environ.get("ECS_PUERTO_GRUA", "5000"))
ESPERA_CONEXION = 3
ESPERA_MOVIMIENTO = 30
RECORDADAS = 20000

log = logging.getLogger("ecs")
seguir = True
hechas = OrderedDict()


def parar(*_):
    global seguir
    seguir = False


def grua_del_bloque(bloque):
    for nombre, (_, bloques) in GRUAS.items():
        if bloque and bloque.upper() in bloques:
            return nombre
    return "ASC01"


def mover(grua, orden):
    """Envía la orden a una grúa y espera su respuesta. Devuelve True si la grúa la completa."""
    direccion = GRUAS[grua][0]
    linea = "{} {} {}\n".format(orden["numero"], orden.get("movimiento", "-"), orden.get("contenedor", "-"))
    with socket.create_connection((direccion, PUERTO), timeout=ESPERA_CONEXION) as conexion:
        conexion.settimeout(ESPERA_MOVIMIENTO)
        conexion.sendall(linea.encode("ascii", "replace"))
        respuesta = conexion.makefile("r", encoding="ascii", errors="replace").readline().strip()
    return respuesta == "HECHO {}".format(orden["numero"])


def ejecutar(orden):
    """Ejecuta una orden en su grúa y, si no responde, en las otras dos. Devuelve (grúa, resultado)."""
    primera = grua_del_bloque(orden.get("bloque"))
    candidatas = [primera] + [g for g in GRUAS if g != primera]
    for grua in candidatas:
        inicio = time.monotonic()
        try:
            if mover(grua, orden):
                log.info("Orden %s (%s de %s, bloque %s) hecha por %s en %.1f s", orden["numero"],
                         orden.get("movimiento"), orden.get("contenedor"), orden.get("bloque"), grua,
                         time.monotonic() - inicio)
                return grua, "HECHO"
            log.warning("Orden %s: %s ha respondido algo inesperado", orden["numero"], grua)
        except OSError as error:
            log.warning("Orden %s: %s no responde (%s)", orden["numero"], grua, error)
    log.error("Orden %s: ninguna grúa la ha completado", orden["numero"])
    return primera, "FALLO"


def trabajo_de_una_grua(ordenes):
    return [(orden, *ejecutar(orden)) for orden in ordenes]


def leer(mensaje):
    """Convierte un mensaje de Kafka en una orden, o devuelve None si no es válido."""
    try:
        orden = json.loads(mensaje.value().decode("utf-8"))
        orden["numero"] = int(orden["numero"])
        return orden
    except (ValueError, KeyError, TypeError, AttributeError, UnicodeDecodeError):
        log.warning("Mensaje descartado por no ser una orden: %r", mensaje.value())
        return None


def confirmar(productor, numero, grua, resultado):
    cuerpo = json.dumps({"numero": numero, "equipo": grua, "resultado": resultado}, separators=(",", ":"))
    productor.produce(TOPIC_CONFIRMACIONES, key=str(numero), value=cuerpo)


def main():
    logging.basicConfig(level=logging.INFO, format="%(asctime)s %(levelname)s %(message)s")
    signal.signal(signal.SIGTERM, parar)
    signal.signal(signal.SIGINT, parar)

    consumidor = Consumer({
        "bootstrap.servers": BROKERS,
        "group.id": "ecs",
        "client.id": "ecs01",
        "auto.offset.reset": "earliest",
        "enable.auto.commit": False,
    })
    productor = Producer({
        "bootstrap.servers": BROKERS,
        "client.id": "ecs01",
        "acks": "all",
        "enable.idempotence": True,
    })
    consumidor.subscribe([TOPIC_ORDENES])
    log.info("ECS en marcha. Brokers %s, grúas %s", BROKERS, ", ".join(GRUAS))

    with ThreadPoolExecutor(max_workers=len(GRUAS)) as hilos:
        while seguir:
            mensajes = consumidor.consume(num_messages=12, timeout=1.0)
            if not mensajes:
                continue
            por_grua = OrderedDict()
            leidas = 0
            for mensaje in mensajes:
                if mensaje.error():
                    if mensaje.error().code() != KafkaError._PARTITION_EOF:
                        log.warning("Kafka: %s", mensaje.error())
                    continue
                leidas += 1
                orden = leer(mensaje)
                if orden is None:
                    continue
                if orden["numero"] in hechas:
                    confirmar(productor, orden["numero"], *hechas[orden["numero"]])
                    log.info("Orden %s repetida. Se confirma otra vez sin moverla", orden["numero"])
                    continue
                cola = por_grua.setdefault(grua_del_bloque(orden.get("bloque")), [])
                if all(o["numero"] != orden["numero"] for o in cola):
                    cola.append(orden)
            for resultados in hilos.map(trabajo_de_una_grua, por_grua.values()):
                for orden, grua, resultado in resultados:
                    hechas[orden["numero"]] = (grua, resultado)
                    confirmar(productor, orden["numero"], grua, resultado)
            while len(hechas) > RECORDADAS:
                hechas.popitem(last=False)
            if leidas == 0:
                continue
            pendientes = productor.flush(30)
            if pendientes:
                log.error("Quedan %d confirmaciones sin publicar. El lote se repetirá", pendientes)
                raise SystemExit(1)
            consumidor.commit(asynchronous=False)

    productor.flush(10)
    consumidor.close()
    log.info("ECS parado")


if __name__ == "__main__":
    main()