#!/bin/bash
# P6 test, load through the HAProxy VIP
# Usage: p6-carga.sh [seconds] [url]

SEGUNDOS="${1:-600}"
URL="${2:-http://tos.tfg.local/api/estado}"
REGISTRO="p6-$(date +%Y%m%d-%H%M%S).log"

case "$SEGUNDOS" in
  '' | *[!0-9]*)
    echo "Uso: $0 [segundos] [url]"
    exit 2
    ;;
esac

# Prints the summary of the log
resumen() {
  echo
  awk -F';' '
    {
      milisegundos = $1
      hora = $2
      codigo = $3
      servidor = $4
      total++
      if (codigo == "200") {
        correctas++
        por_servidor[servidor]++
        if (ultima_correcta != "" && milisegundos - ultima_correcta > mayor_corte) {
          mayor_corte = milisegundos - ultima_correcta
          corte_desde = hora_correcta
          corte_hasta = hora
        }
        ultima_correcta = milisegundos
        hora_correcta = hora
      } else {
        fallidas++
        por_codigo[codigo]++
        if (primera_fallida == "") {
          primera_fallida = hora
        }
        ultima_fallida = hora
      }
    }
    END {
      if (total == 0) {
        print "No se ha enviado ninguna petición."
        exit
      }
      printf "Peticiones enviadas: %d\n", total
      printf "Respuestas correctas (200): %d\n", correctas
      for (servidor in por_servidor) {
        nombre = servidor
        if (servidor == "") {
          nombre = "servidor sin identificar"
        }
        printf "  atendidas por %s: %d\n", nombre, por_servidor[servidor]
      }
      printf "Peticiones fallidas: %d\n", fallidas
      for (codigo in por_codigo) {
        nombre = codigo
        if (codigo == "000") {
          nombre = "000 (sin respuesta)"
        }
        printf "  con código %s: %d\n", nombre, por_codigo[codigo]
      }
      if (fallidas > 0) {
        printf "Primera fallida a las %s y última a las %s\n", primera_fallida, ultima_fallida
      }
      if (correctas > 1) {
        segundos = sprintf("%.1f", mayor_corte / 1000)
        sub(/\./, ",", segundos)
        printf "Mayor tiempo entre dos respuestas correctas: %s s (de %s a %s)\n", segundos, corte_desde, corte_hasta
      }
    }' "$REGISTRO"
  echo "Registro completo en $REGISTRO"
}
trap 'resumen; exit 0' INT

echo "Una petición por segundo a $URL durante $SEGUNDOS s."
echo "Ctrl+C la corta antes de tiempo y muestra el resumen."

for ((i = 1; i <= SEGUNDOS; i++)); do
  inicio=$(date +%s%N)
  respuesta=$(curl -s -o /dev/null --max-time 0.9 -w '%{http_code};%header{X-Servidor};%{time_total}' "$URL")
  if [ -z "$respuesta" ]; then
    respuesta="000;;"
  fi
  hora=$(date +%T)
  codigo=$(echo "$respuesta" | cut -d';' -f1)
  servidor=$(echo "$respuesta" | cut -d';' -f2)
  echo "$((inicio / 1000000));$hora;$respuesta" >> "$REGISTRO"
  printf '%4d  %s %s %s\n' "$i" "$hora" "$codigo" "$servidor"

  transcurrido=$((($(date +%s%N) - inicio) / 1000000))
  resto=$((1000 - transcurrido))
  if ((resto > 0)); then
    sleep "$(awk -v ms="$resto" 'BEGIN { printf "%.3f", ms / 1000 }')"
  fi
done

resumen