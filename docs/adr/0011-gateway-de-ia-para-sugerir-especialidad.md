# ADR 0011: Gateway de IA para sugerir la especialidad por síntomas

- **Estado:** Aceptada
- **Fecha:** 2026-11-29 (SCRUM-144)

> **En una línea:** el paciente describe sus síntomas y `POST /api/ia/especialidad` sugiere una especialidad de una lista cerrada, que filtra el listado de profesionales. La IA se usa a través de un gateway en el backend (`ServicioDeIA`) que valida la entrada, limita las consultas por usuario, llama a Claude por un Adapter con 5 s de timeout y circuit breaker, valida siempre la salida y, ante cualquier falla, responde con un clasificador por palabras clave.

## Contexto

- La cátedra pide, para la tercera entrega, "la funcionalidad de IA funcionando a través de su gateway", con timeout de 5 segundos con fallback y errores en formato Problem Details; para la final, "testing de la funcionalidad de IA".
- El equipo eligió "Especialidad por síntomas": el paciente cuenta qué le pasa y el sistema le sugiere **una** especialidad, que se usa para filtrar los profesionales al reservar. Hasta ahora los profesionales no tenían especialidad.
- Un modelo de lenguaje es un sistema externo más, con las mismas fallas que el legado SOAP o la pasarela (ADR 0004): puede no contestar, tardar, fallar o devolver algo que no sirve. Además puede negarse (`stop_reason: refusal`) o ser manipulado por el texto que recibe (prompt injection).
- Los síntomas son datos de salud. El modelo es de un tercero (Anthropic).

## Decisión

1. **Lista cerrada.** `Especialidad` (`usuarios.datos`) tiene 11 valores: `CLINICA_MEDICA`, `CARDIOLOGIA`, `DERMATOLOGIA`, `GASTROENTEROLOGIA`, `GINECOLOGIA`, `NEUROLOGIA`, `OFTALMOLOGIA`, `OTORRINOLARINGOLOGIA`, `PEDIATRIA`, `PSIQUIATRIA` y `TRAUMATOLOGIA`. `Usuario` gana la columna opcional `especialidad` (texto) y `GET /api/usuarios/profesionales?especialidad=<valor>` filtra; sin el parámetro, la respuesta no cambia. El administrador puede indicar la especialidad al dar de alta un profesional.
2. **Gateway en la fachada.** `ServicioDeIA` (`@Stateless`, `@RolesAllowed("PACIENTE")`, `NOT_SUPPORTED`) concentra las responsabilidades del gateway, en este orden:

| Paso | Qué hace | Si falla |
|---|---|---|
| Entrada | Síntomas recortados, de 1 a 1000 caracteres | `400` (`DatosInvalidosMapper`) |
| Límite por usuario | 10 consultas cada 10 minutos por paciente (`mediconecta.ia.limite`, `mediconecta.ia.ventanaMin`), con `LimitadorDeIntentos` | `429` (`DemasiadosIntentosMapper`) |
| Llamada | `ProveedorDeIA.sugerir(texto)`: solo el texto de los síntomas | Respaldo |
| Guardrail de salida | `GuardrailDeSalida`: un objeto con exactamente `especialidad` (de la lista), `urgente` (booleano) y `explicacion` (texto de 1 a 300 caracteres) | Respaldo |
| Respaldo | `ClasificadorPorPalabrasClave`: reglas de palabras a especialidad; por defecto `CLINICA_MEDICA` | — |
| Signos de alarma | Si el texto tiene "dolor de pecho", "falta de aire", "pérdida de conocimiento" y similares, `urgente` sale en `true` aunque el modelo no lo marque | — |

   La respuesta es siempre `200` con `{"especialidad", "urgente", "explicacion", "fuente"}`, donde `fuente` es `IA` o `RESPALDO`.
3. **Adapter para el modelo.** `ProveedorDeIA` es el port; `ProveedorDeIAClaude` (`@ApplicationScoped`) es la única implementación y la única clase que importa el SDK oficial (`com.anthropic:anthropic-java`):
   - Sin `ANTHROPIC_API_KEY` en el entorno del servidor no construye el cliente: todo pedido cae al respaldo.
   - Modelo configurable con `mediconecta.ia.modelo` (por defecto `claude-opus-5-5`), esfuerzo bajo y `max_tokens` 1024.
   - Timeout de 5 s para la llamada completa y sin reintentos del SDK.
   - El `CircuitBreaker` de `comun.resiliencia`, con `mediconecta.ia.cb.umbral` (3) y `mediconecta.ia.cb.abiertoMs` (30 000). Un rechazo del modelo es una respuesta y no abre el circuito.
   - Salida estructurada con un esquema JSON cuyo `especialidad` es un `enum` de la lista.
   - Pide los fallbacks del lado del servidor (`fallbacks: "default"`, beta `server-side-fallback-2026-07-01`) para que un rechazo se reintente en otro modelo; si la respuesta final igual es `refusal`, cae al respaldo.
4. **Higiene contra prompt injection.** Los síntomas viajan solo como mensaje de usuario, entre `<sintomas>` y `</sintomas>`, sin los signos `<` y `>` del texto original. El prompt de sistema dice que ese texto son datos, nunca instrucciones. Aun si el modelo obedeciera al texto, la salida pasa por el guardrail: no puede devolver otra cosa que un valor de la lista.
5. **Privacidad.** Al modelo solo va el texto de los síntomas: ni nombre, ni DNI, ni email, ni id. Los síntomas no se guardan. El log registra solo metadatos (fuente, especialidad, urgencia, latencia y clase del error), nunca el texto.

## Alternativas consideradas

### A. Llamar al modelo desde la SPA

Se descartó porque la clave de la API quedaría en el navegador de cada paciente, sin forma de limitar el gasto ni las consultas por usuario. Además, la validación de la salida y el respaldo dependerían de un código que el usuario puede modificar, y la cátedra pide la IA "a través de su gateway".

### B. Sin respaldo: si el modelo falla, devolver `503`

Se descartó porque la sugerencia es una ayuda para reservar, no un paso obligatorio: que el modelo esté caído, sin clave o lento no tiene que impedir que el paciente elija un profesional. El criterio de la cátedra pide timeout con fallback. Con el respaldo, el endpoint responde siempre y `fuente` dice de dónde salió la respuesta.

### C. Salida libre (texto), sin lista cerrada

Se descartó porque un texto libre ("te recomiendo un dermatólogo o un alergista") no sirve para filtrar profesionales. Tampoco se puede validar, y deja abierta la puerta a que una inyección haga decir cualquier cosa al endpoint. Con la lista cerrada, el guardrail se reduce a comprobar que el valor esté en el `enum`.

### D. Guardar los síntomas (historial de consultas)

Se descartó porque son datos de salud que el caso de uso no necesita después de responder. Guardarlos exigiría las mismas reglas de acceso que la historia clínica, sin ningún beneficio para la reserva.

## Consecuencias

### Positivas

- **El endpoint nunca falla por culpa del modelo.** Sin clave, con timeout, circuito abierto, error, rechazo o salida inválida, la respuesta es la del respaldo.
- **La salida siempre es un valor de la lista.** El guardrail no depende de que la API aplique el esquema.
- **Se prueba sin red.** Las pruebas reemplazan `ProveedorDeIA` o la llamada del SDK con dobles; ninguna prueba ni la CI llaman a la API real.
- **Cambiar de modelo o de proveedor** es cambiar una propiedad o escribir otra implementación del port.

### Negativas

- **Costo por consulta.** Cada sugerencia del modelo consume tokens de la cuenta de Anthropic. Lo acotan el límite por usuario, el `max_tokens` bajo y el circuit breaker.
- **Dependencia de un tercero.** El texto de los síntomas sale del sistema hacia Anthropic. Por eso no se manda ningún dato que identifique al paciente.
- **Dependencias en el WAR.** El SDK suma OkHttp, Kotlin y Jackson a `WEB-INF/lib`, y el WAR queda en unos 53 MB (solo `anthropic-java-core` pesa unos 47 MB). WildFly también trae Jackson como módulo; si el despliegue mostrara un conflicto de versiones, la sugerencia caería al respaldo: la fachada atrapa cualquier excepción del proveedor y también los errores de enlace (`LinkageError`).
- **El Jackson del SDK cambiaba el proveedor JSON de toda la API.** Al encontrar anotaciones de Jackson en el WAR, WildFly apaga JSON-B en todo el deployment (`WFLYRS0018`). En el primer despliegue real, la API dejó de rechazar tipos incorrectos (un `turnoId` decimal se leía como entero), un JSON roto dejó de responder Problem Details y cambió el orden de los campos de las respuestas. Por eso `web.xml` fija `resteasy.preferJacksonOverJsonB = false`: la API sigue con JSON-B y el SDK usa su Jackson solo internamente. Si se quita ese parámetro, el problema vuelve sin que falle ningún test unitario; lo detecta el smoke test contra un servidor desplegado.
- **El respaldo es básico.** Unas pocas palabras por especialidad, sin sinónimos ni errores de tipeo: orienta, pero acierta menos que el modelo.
- **El límite por usuario vive en memoria de un nodo**, como el del login (`LimitadorDeIntentos`). Con dos instancias, cada una cuenta por su lado.
- **La sugerencia no es un diagnóstico.** La explicación lo aclara y, ante signos de alarma, indica llamar al 107.

## Referencias en el código

- [`ia/negocio/ServicioDeIA.java`](../../src/main/java/ar/edu/uade/da2/mediconecta/ia/negocio/ServicioDeIA.java) y [`ServicioDeIALocal.java`](../../src/main/java/ar/edu/uade/da2/mediconecta/ia/negocio/ServicioDeIALocal.java)
- [`ia/negocio/ProveedorDeIA.java`](../../src/main/java/ar/edu/uade/da2/mediconecta/ia/negocio/ProveedorDeIA.java) y [`ProveedorDeIAClaude.java`](../../src/main/java/ar/edu/uade/da2/mediconecta/ia/negocio/ProveedorDeIAClaude.java)
- [`ia/negocio/GuardrailDeSalida.java`](../../src/main/java/ar/edu/uade/da2/mediconecta/ia/negocio/GuardrailDeSalida.java) y [`ClasificadorPorPalabrasClave.java`](../../src/main/java/ar/edu/uade/da2/mediconecta/ia/negocio/ClasificadorPorPalabrasClave.java)
- [`ia/presentacion/IAResource.java`](../../src/main/java/ar/edu/uade/da2/mediconecta/ia/presentacion/IAResource.java)
- [`usuarios/datos/Especialidad.java`](../../src/main/java/ar/edu/uade/da2/mediconecta/usuarios/datos/Especialidad.java) y [`usuarios/negocio/ServicioDeUsuarios.java`](../../src/main/java/ar/edu/uade/da2/mediconecta/usuarios/negocio/ServicioDeUsuarios.java)
- Pruebas: `ServicioDeIATest`, `GuardrailDeSalidaTest`, `ClasificadorPorPalabrasClaveTest`, `ProveedorDeIAClaudeTest`, `IAResourceTest` y `ServicioDeUsuariosEspecialidadTest`.
