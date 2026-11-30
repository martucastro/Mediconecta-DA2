---
title: "MediConecta - Declaración de uso de IA generativa"
---

# Declaración de uso de IA generativa

Entregable #7 ("Declaración y plan de IA") y condición G8 ("Declaración de uso de IA completa
(sección 8)") del PDF "Criterios de Testing y Aseguramiento de Calidad" de la Clase 15. Amplía la
declaración del [documento final](documento-final.md) §13 y la sección 9 del
[plan de pruebas](plan-de-pruebas.md).

La cátedra pide: "IA generativa: declárenla. Un “CUMPLE” dictaminado por IA sin evidencia cuenta
como NO VERIFICABLE." Por eso este documento separa lo que se puede comprobar en el repositorio
(secciones 1 a 5, con el comando o el archivo de cada dato) de lo que solo puede declarar cada
integrante o el equipo (secciones 6 y 7). Los datos se relevaron el 29/11/2026 sobre `origin/main` (`5dee829`) y las
ramas remotas.

## 1. Herramientas y modelos que constan en el repositorio

**Claude Code** (Anthropic), un asistente de programación basado en modelos de lenguaje. Deja dos
rastros verificables:

- **El trailer `Co-Authored-By` de los commits**, que nombra el modelo. Comando:
  `git log --all --format='%an|%b'`, contando las líneas `Co-Authored-By`.

| Modelo (según el trailer) | Commits, todas las ramas | Commits en `main` | Identidad de git del autor |
|---|---|---|---|
| Claude Opus 5.5 | 23 | 16 | "Luca Perez Ciccone" (23) |
| Claude Opus 5 (1M context) | 14 | 14 | "Juan Pablo Mantegazza" (10), "Juampiman" (4) |
| Claude Sonnet 5 | 5 | 5 | "Luca Perez Ciccone" (3), "Manu" (2) |
| **Total** | **42** | **35** | |

  Son 42 commits sin merge, entre el 07/09/2026 y el 28/11/2026, de 274 commits sin merge en todas
  las ramas (`git log --all --no-merges`). Los 7 que no están en `main` son de las ramas de
  SCRUM-141 y SCRUM-152, todavía en revisión, y de `qa/diagnostico-testing`.

- **El pie "Generated with Claude Code" en la descripción de los pull requests.** 47 de los 100 PR
  lo llevan (`gh pr list --state all --limit 200 --json number,author,body`): #31, #41, #46 a #59,
  #61 a #78 (cuenta "Juampiman"); #35, #42 a #45, #79, #82 a #84 (cuenta "LucaP26"); #37
  ("manulopezscala"); #38 y #40 ("martucastro"); #34 ("raider773"). #34, #37, #38 y #40 son los PR
  del equipo que se pusieron al día con `main` con asistencia de IA (documento final §13).

**Los dos rastros son un piso, no el total.** El trailer y el pie los agrega la herramienta y cada
integrante puede quitarlos. Por ejemplo, el documento final §12 y §13 declara que el trabajo de
"Juan Pablo Mantegazza" desde el 15/11 se hizo con Claude Code, y ninguno de sus commits desde esa
fecha lleva el trailer
(`git log --all --author='Juan Pablo Mantegazza' --author=Juampiman --since=2026-11-15 -i --grep=Co-Authored-By`:
0 commits). Que un commit no tenga el trailer no prueba que se haya hecho sin IA.

**Lo que el repositorio no registra:** la versión de Claude Code de cada integrante, la fecha en que
cada uno empezó a usarla, otras herramientas que no dejan rastro en git (asistentes de chat,
autocompletado del editor) y los prompts. Eso se completa en la sección 6.

## 2. Para qué se usó

Clasificación de los 42 commits con trailer según su asunto (aproximada: un commit puede tocar más de
un tipo de trabajo):

| Tipo de trabajo | Commits | Ejemplos (asunto del commit) |
|---|---|---|
| Documentación | 16 | documento técnico de la Entrega N.º 1, guía del código, diagramas de secuencia (SCRUM-112), diagnóstico de testing |
| Funcionalidad | 11 | `ServicioDeTurnos`, publicación de `TurnoConfirmado` por JMS, telemedicina (SCRUM-95 y 99), home del paciente (SCRUM-83), accesibilidad (SCRUM-154) |
| Correcciones | 6 | "fix(turnos): separar la expiracion del hold, cortar la fuga del hash y cerrar los endpoints", colección de Postman |
| Pruebas | 5 | Vitest para el frontend (SCRUM-83), `ExpiradorDeHolds` con reloj inyectable (SCRUM-118), prueba de carga con k6 (SCRUM-119 y 152) |
| Build | 4 | `docker compose up --build` y `mvnw` (SCRUM-148), tópico JMS en el script de WildFly |

El documento final §13 describe además, por etapa, el uso que no queda en el trailer: la auditoría de
la Entrega N.º 2 (PR #50 a #59) y el sprint final con varios agentes (PR #66 a #72 y #74 a #77), que
incluyó correr las verificaciones (smoke, Newman, k6) y una revisión automática de cada PR antes del
merge.

## 3. IA dentro del producto

Aparte del desarrollo, MediConecta usa un modelo de lenguaje en tiempo de ejecución: la sugerencia de
especialidad por síntomas (SCRUM-144, [ADR 0011](adr/0011-gateway-de-ia-para-sugerir-especialidad.md)).

- **Modelo y SDK:** Claude, `claude-opus-5-5` por defecto (propiedad `mediconecta.ia.modelo`), con el
  SDK oficial `com.anthropic:anthropic-java` 3.14.0 (`pom.xml`). Lo usa una sola clase,
  `ProveedorDeIAClaude`.
- **Qué recibe el modelo:** solo el texto de los síntomas, sin nombre, DNI, email ni id. Los
  síntomas no se guardan ni se escriben en el log.
- **Qué se acepta de su respuesta:** solo un valor de la lista cerrada de 11 especialidades, un
  booleano `urgente` y una explicación de 1 a 300 caracteres (`GuardrailDeSalida`). Cualquier otra
  cosa, o un timeout de 5 s, un error, un rechazo o el circuito abierto, se reemplaza por el
  clasificador por palabras clave, y la respuesta lo indica con `fuente: RESPALDO`.
- **Pruebas:** ninguna prueba automatizada ni la CI llaman a la API real; el modelo se reemplaza
  con dobles (plan de pruebas §1, "Pruebas de la funcionalidad de IA").

## 4. Cómo se revisó lo producido con IA

- **Regla del equipo** (documento final §13): el equipo fijó el alcance y las prioridades, revisó e
  integró cada cambio, cada PR incluye sus pruebas automatizadas y cada integrante debe poder
  explicar cualquier parte del código, incluido lo producido con asistencia de IA.
- **Lo que muestra GitHub:** los 45 PR mergeados con el pie de Claude Code los mergeó la cuenta
  "Juampiman"; 34 de ellos son de esa misma cuenta. Ninguno tiene una revisión registrada en GitHub
  (`gh pr list --state merged --json number,body,reviews,mergedBy`). La revisión humana quedó a
  cargo de quien mergeó, y la revisión automática de cada PR la hizo también un modelo de IA
  (documento final §8 y §13). Lo declaramos así porque es lo que consta.
- **Evidencia que no depende de la IA:** ningún "CUMPLE" del plan de pruebas ni del
  [ensayo de G1 a G9](ensayo-condiciones-g1-g9.md) se apoya en un dictamen de IA. Cada uno cita una
  corrida (CI, smoke, Newman, ZAP, k6) o un archivo.

## 5. Qué se corrigió o descartó

La sección 8.1 del PDF valora "mostrar al menos un caso donde la IA propuso un test o un
diagnóstico incorrecto y cómo lo detectaron". Estos son los casos en los que algo estaba mal y se
corrigió al verificarlo contra el repositorio, el CI, un despliegue real o el PDF. En las dos
primeras filas, el commit corregido lleva el trailer de IA. En las otras, los commits no lo llevan:
que se escribieron con asistencia de IA lo declara el equipo, y el repositorio no permite
comprobarlo.

| Qué estaba mal | Cómo se detectó | Corrección |
|---|---|---|
| El diagnóstico de testing tenía cifras incorrectas: unas 600 líneas sin cubrir (eran 745), 66 elementos en la colección de Postman (eran 57 requests) y "sin cambiar el `pom.xml`" (se cambió en forma temporal para correr PIT) | Recontando contra el repositorio | Commit `5d55b96` (rama `qa/diagnostico-testing`), "docs(qa): corregir cifras del diagnóstico de testing", que también lleva el trailer de Claude Opus 5.5 |
| El `docker-compose.yml` de SCRUM-148 (commit `0f1b630`, con trailer de Claude Opus 5.5) no definía `MEDICONECTA_JWT_SECRETO`: sobre `main`, WildFly no quedaba sano | El ensayo de G1 (`git grep -c JWT_SECRETO` en la rama) | Commit `fb9369e` antes del merge del PR #82 |
| Al sumar el SDK de Anthropic, WildFly pasó toda la API de JSON-B a Jackson (`WFLYRS0018`): se perdieron los chequeos de tipos y los Problem Details ante un JSON roto, sin que fallara ninguna prueba de unidad | El smoke test contra un despliegue real (descripción del PR #97) | `resteasy.preferJacksonOverJsonB = false` en `web.xml` (commit `7793f1c`); registrado en [ADR 0011](adr/0011-gateway-de-ia-para-sugerir-especialidad.md), consecuencias negativas, y en el [registro de defectos](registro-de-defectos.md) como DEF-12 |
| Los tests del frontend de IA pasaban en local con Node 26 y fallaban en el CI, con Node 22, porque `sessionStorage` recién existe en Node 25 | El CI del PR #97 en rojo | Commit `464e4e1`, "test(SCRUM-144): sessionStorage en memoria para los tests del gateway de IA"; DEF-13 del registro |
| La primera versión del [ensayo de G1 a G9](ensayo-condiciones-g1-g9.md) (PR #96) numeraba las condiciones en el orden del mensaje de la cátedra (G4 = Jira, G5 = secretos, G6 = demo, G7 = IA, G8 = informe, G9 "a confirmar") | Contrastándola con el PDF de la Clase 15, sección 2 | El ensayo se renumeró según el PDF, y la declaración pasó a ser G8 |

## 6. A completar por cada integrante (sección 8.1 del PDF)

La sección 8.1 pide, para cada herramienta: "nombre y versión, para qué se usó, un prompt
representativo, qué salida se aceptó, qué se corrigió o descartó y cómo se verificó". El
repositorio no registra la versión de la herramienta ni los prompts, y no los inventamos. Cada
integrante completa su fila antes del 07/12 (por ejemplo, la versión con `claude --version`, y el
prompt copiado tal cual). Las secciones 1 a 5 sirven de punto de partida para las demás columnas.

| Integrante | Herramienta y versión (modelo) | Para qué se usó | Prompt representativo | Salida aceptada | Qué se corrigió o descartó | Cómo se verificó |
|---|---|---|---|---|---|---|
| Castro, Martina | Claude Code 2.1.214 (extensión de VS Code), modelo Claude Sonnet 5; Claude (claude.ai) para consultas | Como asistente de programación: proponer borradores de código y de pruebas que después revisé, ajusté y probé, y consultar conceptos (JWT, Problem Details, ZAP). El enfoque, las decisiones y la verificación de cada cambio fueron míos | "Antes de escribir nada: leé docker-compose.yml y .github/workflows/ci.yml y decime en pocas líneas el plan. [...] Ningún secreto en el repo. [...] Corré los tests y mostrame el resultado real. No hagas commit ni push: yo pruebo y commiteo." | Borradores revisados antes de commitear: el helper ProblemDetails, la validación del JWT, el filtro de encabezados de seguridad, deploy/security-test.sh y los escenarios de Playwright | Descarté vaciar Server y X-Powered-By desde el filtro (el header seguía apareciendo) y lo resolví en la configuración de WildFly. Corregí el smoke de resiliencia (PR #88) y dos escenarios E2E que fallaban por zona horaria en el CI y por compartir paciente | mvn test en verde; smoke-test.sh y security-test.sh contra WildFly; curl -D para ver los headers reales; ZAP baseline (0 High); Playwright 7 de 7 en local y en el CI; revisión de cada diff antes del commit |
| López Scala, Manuel | A completar (el trailer registra Claude Sonnet 5 en 2 commits) | A completar | A completar | A completar | A completar | A completar |
| Mantegazza, Juan Pablo | Claude Code 2.1.332 (CLI en terminal), modelos Claude Opus 5 (1M context) y Claude Opus 5.5; servidor MCP de Atlassian para operar Jira; gentle-ai para la revisión automática de cada cambio | Como asistente de programación y de gestión: análisis de brechas contra el PDF de la Clase 15, ADR 0007 a 0012, ensayo de G1 a G9, gateway de IA (SCRUM-144), refactor de calidad para SonarCloud (inyección por constructor, DTOs como record, Testcontainers), carga de HU, casos y defectos en Jira, prueba de carga y documentación. El alcance, las prioridades y la decisión de mergear cada cambio fueron míos | "Y los tests dice en sonarcloud que cubro 72% nada mas, [...] necesito que suba muchisimo el test coverage y que arregles los issues." | El refactor del PR #111 (cobertura 97 %, confiabilidad y seguridad A, duplicación 1,3 %), los tests de integración contra PostgreSQL real, los ADR, el ensayo de G1 a G9, el informe de ejecución y el registro de defectos | La numeración de G1 a G9 estaba mal y la corregí contra el PDF. Las MDB no tenían el constructor sin argumentos que exige WildFly (`WFLYEJB0127`), y lo detecté al desplegar. La allowlist de gitleaks era demasiado amplia (exceptuaba el realm) y la acoté. El JSON de k6 traía 50 JWT vencidos, y los quité antes del merge (PR #112). El PR #101 se mergeó con el CI todavía corriendo; lo verifiqué después en verde y desde entonces se espera al CI | CI en verde en cada PR; SonarCloud y PIT (95 %); despliegue real en WildFly con smoke 198/0, circuit breaker 15/0 y security-test 75/0; k6 con 50 VUs durante 5 min; revisión del diff antes de mergear. La revisión con gentle-ai también usa un modelo de IA, así que no la cuento como evidencia independiente |
| Perez Ciccone, Luca | A completar (el trailer registra Claude Opus 5.5 en 23 commits y Claude Sonnet 5 en 3) | A completar | A completar | A completar | A completar | A completar |
| Pereyra Metnik, Gonzalo | A completar | A completar | A completar | A completar | A completar | A completar |

## 7. IA por usar (plan, sección 8.2 del PDF)

La sección 8.2 pide una "Hoja de ruta breve: qué herramientas de IA incorporarían para la 4.ª entrega
y la presentación final (p. ej. pruebas visuales automatizadas, generación de casos a partir de HU,
triage de defectos), con qué objetivo medible y qué riesgo controlan". Es una decisión del equipo que
todavía no está tomada ni registrada.

| Herramienta de IA a incorporar | Objetivo medible | Riesgo que controla |
|---|---|---|
| A completar por el equipo | A completar | A completar |
