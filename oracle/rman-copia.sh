#!/bin/bash
# Copia diaria de TOSCDB con RMAN, nivel 0 el domingo y nivel 1 el resto
# Uso: rman-copia.sh [0|1]

export ORACLE_BASE=/u01/app/oracle
export ORACLE_HOME=$ORACLE_BASE/product/26.0.0/dbhome_1
export ORACLE_SID=TOSCDB1
export PATH=$ORACLE_HOME/bin:/usr/bin:/bin
export NLS_DATE_FORMAT='YYYY-MM-DD HH24:MI:SS'

DESTINO=/copias/rman

case "${1:-}" in
  0|1) NIVEL=$1 ;;
  "")  if [ "$(date +%u)" = "7" ]; then NIVEL=0; else NIVEL=1; fi ;;
  *)   echo "Uso: $0 [0|1]"; exit 2 ;;
esac

echo "==== $(date '+%F %T') Copia de nivel $NIVEL de $ORACLE_SID ===="

if ! mountpoint -q /copias; then
  echo "ERROR: /copias no esta montado. No se hace la copia."
  exit 1
fi
if [ ! -w "$DESTINO" ]; then
  echo "ERROR: el usuario $(id -un) no puede escribir en $DESTINO."
  exit 1
fi

rman target / <<EOF
BACKUP AS COMPRESSED BACKUPSET INCREMENTAL LEVEL $NIVEL DATABASE PLUS ARCHIVELOG;
BACKUP RECOVERY AREA TO DESTINATION '$DESTINO';
DELETE NOPROMPT OBSOLETE;
LIST BACKUP SUMMARY;
EOF
codigo=$?

echo "==== $(date '+%F %T') Fin de la copia, codigo $codigo ===="
exit $codigo