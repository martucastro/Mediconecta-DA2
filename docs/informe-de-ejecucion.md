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
| Commit evaluado | `5dee8299ac44788e314d086d7f211c8611d5691a` (`main`, merge del PR #100) |
| Corrida de CI de referencia | [46315197306](https://github.com/martucastro/Mediconecta-DA2/actions/runs/46315197306), job `build-and-test`, conclusión `success` |
| Fecha del informe | 29/11/2026 |
| Responsable QA | Luca Perez Ciccone (designado en Jira el 29/11/2026: SCRUM-385, label `qa-responsable`) |
| Entorno CI | GitHub Actions `ubuntu`, JDK 21 (Temurin 21.0.13), Node 22 |
| Entorno de ejecución manual | `docker compose` (`db`, `wildfly`, `recordatorios`) y WildFly 41 local |

## 2. Resumen ejecutivo

- Las suites automatizadas del CI pasan completas: 581 JUnit, 77 Vitest y 27 Jest, con 0 fallas y 0 omitidos.
- La capa de negocio supera los umbrales: 86,2 % de líneas, 86,5 % de ramas y 87 % de mutation score.
- El Quality Gate de SonarCloud está **aprobado sobre el código nuevo**, pero el código total incumple
  varias condiciones del PDF: 1 bug Critical, 1 vulnerabilidad, duplicación 7,3 % y ratings D/C.
- El pipeline tarda 3 min 33 s (umbral ≤ 15 min). La carga con 50 VUs solo baja de p95 500 ms con
  afinidad de CPU y en corridas de unos 86 s, no de 5 min.
- Brechas abiertas: E2E automatizado en el pipeline, Newman y contrato en CI, Testcontainers y
  carga de 5 minutos (ver sección 9).

## 3. Totales por nivel

| Nivel | Ejecutados | Pasados | Fallados | Bloqueados | Dónde |
|---|---|---|---|---|---|
| Unitarias backend (JUnit 5) | 581 | 581 | 0 | 0 (Skipped: 0) | CI 46315197306, Surefire |
| Frontend (Vitest) | 77 (7 archivos) | 77 | 0 | 0 | CI 46315197306 |
| Recordatorios (Jest) | 27 (3 suites) | 27 | 0 | 0 | CI 46315197306 |
| Integración desplegada (`smoke-test.sh --rapido`) | 143 | 143 | 0 | 0 | Ejecución manual, 29/11/2026: `main` + `docker compose` (revisión del PR #82) |
| Integración desplegada con gateway de IA | 146 | 146 | 0 | 0 | Ejecución manual, 29/11/2026: WildFly 41 (revisión del PR #97) |
| API (Newman) | No medido | — | — | — | No corre en CI; sin corrida registrada sobre el commit evaluado |
| Seguridad: OWASP ZAP baseline | 12 tipos de alerta | 0 High | — | — | [Reporte ZAP](../security/zap/zap-baseline-report.json), generado 29/11/2026 04:58 |
| Seguridad: `security-test.sh` | No medido en este informe | — | — | — | El [plan de pruebas](plan-de-pruebas.md) (sección 8) registra 76 checks sin fecha de corrida |
| Resiliencia (`demo-circuit-breaker.sh`) | 15 | 15 | 0 | 0 | Ejecución manual, 29/11/2026, contra `docker compose` |
| E2E automatizado en pipeline | 0 | 0 | 0 | 0 | **Brecha**: no existe suite E2E en el CI |
| Performance (k6, 50 VUs) | 4 corridas relevantes | 2 | 2 | 0 | Manual, 17/11/2026, [load-tests/README.md](../load-tests/README.md) (sección 7) |
| Accesibilidad (Lighthouse) | 20 (10 pantallas × mobile/desktop) | 20 (puntaje 100) | 0 | 0 | [resultados-lighthouse.json](../accesibilidad/resultados-lighthouse.json) |

Notas:

- La colección [MediConecta-Demo](../postman/MediConecta-Demo.postman_collection.json) tiene hoy 112
  pedidos y 193 llamadas a `pm.test(`, contadas sobre el archivo. Sin una corrida de Newman, no se
  reportan pasados ni fallados.
- `smoke-test.sh` tiene 179 llamadas a `comprobar` y `security-test.sh` tiene 44 en el código. El
  número de checks ejecutados varía con los bucles y las opciones (`--rapido`, `--resiliencia`, `--zap`).

## 4. Cobertura y mutación frente a los umbrales

Fuente: el `jacoco.csv` del artefacto `jacoco-report` de la corrida 46315197306, con la misma fórmula
del paso "Resumen de cobertura" del [CI](../.github/workflows/ci.yml), y el log de PIT de esa corrida.
El build tiene gates propios en el [pom](../pom.xml): `jacoco-check-negocio` (0,80 / 0,70) y PIT
`mutationThreshold` 60. El log dice "All coverage checks have been met."

| Criterio (Eje B) | Umbral | Medido | Estado |
|---|---|---|---|
| Cobertura de líneas, capa de negocio (`**/negocio/**`) | ≥ 80 % | 86,2 % (1196/1387) | CUMPLE |
| Cobertura de ramas, capa de negocio | ≥ 70 % | 86,5 % (530/613) | CUMPLE |
| Mutation score, `*.negocio.*` (PIT) | ≥ 60 % | 87 % (543 muertas / 627 mutaciones) | CUMPLE |
| Cobertura global (referencia, sin umbral) | — | 70,0 % líneas (2113/3018), 80,4 % ramas (730/908) | — |

Datos extra de PIT: 52 mutaciones sin cobertura y test strength 94 %. La cobertura de líneas de las
clases mutadas es 86 % (1158/1351).

## 5. Análisis estático (SonarCloud)

En el CI, el paso `sonar:sonar -Dsonar.qualitygate.wait=true` imprimió "QUALITY GATE STATUS: PASSED".
Valores tomados de la API pública el 29/11/2026. La última
[analysis](https://sonarcloud.io/api/project_analyses/search?project=martucastro_Mediconecta-DA2&branch=main&ps=3)
de `main` es del commit `699393a` (22:02:45 UTC), procesada después de la de `5dee829`
(22:02:16 UTC). El PR #100 solo cambió documentación.

**Quality Gate (condiciones sobre el código nuevo,
[`project_status`](https://sonarcloud.io/api/qualitygates/project_status?projectKey=martucastro_Mediconecta-DA2&branch=main)):**
estado `OK`. Confiabilidad, seguridad y mantenibilidad en el código nuevo: rating 1 (A). Cobertura
nueva: 91,7 % (umbral 80). Duplicación nueva: 0,0 % (umbral 3). Hotspots revisados: 100 %.

**Código total frente a la lista del PDF
([`measures`](https://sonarcloud.io/api/measures/component?component=martucastro_Mediconecta-DA2&branch=main&metricKeys=bugs,vulnerabilities,security_hotspots_reviewed,duplicated_lines_density,coverage,reliability_rating,security_rating,sqale_rating,ncloc)):**

| Condición del PDF | Medido (código total, `main`) | Estado |
|---|---|---|
| Quality Gate aprobado | `OK` (gate sobre el código nuevo) | CUMPLE |
| 0 bugs Blocker/Critical | 1 bug **CRITICAL**: `java:S8983`, `usuarios/negocio/ServicioDeUsuarios.java:68` (campo mutable de instancia) | NO CUMPLE |
| 0 vulnerabilidades | 1 vulnerabilidad MAJOR: `java:S2077`, `ReparacionDeEsquema.java:92` (SQL formateado dinámicamente) | NO CUMPLE |
| Duplicación ≤ 3 % | 7,3 % (942 líneas en 34 bloques); 0,0 % en el código nuevo | NO CUMPLE en total |
| Rating A en confiabilidad | 4.0 = D | NO CUMPLE |
| Rating A en seguridad | 3.0 = C | NO CUMPLE |
| 100 % de security hotspots revisados | 100 % (0 hotspots abiertos) | CUMPLE |
| Referencia | Mantenibilidad A (1.0), 63 code smells, cobertura Sonar 72,4 %, 7734 ncloc | — |

Los dos hallazgos están en el [registro de defectos](registro-de-defectos.md) (G9): el bug `S8983` de
`ServicioDeUsuarios` es DEF-19 (Menor con la escala de la cátedra: el campo nunca se reasigna en
producción; abierto, con plan de corrección) y la vulnerabilidad `S2077` es DEF-20 (no era explotable,
porque el SQL se arma con identificadores del código y del catálogo; igual quedó corregida en el PR #85,
commit `35abe6e`, que pasó a sentencias literales). El PR #85 ya está mergeado en `main` (`1011783`), pero
la tabla de arriba es del análisis de `5dee829`: la vulnerabilidad debería dejar de figurar en el próximo
análisis de SonarCloud sobre `main`, que todavía no se verificó en el dashboard.
Los dos tests sin aserciones que marca SonarCloud (`java:S2699`) son DEF-21, corregido en la rama
`chore/condiciones-g1-g9`.

**Captura del Quality Gate:** [dashboard de SonarCloud](https://sonarcloud.io/dashboard?id=martucastro_Mediconecta-DA2).
Adjuntar captura del dashboard al PDF de entrega (a cargo del QA).

## 6. Tiempos

La API no devuelve tiempos por paso, así que salen de las marcas de tiempo del log del job
141510403920:

| Paso | Inicio (UTC) | Duración aprox. |
|---|---|---|
| Checkout + JDK + Node | 21:59:38 | 4 s |
| Tests del frontend (Vitest, incluye `npm ci`) | 21:59:42 | 4 s (vitest: 466 ms) |
| Tests de recordatorios (Jest, incluye `npm ci`) | 21:59:46 | 9 s (jest: 5,4 s) |
| Build + tests de backend + cobertura (`mvn verify`) | 21:59:55 | 31 s (Maven: 26,98 s) |
| Mutation testing (PIT) | 22:00:27 | 1 min 43 s (PIT: 1 min 40 s) |
| SonarCloud + espera del Quality Gate | 22:02:10 | 53 s (Maven: 51,5 s) |
| Resumen de cobertura + artefactos | 22:03:02 | 2 s |
| **Total de la corrida** (`createdAt` → `updatedAt`) | 21:59:34 | **3 min 33 s** |

Umbral del Eje B: tiempo total del pipeline ≤ 15 min → **CUMPLE**. Las corridas 46315177028 y
46315157740 tardaron 4 min 22 s y 4 min 00 s.

Build reproducible (G1): `docker compose up --build` quedó *healthy* en 116 s (ejecución manual,
29/11/2026). El umbral es ≤ 15 min.

## 7. Performance (k6)

Criterio del Eje C: 50 usuarios concurrentes durante 5 min sobre los 3 endpoints críticos, con p95 < 500 ms y error < 1 %.
El script [reserva-turnos.js](../load-tests/reserva-turnos.js) mide `disponibilidad`
(`GET /api/turnos`), `reservar` (`POST /api/turnos`) y `cancelar` (`PUT /api/turnos/{id}/cancelar`).
Valores leídos de los JSON de [load-tests/resultados](../load-tests/resultados/), corridas del 17/11/2026:

| Corrida (50 VUs) | Duración | p95 disponibilidad | p95 reservar | p95 cancelar | Errores | p95 < 500 ms |
|---|---|---|---|---|---|---|
| [1 instancia, r1](../load-tests/resultados/1-instancia-50vus-r1.json) | ~85 s | 644 ms | 858 ms | 743 ms | 0,00 % | NO |
| [1 nodo con afinidad, r1](../load-tests/resultados/afinidad-1-nodo-50vus-r1.json) | ~86 s | 367 ms | 467 ms | 422 ms | 0,02 % | SÍ |
| [2 nodos con afinidad, r1](../load-tests/resultados/afinidad-2-nodos-50vus-r1.json) | ~44 s | 281 ms | 329 ms | 314 ms | 0,05 % | SÍ |
| [2 instancias sin afinidad, r1](../load-tests/resultados/2-instancias-50vus-r1.json) | — | 1153 ms | 2076 ms | 1683 ms | 0,07 % | NO |

La duración sale de `iterations.count / iterations.rate`. El README detalla las corridas r2, que dan
resultados equivalentes.

**Estado: NO CUMPLE el criterio tal como está escrito.** Todas las corridas cumplen error < 1 %, y
p95 < 500 ms se logra con afinidad de CPU. Pero ninguna corrida dura 5 min: son por iteraciones
(50 × 50 o 50 × 100). La configuración estándar de una instancia supera los 500 ms en los tres
endpoints. El cuello de botella medido es la CPU por la verificación PBKDF2 de cada request (ver el
README). El [PR #84](https://github.com/martucastro/Mediconecta-DA2/pull/84) (SCRUM-152), mergeado el
29/11, deja el script con el escenario de la cátedra (50 VUs, 5 min, umbral p95 < 500 ms y errores
< 1 %); la caché de verificaciones que mencionaba su título se quitó al pasar a JWT. La corrida de
5 minutos con su reporte todavía está pendiente.

## 8. Estabilidad (tests inestables)

Criterio: correr la suite 3 veces seguidas y obtener un resultado idéntico.

- **Frontend:** 3 corridas seguidas de `npx vitest run` en `node:22` (Docker, 29/11/2026) sobre el
  commit evaluado. Las tres dieron "Test Files 7 passed (7) / Tests 77 passed (77)". Resultado
  idéntico → **CUMPLE**.
- **Backend y recordatorios:** no se corrieron 3 veces seguidas en la misma máquina. Como evidencia
  se toman las 3 últimas corridas verdes de `main`, sobre 3 commits distintos (46315197306,
  46315177028, 46315157740). Las tres dieron `Tests run: 581, Failures: 0, Errors: 0, Skipped: 0`,
  Jest 27/27 y PIT 543/627 (87 %). Limitación: no es la misma revisión 3 veces, pero las diferencias
  entre esos commits son de documentación y despliegue, no de los tests.

## 9. Desvíos y brechas conocidas

| Brecha | Criterio del PDF | Estado | Seguimiento |
|---|---|---|---|
| Bug Critical `S8983` y vulnerabilidad `S2077` abiertos en SonarCloud; duplicación 7,3 %; ratings D/C | Eje B, Quality Gate; G9 | Registrados como DEF-19 y DEF-20 | Corregir DEF-19; DEF-20 corregido en el PR #85 (`35abe6e`, ya en `main`): verificar que el próximo análisis de `main` ya no lo reporte |
| E2E automatizado en el pipeline | Eje A: ≥ 5 escenarios críticos en el pipeline | 0 escenarios; el E2E de la SPA es manual/headless ([plan](plan-de-pruebas.md), sección 3) | Sin issue en Jira identificado |
| Newman en CI | Eje B: colección corrida en CI | La colección existe y no corre en el CI | — |
| Pruebas de contrato (OpenAPI/WSDL) | Eje B | No hay validación automática | [Plan](plan-de-pruebas.md), sección 8 |
| Integración con Testcontainers | Eje B: base y broker reales en contenedor | La integración real se cubre con `smoke-test.sh` manual; no corre en CI | [Plan](plan-de-pruebas.md), sección 8 |
| Carga 50 VUs × 5 min, p95 < 500 ms | Eje C | Corridas de ~86 s; p95 > 500 ms en la configuración estándar | PR #84 / SCRUM-152 (abierto) |
| ZAP activo autenticado | Eje D | **Cumplido**: `deploy/security-test.sh --zap-activo` corre `zap-api-scan.py` (active scan) sobre el OpenAPI [openapi-mediconecta.yaml](../security/zap/openapi-mediconecta.yaml) con el JWT de admin inyectado por cabecera. Ejecutado el 30/11/2026 contra `docker compose up`: **0 alertas High**, 118 reglas de ataque en PASS (SQLi, XSS, XXE, RCE, path traversal, SOAP injection, Log4Shell, SSTI), 3 WARN menores (Content-Type inesperado en 404, timestamp Unix, header Cross-Origin-Resource-Policy ausente). Autenticación verificada: alcanzó endpoints protegidos (`/api/usuarios`, `/api/historias/paciente/{id}/entradas`, `/api/reclamos`) con 200. Reporte ignorado por git (sus requests llevan el token) | — |
| Paso de gitleaks en CI | G6 | No está en el `ci.yml` de `main` | SCRUM-150 (En curso) |
| Evaluación de la IA contra el modelo real | Eje E | No medido en este informe | — |
| Responsable QA en Jira | Sección 1 del PDF | Cumplido: Luca Perez Ciccone (SCRUM-385) | — |

## 10. Evidencias

- Corrida de CI: <https://github.com/martucastro/Mediconecta-DA2/actions/runs/46315197306>
  (artefactos `jacoco-report` y `pit-report`). Corridas de estabilidad:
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
- Carga: [load-tests/README.md](../load-tests/README.md) y [resultados](../load-tests/resultados/).
- Accesibilidad: [resultados-lighthouse.json](../accesibilidad/resultados-lighthouse.json).
- Ejecuciones manuales del 29/11/2026 (sin CI): compose *healthy* en 116 s; smoke `--rapido`
  143 OK / 0 FAIL; `demo-circuit-breaker.sh` 15 OK / 0 FAIL; smoke con el gateway de IA en WildFly 41
  146 OK / 0 FAIL.
