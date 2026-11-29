# Diagrama de secuencia: login y autorizacion por rol

El login valida email y contrasena contra la tabla `usuarios` y devuelve los datos del usuario mas un JWT firmado (SCRUM-145, ADR 0005). Desde ahi el frontend manda ese token (`Authorization: Bearer <token>`) en cada pedido, y el contenedor decide el acceso en dos capas: el `security-constraint` de `web.xml` (por URL) y `@RolesAllowed` sobre los servicios (por metodo).

Ejemplos usados: `GET /api/notificaciones/mias` (solo PACIENTE segun `web.xml`) y `PUT /api/turnos/{id}/confirmar` (`web.xml` deja pasar a cualquier rol autenticado, pero `ServicioDeTurnos.confirmarTurno` exige PACIENTE).

```mermaid
sequenceDiagram
    autonumber
    participant FE as Frontend (SPA)
    participant AJ as AutenticacionJwt
    participant TJ as TokenJwt
    participant WX as web.xml (security-constraint)
    participant RS as Resource (JAX-RS)
    participant SV as Servicio (@RolesAllowed)
    participant MP as AccesoDenegadoMapper

    Note over FE,SV: 1. Login (/api/usuarios/login no esta protegido)
    FE->>AJ: POST /api/usuarios/login<br/>body: email y contrasena
    AJ->>WX: el recurso esta protegido?
    WX-->>AJ: no, se deja pasar (doNothing)
    AJ->>RS: UsuariosResource.login(LoginDTO)
    RS->>SV: ServicioDeUsuarios.autenticar(email, contrasena)
    SV->>SV: UsuarioDAO.buscarPorEmail<br/>PasswordUtil.verificar(contrasena, hash)
    alt credenciales validas
        SV-->>RS: Usuario
        RS->>TJ: TokenJwt.emitir(email, rol)
        TJ-->>RS: JWT (HS256; sub=email, groups=[rol], exp 60 min)
        RS-->>FE: 200 SesionDTO (usuario + token + expiraEn)
        FE->>FE: guardarSesion(sesion, token)<br/>en sessionStorage
    else usuario inexistente o contrasena incorrecta
        SV-->>RS: null
        RS-->>FE: 401 Email o contrasena incorrectos
    end

    Note over FE,SV: 2. Operacion protegida: GET /api/notificaciones/mias
    FE->>AJ: GET /api/notificaciones/mias<br/>Authorization: Bearer (token)<br/>X-Requested-With: XMLHttpRequest
    AJ->>TJ: TokenJwt.verificar(token)
    TJ->>TJ: firma HS256 (alg exacto), vencimiento (margen 0), sub/groups del payload
    alt token ausente, mal formado, con otro alg, con la firma alterada o vencido
        TJ-->>AJ: Optional vacio
        AJ-->>FE: 401 (sin WWW-Authenticate porque es pedido AJAX)
        Note right of AJ: Un curl o Postman sin X-Requested-With<br/>si recibe WWW-Authenticate: Bearer realm=MediConecta
        FE->>FE: cierra la sesion y vuelve al login
    else token valido
        TJ-->>AJ: email y rol (claims)
        AJ->>WX: notifyContainerAboutLogin(CallerPrincipal, {rol}), se evalua el constraint
        alt el rol no esta en el security-constraint (PROFESIONAL o ADMINISTRADOR)
            WX-->>FE: 403 del contenedor
        else el rol esta habilitado (PACIENTE)
            WX->>RS: NotificacionesResource.misNotificaciones()
            RS->>SV: ServicioDeUsuarios.obtenerPorEmail<br/>ServicioDeNotificaciones.listarMias
            SV-->>RS: lista de Notificacion
            RS-->>FE: 200 lista de NotificacionDTO
        end
    end

    Note over FE,MP: 3. El 403 lo produce @RolesAllowed: PUT /api/turnos/{id}/confirmar con un PROFESIONAL
    FE->>AJ: PUT /api/turnos/7/confirmar<br/>Authorization: Bearer (token)<br/>X-Requested-With: XMLHttpRequest
    AJ->>WX: token valido (rol PROFESIONAL), /api/turnos/* admite los tres roles
    WX->>RS: TurnosResource.confirmar(7)
    RS->>SV: ServicioDeTurnos.confirmarTurno(7)
    alt el rol no coincide con @RolesAllowed(PACIENTE)
        SV--xRS: EJBAccessException
        RS->>MP: toResponse(EJBAccessException)
        MP-->>FE: 403 {"error": "No tiene permisos para realizar esta operación."}
    else el rol es PACIENTE
        SV-->>RS: Turno confirmado
        RS-->>FE: 200 TurnoDTO
    end
```

## Como leerlo

- **Login (pasos 1 a 8):** `UsuariosResource.login` delega en `ServicioDeUsuarios.autenticar`, que busca por email y compara con `PasswordUtil.verificar` (PBKDF2). Si coincide, `TokenJwt.emitir` arma el JWT (HS256; `sub` el email, `groups` el rol, vencimiento de 60 minutos). Si algo no coincide, `autenticar` devuelve `null` y el Resource responde 401. No hay sesion en el servidor: el frontend guarda el token en `sessionStorage` y lo reenvia como `Authorization: Bearer`.
- **Encabezados del frontend:** `api()` en `frontend/src/api.ts` manda siempre `X-Requested-With: XMLHttpRequest` y, si hay sesion, `Authorization`. El primero le avisa a `AutenticacionJwt` que es un pedido del SPA.
- **401 y el popup del navegador:** `AutenticacionJwt` omite `WWW-Authenticate` cuando llega `X-Requested-With: XMLHttpRequest`. Asi el navegador no muestra su popup nativo y el fetch maneja el 401. Si el recurso no esta protegido y el token falta o es invalido, deja pasar el pedido (`doNothing`).
- **Quien valida:** `TokenJwt.verificar` recalcula la firma HS256 con la clave de `MEDICONECTA_JWT_SECRETO`, exige que el algoritmo del header sea exactamente HS256 (rechaza `alg=none` o cualquier otro) y chequea el vencimiento sin margen. No consulta la base: la firma y el vencimiento ya certifican la identidad, y `sub`/`groups` salen directo del payload. El rol es el grupo que despues usan `web.xml` y `@RolesAllowed`.
- **Primera capa, por URL:** `web.xml` define quien entra a cada URL. `/api/notificaciones/*` solo admite PACIENTE: otro rol autenticado recibe 403 del contenedor, sin llegar al Resource.
- **Segunda capa, por metodo:** cuando el `web.xml` deja pasar a un rol pero el servicio no (por ejemplo PROFESIONAL en `confirmarTurno`), `@RolesAllowed` lanza `EJBAccessException` y `AccesoDenegadoMapper` la traduce a 403 en vez de dejar que salga como 500.
