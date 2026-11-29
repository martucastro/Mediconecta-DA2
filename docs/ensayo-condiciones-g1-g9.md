---
title: "MediConecta - Ensayo de las condiciones G1 a G9"
---

# Ensayo de las condiciones G1 a G9

Preparado para el 3.er checkpoint (30/11/2026) por SCRUM-143, "[QA] Ensayo de las condiciones G1 a
G9 para la entrega final". La evidencia se relevó el 29/11/2026 sobre `origin/main` y las ramas
remotas, en modo de solo lectura. Ningún estado figura como CUMPLE sin un comando o archivo que lo
respalde.

**Actualización del 29/11/2026 (noche)**, sobre `origin/main` en `5dee829`, después de mergear los
PR #82 (`docker-compose.yml`), #83 (Lighthouse y accesibilidad), #95 (ADR 0007 a 0010), #96 (este
ensayo), #97 (IA, SCRUM-144, y ADR 0011), #98, #99 y #100 (documentación). El estado de Jira se
releyó en el tablero ese mismo día.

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

La numeración sigue el PDF "Criterios de Testing y Aseguramiento de Calidad" de la Clase 15
(sección 2, "Condiciones de admisibilidad [ELIMINATORIO]"; el PDF no está versionado en el
repositorio). La primera versión de este ensayo numeraba G4 a G9 en el orden del mensaje de la
cátedra (G4 = Jira, G5 = secretos, G6 = demo, G7 = IA, G8 = informe y G9 "a confirmar"); esa
numeración era incorrecta y se corrigió al contrastarla con el PDF.

| G | Condición (PDF de la Clase 15) | Cómo se verifica (PDF) |
|---|---|---|
| G1 | "Build reproducible desde cero: clonando el repo en una máquina limpia, el sistema completo (app, base, broker, mocks SOAP/REST) levanta con un único comando documentado (p. ej. docker compose up) en ≤ 15 min." | "El docente clona y ejecuta siguiendo solo el README." |
| G2 | Tag creado en `main` antes del turno; "Commits posteriores al tag no se consideran." Para la final, `v1.0-final` (mensaje de la cátedra). | "Fecha del tag en Git." |
| G3 | "Pipeline de CI (GitHub Actions o equivalente) que compila, corre todas las pruebas automatizadas y el análisis estático, en verde sobre el tag." | "Link al run del pipeline." |
| G4 | "Plan de pruebas, matriz de trazabilidad, informe de ejecución y registro de defectos entregados en Teams antes de las 13:30." | "Archivos en Teams." |
| G5 | "Jira actualizado: cada caso de prueba y cada defecto con estado real, responsable y vínculo a la HU." | "Acceso de lectura del docente." |
| G6 | "Sin secretos en el repositorio (contraseñas, tokens, claves, certificados) en ningún commit del historial." | "Escaneo con gitleaks / trufflehog en vivo." |
| G7 | "Demo en vivo del flujo principal de punta a punta (no video, no capturas)." | "Ejecución en clase." |
| G8 | "Declaración de uso de IA completa (sección 8)." | "Documento entregado." |
| G9 | "Honestidad del informe: ningún defecto conocido omitido ni resultado de prueba alterado. Un defecto bloqueante o crítico conocido y no reportado invalida la entrega." | "Contraste entre informe, Jira y ejecución en vivo." |

## Resumen

| G | Estado hoy | Qué falta, en una línea | Jira / responsable |
|---|---|---|---|
| G1 | PARCIAL | El compose está en `main`; falta una corrida cronometrada desde un clon limpio, con el smoke en verde, registrada | SCRUM-148 (Finalizado) · Luca Perez Ciccone |
| G2 | FALTA | No existe ningún tag; se crea el 07/12 antes del turno | SCRUM-149 · Juan Pablo Mantegazza |
| G3 | CUMPLE (hoy) | Mantenerlo en verde sobre el commit del tag | SCRUM-149 · Juan Pablo Mantegazza |
| G4 | PARCIAL | Los cuatro archivos existen, incluido el [informe de ejecución](informe-de-ejecucion.md); falta la entrega en Teams, un paso manual | A asignar (QA) |
| G5 | NO VERIFICADO | Comprobar en Jira los casos de prueba y los defectos con estado, responsable y HU | Todo el equipo |
| G6 | PARCIAL | gitleaks da "no leaks found"; falta mergear el paso del CI y su allowlist | SCRUM-150 (En curso) · mlopezscala |
| G7 | PARCIAL | Guion actualizado (incluye el fallback de SCRUM-146, ya en `main`); falta un ensayo cronometrado sobre el compose | SCRUM-115 (En curso) |
| G8 | PARCIAL | La parte verificable está escrita; faltan la tabla de cada integrante y el plan de IA (8.2) | A asignar en Jira |
| G9 | PARCIAL | Registro de defectos al día con lo encontrado el 29/11; quedan dos afirmaciones del plan por revisar | SCRUM-143 · QA |

## G1 — Build reproducible con un solo comando

- **Requisito:** "Build reproducible desde cero: clonando el repo en una máquina limpia, el
  sistema completo (app, base, broker, mocks SOAP/REST) levanta con un único comando documentado (p.
  ej. docker compose up) en ≤ 15 min." Se verifica: "El docente clona y ejecuta siguiendo solo el
  README."
- **Cómo se cumple el 07/12:** desde un clon limpio de `main`, `docker compose up --build`
  (el [plan de pruebas](plan-de-pruebas.md) §8 fija ≤ 15 min). Levanta `db` (PostgreSQL 18),
  `wildfly` (WildFly 41 `standalone-full` con Artemis embebido, los sistemas externos simulados y la
  SPA dentro del WAR) y `recordatorios` (NestJS). API en `http://localhost:8080/mediconecta/api`.
- **Evidencia hoy:**
  - `ls docker-compose.yml .env.example` en `main` (`5dee829`): existen. Servicios `db`, `wildfly` y
    `recordatorios`; el README explica el arranque con `docker compose up --build`.
  - El PR #82 se mergeó el 29/11 (`699393a`). Antes del merge, el commit `fb9369e` agregó
    `MEDICONECTA_JWT_SECRETO` (sin esa clave, WildFly no quedaba sano sobre `main`) y
    `ANTHROPIC_API_KEY` vacía por defecto (la IA responde con el respaldo).
  - La descripción del PR #82 dice: "Todavía no se corrió `docker compose up --build` ni el smoke
    test sobre el stack". En el PR y en el repositorio no quedó registrado el resultado de una
    corrida posterior ni su duración.
- **Estado:** PARCIAL.
- **Brecha:** cronometrar `docker compose up --build` desde un clon limpio, correr
  `bash deploy/smoke-test.sh --rapido` contra ese stack y dejar los dos resultados en este documento.
- **Jira:** SCRUM-148 (Finalizado) · Luca Perez Ciccone.

## G2 — Tag en main

- **Requisito:** tag creado en `main` antes del turno; "Commits posteriores al tag no se
  consideran." Para la final, "Tag v1.0-final en main antes del inicio de su turno."
- **Cómo se cumple el 07/12:** con todo mergeado y el CI en verde,
  `git tag -a v1.0-final -m "Entrega final" origin/main` y `git push origin v1.0-final`, antes del
  horario del grupo.
- **Evidencia hoy:** `git ls-remote --tags origin`: sin ningún tag.
- **Estado:** FALTA (se hace el día de la entrega).
- **Brecha:** confirmar el horario del turno del grupo y fijar una hora de corte de merges.
- **Jira:** SCRUM-149 · Juan Pablo Mantegazza.

## G3 — Pipeline de CI en verde

- **Requisito:** "Pipeline de CI (GitHub Actions o equivalente) que compila, corre todas las
  pruebas automatizadas y el análisis estático, en verde sobre el tag."
- **Cómo se cumple el 07/12:** el workflow [`ci.yml`](../.github/workflows/ci.yml) en verde sobre el
  commit que lleva el tag. Corre Vitest (SPA), Jest (`recordatorios`), `mvn verify` (build, JUnit,
  gate de JaCoCo), PIT, SonarCloud con `-Dsonar.qualitygate.wait=true` y publica los reportes.
- **Evidencia hoy:**
  - `gh run list --branch main --limit 4`: las 4 `success`; la última, la corrida `46315197306` del
    merge del PR #100 (`5dee829`), 2026-11-29, 3 min 33 s.
  - Log de esa corrida: Vitest 77 pruebas en 7 archivos, Jest 27 en 3 suites, backend "Tests run:
    581, Failures: 0, Errors: 0, Skipped: 0", JaCoCo "All coverage checks have been met", PIT 627
    mutaciones y 543 muertas (87 %), y "QUALITY GATE STATUS: PASSED".
- **Estado:** CUMPLE hoy. Se vuelve a verificar sobre el commit del tag.
- **Brecha:** el paso de gitleaks (G6) todavía no está en `main`; cuando se agregue también tiene que pasar.
- **Jira:** SCRUM-149 · Juan Pablo Mantegazza.

## G4 — Entregables en Teams

- **Requisito:** "Plan de pruebas, matriz de trazabilidad, informe de ejecución y registro de
  defectos entregados en Teams antes de las 13:30."
- **Cómo se cumple el 07/12:** subir a Teams, antes de la hora, el [plan de pruebas](plan-de-pruebas.md),
  la [matriz de trazabilidad](matriz-de-trazabilidad.md), el [informe de ejecución](informe-de-ejecucion.md) y el
  [registro de defectos](registro-de-defectos.md).
- **Evidencia hoy:** existen los cuatro archivos: el plan, la matriz, el registro y el
  [informe de ejecución](informe-de-ejecucion.md) (el Entregable #4 del PDF: totales por nivel,
  cobertura, mutation score, tiempos, performance y captura del Quality Gate), con las cifras de la
  corrida de CI `46315197306`. La subida a Teams es un paso manual que no se puede verificar desde el
  repositorio.
- **Estado:** PARCIAL.
- **Brecha:** subir los cuatro archivos a Teams antes de las 13:30.
- **Jira:** sin issue identificado; asignar al QA.

## G5 — Jira actualizado

- **Requisito:** "Jira actualizado: cada caso de prueba y cada defecto con estado real, responsable y
  vínculo a la HU."
- **Cómo se cumple el 07/12:** cada caso de prueba y cada defecto del [registro](registro-de-defectos.md)
  cargados en Jira, con estado, responsable y vínculo a su HU; el tablero sin issues abiertos que ya
  estén hechos.
- **Evidencia hoy (consulta JQL al tablero, 29/11, después de la limpieza de ese día):**
  - Finalizados: las épicas SCRUM-38 y SCRUM-57, y SCRUM-142 (ADR), SCRUM-143 (este ensayo),
    SCRUM-144 (IA) y SCRUM-148 (compose).
  - Abiertos (9): la épica SCRUM-56 "Mensajeria asincronica (checkpoint 19/10)", sin responsable, en
    "Por hacer"; SCRUM-115 (defensa) y SCRUM-150 (gitleaks) "En curso"; SCRUM-73, SCRUM-141,
    SCRUM-146, SCRUM-149 y SCRUM-152 "En revisión"; SCRUM-155 (UI) "Por hacer". SCRUM-146 figura
    "En revisión" en esa consulta, pero su PR (#85) ya está mergeado en `main` (`1011783`).
  - No se verificó si los casos de prueba y los defectos (DEF-01 a DEF-21) están cargados en Jira
    con estado, responsable y vínculo a la HU. El registro de defectos cita PR y commits, no issues de
    Jira, en la mayoría de los casos.
- **Estado:** NO VERIFICADO.
- **Brecha:** comprobar en Jira los casos y los defectos (y cargar los que falten); cerrar o
  actualizar SCRUM-56; pasar SCRUM-146 a Finalizado (su PR #85 ya está en `main`); revisar si SCRUM-73 (en revisión
  desde el 16/11), SCRUM-141 y SCRUM-152 ya están hechos; el QA responsable designado en Jira es Luca Perez Ciccone (SCRUM-385, sección 1 del PDF).
- **Jira:** todo el equipo, cada uno sus issues.

## G6 — Sin secretos en el historial del repositorio

- **Requisito:** "Sin secretos en el repositorio (contraseñas, tokens, claves, certificados) en
  ningún commit del historial." Se verifica con "Escaneo con gitleaks / trufflehog en vivo."
- **Cómo se cumple el 07/12:** gitleaks sobre todo el historial sin hallazgos, como paso del CI, y
  la misma corrida en vivo si la cátedra la pide.
- **Evidencia hoy:**
  - `docker run --rm -v "$PWD":/repo:ro zricethezav/gitleaks:v8.30.1 git /repo --log-opts="--all" --config /repo/.gitleaks.toml --redact --no-banner`,
    corrido el 29/11 en la rama `chore/condiciones-g1-g9`: "270 commits scanned", "no leaks found".
  - `.gitleaks.toml` usa las reglas por defecto y una sola allowlist con cuatro valores de demo
    documentados: `cambiar123` (contraseña de los usuarios del seed), el valor de ejemplo de
    `MEDICONECTA_JWT_SECRETO`, `admin@mediconecta.com:mal` (credencial incorrecta a propósito de
    una versión anterior del smoke test) y `esto-no-es-un-jwt` (token alterado a propósito con el
    que el guion de la demo muestra el 401).
  - El paso "Secretos en el historial (gitleaks)" del CI y el `.gitleaks.toml` están en esta rama,
    todavía sin mergear: `git show origin/main:.github/workflows/ci.yml | grep -ci gitleaks` da 0.
- **Estado:** PARCIAL. El escaneo está limpio; falta que corra en el CI de `main`.
- **Brecha:** mergear el paso de gitleaks y su allowlist, y comprobar que la corrida de CI del tag lo
  incluya en verde. Si apareciera un secreto real, hay que rotarlo y decidir en equipo si se reescribe
  el historial.
- **Jira:** SCRUM-150 (En curso) · mlopezscala.

## G7 — Demo en vivo

- **Requisito:** "Demo en vivo del flujo principal de punta a punta (no video, no capturas)."
- **Cómo se cumple el 07/12:** el [guion de la demo final](guion-demo-final.md) (30 min, tres roles,
  mensajería, SOAP/REST, fallas con el fallback de SCRUM-146 y circuit breaker) sobre el sistema levantado con G1, con
  [`smoke-test.sh`](../deploy/smoke-test.sh) y la
  [colección de Postman](../postman/MediConecta-Demo.postman_collection.json) como red de seguridad.
- **Evidencia hoy:** los tres archivos existen. El [plan de pruebas](plan-de-pruebas.md) §8 registra
  smoke 120 checks (140 con `--resiliencia`) y Newman 74 pedidos en verde. El smoke de `main` ya
  prueba la IA (`/ia/especialidad`: 200, 400, 403 y 401). No se corrieron en este ensayo. Sí se corrió,
  el 29/11 contra `docker compose up --build`, [`demo-circuit-breaker.sh`](../deploy/demo-circuit-breaker.sh)
  con el escenario degradado de SCRUM-146 (PR #85, ya en `main`): con el video caído, confirmar da 200,
  el turno queda `CONFIRMADO` y la sala `PENDIENTE`; 15 correctas y 0 fallidas.
- **Estado:** PARCIAL.
- **Brecha:** el guion ya arranca con `docker compose`, usa JWT e incluye la funcionalidad de IA y
  los fallbacks de SCRUM-146. Falta un ensayo cronometrado completo sobre el sistema levantado con G1.
- **Jira:** SCRUM-115 (En curso), con SCRUM-148 y SCRUM-144 ya finalizados.

## G8 — Declaración de uso de IA

- **Requisito:** "Declaración de uso de IA completa (sección 8)." La sección 8.1 pide, por
  herramienta: nombre y versión, para qué se usó, un prompt representativo, qué salida se aceptó, qué
  se corrigió o descartó y cómo se verificó; la 8.2, el plan de IA por usar.
- **Cómo se cumple el 07/12:** el [documento final](documento-final.md) §13, el
  [plan de pruebas](plan-de-pruebas.md) §9 y la [declaración de uso de IA](declaracion-uso-de-ia.md).
- **Evidencia hoy:** la declaración registra lo verificable en el repositorio: 42 commits con el
  trailer `Co-Authored-By` de tres modelos (Claude Opus 5.5, Claude Opus 5 (1M context) y Claude
  Sonnet 5), 47 de 100 PR con el pie de Claude Code, la IA del producto (Claude `claude-opus-5-5` con
  `anthropic-java`, ADR 0011), cómo se revisó y qué se corrigió. La tabla por integrante (versión,
  prompt representativo, qué se aceptó y qué se descartó) está en blanco, marcada "A completar".
- **Estado:** PARCIAL.
- **Brecha:** cada integrante completa su fila de la tabla de la declaración, y el equipo define
  el plan de IA por usar (sección 8.2 del PDF: herramienta, objetivo medible y riesgo que controla).
- **Jira:** sin issue propio identificado; asignar en el tablero.

## G9 — Honestidad del informe

- **Requisito:** "ningún defecto conocido omitido ni resultado de prueba alterado. Un defecto
  bloqueante o crítico conocido y no reportado invalida la entrega."
- **Cómo se cumple el 07/12:** el [registro de defectos](registro-de-defectos.md) incluye todo defecto
  conocido; el documento final, el plan de pruebas §8 y este ensayo muestran lo que cumple y lo que
  no, con cifras tomadas de corridas reales.
- **Evidencia hoy:** el registro suma los defectos encontrados el 29/11 (DEF-12 a DEF-21): el Jackson
  del SDK de IA, los tests del frontend que dependían de Node 25, la confiabilidad D de SonarCloud en
  el código nuevo de IA, el compose sin la clave JWT, la demo del circuit breaker con HTTP Basic, el
  script de demo que depende de un archivo que nunca se versionó, el ADR 0002 desactualizado y los
  hallazgos de SonarCloud sobre todo el código (DEF-19 a DEF-21: campo mutable en
  `ServicioDeUsuarios`, SQL dinámico de `ReparacionDeEsquema` justificado como falso positivo y dos
  tests sin aserciones). El
  plan de pruebas §1 ya pone la funcionalidad de IA en alcance (PR #97), y el §8 registra el
  `docker-compose.yml`, las cifras de la corrida de CI `46315197306` y la brecha de gitleaks.
- **Estado:** PARCIAL.
- **Brecha:** revisar dos afirmaciones del plan de pruebas que parecen viejas: el §1 ("Fuera de
  alcance") y la matriz dicen que las pantallas de la SPA distintas del login muestran datos de
  prototipo (SCRUM-83 a 87), y el §1 dice que el enganche de la sala de video por la SPA está
  planificado (SCRUM-95); el [manual de usuario](manual-de-usuario.md) muestra esas pantallas y el
  botón "Unirse a la consulta" funcionando. El contraste con Jira depende de G5.
- **Jira:** SCRUM-143 · QA.

## Qué falta y quién

| # | Pendiente | G | Jira | Responsable |
|---|---|---|---|---|
| 1 | Cronometrar `docker compose up --build` desde un clon limpio, correr el smoke y registrarlo | G1 | SCRUM-148 | Luca Perez Ciccone |
| 2 | Horario del turno y hora de corte; tag `v1.0-final` | G2 | SCRUM-149 | Juan Pablo Mantegazza |
| 3 | Subir plan, matriz, [informe de ejecución](informe-de-ejecucion.md) y registro a Teams antes de las 13:30 | G4 | A crear | QA |
| 4 | Casos de prueba y defectos en Jira con estado, responsable y HU (hecho el 29/11: 34 HU, 174 casos y 21 defectos con label `carga-g5`; QA responsable Luca Perez Ciccone, SCRUM-385); cerrar SCRUM-56 | G5 | — | Luca Perez Ciccone (QA) |
| 5 | Mergear el paso de gitleaks y `.gitleaks.toml` | G6 | SCRUM-150 | mlopezscala |
| 6 | Ensayo cronometrado del guion (ya con `docker compose`, JWT, IA y fallbacks) | G7 | SCRUM-115 | A confirmar en Jira |
| 7 | Completar la tabla por integrante y el plan de IA (8.2) de la declaración | G8 | A crear | Cada integrante |
| 8 | Revisar las dos afirmaciones viejas del plan de pruebas §1 y de la matriz | G9 | SCRUM-143 | QA |

## Cómo lo ensayamos el 07/12

1. **Día anterior (06/12):** corte de merges. Jira al día (G5). Último ensayo completo del guion
   (G7).
2. **Antes del turno:** en un clon limpio de `main`, siguiendo solo el README, `cp .env.example .env`
   y `docker compose up --build`; se cronometra (G1).
3. Smoke contra ese entorno, en otra terminal: `bash deploy/smoke-test.sh --rapido` termina con
   `0 fallidas` (G7).
4. `gh run list --branch main --limit 1`: `success` sobre el último commit (G3), incluido gitleaks
   (G6).
5. `git tag -a v1.0-final -m "Entrega final" origin/main`, `git push origin v1.0-final` y
   `git ls-remote --tags origin`: el tag aparece (G2). **Antes del inicio del turno.**
6. Subir a Teams el plan, la matriz, el informe de ejecución y el registro de defectos antes de las
   13:30 (G4).
7. Tener abiertos el documento final §13 y la declaración de uso de IA (G8), el plan de pruebas §8 y
   el registro de defectos (G9).
8. **En el turno:** demo en vivo según el guion (G7); si algo falla, se muestra el fallback del guion
   y se dice qué falló (G9).
