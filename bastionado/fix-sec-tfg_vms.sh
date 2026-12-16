#!/bin/bash
# Bastionado de las VM Oracle Linux según el perfil ANSSI-BP-028 intermedio
# Uso: sudo bash fix-sec-tfg_vms.sh

set -u
if [ "$(id -u)" -ne 0 ]; then
  echo "Ejecútalo con sudo."
  exit 1
fi
NODO=$(hostname -s)
echo "Bastionado de $NODO"

# 1. Parámetros del núcleo y de la red
cat > /etc/sysctl.d/90-tfg-bastionado.conf << 'EOF'
# Núcleo
kernel.dmesg_restrict = 1
kernel.perf_event_paranoid = 2
kernel.perf_cpu_time_max_percent = 1
kernel.perf_event_max_sample_rate = 1
kernel.randomize_va_space = 2
kernel.sysrq = 0
kernel.yama.ptrace_scope = 1
net.core.bpf_jit_harden = 2
vm.mmap_min_addr = 65536
fs.protected_fifos = 2
fs.protected_regular = 2
fs.suid_dumpable = 0
# IPv4: ningún servidor enruta ni acepta redirecciones
net.ipv4.ip_forward = 0
net.ipv4.conf.all.accept_redirects = 0
net.ipv4.conf.default.accept_redirects = 0
net.ipv4.conf.all.secure_redirects = 0
net.ipv4.conf.default.secure_redirects = 0
net.ipv4.conf.all.send_redirects = 0
net.ipv4.conf.default.send_redirects = 0
net.ipv4.conf.all.accept_source_route = 0
net.ipv4.conf.all.accept_local = 0
net.ipv4.conf.all.route_localnet = 0
net.ipv4.conf.all.shared_media = 0
net.ipv4.conf.default.shared_media = 0
net.ipv4.conf.all.arp_ignore = 2
net.ipv4.conf.all.arp_filter = 0
net.ipv4.icmp_ignore_bogus_error_responses = 1
net.ipv4.tcp_rfc1337 = 1
net.ipv4.tcp_syncookies = 1
# IPv6: el laboratorio no lo usa, así que no se acepta nada de los routers
net.ipv6.conf.all.accept_redirects = 0
net.ipv6.conf.default.accept_redirects = 0
net.ipv6.conf.all.accept_source_route = 0
net.ipv6.conf.default.accept_source_route = 0
net.ipv6.conf.all.accept_ra_defrtr = 0
net.ipv6.conf.default.accept_ra_defrtr = 0
net.ipv6.conf.all.accept_ra_pinfo = 0
net.ipv6.conf.default.accept_ra_pinfo = 0
net.ipv6.conf.all.accept_ra_rtr_pref = 0
net.ipv6.conf.default.accept_ra_rtr_pref = 0
net.ipv6.conf.all.autoconf = 0
net.ipv6.conf.default.autoconf = 0
net.ipv6.conf.all.max_addresses = 1
net.ipv6.conf.default.max_addresses = 1
net.ipv6.conf.all.router_solicitations = 0
net.ipv6.conf.default.router_solicitations = 0
EOF
# En los nodos RAC, Oracle fija su propio rango de puertos y necesita más procesos
case "$NODO" in
  rac*) rm -f /etc/sysctl.d/91-tfg-puertos.conf ;;
  *) printf 'kernel.pid_max = 65536\nnet.ipv4.ip_local_port_range = 32768 65535\n' > /etc/sysctl.d/91-tfg-puertos.conf ;;
esac
sysctl --system > /dev/null && echo "  sysctl aplicado"

# 2. sudo: un terminal propio para cada orden y sin ejecutar nada del directorio actual
printf 'Defaults use_pty\nDefaults ignore_dot\n' > /etc/sudoers.d/90-tfg
chmod 440 /etc/sudoers.d/90-tfg
if visudo -cq; then
  echo "  sudo configurado"
else
  rm -f /etc/sudoers.d/90-tfg
  echo "  ERROR en sudoers, se ha deshecho el cambio"
fi
printf '%s\n' '-a always,exit -F path=/usr/bin/sudo -F perm=x -F auid>=1000 -F auid!=unset -k privileged' \
  '-a always,exit -F arch=b32 -F path=/usr/bin/sudo -F perm=x -F auid>=1000 -F auid!=unset -k privileged' \
  '-a always,exit -F arch=b64 -F path=/usr/bin/sudo -F perm=x -F auid>=1000 -F auid!=unset -k privileged' > /etc/audit/rules.d/90-tfg-sudo.rules
augenrules --load > /dev/null 2>&1 && echo "  auditoría de sudo cargada"

# 3. Sesiones: se cierran tras 10 minutos sin actividad
echo 'declare -xr TMOUT=600' > /etc/profile.d/tfg-tmout.sh
mkdir -p /etc/systemd/logind.conf.d
printf '[Login]\nStopIdleSessionSec=600\n' > /etc/systemd/logind.conf.d/90-tfg.conf
echo "  tiempo de inactividad de 10 minutos"

# 4. Contraseñas: 15 caracteres de cuatro tipos, bloqueo tras tres fallos y sin repetir las dos últimas
mkdir -p /etc/security/pwquality.conf.d
printf 'minlen = 15\nminclass = 4\ndcredit = -1\nucredit = -1\nlcredit = -1\nocredit = -1\nretry = 3\n' > /etc/security/pwquality.conf.d/90-tfg.conf
sed -i 's/^PASS_MIN_LEN.*/PASS_MIN_LEN 15/' /etc/login.defs
grep -q '^PASS_MIN_LEN' /etc/login.defs || echo 'PASS_MIN_LEN 15' >> /etc/login.defs
printf 'deny = 3\nfail_interval = 900\nunlock_time = 900\neven_deny_root\nroot_unlock_time = 900\n' > /etc/security/faillock.conf
printf 'remember = 2\n' > /etc/security/pwhistory.conf
authselect enable-feature with-faillock > /dev/null && echo "  bloqueo por intentos fallidos activado"
authselect enable-feature with-pwhistory > /dev/null && echo "  historial de contraseñas activado"
chage -M 365 root
echo "  política de contraseñas aplicada"

# 5. Acceso de root y claves del servidor SSH
: > /etc/securetty
if getent group ssh_keys > /dev/null; then
  chgrp ssh_keys /etc/ssh/ssh_host_*_key
else
  chgrp root /etc/ssh/ssh_host_*_key
fi
chmod 600 /etc/ssh/ssh_host_*_key
echo "  root sin acceso directo y claves del servidor SSH protegidas"

# 6. dnf comprueba la firma también de los paquetes locales. En RAC no, por el paquete cvuqdisk de Oracle
case "$NODO" in
  rac*) ;;
  *) grep -q '^localpkg_gpgcheck' /etc/dnf/dnf.conf || echo 'localpkg_gpgcheck=1' >> /etc/dnf/dnf.conf
     echo "  firma de paquetes locales obligatoria" ;;
esac

# 7. En los nodos RAC, /u01 sin ficheros de dispositivo. Se aplica en caliente y queda en fstab
case "$NODO" in
  rac*) if ! grep -Eq '[[:space:]]/u01[[:space:]].*nodev' /etc/fstab; then
          sed -i -E 's#^(/dev/ol/u01[[:space:]]+/u01[[:space:]]+xfs[[:space:]]+)defaults#\1defaults,nodev#' /etc/fstab
          systemctl daemon-reload
        fi
        mount -o remount,nodev /u01 && echo "  /u01 con nodev" ;;
esac

# 8. AIDE: base de datos de los ficheros del sistema para detectar cambios
if dnf install -y -q aide > /dev/null 2>&1; then
  echo "  creando la base de datos de AIDE, tarda unos minutos..."
  aide --init > /dev/null 2>&1
  mv -f /var/lib/aide/aide.db.new.gz /var/lib/aide/aide.db.gz
  echo "  AIDE instalado"
else
  echo "  no se ha podido instalar AIDE, revisa la salida a los repositorios"
fi

echo "Terminado en $NODO. Repite la evaluación de OpenSCAP para ver el resultado."