# syntax=docker/dockerfile:1
#
# WildFly 41 (standalone-full) con MediConecta ya configurado y desplegado
# (SCRUM-148). Lo construye docker-compose.yml desde la raiz del repo.

# ---------------------------------------------------------------------------
# 1. Compilar el WAR (backend y frontend) con el Maven Wrapper
# ---------------------------------------------------------------------------
FROM eclipse-temurin:21-jdk AS build

# El Maven Wrapper descarga Maven con curl o wget y lo descomprime con unzip.
RUN apt-get update \
    && apt-get install -y --no-install-recommends curl unzip \
    && rm -rf /var/lib/apt/lists/*

WORKDIR /build

# Primero el pom solo: las dependencias quedan en una capa propia y no se
# vuelven a bajar cuando cambia el codigo. sed por si el checkout es de Windows
# con CRLF (ver .gitattributes).
COPY .mvn/ .mvn/
COPY mvnw pom.xml ./
RUN sed -i 's/\r$//' mvnw && chmod +x mvnw \
    && ./mvnw -B -q dependency:go-offline -Dskip.frontend=true

# frontend-maven-plugin instala su propio Node en target/ y corre npm ci y
# npm run build: no hace falta Node en la imagen. Las pruebas corren en CI y
# con mvn test; aca se saltean para que el arranque entre en los 15 minutos.
COPY frontend/ frontend/
COPY src/ src/
RUN ./mvnw -B package -DskipTests

# ---------------------------------------------------------------------------
# 2. WildFly configurado con deploy/mediconecta-setup.cli
# ---------------------------------------------------------------------------
FROM quay.io/wildfly/wildfly:41.0.0.Final-jdk21

ARG POSTGRES_DRIVER_VERSION=42.7.4

WORKDIR /opt/jboss/mediconecta

# El script de configuracion busca el driver en deploy/postgresql.jar (paso 2
# del README).
ADD --chown=jboss:jboss \
    https://repo1.maven.org/maven2/org/postgresql/postgresql/${POSTGRES_DRIVER_VERSION}/postgresql-${POSTGRES_DRIVER_VERSION}.jar \
    deploy/postgresql.jar
COPY --chown=jboss:jboss deploy/mediconecta-setup.cli deploy/
COPY --chown=jboss:jboss docker/wildfly/configurar.sh docker/wildfly/arrancar.sh ./

# La configuracion se aplica al construir la imagen, con un servidor embebido:
# el contenedor arranca ya configurado y no espera a una segunda pasada del
# CLI. Los datos de la base se resuelven al arrancar desde el entorno (ver
# MEDICONECTA_DB_* en mediconecta-setup.cli).
RUN sed -i 's/\r$//' configurar.sh arrancar.sh && chmod +x configurar.sh arrancar.sh \
    && ./configurar.sh

# Todo WAR en deployments/ se despliega al arrancar.
COPY --from=build --chown=jboss:jboss /build/target/mediconecta.war \
    /opt/jboss/wildfly/standalone/deployments/mediconecta.war

EXPOSE 8080 9990 5672

ENTRYPOINT ["/opt/jboss/mediconecta/arrancar.sh"]
