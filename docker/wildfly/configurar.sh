#!/bin/sh
# Aplica deploy/mediconecta-setup.cli sobre standalone-full.xml al construir la
# imagen (SCRUM-148).
#
# El script esta pensado para un servidor que ya corre (jboss-cli --connect).
# En la imagen no hay servidor corriendo: se lo envuelve con embed-server, que
# levanta WildFly dentro del propio CLI, sin abrir puertos, y se le saca el
# "reload" final, que en un servidor embebido no hace falta.
set -eu

cd /opt/jboss/mediconecta

{
  echo "embed-server --server-config=standalone-full.xml --std-out=echo"
  sed -e 's/\r$//' -e '/^reload[[:space:]]*$/d' deploy/mediconecta-setup.cli
  echo "stop-embedded-server"
} > /tmp/configurar.cli

"$JBOSS_HOME/bin/jboss-cli.sh" --file=/tmp/configurar.cli

# Lo que dejo el servidor embebido no tiene que viajar en la imagen.
rm -rf /tmp/configurar.cli \
       "$JBOSS_HOME/standalone/configuration/standalone_xml_history" \
       "$JBOSS_HOME/standalone/data" \
       "$JBOSS_HOME/standalone/log" \
       "$JBOSS_HOME/standalone/tmp"
