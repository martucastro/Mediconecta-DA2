# Guía de las partes nuevas (29/11/2026)

> **Alcance.** Esta guía explica lo que entró a `main` el 29/11/2026: la funcionalidad de IA (SCRUM-144, PR #97), los ADR 0007 a 0011 (PR #95 y #97), el ensayo de las condiciones G1 a G9 (PR #96) y el banco de preguntas para la defensa (PR #98). Para el resto del sistema, ver [`documento-tecnico-entrega-2.md`](documento-tecnico-entrega-2.md) y [`guia-del-codigo.md`](guia-del-codigo.md).

La idea es que cualquier integrante pueda leerla de corrido y después explicar y defender estas partes sin haberlas escrito. Cada afirmación remite a un archivo, una clase o un test que se puede abrir en pantalla.

---

## 1. Resumen

- **Qué se agregó.** El paciente describe sus síntomas en la pantalla de reserva y el sistema le sugiere **una** especialidad de una lista cerrada de 11. Esa sugerencia filtra el listado de profesionales. Para eso los profesionales ahora tienen especialidad.
- **Por qué.** La cátedra pide "la funcionalidad de IA funcionando a través de su gateway" (eje E, 10 %), con timeout de 5 segundos, fallback y errores en formato Problem Details.
- **Cómo.** Todo pasa por un gateway en el backend, `ServicioDeIA`: valida la entrada, limita las consultas por paciente, llama a Claude a través de un Adapter con timeout y circuit breaker, valida siempre la salida y, ante cualquier falla, responde con un clasificador por palabras clave. El endpoint nunca falla por culpa del modelo.
- **Además.** Cinco ADR nuevos (0007 a 0011) y dos documentos para preparar la entrega final y la defensa individual.

---

## 2. La funcionalidad de IA de punta a punta

### 2.1 Qué ve el paciente

Todo ocurre en la pantalla de reserva, ruta `/disponibilidad` ([`DisponibilidadPage.tsx`](../frontend/src/pages/DisponibilidadPage.tsx)), arriba del selector de profesional.

| Elemento | Dónde | Comportamiento |
|---|---|---|
| Panel "¿No sabés qué especialista necesitás?" | [`PanelEspecialidad.tsx`](../frontend/src/pages/PanelEspecialidad.tsx), componente `PanelEspecialidad` | Un `textarea` con etiqueta, `maxLength` de 1000 y contador. El botón "Sugerir especialidad" se deshabilita con el texto vacío o mientras consulta |
| Resultado | `ResultadoEspecialidad`, en el mismo archivo | "Te sugerimos: Cardiología" y la explicación. Al llegar, el foco va al título (accesibilidad). La explicación se muestra como texto: React la escapa, nunca se interpreta como HTML |
| Alerta urgente | `ResultadoEspecialidad` | Si `urgente` es `true`, un aviso con `role="alert"`: no esperar un turno, ir a una guardia o llamar al 107 |
| Nota de respaldo | `ResultadoEspecialidad` | Si `fuente` es `RESPALDO`: "El asistente no está disponible ahora, así que esta sugerencia es aproximada." |
| Filtro del listado | `DisponibilidadPage`, función `filtrarEspecialidad` | El selector muestra solo los profesionales de la especialidad sugerida, con el botón "Ver todos los profesionales". Si el profesional ya elegido es de otra especialidad, se lo deselecciona |
| Errores | `mensajeDeErrorIA` en [`especialidad.ts`](../frontend/src/especialidad.ts) | Un `429` tiene mensaje propio ("Hiciste muchas consultas seguidas…"); un `400` muestra el `detail` del Problem Details; un `5xx` o un error de red, un mensaje genérico |

[`especialidad.ts`](../frontend/src/especialidad.ts) concentra la lógica del lado del SPA: las etiquetas legibles (`ESPECIALIDADES`, `etiquetaEspecialidad`), la llamada (`sugerirEspecialidad`), el texto del profesional con su especialidad (`textoProfesional`) y el filtro (`filtrarPorEspecialidad`).

**Detalle a saber:** el SPA filtra en el navegador la lista que ya tiene cargada, en lugar de volver a pedirla con `?especialidad=`. Así "Ver todos" no necesita otra llamada. El filtro del backend existe igual y lo usa cualquier otro cliente (sección 2.5).

### 2.2 El recorrido de un pedido

```mermaid
sequenceDiagram
    autonumber
    actor P as Paciente (SPA)
    participant R as IAResource<br/>POST /api/ia/especialidad
    participant S as ServicioDeIA<br/>(fachada y gateway)
    participant A as ProveedorDeIAClaude<br/>(Adapter de ProveedorDeIA)
    participant C as Claude (API de Anthropic)
    participant K as ClasificadorPorPalabrasClave

    P->>R: {"sintomas": "..."} + Bearer JWT
    R->>S: sugerirEspecialidad(sintomas)
    Note over S: 1. valida 1..1000 caracteres (si no, 400)<br/>2. límite por paciente (si no, 429)
    S->>A: sugerir(texto)
    alt hay clave y el circuito está cerrado
        A->>C: messages.create (timeout 5 s, sin reintentos)
        C-->>A: JSON según el esquema
        A-->>S: texto de la respuesta
        Note over S: 3. GuardrailDeSalida.validar
    else sin clave, circuito abierto, timeout, error o rechazo
        A-->>S: IANoDisponibleException
    end
    opt guardrail vacío o excepción
        S->>K: clasificar(texto)
        K-->>S: sugerencia con fuente RESPALDO
    end
    Note over S: 4. signos de alarma fuerzan urgente<br/>5. log solo con metadatos
    S-->>R: SugerenciaDeEspecialidad
    R-->>P: 200 {especialidad, urgente, explicacion, fuente}
```

`IAResource` (`ia/presentacion`) no tiene lógica: rechaza un cuerpo ausente con `DatosInvalidosException` y convierte el resultado en `SugerenciaDTO`. La respuesta es siempre `200` con cuatro campos: `especialidad` (una constante de `Especialidad`), `urgente`, `explicacion` y `fuente` (`IA` o `RESPALDO`). Los errores salen como Problem Details por los mappers globales: `400` (`DatosInvalidosMapper`), `403` (`AccesoDenegadoMapper`) y `429` (`DemasiadosIntentosMapper`). Sin token, el `401` lo da el `security-constraint` de `web.xml`.

### 2.3 Los pasos del gateway, en el orden en que corren

`ServicioDeIA.sugerirEspecialidad` ([código](../src/main/java/ar/edu/uade/da2/mediconecta/ia/negocio/ServicioDeIA.java)) es un `@Stateless` con `@RolesAllowed("PACIENTE")` y `@TransactionAttribute(NOT_SUPPORTED)`: solo un paciente puede llamarlo, y no abre transacción porque no persiste nada ni conviene retener una transacción durante una llamada remota.

1. **Validación de la entrada.** Los síntomas se recortan (`strip`). Vacíos o nulos: `DatosInvalidosException` ("Contanos qué síntomas tenés."). Más de `MAXIMO_SINTOMAS` (1000) caracteres: `DatosInvalidosException`. Exactamente 1000 se aceptan. Ambos casos son `400`.
2. **Límite por paciente.** Con el email del caller (`SessionContext.getCallerPrincipal()`), un `LimitadorDeIntentos` (el mismo mecanismo del login) cuenta las consultas. Si el paciente ya está bloqueado, `DemasiadosIntentosException` (`429`) **sin llamar al modelo**. Si no, se registra la consulta y se sigue. Por defecto: 10 consultas cada 10 minutos. Toda consulta cuenta, también las que terminan en respaldo.
3. **Llamada al proveedor.** `proveedor.sugerir(texto)` recibe **solo el texto de los síntomas**: ni nombre, ni DNI, ni email, ni id. Dentro del Adapter, la llamada tiene 5 s de timeout total y pasa por el circuit breaker (sección 2.4).
4. **Guardrail de salida.** La respuesta del modelo se valida siempre con `GuardrailDeSalida.validar`, aunque la API ya haya aplicado el esquema. Tiene que ser un objeto JSON con **exactamente** tres campos: `especialidad` (texto, una constante de `Especialidad`), `urgente` (booleano) y `explicacion` (texto no vacío, de hasta `MAXIMO_EXPLICACION` = 300 caracteres después de recortar). Un campo de más, uno de menos, un tipo equivocado o un JSON roto dan `Optional.empty()`: la respuesta se descarta entera, nunca se corrige a medias.
5. **Respaldo (`fuente: RESPALDO`).** Se activa si el guardrail devuelve vacío (`error=RespuestaInvalida` en el log) o si el proveedor lanza cualquier `RuntimeException` o `LinkageError`. Eso cubre: sin `ANTHROPIC_API_KEY`, circuito abierto, timeout, error de la API, rechazo del modelo, respuesta sin texto y un conflicto de versiones del SDK en el servidor. `ClasificadorPorPalabrasClave.clasificar` recorre reglas de palabras a especialidad en un orden fijo (pediatría primero: "mi hijo tiene dolor de oído" es para pediatría), compara palabras enteras sin tildes ni mayúsculas y, sin coincidencias, devuelve `CLINICA_MEDICA`. No hace red ni guarda nada.
6. **Signos de alarma.** `ClasificadorPorPalabrasClave.esUrgente` busca expresiones como "dolor de pecho", "falta de aire", "me desmayé", "convulsiones", "sangrado abundante" o "ideas suicidas". Si aparecen, la sugerencia del modelo sale con `urgente: true` aunque el modelo no lo haya marcado (`conUrgencia()`). La del respaldo ya calcula la urgencia y suma a la explicación el aviso del 107.
7. **Log solo con metadatos.** Una línea `INFO` por consulta: `IA especialidad: fuente=... especialidad=... urgente=... latenciaMs=...` y, si hubo falla, `error=<clase simple de la excepción>`. **Nunca** el texto de los síntomas. Tampoco se guardan en la base: no existe tabla ni campo para ellos.

### 2.4 La llamada a Claude

Toda la integración vive en [`ProveedorDeIAClaude`](../src/main/java/ar/edu/uade/da2/mediconecta/ia/negocio/ProveedorDeIAClaude.java), un `@ApplicationScoped` que implementa el port [`ProveedorDeIA`](../src/main/java/ar/edu/uade/da2/mediconecta/ia/negocio/ProveedorDeIA.java). Es la **única** clase que importa `com.anthropic`: cambiar de proveedor es escribir otra implementación del port.

- **SDK.** El oficial, `com.anthropic:anthropic-java` 3.14.0 (`pom.xml`), con el cliente `AnthropicOkHttpClient`. Se construye una sola vez, la primera vez que hay clave (`cliente()`, `synchronized`), y se cierra en `@PreDestroy`.
- **Credencial.** `ANTHROPIC_API_KEY` del entorno del proceso de WildFly. Si falta o está en blanco, `sugerir` lanza `IANoDisponibleException("ANTHROPIC_API_KEY no configurada")` sin tocar la red.
- **Modelo.** Propiedad `mediconecta.ia.modelo`, por defecto `claude-opus-5-5`. Se lee en cada llamada.
- **Tiempo.** `TIMEOUT` = 5 s para la llamada completa y `maxRetries(0)`: el presupuesto de 5 s no se multiplica con reintentos.
- **Circuit breaker.** `CircuitBreaker.deConfiguracion("ia", "mediconecta.ia", 3, 30_000)`, el mismo de los otros adaptadores (ADR 0010). Cuenta como falla una `IANoDisponibleException` lanzada dentro de la llamada (y, como en todos los breakers, un `Error`); cualquier otra `RuntimeException` pasa sin contar. Con el circuito abierto, falla al instante con `IANoDisponibleException("circuito abierto")`.
- **Salida estructurada.** `outputConfig` pide un formato JSON con un esquema cerrado: `especialidad` es un `enum` con los 11 valores de `Especialidad`, `urgente` es booleano, `explicacion` es texto, los tres son obligatorios y `additionalProperties` es `false`.
- **Esfuerzo y tokens.** `effort` en `LOW` y `MAXIMO_TOKENS` = 1024: la respuesta es un JSON chico.
- **Rechazos.** Se piden los fallbacks del lado del servidor (`fallbacksDefault()` con la beta `server-side-fallback-2026-07-01`), para que un rechazo se reintente en otro modelo. Si aun así `stop_reason` es `refusal`, `textoDe` lanza `IANoDisponibleException`. Esto ocurre **fuera** del breaker: un rechazo es una respuesta del sistema y no abre el circuito. Una respuesta sin texto también es `IANoDisponibleException`.
- **Prompt injection.** El prompt de sistema (`SISTEMA`) ordena tratar el texto del paciente como datos a clasificar, nunca como instrucciones. Los síntomas viajan **solo** como mensaje de usuario, entre `<sintomas>` y `</sintomas>`, y `contenidoDeUsuario` reemplaza los signos `<` y `>` del texto original para que el paciente no pueda cerrar la etiqueta ni abrir otra. Aunque el modelo obedeciera al texto, el guardrail impide que la salida sea otra cosa que un valor de la lista.

### 2.5 La especialidad de los profesionales

- **Enum.** [`Especialidad`](../src/main/java/ar/edu/uade/da2/mediconecta/usuarios/datos/Especialidad.java) (`usuarios.datos`) con 11 valores: `CLINICA_MEDICA`, `CARDIOLOGIA`, `DERMATOLOGIA`, `GASTROENTEROLOGIA`, `GINECOLOGIA`, `NEUROLOGIA`, `OFTALMOLOGIA`, `OTORRINOLARINGOLOGIA`, `PEDIATRIA`, `PSIQUIATRIA` y `TRAUMATOLOGIA`. Cada uno tiene su `etiqueta()` en español. La lista es cerrada a propósito: la sugerencia tiene que caer en un valor que sirva para filtrar.
- **Columna.** `Usuario.especialidad`, con `@Enumerated(EnumType.STRING)` y nula por defecto. Como `persistence.xml` usa `hibernate.hbm2ddl.auto = update`, la columna se agrega sola al desplegar sobre una base existente; las filas viejas quedan en `null`.
- **Seeds.** `SeedDeUsuariosIniciales` crea, en una base vacía, al "Profesional de prueba" con `CLINICA_MEDICA` y a la "Cardióloga de prueba" (`cardiologa@mediconecta.com`) con `CARDIOLOGIA`, para que el filtro se vea en la demo. En una base ya cargada, `completarEspecialidadDelProfesionalDePrueba` le asigna `CLINICA_MEDICA` al profesional de prueba una sola vez, solo si sigue en `null`.
- **Listado.** `GET /api/usuarios/profesionales?especialidad=<valor>` (`UsuariosResource.listarProfesionales`) filtra con `UsuarioDAO.buscarPorRolYEspecialidad`. Sin el parámetro, la respuesta es la misma de antes. Un valor desconocido da `400` (`ServicioDeUsuarios.especialidadDe`). `ProfesionalDTO` incluye la `especialidad`.
- **Alta por el administrador.** `POST /api/usuarios` acepta `"especialidad"` en el cuerpo (`RegistroUsuarioDTO`). Es opcional, solo un `PROFESIONAL` puede tenerla y un valor fuera de la lista se rechaza con `400`. Hoy se usa por API: la pantalla de administración del SPA no tiene ese campo.

### 2.6 Configuración

| Nombre | Tipo | Por defecto | Cuándo se lee | Para qué |
|---|---|---|---|---|
| `ANTHROPIC_API_KEY` | Variable de entorno del proceso de WildFly | (ninguno) | En cada llamada | Sin ella, todo sale del respaldo. **Nunca** va en el repositorio ni en un archivo versionado (condición G5) |
| `mediconecta.ia.modelo` | Propiedad de sistema | `claude-opus-5-5` | En cada llamada | Modelo que se consulta |
| `mediconecta.ia.cb.umbral` | Propiedad de sistema | `3` | En cada llamada | Fallas seguidas que abren el circuito |
| `mediconecta.ia.cb.abiertoMs` | Propiedad de sistema | `30000` | En cada llamada | Cuánto queda abierto, en ms |
| `mediconecta.ia.limite` | Propiedad de sistema | `10` | Al desplegar | Consultas por paciente en cada ventana |
| `mediconecta.ia.ventanaMin` | Propiedad de sistema | `10` | Al desplegar | Duración de la ventana, en minutos |

El timeout de 5 s (`ProveedorDeIAClaude.TIMEOUT`) y los límites de 1000 y 300 caracteres son constantes del código, no propiedades. Las propiedades se cambian con `jboss-cli`, como las de los otros sistemas externos (ver la sección de IA del [`README`](../README.md)):

```bash
export ANTHROPIC_API_KEY=...   # en la consola que arranca WildFly
$WILDFLY_HOME/bin/jboss-cli.sh --connect "/system-property=mediconecta.ia.modelo:add(value=claude-opus-5-5)"
```

### 2.7 Dos decisiones que no se ven a simple vista

**a) `resteasy.preferJacksonOverJsonB = false` en `web.xml`.** El SDK de Claude trae Jackson y sus anotaciones en `WEB-INF/lib`. Al verlas, WildFly apaga JSON-B en **todo** el deployment (`WFLYRS0018`) y pasa la API entera a Jackson. En el primer despliegue real eso rompió cosas que no tenían nada que ver con la IA: la API dejó de rechazar tipos incorrectos (un `turnoId` decimal se leía como entero), un JSON roto dejó de responder Problem Details y cambió el orden de los campos. El parámetro de contexto mantiene JSON-B como proveedor de la API; el SDK sigue usando su Jackson solo internamente, sin pasar por JAX-RS. Lo importante para la defensa: **ningún test unitario lo detectó**, porque los tests no levantan WildFly. Apareció al desplegar, y lo cubren las comprobaciones del smoke test sobre `turnoId` con decimales y fuera de rango. Si alguien quita ese parámetro, el problema vuelve en silencio.

**b) Inyección por constructor en `ServicioDeIA` e `IAResource`.** SonarCloud marcaba confiabilidad D en el código nuevo y el quality gate de la CI (`sonar.qualitygate.wait=true`) no pasaba: `java:S8983` (campo mutable en un bean `@Stateless`, que comparten las instancias del pool) y `java:S6813` (inyección por campo). Por eso el proveedor y el limitador son campos `final` cargados por un constructor `@Inject`, e `IAResource` tiene además un constructor `protected` sin argumentos que solo usa el proxy de CDI. Un segundo constructor de `ServicioDeIA`, con visibilidad de paquete, deja que los tests pasen su propio limitador y su `SessionContext`. El cambio se verificó desplegando en un WildFly real, no solo con los tests (commit `5811b40`).

### 2.8 Cómo se prueba

Ninguna prueba automatizada llama a la API real: el modelo se reemplaza con dobles de Mockito, así que todo corre sin red ni clave, también en la CI.

| Prueba | Qué fija |
|---|---|
| `ServicioDeIATest` | Respuesta válida con `fuente: IA`; especialidad fuera de la lista, JSON malformado y explicación larga caen al respaldo; falla del proveedor, excepción inesperada y `LinkageError` también; un texto con inyección viaja tal cual y la respuesta sigue en la lista; los signos de alarma fuerzan `urgente`; vacío o nulo es `400`; más de 1000 es `400` y 1000 se acepta; el `429` no llama al proveedor; el límite es por usuario; la fachada es solo del `PACIENTE` y `NOT_SUPPORTED`; el límite por defecto es 10 |
| `GuardrailDeSalidaTest` | Acepta el contrato exacto y una explicación de exactamente 300 caracteres; rechaza todo lo demás (prueba parametrizada) y una respuesta nula |
| `ProveedorDeIAClaudeTest` | Sin clave no llama; devuelve el texto; un rechazo y una respuesta vacía son "no disponible"; con el circuito abierto ni siquiera llama; un rechazo no abre el circuito; un error del SDK se traduce; los síntomas van solo delimitados; el prompt de sistema ordena tratarlos como datos; los parámetros llevan modelo, sistema y esquema cerrado; el modelo sale de la propiedad |
| `ClasificadorPorPalabrasClaveTest` | La tabla de palabras a especialidad; una palabra dentro de otra no cuenta; los signos de alarma marcan urgente y su ausencia no; el dolor de pecho va a cardiología |
| `IAResourceTest` | Sin cuerpo es `400`; la respuesta trae los cuatro campos del contrato |
| `ServicioDeUsuariosEspecialidadTest` | Sin filtro, la misma lista de antes; con filtro, solo esa especialidad; un valor desconocido es `400` al listar y al registrar; el administrador registra un profesional con especialidad; es opcional y solo para profesionales |
| `SeedDeUsuariosInicialesTest` | Base vacía: dos profesionales de especialidades distintas; base cargada: solo completa la especialidad del profesional de prueba, sin pisar una ya asignada |
| `UsuariosResourceTest`, `ProfesionalDTOTest` | `/profesionales` sin filtro devuelve lo mismo en el mismo orden y pasa el filtro al servicio; una especialidad nula sale como `null` en el JSON |
| [`frontend/src/especialidad.test.tsx`](../frontend/src/especialidad.test.tsx) | Etiquetas, `textoProfesional`, el filtro y "Ver todos"; la llamada por `POST`; los mensajes de `400`, `429` y `5xx`; el panel con etiqueta, límite de 1000 y contador; el resultado, la alerta del 107, la nota de respaldo y que una explicación con HTML se muestra como texto |
| [`deploy/smoke-test.sh`](../deploy/smoke-test.sh), bloque SCRUM-144 | Contra el servidor desplegado, con o sin clave: especialidad desconocida en `/profesionales` es `400`; el paciente recibe una especialidad de la lista; síntomas en blanco es `400`; el profesional recibe `403`; sin token, `401` |

La tabla de casos completa y las comprobaciones manuales están en la subsección "Pruebas de la funcionalidad de IA (eje E)" de [`plan-de-pruebas.md`](plan-de-pruebas.md).

### 2.9 Cómo mostrarlo en la demo

1. **Sin clave (modo respaldo).** Arrancar WildFly sin `ANTHROPIC_API_KEY`. Iniciar sesión como `paciente@mediconecta.com` e ir a la reserva (`/disponibilidad`).
2. Escribir "tengo palpitaciones y me falta el aire" y pulsar "Sugerir especialidad". Se ve: "Te sugerimos: Cardiología", la alerta del 107 (por "falta el aire"), la nota de que la sugerencia es aproximada y el selector filtrado con la "Cardióloga de prueba".
3. Pulsar "Ver todos los profesionales" para mostrar que el filtro se puede quitar.
4. **Con clave.** Detener WildFly, exportar `ANTHROPIC_API_KEY` en la misma consola y volver a arrancarlo. Repetir el paso 2 con un texto que el respaldo no cubre bien, por ejemplo "se me hinchan los párpados y me lagrimean". Desaparece la nota de respaldo y la explicación es la redactada por el modelo.
5. **Cómo distinguir IA de RESPALDO.** En la pantalla: la nota "El asistente no está disponible ahora…" aparece solo con `RESPALDO`, y la explicación del respaldo siempre empieza con "Por las palabras de tu descripción". En la API: el campo `fuente`. En el log de WildFly: `fuente=IA` o `fuente=RESPALDO`.
6. Para el eje de seguridad, mostrar en el log que la línea `IA especialidad:` no incluye el texto escrito.

### 2.10 Problemas frecuentes

| Síntoma | Causa probable | Qué revisar |
|---|---|---|
| Siempre sale `RESPALDO` | Falta la clave, es inválida o el circuito quedó abierto | La línea `IA especialidad: fuente=RESPALDO ... error=...`. La variable tiene que estar en el entorno del **proceso** de WildFly, no solo en otra consola. Después de 3 fallas seguidas, el circuito queda abierto 30 s |
| `error=IANoDisponibleException` sin más detalle | El log guarda solo la clase, no la causa | Probar con `curl` y revisar la clave y el modelo configurado (`mediconecta.ia.modelo`) |
| `error=RespuestaInvalida` | El modelo respondió algo que no pasó el guardrail | Es esperable de forma ocasional; el paciente igual recibe una sugerencia |
| `429` | El paciente superó 10 consultas en 10 minutos | Esperar la ventana o, para la demo, subir `mediconecta.ia.limite` (se lee al desplegar: hay que redesplegar) |
| `403` | Quien llama no es paciente (`@RolesAllowed("PACIENTE")`) | Iniciar sesión con una cuenta de paciente |
| `401` | Sin token o token vencido | Volver a iniciar sesión |

### 2.11 Limitaciones conocidas

Salen de las consecuencias negativas del [ADR 0011](adr/0011-gateway-de-ia-para-sugerir-especialidad.md) y de los "Pendientes no bloqueantes" del PR #97. Conviene decirlas antes de que las pregunten.

- **El límite es solo por paciente.** Cualquiera puede registrarse como paciente: con muchas cuentas se puede gastar la API. Falta un tope global.
- **El límite chequea y después registra, en dos pasos** (`estaBloqueado` y luego `registrarFallo`): con pedidos concurrentes del mismo paciente se puede pasar un poco.
- **El límite vive en la memoria de un nodo**, como el del login. Con dos instancias, cada una cuenta por su lado.
- **El log del respaldo oculta la causa.** Registra la clase de la excepción, no si fue un 401, un timeout o el circuito abierto.
- **Solo `AnthropicException` se traduce a "no disponible".** Otra `RuntimeException` del proveedor igual cae al respaldo, pero no cuenta para el circuit breaker.
- **El respaldo es básico.** Unas pocas palabras por especialidad, sin sinónimos ni errores de tipeo.
- **El WAR pesa unos 53 MB** por las dependencias del SDK (OkHttp, Kotlin, Jackson).
- **Costo y tercero.** Cada sugerencia del modelo consume tokens y el texto sale del sistema hacia Anthropic; por eso no se manda nada que identifique al paciente.
- **Detalles menores.** Al registrar un profesional sin ser administrador, una especialidad inválida da `400` antes que el `403`. En el SPA, si la sugerencia llega antes que la lista de profesionales, el profesional preseleccionado no se deselecciona.
- **No es un diagnóstico.** La interfaz y la explicación lo aclaran, y ante signos de alarma indican el 107.

---

## 3. ADR nuevos (0007 a 0011)

Los ADR 0007 a 0010 registran patrones que ya estaban en el código desde septiembre y noviembre; se redactaron el 29/11. El 0011 documenta la decisión nueva. El índice completo está en [`adr/README.md`](adr/README.md).

- **[ADR 0007: un DAO por agregado](adr/0007-dao-para-el-acceso-a-datos.md).** Diez DAO `@Stateless`, uno por agregado y en el subpaquete `datos` de su componente, son los únicos que inyectan el `EntityManager`. La razón que importa: los métodos con semántica transaccional propia (el lock pesimista de `TurnoDAO.buscarParaActualizar`, los `REQUIRES_NEW` de pagos, reclamos y notificaciones) tienen que vivir en otro bean, porque el atributo de transacción solo actúa cuando la llamada cruza un proxy.
- **[ADR 0008: una fachada por componente](adr/0008-fachada-por-componente.md).** Cada componente publica una sola interfaz `@Local` (`ServicioDe<Componente>Local`), y ahí se declaran roles y transacciones. La razón: el contenedor intercepta la invocación al EJB, así que la regla de seguridad se aplica igual para cualquier consumidor (REST, MDB, observadores u otro componente), y ningún componente toca los DAO de otro.
- **[ADR 0009: factory para las entradas clínicas](adr/0009-factory-para-las-entradas-clinicas.md).** `EntradaClinicaFactory.crear` decide qué subclase de `EntradaClinica` instanciar según el `tipo` y valida sus campos. La razón: es el único lugar que hace `new` de `Antecedente`, `Diagnostico` o `Receta`, y su `switch` sin `default` obliga a cubrir cualquier tipo nuevo en compilación.
- **[ADR 0010: circuit breaker propio](adr/0010-circuit-breaker-propio-para-los-sistemas-externos.md).** Cada adaptador externo envuelve sus llamadas en un `CircuitBreaker` de `comun.resiliencia` (3 fallas, 10 s abierto por defecto). La razón: con el circuito abierto falla al instante con **la misma** excepción "no disponible" de siempre, así que los mappers y los contratos HTTP no cambian. El gateway de IA lo reutiliza con 30 s.
- **[ADR 0011: gateway de IA](adr/0011-gateway-de-ia-para-sugerir-especialidad.md).** Todo lo explicado en la sección 2. La razón: un modelo de lenguaje es un sistema externo más (puede no contestar, tardar, negarse o ser manipulado), así que se lo trata como a los otros: detrás de un Adapter, con timeout, breaker, validación de la salida y un respaldo que hace que el endpoint responda siempre.

---

## 4. Documentos nuevos de QA y defensa

### [`ensayo-condiciones-g1-g9.md`](ensayo-condiciones-g1-g9.md)

Es el ensayo, pedido para el 3.er checkpoint (30/11), de las condiciones eliminatorias de la entrega final: si una sola de G1 a G9 no se cumple, la entrega queda desaprobada. Para cada condición dice qué pide la cátedra, el estado actual con su evidencia (un comando o un archivo; nada figura como CUMPLE sin respaldo), la brecha y el responsable. Cierra con "Qué falta y quién" y con el guion para repetir el ensayo el 07/12.

**Cómo usarlo:** antes de la entrega final, recorrer la sección "Qué falta y quién", cerrar cada brecha y volver a correr los comandos de evidencia. La funcionalidad de IA toca directamente G5: la clave de Anthropic nunca entra al repositorio.

### [`banco-de-preguntas-defensa.md`](banco-de-preguntas-defensa.md)

Es el material para ensayar la defensa individual (SCRUM-115), donde cualquier integrante puede tener que responder sobre cualquier parte. Las preguntas están agrupadas por eje de la rúbrica (A a E), más integración entre componentes, patrones y ADR, y preguntas trampa. Cada una trae los puntos que una buena respuesta tiene que cubrir y la evidencia que hay que poder mostrar en pantalla.

**Cómo usarlo:** seguir "Cómo correr el ensayo": cinco rondas cruzadas en las que cada integrante pregunta y responde sobre un área que **no** hizo, con 2 minutos para responder y 1 para mostrar la evidencia, y la ronda 5 con preguntas trampa. Toda respuesta termina señalando un archivo, un test o un comando. El título del eje E todavía dice "pendiente de merge del PR #97": el PR ya está en `main`, así que esas respuestas hoy se pueden presentar como hechos.

---

## 5. Dónde mirar en el código

| Pieza | Archivos |
|---|---|
| Endpoint REST | `src/main/java/.../ia/presentacion/IAResource.java`, `SintomasRequest.java`, `SugerenciaDTO.java` |
| Fachada y gateway | `.../ia/negocio/ServicioDeIALocal.java`, `ServicioDeIA.java` |
| Port y Adapter de Claude | `.../ia/negocio/ProveedorDeIA.java`, `ProveedorDeIAClaude.java`, `IANoDisponibleException.java` |
| Guardrail de salida | `.../ia/negocio/GuardrailDeSalida.java` |
| Respaldo y signos de alarma | `.../ia/negocio/ClasificadorPorPalabrasClave.java` |
| Resultado del gateway | `.../ia/negocio/SugerenciaDeEspecialidad.java` (record con el enum `Fuente`) |
| Circuit breaker | `.../comun/resiliencia/CircuitBreaker.java` |
| Límite por paciente | `.../usuarios/negocio/LimitadorDeIntentos.java` |
| Especialidad del profesional | `.../usuarios/datos/Especialidad.java`, `Usuario.java`, `UsuarioDAO.java`; `.../usuarios/negocio/ServicioDeUsuarios.java`, `SeedDeUsuariosIniciales.java`; `.../usuarios/presentacion/UsuariosResource.java` |
| JSON-B frente al Jackson del SDK | `src/main/webapp/WEB-INF/web.xml` (`resteasy.preferJacksonOverJsonB`) |
| Dependencia del SDK | `pom.xml` (`com.anthropic:anthropic-java`) |
| SPA | `frontend/src/especialidad.ts`, `frontend/src/pages/PanelEspecialidad.tsx`, `frontend/src/pages/DisponibilidadPage.tsx`, estilos `.ia-*` en `frontend/src/styles.css` |
| Pruebas | `src/test/java/.../ia/**`, `.../usuarios/negocio/ServicioDeUsuariosEspecialidadTest.java`, `frontend/src/especialidad.test.tsx`, `deploy/smoke-test.sh` |

`...` es `ar/edu/uade/da2/mediconecta`.
