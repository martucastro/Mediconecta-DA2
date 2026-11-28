# Accesibilidad y responsive de la SPA (SCRUM-154)

El criterio de los Criterios de Testing (eje A) es: responsive verificado a 360, 768 y 1280 px, y
accesibilidad con Lighthouse o axe de 90 o más, sin violaciones críticas de WCAG 2.2 AA.

## Resultado

**Lighthouse, categoría accesibilidad.** Mobile usa la emulación por defecto de Lighthouse, y desktop su preset de escritorio.

| Pantalla | Rol | Antes (mobile / desktop) | Después (mobile / desktop) |
| --- | --- | --- | --- |
| Login | — | 92 / 92 | **100 / 100** |
| Mis turnos | Paciente | 95 / 95 | **100 / 100** |
| Disponibilidad | Paciente | 91 / 91 | **100 / 100** |
| Hold | Paciente | 96 / 96 | **100 / 100** |
| Confirmación | Paciente | 95 / 95 | **100 / 100** |
| Notificaciones | Paciente | 100 / 100 | **100 / 100** |
| Historia clínica | Paciente | 95 / 95 | **100 / 100** |
| Agenda | Profesional | 96 / 96 | **100 / 100** |
| Historia clínica de un paciente | Profesional | 92 / 92 | **100 / 100** |
| Panel de administración | Administrador | 95 / 95 | **100 / 100** |

**axe-core 4.14.1.** Corre todas las reglas con las etiquetas `wcag2a`, `wcag2aa`, `wcag21a`, `wcag21aa`, `wcag22aa` y `best-practice`. Lighthouse corre solo una parte de esas reglas, y únicamente sobre el estado inicial de cada pantalla. axe también se corre sobre estados que aparecen al interactuar: login con error, disponibilidad con profesional y día elegidos, agenda con un error al abrir un horario, y la página 404. **Resultado: 0 violaciones a 360, 768 y 1280 px.** Antes había una, de impacto moderado: disponibilidad no tenía `<h1>` hasta elegir un profesional.

**Responsive.** El chequeo busca scroll horizontal y elementos interactivos cortados o fuera de la pantalla, en las nueve pantallas y en los tres anchos. **Resultado: 0 problemas.** Antes había cinco:

- **A 360 px:** el menú del paciente escondía "Notificaciones" y "Cerrar sesión" en Mis turnos, disponibilidad, notificaciones e historia clínica.
- **A 768 px:** en la historia clínica del paciente, "Cerrar sesión" quedaba cortado y había 1 px de scroll horizontal.

## Qué se corrigió

| Problema | Criterio | Corrección |
| --- | --- | --- |
| El texto secundario (`--muted`, `#6b7770`) daba 4,47:1 sobre el fondo y 4,08:1 sobre el fondo del hold. Afectaba etiquetas, subtítulos, la agenda y el botón "Liberar el turno" | WCAG 1.4.3 (contraste, AA ≥ 4,5:1) | `--muted: #606b65`, el mismo tono apenas más oscuro. Da al menos 4,64:1 sobre los cuatro fondos claros del sistema (`--ground`, `--surface`, `--accent-soft` y `--primary-soft`), así que un cambio de fondo futuro no reabre el problema |
| En mobile, el menú tenía scroll horizontal propio: lo que no entraba quedaba escondido a la derecha, sin ninguna señal de que había más opciones | WCAG 1.4.10 (reflow) | El menú baja de línea (`flex-wrap`) en vez de scrollear |
| A 768 px, el header de escritorio no entraba | Responsive a 768 px | Padding y separación más chicos entre 721 y 1024 px. Además, el header puede bajar una línea en vez de desbordar |
| Disponibilidad no tenía título principal hasta elegir un profesional | `page-has-heading-one` (buena práctica de axe) | `<h1>` fijo "Reservar un turno". El nombre del profesional pasa a `<h2>` |

Lo que ya estaba bien y se verificó:

- todos los campos tienen `label` asociado;
- las imágenes decorativas tienen `alt=""`;
- el foco es visible en todo el sitio (`:focus-visible` con un outline de 2 px);
- los mensajes de error usan `role="alert"`;
- `<html lang="es">`;
- hay landmarks (`header`, `nav` y `main`).

## Cómo correrlo

Las mediciones no necesitan WildFly: `api-simulada.mjs` responde los endpoints que usa cada pantalla con datos de ejemplo, en el puerto 8080, que es al que apunta el proxy de Vite.

```bash
cd accesibilidad
npm ci
npm run api-simulada          # terminal 1: API simulada en el 8080

cd ../frontend && npm run dev # terminal 2: Vite en el 5173

cd accesibilidad              # terminal 3
npm run lighthouse            # informes HTML en informes/ y el resumen en informes/resumen.json
npm run axe                   # axe-core a 360, 768 y 1280 px
npm run responsive            # capturas en capturas/
```

Necesita Chrome. Si no está en la ruta por defecto de Windows, se indica con `CHROME_PATH`. `resultados-lighthouse.json` es el resumen de la última corrida, la de la tabla de arriba.

## Límites

- **Datos simulados.** Las pantallas se midieron con los datos de la API simulada, no con los del backend real. La estructura es la misma, porque los componentes son los mismos, pero un texto mucho más largo podría cambiar el responsive.
- **Lo que no se puede medir automáticamente.** Ni Lighthouse ni axe revisan que el orden de lectura tenga sentido, que los textos de los enlaces se entiendan fuera de contexto o la navegación completa con lector de pantalla. Eso queda para una revisión manual.
