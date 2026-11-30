# E2E (SCRUM-388)

5 escenarios críticos de punta a punta con [Playwright](https://playwright.dev/),
contra la app real levantada con `docker compose` (el mismo WAR que sirve el
frontend y la API, no el dev server de Vite). Cada escenario crea sus propios
datos (usuarios ya existen por el seed; turnos y horarios los crea el propio
test) con fechas/horarios que no chocan entre sí, así que se puede correr la
suite entera varias veces sin bajar y recrear la base.

| Archivo | Escenario |
|---|---|
| `tests/01-login-roles.spec.ts` | Login con cada rol (paciente, profesional, administrador) y redirección a su pantalla |
| `tests/02-reservar-confirmar-turno.spec.ts` | Paciente reserva un turno, lo confirma con copago y lo ve en "Mis turnos" |
| `tests/03-cancelar-turno.spec.ts` | Paciente cancela un turno reservado ("Liberar el turno") y vuelve a quedar disponible |
| `tests/04-abrir-disponibilidad.spec.ts` | Profesional abre una franja horaria y la ve en su agenda |
| `tests/05-sugerencia-especialidad.spec.ts` | Paciente recibe una sugerencia de especialidad por síntomas (IA en modo respaldo, sin clave) |

## Correrlos en Windows (PowerShell)

Con Docker Desktop corriendo y parado en la raíz del repo:

```powershell
docker compose up -d --build --wait
cd e2e
npm install
npx playwright install chromium
npx playwright test
```

El reporte HTML queda en `e2e\playwright-report\index.html`; abrilo con:

```powershell
npx playwright show-report
```

Para volver a correr la suite más adelante (sin reconstruir nada):

```powershell
cd e2e
npx playwright test
```

Para apagar todo al terminar:

```powershell
cd ..
docker compose down
```

### Contra otro host o puerto

`BASE_URL` (por defecto `http://localhost:8080/mediconecta/`):

```powershell
$env:BASE_URL = "http://localhost:8081/mediconecta/"
npx playwright test
```

### Otras contraseñas

Si cambiaste las contraseñas de los usuarios de prueba (`MEDICONECTA_*_PASSWORD`
en `.env`), pasale las mismas a Playwright antes de correrlo, igual que a
`deploy/smoke-test.sh`:

```powershell
$env:MEDICONECTA_ADMIN_PASSWORD = "..."
$env:MEDICONECTA_PROFESIONAL_PASSWORD = "..."
$env:MEDICONECTA_PACIENTE_PASSWORD = "..."
```

## Qué NO cubre esta suite

- No hay ningún endpoint ni pantalla para cancelar un turno ya **confirmado**
  (solo "Liberar el turno" mientras está `EN_HOLD`, que es lo que cubre el
  escenario 3): no se agregó ninguno, no era imprescindible para los 5
  escenarios pedidos.
- La corrida en CI (`.github/workflows/ci.yml`, job `e2e-playwright`) nunca usa
  `ANTHROPIC_API_KEY`: el escenario 5 depende del clasificador de respaldo
  (`fuente: RESPALDO`), determinista y sin red.

## Un límite a tener en cuenta al depurar en local

`ServicioDeIA` (sin relación con Playwright) limita a 10 consultas cada 10
minutos por usuario (`mediconecta.ia.limite` / `mediconecta.ia.ventanaMin`).
El escenario 5 siempre consulta como `paciente@mediconecta.com`: si corrés la
suite entera (o solo ese escenario) más de 10 veces en 10 minutos contra el
mismo stack, la 11.ª consulta en adelante devuelve 429 y el test falla con un
mensaje de "Hiciste muchas consultas seguidas" en vez de la sugerencia. No es
un bug del test: esperá a que pase la ventana de 10 minutos, o reiniciá el
stack (`docker compose down -v && docker compose up -d --build --wait`), que
también reinicia el contador.
