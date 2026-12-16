#!/bin/bash
# P8 test, COPRAR messages by SFTP during the failover
# Usage: p8-edi.sh [messages] [seconds between messages]

MENSAJES="${1:-100}"
PAUSA="${2:-1}"
DESTINO="${P8_DESTINO:-naviera@edi-nfs.tfg.local}"
CLAVE="${P8_CLAVE:-$HOME/.ssh/naviera}"
API="${P8_API:-http://tos.tfg.local/api/edi}"
VIAJE="${P8_VIAJE:-PRUEBAP8}"
REINTENTOS=60

case "$MENSAJES" in
  '' | *[!0-9]*)
    echo "Uso: $0 [mensajes] [segundos entre mensajes]"
    exit 2
    ;;
esac
if ((MENSAJES < 1 || MENSAJES > 9999)); then
  echo "El número de mensajes debe estar entre 1 y 9999."
  exit 2
fi
if [ ! -r "$CLAVE" ]; then
  echo "No se puede leer la clave $CLAVE."
  exit 1
fi

SERIE=$(date +%d%H%M%S)
REGISTRO="p8-$(date +%Y%m%d-%H%M%S).log"
TEMPORAL=$(mktemp -d)
trap 'rm -rf "$TEMPORAL"' EXIT

# Prints a COPRAR interchange with reference $1
coprar() {
  local referencia="$1"
  local fecha
  fecha=$(date +%y%m%d:%H%M)
  echo "UNB+UNOA:2+NAVIERA1+TFGTERM+$fecha+$referencia'"
  echo "UNH+1+COPRAR:D:95B:UN:ITG12'"
  echo "BGM+43+ORD$referencia+9'"
  echo "TDT+20+$VIAJE+1++NV1:172:20+++C6XY2:103::BUQUE DE PRUEBA'"
  echo "LOC+11+ESTFG:139:6'"
  echo "NAD+CA+NV1:160:20'"
  echo "EQD+CN+TFGU1000008+22G1:102:5++3+5'"
  echo "MEA+AAE+G+KGM:24500'"
  echo "EQD+CN+TFGU1000136+45G1:102:5++3+5'"
  echo "CNT+16:2'"
  echo "UNT+10+1'"
  echo "UNZ+1+$referencia'"
}

# Uploads file $1 as $2 until the server accepts it
enviar() {
  local fichero="$1"
  local nombre="$2"
  local lote="$TEMPORAL/lote.sftp"
  echo "put $fichero $nombre.tmp" > "$lote"
  echo "rename $nombre.tmp $nombre.edi" >> "$lote"

  INTENTOS=0
  while ((INTENTOS < REINTENTOS)); do
    INTENTOS=$((INTENTOS + 1))
    if sftp -q -b "$lote" -i "$CLAVE" -o BatchMode=yes -o ConnectTimeout=5 \
      -o ServerAliveInterval=2 -o ServerAliveCountMax=2 "$DESTINO" > /dev/null 2>> "$REGISTRO"; then
      return 0
    fi
    sleep 2
  done
  return 1
}

# Prints field $1 of the /api/edi summary
campo() {
  local respuesta
  respuesta=$(curl -s --max-time 5 "$API")
  echo "$respuesta" | grep -o "\"$1\" *: *[0-9]*" | head -1 | grep -o '[0-9]*$'
}

registrados_antes=$(campo registrados)
rechazados_antes=$(campo rechazados)
if [ -z "$registrados_antes" ] || [ -z "$rechazados_antes" ]; then
  echo "El mini-TOS no responde en $API. La prueba no empieza."
  exit 1
fi

echo "Serie $SERIE. $MENSAJES mensajes a $DESTINO, uno cada $PAUSA s."
echo "Conmuta el clúster EDI mientras se envían."

enviados=0
repetidos=0
sin_entregar=0
mayor=0
for ((n = 1; n <= MENSAJES; n++)); do
  referencia=$(printf 'P%s%04d' "$SERIE" "$n")
  nombre=$(printf 'coprar-%s-%04d' "$SERIE" "$n")
  coprar "$referencia" > "$TEMPORAL/$nombre"

  inicio=$(date +%s%N)
  if enviar "$TEMPORAL/$nombre" "$nombre"; then
    enviados=$((enviados + 1))
    estado="entregado"
  else
    sin_entregar=$((sin_entregar + 1))
    estado="SIN ENTREGAR"
  fi
  milisegundos=$((($(date +%s%N) - inicio) / 1000000))

  if ((INTENTOS > 1)); then
    repetidos=$((repetidos + 1))
  fi
  if ((milisegundos > mayor)); then
    mayor=$milisegundos
  fi
  segundos=$((milisegundos / 1000))
  decimas=$((milisegundos % 1000 / 100))
  echo "$(date +%T)  $nombre.edi  $estado en $INTENTOS intento(s) y $segundos,$decimas s" | tee -a "$REGISTRO"

  rm -f "$TEMPORAL/$nombre"
  sleep "$PAUSA"
done

# Resends the first interchange as a duplicate
referencia=$(printf 'P%s%04d' "$SERIE" 1)
nombre="coprar-$SERIE-reenvio"
coprar "$referencia" > "$TEMPORAL/$nombre"
if enviar "$TEMPORAL/$nombre" "$nombre"; then
  echo "$(date +%T)  $nombre.edi  entregado. Es el duplicado que debe rechazarse." | tee -a "$REGISTRO"
  reenvio=1
else
  echo "$(date +%T)  $nombre.edi  SIN ENTREGAR" | tee -a "$REGISTRO"
  reenvio=0
fi

echo "Esperando a que el mini-TOS vacíe el buzón."
for ((espera = 0; espera < 90; espera++)); do
  sleep 2
  if [ "$(campo enEntrada)" = "0" ] && [ "$(campo enCurso)" = "0" ]; then
    break
  fi
done

registrados_despues=$(campo registrados)
rechazados_despues=$(campo rechazados)
registrados=$((registrados_despues - registrados_antes))
rechazados=$((rechazados_despues - rechazados_antes))

{
  echo
  echo "Mensajes entregados por SFTP: $enviados de $MENSAJES"
  echo "Mensajes que el mini-TOS ha registrado: $registrados"
  echo "Rechazados por duplicado: $rechazados (se esperaba $reenvio)"
  echo "Envíos que necesitaron reintentos: $repetidos"
  echo "Mayor tiempo de un envío: $((mayor / 1000)),$((mayor % 1000 / 100)) s"
  if ((sin_entregar == 0 && registrados == MENSAJES && rechazados == reenvio)); then
    echo "RESULTADO CORRECTO. No se ha perdido ni duplicado ningún mensaje."
  else
    echo "RESULTADO INCORRECTO. Revisa /api/edi y las carpetas del buzón."
  fi
} | tee -a "$REGISTRO"
echo "Registro en $REGISTRO"