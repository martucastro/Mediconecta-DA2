# ADR 0005: JWT en vez de HTTP Basic para autenticar a la SPA

- **Estado:** Aceptada
- **Fecha:** 2026-11-28

> **En una línea:** `AutenticacionJwt` reemplaza a `AutenticacionBasica`: el login (`POST /usuarios/login`) devuelve un JWT firmado HS256 con Nimbus JOSE+JWT (`TokenJwt`), con vencimiento de 60 minutos, y cada pedido protegido lo manda como `Authorization: Bearer <token>` en vez de reenviar la contraseña codificada en base64.

## Contexto

- Con HTTP Basic, el frontend guardaba el header `Authorization: Basic base64(email:contraseña)` en `sessionStorage` y lo reenviaba en cada pedido: la contraseña viaja, sin cifrar, en cada llamada mientras dura la pestaña.
- Cada pedido protegido verificaba esa contraseña contra PBKDF2 de 120.000 iteraciones (`PasswordUtil`, vía `@DatabaseIdentityStoreDefinition` en `ConfiguracionDeSeguridad`). La medición de carga (`load-tests/README.md`, medición 1) encontró que ese costo de CPU, repetido en cada pedido, es el límite de escala de la plataforma: los hilos quedaban `RUNNABLE` dentro de `PBKDF2KeyImpl.deriveKey`, no esperando a la base.
- HTTP Basic no tiene vencimiento: la credencial vale hasta que se cierra la pestaña. No hay ninguna forma de acotar cuánto dura expuesta si se filtra.
- `AutenticacionBasica` ya resolvía un problema puntual (omitir `WWW-Authenticate` en los pedidos del SPA para no disparar el popup nativo del navegador, SCRUM-103); ese comportamiento tenía que mantenerse igual con el mecanismo nuevo.
- El resto de la autorización (`web.xml` por URL, `@RolesAllowed` por método) no depende de cómo se estableció la identidad, solo de que el contenedor la haya notificado con `notifyContainerAboutLogin`: cualquier mecanismo nuevo tenía que seguir usando ese mismo contrato para no tocar `web.xml` ni ningún `@RolesAllowed`.

## Decisión

1. **`TokenJwt`** (`usuarios.negocio`, `@Singleton @Startup`) emite y verifica el JWT con [Nimbus JOSE+JWT](https://connect2id.com/products/nimbus-jose-jwt) (`com.nimbusds:nimbus-jose-jwt`, dependencia nueva, empaquetada en el WAR).
   - Claims: `sub` el email, `groups` un array con el rol (una sola posición, como MicroProfile JWT), `iss` fijo en `"mediconecta"`, `iat` y `exp`.
   - Vencimiento: 60 minutos por defecto, configurable con la property `mediconecta.jwt.ttlSegundos`. Es corto para acotar cuánto dura un token filtrado, y alcanza de sobra para una sesión interactiva típica (el hold de un turno ya dura 5 minutos) sin forzar un relogin en medio de la demo.
   - Verificación: exige que el header declare exactamente `JWSAlgorithm.HS256` (cualquier otro valor, incluido `alg=none`, se rechaza antes de mirar la firma) y recalcula la firma con `MACVerifier`. El vencimiento se chequea sin margen de tolerancia.
   - Clave: `MEDICONECTA_JWT_SECRETO`, nunca en el código ni en ningún archivo versionado. Tiene que tener al menos 32 bytes (HS256, RFC 7518 §3.2); si falta o es corta, el `@PostConstruct` lanza y el despliegue falla, con un mensaje que no incluye el valor.
2. **`AutenticacionJwt`** (`usuarios.presentacion`) reemplaza a `AutenticacionBasica` como `HttpAuthenticationMechanism`. Lee `Authorization: Bearer <token>`; si `TokenJwt.verificar` da claims, notifica el login al contenedor directo con `new CallerPrincipal(email)` y `Set.of(rol)`, **sin `IdentityStoreHandler`**: la firma y el vencimiento ya certifican la identidad, no hace falta otra consulta a la base. El resto del comportamiento es el mismo que `AutenticacionBasica`: `doNothing()` en un recurso no protegido, `responseUnauthorized()` en uno protegido, y `WWW-Authenticate` solo para quien no manda `X-Requested-With: XMLHttpRequest` (ahora con `Bearer realm="MediConecta"` en vez de `Basic`).
3. **`ConfiguracionDeSeguridad`** (`@DatabaseIdentityStoreDefinition`) y **`HashDeContrasena`** (su adaptador `PasswordHash`) se borran: ningún mecanismo los necesita ya. `PasswordUtil` sigue existiendo y lo sigue usando `ServicioDeUsuarios.autenticar` directo, sin pasar por Jakarta Security.
4. **El login** (`UsuariosResource.login`) no cambia su validación (`ServicioDeUsuarios.autenticar`, con `LimitadorDeIntentos` igual que antes); solo agrega `TokenJwt.emitir` y devuelve un DTO nuevo, `SesionDTO` (los mismos campos de `UsuarioDTO` más `token` y `expiraEn`), en vez de agregarle el token a `UsuarioDTO` (que también representa a otros usuarios en `GET /usuarios/{id}`, donde nunca corresponde devolver un token ajeno).
5. **El frontend** guarda el token en `sessionStorage` (en vez del header Basic) y lo manda como `Authorization: Bearer`; un 401 en medio de la sesión sigue cerrándola y volviendo al login, igual que antes.

## Alternativas consideradas

### A. JWT hecho a mano (header, payload y firma HMAC con `javax.crypto.Mac`, sin librería)

Es el estilo que ya usa el proyecto para otro código de seguridad (`PasswordUtil`, `HashDeContrasena`, `ProblemDetails`). Se descartó para esta tarjeta porque:

- Construir el payload concatenando strings expone a inyección: un email con comillas o barras podría alterar la estructura del JSON si el escapado no es perfecto. Nimbus lo serializa con su propio `JWTClaimsSet.Builder`, que no tiene ese riesgo.
- Reimplementar la verificación (parseo, comparación de algoritmo, firma en tiempo constante) es codificar de nuevo algo que una librería madura ya resuelve, para un mecanismo que es parte de la superficie de seguridad de toda la API.

### B. MicroProfile JWT (`@LoginConfig`, `JsonWebToken` inyectable)

Es el estándar más cercano al vocabulario que pide la tarjeta (`groups`, `iss`). Se descartó porque el proyecto no usa MicroProfile en ningún otro lado (es Jakarta EE liso) y habría que confirmar y, si hace falta, habilitar el subsistema correspondiente en este WildFly 41, un cambio de infraestructura del servidor que no se puede garantizar sin acceso al entorno de despliegue real. Nimbus resuelve lo mismo (verificación HS256 estricta, claims con la forma de MicroProfile JWT) sin depender de ninguna configuración del servidor: compila contra la API y listo, empaquetado en el WAR.

### C. Sesión del lado del servidor (cookie + store de sesiones)

Se descartó porque contradice el diseño sin estado que ya tiene toda la API (ADR 0001: el estado del hold vive en la fila del turno, no en memoria, justamente para poder escalar a varias instancias sin pegajosidad). Una sesión de servidor necesitaría un store compartido entre instancias (igual que `LimitadorDeIntentos`, ya señalado como límite conocido) para no romper con un balanceador.

### D. Acortar la exposición de Basic sin cambiar el mecanismo (por ejemplo, revalidar la contraseña cada pocos minutos)

Se descartó porque no resuelve ninguno de los dos problemas de fondo: la contraseña seguiría viajando en cada pedido, y el costo de PBKDF2 por pedido seguiría siendo el límite de escala medido.

## Consecuencias

### Positivas

- **PBKDF2 se paga una sola vez, en el login.** El resto de los pedidos verifican una firma HMAC-SHA256, mucho más barata que 120.000 iteraciones de PBKDF2: el cuello de botella que midió `load-tests` (medición 1) deja de estar en cada pedido.
- **La credencial expuesta tiene vencimiento.** Un token filtrado vale como máximo 60 minutos, nunca más allá de que se cierre la pestaña (como Basic).
- **`web.xml` y `@RolesAllowed` no cambiaron.** Los dos siguen decidiendo con el grupo que notifica `notifyContainerAboutLogin`, sin saber cómo se estableció: todo lo que depende de ellos (SCRUM-102, SCRUM-127, SCRUM-132) sigue funcionando igual.
- **El formato de error no cambió.** Los 401 y 403 siguen siendo Problem Details (`ProblemDetails`, ADR implícito en SCRUM-137); solo cambió qué los dispara.

### Negativas

- **Sin invalidación de sesión del lado del servidor.** No hay lista de revocación ni refresh token: cerrar sesión en el frontend borra el token del navegador, pero el token sigue siendo válido en el servidor hasta que vence por su cuenta. El vencimiento corto (60 minutos) es el único límite a cuánto dura un token filtrado; si hiciera falta revocar antes, habría que agregar un store de tokens invalidados compartido entre instancias.
- **Una dependencia nueva que vetar.** `nimbus-jose-jwt` se suma al WAR (`WEB-INF/lib`), a diferencia del resto del código de seguridad del proyecto, que es propio. Se la prefirió sobre JWT a mano precisamente por el riesgo de criptografía propia (alternativa A).
- **El secreto es un punto de fallo operativo.** Si `MEDICONECTA_JWT_SECRETO` cambia (rotación, un despliegue con una variable distinta), todos los tokens emitidos antes quedan inválidos de inmediato: no hay un período de gracia con dos claves vigentes.
- **Las pruebas de carga tienen un techo de 60 minutos.** `load-tests/reserva-turnos.js` logea una sola vez en `setup()` y no reloguea: una corrida más larga que el vencimiento del token empieza a dar 401 a mitad de camino.

## Referencias en el código

- [`usuarios/negocio/TokenJwt.java`](../../src/main/java/ar/edu/uade/da2/mediconecta/usuarios/negocio/TokenJwt.java)
- [`usuarios/presentacion/AutenticacionJwt.java`](../../src/main/java/ar/edu/uade/da2/mediconecta/usuarios/presentacion/AutenticacionJwt.java)
- [`usuarios/presentacion/SesionDTO.java`](../../src/main/java/ar/edu/uade/da2/mediconecta/usuarios/presentacion/SesionDTO.java) y [`UsuariosResource.java`](../../src/main/java/ar/edu/uade/da2/mediconecta/usuarios/presentacion/UsuariosResource.java)
- [`TokenJwtTest.java`](../../src/test/java/ar/edu/uade/da2/mediconecta/usuarios/negocio/TokenJwtTest.java) y [`AutenticacionJwtTest.java`](../../src/test/java/ar/edu/uade/da2/mediconecta/usuarios/presentacion/AutenticacionJwtTest.java)
- `pom.xml` (dependencia `com.nimbusds:nimbus-jose-jwt`)
- [`deploy/smoke-test.sh`](../../deploy/smoke-test.sh), sección "JWT: tokens invalidos (SCRUM-145)"
- README, sección [Sesión](../../README.md#sesión) y la variable `MEDICONECTA_JWT_SECRETO` en la puesta en marcha
- `load-tests/README.md` y `load-tests/reserva-turnos.js`
- Documento final, [sección 7 (Seguridad) y 11 (Trabajo futuro)](../documento-final.md)
