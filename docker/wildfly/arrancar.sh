#!/bin/sh
# Punto de entrada del contenedor de WildFly (SCRUM-148): crea los usuarios de
# WildFly con las claves del entorno y arranca standalone-full.
#
# Los usuarios se crean al arrancar y no al construir la imagen: asi las claves
# salen del .env y nunca quedan guardadas en una capa de la imagen.
set -eu

: "${RECORDATORIOS_CLAVE:?Falta RECORDATORIOS_CLAVE (ver .env.example)}"

# Usuario de aplicacion con el que ServicioDeRecordatorios se conecta por AMQP
# (paso 6 de mediconecta-setup.cli). Si el contenedor ya habia arrancado antes,
# el usuario existe y add-user falla: se deja como estaba.
"$JBOSS_HOME/bin/add-user.sh" -a -s -u recordatorios -p "$RECORDATORIOS_CLAVE" -g recordatorios \
  || echo "add-user: el usuario recordatorios ya existia, se deja como estaba."

# Usuario de la consola de administracion, solo si se definio su clave.
if [ -n "${WILDFLY_ADMIN_CLAVE:-}" ]; then
  "$JBOSS_HOME/bin/add-user.sh" -s -u admin -p "$WILDFLY_ADMIN_CLAVE" \
    || echo "add-user: el usuario admin ya existia, se deja como estaba."
fi

# -b 0.0.0.0: escuchar en todas las interfaces del contenedor, si no los
# puertos publicados no llegan al servidor.
exec "$JBOSS_HOME/bin/standalone.sh" -c standalone-full.xml -b 0.0.0.0 -bmanagement 0.0.0.0
