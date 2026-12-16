<p align="center">
  <img src="docs/cabecera.png" alt="Universitat Oberta de Catalunya y mini-TOS" width="100%">
</p>

# Hacia el Puerto 4.0

**Infraestructura IT de alta disponibilidad para una terminal de contenedores automatizada**

Trabajo final de grado del Grado de Ingeniería Informática de la [Universitat Oberta de Catalunya](https://www.uoc.edu), área de Administración de redes y sistemas operativos, curso 2026/2027.

**Autor:** Alejandro Jesús Natera Ortiz  
**Tutora:** Laura Pacheco Mees  
**Profesor responsable:** David Bañeres Besora

## El laboratorio

El diseño se valida en un único servidor con Proxmox VE, que simula dos CPD con una red en tres capas, un par de *firewalls*, Oracle RAC, Kafka, un clúster de Pacemaker y un TOS de demostración, el mini-TOS. Once pruebas de fallo comprueban que el servicio continúa cuando cae cada componente.

<p align="center">
  <img src="docs/laboratorio.png" alt="Diseño del laboratorio en el host Proxmox VE" width="100%">
</p>

## Contenido

Este repositorio guarda las configuraciones, los *scripts* y el código del laboratorio, sin contraseñas ni direcciones públicas.

| Carpeta | Contenido |
|---|---|
| [`proxmox/`](proxmox) | Extracto de las redes del *host* y de los discos compartidos de ASM |
| [`cml/`](cml) | Configuración de los *switches* IOL-L2, VRF de los núcleos, cloud-init de RAD01, RAD02 y ECS01 y grúas simuladas |
| [`oracle/`](oracle) | Reglas de udev, límites de `grid`, fichero de respuestas de Grid Infrastructure y copia de RMAN |
| [`pfsense/`](pfsense) | Configuración de los dos *firewalls*, sin contraseñas ni claves |
| [`pacemaker/`](pacemaker) | Configuración del clúster EDI |
| [`kafka/`](kafka) | Configuración de los *brokers* y del tercer controlador y servicio de systemd |
| [`minitos/`](minitos) | Código del mini-TOS, *scripts* de SQL, *scripts* de las pruebas P6 y P8 y diagramas UML |
| [`bastionado/`](bastionado) | *Script* de bastionado de las máquinas Linux |
| [`oscap/`](oscap) | Informes de OpenSCAP de cada máquina, antes y después del bastionado |
| [`pruebas/`](pruebas) | Registros de las pruebas de fallo P2, P6, P8 y P9 |
| [`docs/`](docs) | Guía de reconstrucción del laboratorio |

## Reconstrucción

La [guía de reconstrucción](docs/Guia_reconstruccion_laboratorio.pdf) resume las 16 fases del despliegue, con la comprobación de cada una. El detalle completo, con todos los comandos, está en el anexo C de la memoria.

## Mini-TOS

El mini-TOS es una aplicación Spring Boot con Java 25 que simula el TOS de la terminal. Guarda las órdenes de trabajo en Oracle RAC, las envía al ECS por Kafka y procesa los mensajes EDI del buzón.

<p align="center">
  <img src="docs/minitos-muelle.png" alt="Vista Muelle del mini-TOS" width="85%">
</p>

## Licencia

[CC BY-NC-ND 3.0 ES](https://creativecommons.org/licenses/by-nc-nd/3.0/es/), la misma que la memoria.
