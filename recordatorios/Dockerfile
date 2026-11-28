# syntax=docker/dockerfile:1
#
# ServicioDeRecordatorios (Node.js + NestJS), suscriptor AMQP del topico
# TurnoConfirmado (SCRUM-148). Lo construye docker-compose.yml.

FROM node:24-alpine AS build
WORKDIR /app
COPY package.json package-lock.json tsconfig.json ./
RUN npm ci
COPY src/ src/
RUN npm run build

FROM node:24-alpine
ENV NODE_ENV=production
WORKDIR /app
COPY package.json package-lock.json ./
RUN npm ci --omit=dev
COPY --from=build /app/dist ./dist
# El almacen de recordatorios es un archivo JSON (RECORDATORIOS_ARCHIVO, por
# defecto data/recordatorios.json): la carpeta tiene que ser del usuario node.
RUN mkdir -p data && chown node:node data
USER node
EXPOSE 3000
CMD ["node", "dist/main.js"]
