---
title: "MediConecta - Ensayo de las condiciones G1 a G9"
---

# Ensayo de las condiciones G1 a G9

Preparado para el 3.er checkpoint (30/11/2026) por SCRUM-143, "[QA] Ensayo de las condiciones G1 a
G9 para la entrega final". La evidencia se relevó el 29/11/2026 sobre `origin/main` y las ramas
remotas, en modo de solo lectura. Ningún estado figura como CUMPLE sin un comando o archivo que lo
respalde.

## Lo que pide la cátedra

3.er checkpoint (30/11): "Ensayo de las condiciones G1 a G9: muestran cómo las van a cumplir en la
entrega final y qué les falta."

Entrega final (07/12): "Condiciones G1 a G9 (eliminatorias). Si una sola no se cumple, la entrega
queda desaprobada:
Build reproducible con un solo comando.
Tag v1.0-final en main antes del inicio de su turno.
Pipeline de CI en verde.
Jira al día.
Sin secretos en el historial del repositorio.
Demo en vivo.
Declaración de uso de IA.
Informe honesto."

Y además: "IA generativa: declárenla. Un “CUMPLE” dictaminado por IA sin evidencia cuenta como NO
VERIFICABLE."

### Numeración usada

El mensaje enumera ocho condiciones para G1 a G9. Se numeran en el orden del mensaje, que coincide
con los títulos de Jira (G1 = SCRUM-148, G2 y G3 = SCRUM-149, G5 = SCRUM-150):

| G | Condición | G | Condición |
|---|---|---|---|
| G1 | Build reproducible con un solo comando | G6 | Demo en vivo |
| G2 | Tag v1.0-final en main | G7 | Declaración de uso de IA |
| G3 | Pipeline de CI en verde | G8 | Informe honesto |
| G4 | Jira al día | G9 | **A confirmar con el PDF de Criterios de Testing** |
| G5 | Sin secretos en el historial | | |

G9 no figura en el mensaje. Hoy el repositorio llama "condición G9" a la regla "ningún defecto
conocido omitido del registro" ([plan de pruebas](plan-de-pruebas.md) §6 y §8,
[registro de defectos](registro-de-defectos.md)), que en esta numeración queda dentro de G8. Hay que
confirmar G9 contra el PDF de Criterios de Testing (Clase 15) antes del 07/12.

## Resumen

| G | Estado hoy | Qué falta, en una línea | Jira / responsable |
|---|---|---|---|
| G1 | PARCIAL | PR #82 abierto, desactualizado y sin `MEDICONECTA_JWT_SECRETO` | SCRUM-148 · Luca Perez Ciccone |
| G2 | FALTA | No existe ningún tag; se crea el 07/12 antes del turno | SCRUM-149 · Juan Pablo Mantegazza |
| G3 | CUMPLE (hoy) | Mantenerlo en verde sobre el commit del tag | SCRUM-149 · Juan Pablo Mantegazza |
| G4 | PARCIAL | 3 épicas viejas sin cerrar, sin fechas, QA a verificar | Todo el equipo |
| G5 | PARCIAL | gitleaks no corre en ningún lado | SCRUM-150 · mlopezscala |
| G6 | PARCIAL | Guion con arranque manual y Basic; sin flujo de IA | SCRUM-115 (defensa) |
| G7 | PARCIAL | Falta el detalle por herramienta (Entregable #7) | A asignar en Jira |
| G8 | PARCIAL | El plan dice que no hay IA en el sistema; hay que corregirlo | SCRUM-143 / SCRUM-144 |
| G9 | A CONFIRMAR | Identificar la condición en el PDF | SCRUM-143 |

## G1 — Build reproducible con un solo comando

- **Requisito:** "Build reproducible con un solo comando."
- **Cómo se cumple el 07/12:** desde un clon limpio de `main`, `docker compose up --build`
  (el [plan de pruebas](plan-de-pruebas.md) §8 fija ≤ 15 min). Levanta `db` (PostgreSQL 18),
  `wildfly` (WildFly 41 `standalone-full` con Artemis embebido, los sistemas externos simulados y la
  SPA dentro del WAR) y `recordatorios` (NestJS). API en `http://localhost:8080/mediconecta/api`.
- **Evidencia hoy:**
  - `ls docker-compose*` en `main`: no existe.
  - `git ls-tree origin/feature/SCRUM-148-docker-compose`: trae `docker-compose.yml`, `.env.example`,
    `docker/wildfly/{Dockerfile,arrancar.sh,configurar.sh}`, `recordatorios/Dockerfile`, `mvnw`.
  - `docker compose config --services` sobre una copia del archivo de esa rama: `db`, `wildfly`,
    `recordatorios`, rc=0. **No se construyeron las imágenes** (puede tardar ~15 min).
  - `gh pr list --head feature/SCRUM-148-docker-compose`: PR #82 `OPEN`, CI `SUCCESS`.
  - `git rev-list --count origin/feature/SCRUM-148-docker-compose..origin/main`: **22** commits atrás.
  - `git grep -c JWT_SECRETO origin/feature/SCRUM-148-docker-compose`: sin coincidencias. La
    autenticación JWT llegó después (SCRUM-145, `a70fbc4`) y `TokenJwt` exige
    `MEDICONECTA_JWT_SECRETO` de al menos 32 bytes o el despliegue falla.
- **Estado:** PARCIAL.
- **Brecha:** actualizar el PR #82 con `main`, agregar `MEDICONECTA_JWT_SECRETO` al servicio
  `wildfly` y a `.env.example`, revisar que el healthcheck siga respondiendo con JWT, mergear y
  cronometrar un `docker compose up --build` desde un clon limpio.
- **Jira:** SCRUM-148 (En revisión) · Luca Perez Ciccone.

## G2 — Tag v1.0-final en main

- **Requisito:** "Tag v1.0-final en main antes del inicio de su turno."
- **Cómo se cumple el 07/12:** con todo mergeado y el CI en verde,
  `git tag -a v1.0-final -m "Entrega final" origin/main` y `git push origin v1.0-final`, antes del
  horario del grupo.
- **Evidencia hoy:** `git tag -l` y `git ls-remote --tags origin`: sin ningún tag.
- **Estado:** FALTA (se hace el día de la entrega).
- **Brecha:** confirmar el horario del turno del grupo y fijar una hora de corte de merges.
- **Jira:** SCRUM-149 · Juan Pablo Mantegazza.

## G3 — Pipeline de CI en verde

- **Requisito:** "Pipeline de CI en verde."
- **Cómo se cumple el 07/12:** el workflow [`ci.yml`](../.github/workflows/ci.yml) en verde sobre el
  commit que lleva el tag. Corre Vitest (SPA), Jest (`recordatorios`), `mvn verify` (build, JUnit,
  gate de JaCoCo), PIT, SonarCloud con `-Dsonar.qualitygate.wait=true` y publica los reportes.
- **Evidencia hoy:**
  - `gh run list --branch main --limit 5`: 4 corridas, las 4 `success`; la última, PR #94,
    2026-11-29 14:50, 3m37s.
  - `gh run view 46274992525`: todos los pasos `success`, incluido "Analisis de SonarCloud (Quality
    Gate)".
- **Estado:** CUMPLE hoy. Se vuelve a verificar sobre el commit del tag.
- **Brecha:** el paso de gitleaks (G5) todavía no existe; cuando se agregue también tiene que pasar.
- **Jira:** SCRUM-149 · Juan Pablo Mantegazza.

## G4 — Jira al día

- **Requisito:** "Jira al día."
- **Cómo se cumple el 07/12:** tablero DAI_II (clave SCRUM) sin issues abiertos que ya estén hechos,
  cada issue con responsable y estado real, y QA designado.
- **Evidencia hoy (relevada en el tablero el 29/11):** 22 issues abiertos: 13 "En revisión", 6
  tareas "Por hacer" (SCRUM-155 UI, SCRUM-150 gitleaks, SCRUM-144 IA, SCRUM-143 este ensayo,
  SCRUM-142 ADRs, ya en revisión con el PR #95, y SCRUM-115 defensa) y 3 épicas sin responsable en
  "Por hacer": SCRUM-38 "Frontend de los primeros componentes", SCRUM-56 "Mensajeria asincronica
  (checkpoint 19/10)" y SCRUM-57 "Documentacion del checkpoint 19/10". Ningún issue tiene fecha.
- **Estado:** PARCIAL.
- **Brecha:** cerrar o actualizar las tres épicas, pasar SCRUM-142 a "En revisión", mover cada PR
  mergeado a "Finalizado", y verificar en el tablero que haya un QA designado (requisito del
  checkpoint).
- **Jira:** todo el equipo, cada uno sus issues.

## G5 — Sin secretos en el historial del repositorio

- **Requisito:** "Sin secretos en el historial del repositorio."
- **Cómo se cumple el 07/12:** `gitleaks git` sobre todo el historial sin hallazgos, como paso del
  workflow de CI, con el reporte como evidencia.
- **Evidencia hoy:**
  - `command -v gitleaks`: no está instalado en la máquina del ensayo (no se instaló).
  - `.github/workflows/ci.yml`: no tiene paso de gitleaks. No hay ramas remotas de gitleaks.
  - Búsqueda manual en todo el historial (`git log --all -S/-G`), solo conteos: 0 commits con
    `PRIVATE KEY`, claves de AWS, tokens de GitHub, tokens de SonarCloud o JWT firmados. El único
    archivo tipo `.env` que pasó por el historial es `.env.example` (rama de SCRUM-148).
  - El secreto JWT y las contraseñas de los usuarios de prueba salen de variables de entorno
    (`TokenJwt`, seeds). Quedan contraseñas locales de demo en archivos versionados
    (`deploy/mediconecta-setup.cli`, `deploy/*.sh`, `README.md`, `docker-compose.yml` de SCRUM-148)
    que las reglas genéricas de gitleaks pueden marcar.
- **Estado:** PARCIAL. La búsqueda manual no reemplaza la corrida de gitleaks.
- **Brecha:** agregar gitleaks al CI y correrlo sobre todo el historial. Si marca las claves de
  demo, documentarlas en una allowlist justificada. Si aparece un secreto real, hay que rotarlo y
  decidir en equipo si se reescribe el historial: no se toca sin esa decisión.
- **Jira:** SCRUM-150 (Por hacer) · mlopezscala.

## G6 — Demo en vivo

- **Requisito:** "Demo en vivo."
- **Cómo se cumple el 07/12:** el [guion de la demo final](guion-demo-final.md) (25 min, tres roles,
  mensajería, SOAP/REST, fallas y circuit breaker) sobre el sistema levantado con G1, con
  [`smoke-test.sh`](../deploy/smoke-test.sh) y la
  [colección de Postman](../postman/MediConecta-Demo.postman_collection.json) como red de seguridad.
- **Evidencia hoy:** los tres archivos existen. El [plan de pruebas](plan-de-pruebas.md) §8 registra
  smoke 120 checks (140 con `--resiliencia`) y Newman 74 pedidos en verde. No se corrieron en este
  ensayo.
- **Estado:** PARCIAL.
- **Brecha:** el guion arranca todo a mano (no con `docker compose`), describe la API con Basic
  aunque hoy es JWT (SCRUM-145) y no incluye la funcionalidad de IA por su gateway. Falta un ensayo
  cronometrado completo.
- **Jira:** SCRUM-115 (defensa), con SCRUM-148 y SCRUM-144 como dependencias.

## G7 — Declaración de uso de IA

- **Requisito:** "Declaración de uso de IA." / "IA generativa: declárenla."
- **Cómo se cumple el 07/12:** el [documento final](documento-final.md) §13 y el
  [plan de pruebas](plan-de-pruebas.md) §9, con el detalle por herramienta.
- **Evidencia hoy:** §13 declara Claude Code (Anthropic) por etapa y qué decidió el equipo. El plan
  de pruebas §9 dice que el detalle por herramienta (nombre, versión, prompt representativo, qué se
  aceptó y qué se descartó) "es el Entregable #7, a completar": **no está hecho**.
- **Estado:** PARCIAL.
- **Brecha:** completar el Entregable #7 y sumar a la declaración la funcionalidad de IA del sistema
  cuando llegue SCRUM-144.
- **Jira:** sin issue propio identificado; asignar en el tablero.

## G8 — Informe honesto

- **Requisito:** "Informe honesto."
- **Cómo se cumple el 07/12:** el documento final y el plan de pruebas §8 muestran lo que cumple y lo
  que no, y el [registro de defectos](registro-de-defectos.md) no omite ningún defecto conocido.
- **Evidencia hoy:** el registro tiene 11 defectos (2 abiertos: DEF-10 Menor, DEF-11 Mayor con
  workaround), con causa raíz y evidencia. El plan de pruebas §8 lista brechas abiertas (Testcontainers,
  contrato, gitleaks).
- **Estado:** PARCIAL.
- **Brecha:** el [plan de pruebas](plan-de-pruebas.md) §1 dice "No hay funcionalidad de IA dentro
  del sistema (no aplica la sección 8.3 de la cátedra)", pero la cátedra pide "La funcionalidad de IA
  funcionando a través de su gateway" y el Eje E (IA, 10 %, mínimo 4). Esa frase se corrige cuando
  llegue SCRUM-144. Además, el §8 del plan dice que no hay `docker-compose.yml`: se actualiza al
  mergear SCRUM-148.
- **Jira:** SCRUM-143 (este ensayo) y SCRUM-144.

## G9 — A confirmar

- **Requisito:** no figura en el mensaje de la cátedra.
- **Supuesto actual del repositorio:** "ningún defecto conocido omitido del registro", cubierto por el
  [registro de defectos](registro-de-defectos.md) (ver G8).
- **Estado:** A CONFIRMAR con el PDF de Criterios de Testing.
- **Jira:** SCRUM-143.

## Qué falta y quién

| # | Pendiente | G | Jira | Responsable |
|---|---|---|---|---|
| 1 | Actualizar PR #82 con `main`, agregar `MEDICONECTA_JWT_SECRETO`, mergear y cronometrar desde un clon limpio | G1 | SCRUM-148 | Luca Perez Ciccone |
| 2 | gitleaks en el CI sobre todo el historial, con allowlist justificada si hace falta | G5 | SCRUM-150 | mlopezscala |
| 3 | Funcionalidad de IA por su gateway; corregir el §1 del plan de pruebas | G6, G8 | SCRUM-144 | A confirmar en Jira |
| 4 | Entregable #7: detalle de uso de IA por herramienta | G7 | A crear | A asignar |
| 5 | Guion de la demo con `docker compose`, JWT e IA; ensayo cronometrado | G6 | SCRUM-115 | A confirmar en Jira |
| 6 | Cerrar SCRUM-38, SCRUM-56 y SCRUM-57; estados reales; QA designado | G4 | — | Todo el equipo |
| 7 | Confirmar G9 contra el PDF | G9 | SCRUM-143 | QA |
| 8 | Horario del turno y hora de corte; tag `v1.0-final` | G2 | SCRUM-149 | Juan Pablo Mantegazza |

## Cómo lo ensayamos el 07/12

1. **Día anterior (06/12):** corte de merges. Tablero al día (G4). Último ensayo completo del guion
   (G6).
2. **Antes del turno:** en un clon limpio de `main`, `cp .env.example .env` y
   `docker compose up --build`; se cronometra (G1).
3. Smoke contra ese entorno, en otra terminal: `bash deploy/smoke-test.sh --rapido` termina con
   `0 fallidas` (G6).
4. `gh run list --branch main --limit 1`: `success` sobre el último commit (G3), incluido gitleaks
   (G5).
5. `git tag -a v1.0-final -m "Entrega final" origin/main`, `git push origin v1.0-final` y
   `git ls-remote --tags origin`: el tag aparece (G2). **Antes del inicio del turno.**
6. Abrir el documento final §13 (G7), el plan de pruebas §8 y el registro de defectos (G8, G9).
7. **En el turno:** demo en vivo según el guion (G6); si algo falla, se muestra el fallback del guion
   §5 y se dice qué falló (G8).
