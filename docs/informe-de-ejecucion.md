---
title: "MediConecta - Informe de ejecución de pruebas"
---

# Informe de ejecución de pruebas

Entregable #4 de los Criterios de Testing de la cátedra (Clase 15), condición G4. Estructura
inspirada en el *Test Completion Report* de ISO/IEC/IEEE 29119-3. Acompaña al
[plan de pruebas](plan-de-pruebas.md), a la [matriz de trazabilidad](matriz-de-trazabilidad.md) y al
[registro de defectos](registro-de-defectos.md).

Regla de este informe: cada número sale de un log de CI, de una API pública o de un archivo del repo
que se cita. Lo que no se pudo medir se declara como no medido.

## 1. Identificación

| Campo | Valor |
|---|---|
| Proyecto | MediConecta (Jakarta EE 11 / WildFly 41, PostgreSQL, SPA React, servicio NestJS `recordatorios`) |
| Revisión evaluada | `main` después del PR #111 (`a8755c4`, refactor de calidad); el código del PR corresponde al commit `0a69c7c` |
| Corridas de CI de referencia | [46443321824](https://github.com/martucastro/Mediconecta-DA2/actions/runs/46443321824) (`pull_request`) y [46443304830](https://github.com/martucastro/Mediconecta-DA2/actions/runs/46443304830) (`push`), ambas sobre `0a69c7c`: jobs `build-and-test` (incluye SonarCloud), `e2e-playwright` y `api-contract`, todos con conclusión `success`. La corrida de `main` posterior al merge ([46444570086](https://github.com/martucastro/Mediconecta-DA2/actions/runs/46444570086)) seguía en ejecución al redactar este informe; su resultado no se reporta |
| Fecha del informe | 30/11/2026 (versión anterior: 29/11/2026, commit `5dee829`, corrida 46315197306) |
| Responsable QA | Luca Perez Ciccone (designado en Jira el 29/11/2026: SCRUM-385, label `qa-responsable`) |
| Entorno CI | GitHub Actions `ubuntu`, JDK 21 (Temurin 21.0.13), Node 22 |
| Entorno de ejecución manual | `docker compose` (`db`, `wildfly`, `recordatorios`) y WildFly 41 local |

## 2. Resumen ejecutivo

- Las suites automatizadas del CI pasan completas: 916 unitarias (Surefire), 91 de integración con
  Testcontainers (Failsafe), 83 Vitest, 27 Jest, 5 escenarios E2E de Playwright y las pruebas de
  contrato (Newman + Schemathesis), con 0 fallas y 0 omitidos.
- Cobertura (JaCoCo, unitarias + integración): 97,3 % de líneas y 96,2 % de ramas global; capa de
  negocio 97,5 % de líneas y 96,4 % de ramas. Mutation score: 95 %.
- SonarCloud (análisis del PR #111): Quality Gate `OK` y el código total cumple todas las condiciones
  del PDF: 0 bugs, 0 vulnerabilidades, duplicación 1,3 %, ratings A en confiabilidad y seguridad.
- El pipeline tarda 6 min 23 s (umbral ≤ 15 min). La carga de la cátedra (50 VUs durante 5 min) da
  p95 entre 13,9 ms y 21,1 ms por endpoint, con 0,00 % de errores → CUMPLE.
- Defectos abiertos: 1 Mayor (DEF-25, el respaldo de la IA no marca urgentes tres signos de alarma); DEF-10, DEF-11 y DEF-23 se cerraron el 30/11. Ver el
  [registro de defectos](registro-de-defectos.md).
- Brechas abiertas: ZAP activo autenticado y los 13 casos manuales (ver sección 9). La evaluación de
  la IA contra el modelo real se corrió el 30/11 y cumple ([reporte](../ia-eval/README.md)).

## 3. Totales por nivel

| Nivel | Ejecutados | Pasados | Fallados | Bloqueados | Dónde |
|---|---|---|---|---|---|
| Unitarias backend (JUnit 5) | 916 | 916 | 0 | 0 (Skipped: 0) | CI 46443304830, Surefire |
| Integración backend (Testcontainers, `*IntegracionTest`) | 91 (13 clases: 10 DAO contra PostgreSQL 18 y 3 MDB contra Artemis) | 91 | 0 | 0 (Skipped: 0) | CI 46443304830, Failsafe (PRs #109 y #111) |
| Frontend (Vitest) | 83 (8 archivos) | 83 | 0 | 0 | CI 46443304830 |
| Recordatorios (Jest) | 27 (3 suites) | 27 | 0 | 0 | CI 46443304830 |
| Integración desplegada (`smoke-test.sh --rapido`) | 143 | 143 | 0 | 0 | Ejecución manual, 29/11/2026: `main` + `docker compose` (revisión del PR #82) |
| Integración desplegada con gateway de IA | 146 | 146 | 0 | 0 | Ejecución manual, 29/11/2026: WildFly 41 (revisión del PR #97) |
| API y contrato (Newman + Schemathesis contra OpenAPI/WSDL) | Job `api-contract` | `success` | 0 | 0 | CI 46443304830 (PR #110); el conteo de aserciones no se extrajo del log para este informe |
| Seguridad: OWASP ZAP baseline | 12 tipos de alerta | 0 High | — | — | [Reporte ZAP](../security/zap/zap-baseline-report.json), generado 29/11/2026 04:58 |
| Seguridad: `security-test.sh` | No medido en este informe | — | — | — | El [plan de pruebas](plan-de-pruebas.md) (sección 8) registra 76 checks sin fecha de corrida |
| Resiliencia (`demo-circuit-breaker.sh`) | 15 | 15 | 0 | 0 | Ejecución manual, 29/11/2026, contra `docker compose` |
| E2E automatizado en pipeline (Playwright) | 5 escenarios | 5 | 0 | 0 | CI 46443304830, job `e2e-playwright` (PR #105) |
| Performance (k6, 50 VUs × 5 min) | 1 corrida | 1 (todos los thresholds) | 0 | 0 | Manual, 30/11/2026, [objetivo-50vus-5m.json](../load-tests/resultados/objetivo-50vus-5m.json) (sección 7) |
| Accesibilidad (Lighthouse) | 20 (10 pantallas × mobile/desktop) | 20 (puntaje 100) | 0 | 0 | [resultados-lighthouse.json](../accesibilidad/resultados-lighthouse.json) |

Notas:

- La colección [MediConecta-Demo](../postman/MediConecta-Demo.postman_collection.json) tenía 112
  pedidos y 193 llamadas a `pm.test(` al 29/11/2026, contadas sobre el archivo. Desde el PR #110 corre
  en el job `api-contract` del CI.
- `smoke-test.sh` tiene 179 llamadas a `comprobar` y `security-test.sh` tiene 44 en el código. El
  número de checks ejecutados varía con los bucles y las opciones (`--rapido`, `--resiliencia`, `--zap`).

## 4. Cobertura y mutación frente a los umbrales

Fuente: el reporte JaCoCo (unitarias + integración fusionadas) del artefacto `jacoco-report` de la
corrida 46443304830, con la misma fórmula del paso "Resumen de cobertura" del
[CI](../.github/workflows/ci.yml), y el log de PIT de esa corrida.
El build tiene gates propios en el [pom](../pom.xml): `jacoco-check-negocio` (0,80 / 0,70) y PIT
`mutationThreshold` 60. El log dice "All coverage checks have been met."

| Criterio (Eje B) | Umbral | Medido | Estado |
|---|---|---|---|
| Cobertura de líneas, capa de negocio (`**/negocio/**`) | ≥ 80 % | 97,5 % | CUMPLE |
| Cobertura de ramas, capa de negocio | ≥ 70 % | 96,4 % | CUMPLE |
| Mutation score, `*.negocio.*` (PIT) | ≥ 60 % | 95 % (695 muertas / 731 mutaciones) | CUMPLE |
| Cobertura global (referencia, sin umbral) | — | 97,3 % líneas, 96,2 % ramas | — |

Antes (29/11/2026, commit `5dee829`, solo tests unitarios): negocio 86,2 % líneas / 86,5 % ramas,
global 70,0 % / 80,4 %, PIT 87 % (543/627).

## 5. Análisis estático (SonarCloud)

En el CI (corrida 46443304830), el paso `sonar:sonar -Dsonar.qualitygate.wait=true` imprimió
"QUALITY GATE STATUS: PASSED". Valores tomados del análisis de SonarCloud del
[PR #111](https://sonarcloud.io/dashboard?id=martucastro_Mediconecta-DA2&pullRequest=111) el 30/11/2026.

**Quality Gate (condiciones sobre el código nuevo):** estado `OK`. Cobertura nueva: 95,9 % (umbral 80).
Duplicación nueva: 0,0 % (umbral 3). Ratings A.

**Código total frente a la lista del PDF:**

| Condición del PDF | Medido (código total) | Estado |
|---|---|---|
| Quality Gate aprobado | `OK` | CUMPLE |
| 0 bugs Blocker/Critical | 0 bugs | CUMPLE |
| 0 vulnerabilidades | 0 vulnerabilidades | CUMPLE |
| Duplicación ≤ 3 % | 1,3 % | CUMPLE |
| Rating A en confiabilidad | A | CUMPLE |
| Rating A en seguridad | A | CUMPLE |
| 100 % de security hotspots revisados | 100 % | CUMPLE |
| Referencia | Cobertura Sonar 97,0 % (cobertura de líneas 97,3 %), 1 code smell | — |

Antes (29/11/2026, análisis de `5dee829`): 1 bug CRITICAL (`java:S8983`), 1 vulnerabilidad
(`java:S2077`), duplicación 7,3 % y ratings D (confiabilidad) y C (seguridad). Los dos hallazgos están
en el [registro de defectos](registro-de-defectos.md) (G9): `S8983` es DEF-19, cerrado en el PR #111, y
`S2077` es DEF-20, cerrado en el PR #85 (commit `35abe6e`). Los dos tests sin aserciones que marcaba
SonarCloud (`java:S2699`) son DEF-21.

El único code smell restante es `java:S8786` en el test `FormaDeEmailTest`: la expresión regular
anterior se conserva a propósito como oráculo del test. Queda suprimido con un `@SuppressWarnings`
justificado en la rama de este informe.

**Captura del Quality Gate:** [dashboard de SonarCloud](https://sonarcloud.io/dashboard?id=martucastro_Mediconecta-DA2).
Adjuntar captura del dashboard al PDF de entrega (a cargo del QA).

## 6. Tiempos

La API no devuelve tiempos por paso, así que salen de las marcas de tiempo del log del job
`build-and-test` (141933868343) de la corrida 46443304830. Los jobs `e2e-playwright` y `api-contract`
corren en paralelo con él:

| Paso | Inicio (UTC) | Duración aprox. |
|---|---|---|
| Checkout + gitleaks + JDK + Node | 14:49:49 | 7 s |
| Tests del frontend (Vitest, incluye `npm ci`) | 14:49:56 | 6 s (vitest: 648 ms) |
| Tests de recordatorios (Jest, incluye `npm ci`) | 14:50:02 | 11 s (jest: 6,6 s) |
| Build + tests unitarios y de integración + cobertura (`mvn verify`) | 14:50:13 | 1 min 48 s (Maven: 1 min 44 s) |
| Mutation testing (PIT) | 14:52:01 | 2 min 43 s (Maven: 2 min 41 s) |
| SonarCloud + espera del Quality Gate | 14:54:44 | 1 min 17 s (Maven: 1 min 15 s) |
| Resumen de cobertura + artefactos | 14:56:01 | 6 s |
| Job `e2e-playwright` (en paralelo) | 14:49:47 | 3 min 19 s |
| Job `api-contract` (en paralelo) | 14:49:48 | 3 min 06 s |
| **Total de la corrida** (`createdAt` → `updatedAt`) | 14:49:45 | **6 min 23 s** |

Umbral del Eje B: tiempo total del pipeline ≤ 15 min → **CUMPLE**. Antes (29/11/2026, corrida
46315197306, sin E2E, contrato ni Testcontainers): 3 min 33 s.

Build reproducible (G1): `docker compose up --build` quedó *healthy* en 116 s (ejecución manual,
29/11/2026). El umbral es ≤ 15 min.

## 7. Performance (k6)

Criterio del Eje C: 50 usuarios concurrentes durante 5 min sobre los 3 endpoints críticos, con p95 < 500 ms y error < 1 %.
El script [reserva-turnos.js](../load-tests/reserva-turnos.js) mide `disponibilidad`
(`GET /api/turnos`), `reservar` (`POST /api/turnos`) y `cancelar` (`PUT /api/turnos/{id}/cancelar`).
**Corrida objetivo (30/11/2026, 11:52–11:58, hora -03):**
`k6 run --summary-export=load-tests/resultados/objetivo-50vus-5m.json load-tests/reserva-turnos.js`
contra `docker compose up --build` (1 nodo WildFly 41 + PostgreSQL 18), con k6 en el mismo host
(AMD Ryzen 9 8945HS, 16 hilos, 30 GB). 50 VUs constantes durante 5 min.
Reporte: [objetivo-50vus-5m.json](../load-tests/resultados/objetivo-50vus-5m.json).

| Métrica | Medido | Umbral | Estado |
|---|---|---|---|
| p95 `disponibilidad` | 13,9 ms | < 500 ms | CUMPLE |
| p95 `reservar` | 21,1 ms | < 500 ms | CUMPLE |
| p95 `cancelar` | 18,4 ms | < 500 ms | CUMPLE |
| p95 `http_req_duration` (todos los pedidos) | 19,1 ms | < 500 ms | CUMPLE |
| p95 flujo completo (disponibilidad → reservar → cancelar) | 50 ms | — | — |
| `http_req_failed` | 0,00 % (0 de 1.241.014 pedidos) | < 1 % | CUMPLE |
| `checks` | 100 % (2.068.105) | — | — |
| Iteraciones | 413.621 (1365 it/s) | — | — |

Todos los thresholds pasaron (k6 terminó con código 0). **Estado: CUMPLE** (SCRUM-152).
Limitación: el cliente corre en la misma máquina que el servidor, así que no hay latencia de red real.

**Antes (corridas del 17/11/2026, por iteraciones y no de 5 min),** leídas de los JSON de
[load-tests/resultados](../load-tests/resultados/):

| Corrida (50 VUs) | Duración | p95 disponibilidad | p95 reservar | p95 cancelar | Errores | p95 < 500 ms |
|---|---|---|---|---|---|---|
| [1 instancia, r1](../load-tests/resultados/1-instancia-50vus-r1.json) | ~85 s | 644 ms | 858 ms | 743 ms | 0,00 % | NO |
| [1 nodo con afinidad, r1](../load-tests/resultados/afinidad-1-nodo-50vus-r1.json) | ~86 s | 367 ms | 467 ms | 422 ms | 0,02 % | SÍ |
| [2 nodos con afinidad, r1](../load-tests/resultados/afinidad-2-nodos-50vus-r1.json) | ~44 s | 281 ms | 329 ms | 314 ms | 0,05 % | SÍ |
| [2 instancias sin afinidad, r1](../load-tests/resultados/2-instancias-50vus-r1.json) | — | 1153 ms | 2076 ms | 1683 ms | 0,07 % | NO |

En esas corridas el cuello de botella era la CPU por la verificación PBKDF2 de cada request (ver el
[README](../load-tests/README.md)); la autenticación pasó después a JWT.

## 8. Estabilidad (tests inestables)

Criterio: correr la suite 3 veces seguidas y obtener un resultado idéntico.

Evidencia del 29/11/2026 (commit `5dee829`); no se repitió sobre la revisión del 30/11. Como dato
adicional, las corridas 46443321824 y 46443304830 ejecutaron dos veces el mismo commit `0a69c7c` y
ambas terminaron en verde.

- **Frontend:** 3 corridas seguidas de `npx vitest run` en `node:22` (Docker, 29/11/2026) sobre el
  commit `5dee829`. Las tres dieron "Test Files 7 passed (7) / Tests 77 passed (77)". Resultado
  idéntico → **CUMPLE**.
- **Backend y recordatorios:** no se corrieron 3 veces seguidas en la misma máquina. Como evidencia
  se toman las 3 últimas corridas verdes de `main`, sobre 3 commits distintos (46315197306,
  46315177028, 46315157740). Las tres dieron `Tests run: 581, Failures: 0, Errors: 0, Skipped: 0`,
  Jest 27/27 y PIT 543/627 (87 %). Limitación: no es la misma revisión 3 veces, pero las diferencias
  entre esos commits son de documentación y despliegue, no de los tests.

## 9. Desvíos y brechas conocidas

| Brecha | Criterio del PDF | Estado | Seguimiento |
|---|---|---|---|
| Bug Critical `S8983`, vulnerabilidad `S2077`, duplicación 7,3 % y ratings D/C en SonarCloud | Eje B, Quality Gate; G9 | **Cerrada**: 0 bugs, 0 vulnerabilidades, duplicación 1,3 %, ratings A (sección 5) | DEF-19 (PR #111) y DEF-20 (PR #85) |
| E2E automatizado en el pipeline | Eje A: ≥ 5 escenarios críticos en el pipeline | **Cerrada**: 5 escenarios de Playwright en el job `e2e-playwright` | PR #105 |
| Newman en CI | Eje B: colección corrida en CI | **Cerrada**: corre en el job `api-contract` | PR #110 |
| Pruebas de contrato (OpenAPI/WSDL) | Eje B | **Cerrada**: Schemathesis contra `openapi.yaml` y validación SOAP contra `obrasocial.wsdl` en el job `api-contract` | PR #110 |
| Integración con Testcontainers | Eje B: base y broker reales en contenedor | **Cerrada**: 10 DAO contra PostgreSQL 18 y 3 MDB contra Artemis (91 tests, Failsafe) | PRs #109 y #111 |
| Carga 50 VUs × 5 min, p95 < 500 ms | Eje C | **Cerrada**: p95 ≤ 21,1 ms y 0,00 % de errores (sección 7) | SCRUM-152 |
| ZAP activo autenticado | Eje D | Solo hay baseline pasivo ([zap.yaml](../security/zap/zap.yaml): spider + passive scan). Sin High, con 3 Medium (CSP ausente o `unsafe-inline`, anti-clickjacking) y 5 Low (headers COEP/COOP/CORP, Permissions-Policy, X-Content-Type-Options) | SCRUM-391 (Gonzalo) |
| Paso de gitleaks en CI | G6 | **Cerrada**: paso "Secretos en el historial (gitleaks)" en el job `build-and-test` | PR #101 |
| Evaluación de la IA contra el modelo real | Eje E | No medido en este informe | SCRUM-392 |
| Casos de prueba manuales | Plan de pruebas | 13 casos manuales sin automatizar | SCRUM-393 |
| Responsable QA en Jira | Sección 1 del PDF | Cumplido: Luca Perez Ciccone (SCRUM-385) | — |

## 10. Evidencias

- Corridas de CI: <https://github.com/martucastro/Mediconecta-DA2/actions/runs/46443304830>
  (artefactos `jacoco-report` y `pit-report`) y
  <https://github.com/martucastro/Mediconecta-DA2/actions/runs/46443321824>. Versión anterior del
  informe: [46315197306](https://github.com/martucastro/Mediconecta-DA2/actions/runs/46315197306).
  Corridas de estabilidad del 29/11:
  [46315177028](https://github.com/martucastro/Mediconecta-DA2/actions/runs/46315177028) y
  [46315157740](https://github.com/martucastro/Mediconecta-DA2/actions/runs/46315157740).
- SonarCloud: <https://sonarcloud.io/dashboard?id=martucastro_Mediconecta-DA2>.
- Pipeline: [`.github/workflows/ci.yml`](../.github/workflows/ci.yml); gates en [`pom.xml`](../pom.xml).
- Integración y resiliencia: [`deploy/smoke-test.sh`](../deploy/smoke-test.sh),
  [`deploy/demo-circuit-breaker.sh`](../deploy/demo-circuit-breaker.sh).
- Seguridad: [`deploy/security-test.sh`](../deploy/security-test.sh),
  [reporte ZAP (HTML)](../security/zap/zap-baseline-report.html) y
  [reporte ZAP (JSON)](../security/zap/zap-baseline-report.json).
- API: [colección Postman](../postman/MediConecta-Demo.postman_collection.json) y
  [entorno](../postman/MediConecta-Demo.postman_environment.json).
- Carga: [load-tests/README.md](../load-tests/README.md), [resultados](../load-tests/resultados/) y
  [corrida objetivo del 30/11](../load-tests/resultados/objetivo-50vus-5m.json).
- Accesibilidad: [resultados-lighthouse.json](../accesibilidad/resultados-lighthouse.json).
- Ejecuciones manuales del 29/11/2026 (sin CI): compose *healthy* en 116 s; smoke `--rapido`
  143 OK / 0 FAIL; `demo-circuit-breaker.sh` 15 OK / 0 FAIL; smoke con el gateway de IA en WildFly 41
  146 OK / 0 FAIL.
