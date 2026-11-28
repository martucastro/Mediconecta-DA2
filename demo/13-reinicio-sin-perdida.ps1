# PASO 6b de la demo (SCRUM-136) - Si se reinicia el servidor, no se pierden mensajes.
# Corta la entrega de los dos consumidores del topico TurnoConfirmado, confirma un turno, reinicia WildFly
# (reload: se apaga y se vuelve a levantar el broker) y muestra que despues aparecen la notificacion y el reclamo.
# Necesita que el paciente no tenga un hold vigente (un hold por paciente): confirma o cancela el que tenga.
# Tarda ~1 min. Deja abierta la terminal de WildFly: el log muestra el apagado y el arranque.
# (Solo ASCII a proposito: PowerShell 5.1 lee mal los acentos de un .ps1 sin BOM.)
. "$PSScriptRoot\_lib.ps1"

Titulo 'Reinicio sin perder mensajes (suscripciones durables)'

if (-not (WildFlyCorriendo)) { Mal 'WildFly no esta corriendo.'; exit 1 }

$MDB = '/deployment=mediconecta.war/subsystem=ejb3/message-driven-bean'

# 1. Franja libre para este paso, en una fecha lejana al azar para no chocar con otras.
$fecha = (Get-Date).Date.AddDays(400 + (Get-Random -Maximum 300)).ToString('yyyy-MM-dd') + 'T10:00:00'
$franja = Llamar 'POST' '/turnos/disponibilidad' 'profesional' @{ fechaHora = $fecha }
if ($franja.Codigo -ne 200 -and $franja.Codigo -ne 201) { Mal "No se pudo abrir la franja ($($franja.Codigo)): $(MensajeDe $franja)"; exit 1 }
$id = $franja.Datos.id
$r = Llamar 'POST' '/turnos' 'paciente' @{ turnoId = $id }
if ($r.Codigo -ne 200 -and $r.Codigo -ne 201) { Mal "No se pudo reservar ($($r.Codigo)): $(MensajeDe $r). Si el paciente tiene otro hold, confirmalo o cancelalo."; exit 1 }
Dato "Turno #$id reservado ($fecha)."

# 2. Se corta la entrega: los mensajes publicados desde ahora quedan en el broker, sin consumir.
Write-Host ''
Write-Host '  1) Se corta la entrega a los dos consumidores (como si estuvieran caidos)' -ForegroundColor Yellow
$null = EjecutarCli "$MDB=NotificacionMDB:stop-delivery`n$MDB=TurnoConfirmadoFacturacionMDB:stop-delivery"
$c = Llamar 'PUT' "/turnos/$id/confirmar" 'paciente' @{ tokenMedioDePago = 'tok_visa_demo' }
if ($c.Codigo -ne 200) { Mal "No se pudo confirmar ($($c.Codigo)): $(MensajeDe $c)"; $null = EjecutarCli "$MDB=NotificacionMDB:start-delivery`n$MDB=TurnoConfirmadoFacturacionMDB:start-delivery"; exit 1 }
Bien "Turno #$id CONFIRMADO. El evento TurnoConfirmado ya esta publicado."
Start-Sleep -Seconds 3
$n = @((Llamar 'GET' '/notificaciones/mias' 'paciente').Datos) | Where-Object { $_.turnoId -eq $id }
$rc = @((Llamar 'GET' '/reclamos' 'admin').Datos) | Where-Object { $_.turnoId -eq $id }
if (-not $n -and -not $rc) { Bien 'Todavia no hay notificacion ni reclamo: nadie consumio el mensaje.' } else { Aviso 'Ya hay notificacion o reclamo: el mensaje se consumio antes del reinicio.' }

# 3. Reinicio del servidor.
Write-Host ''
Write-Host '  2) Se reinicia WildFly (el broker se apaga con el mensaje pendiente)' -ForegroundColor Yellow
$null = EjecutarCli ':reload'
Start-Sleep -Seconds 5
if (-not (EsperarApp 180)) { Mal 'La aplicacion no volvio en 3 minutos. Revisa el log.'; exit 1 }
Bien 'WildFly volvio.'

# 4. Despues del reinicio los consumidores se reconectan a sus suscripciones durables y reciben lo pendiente.
Write-Host ''
Write-Host '  3) Despues del reinicio' -ForegroundColor Yellow
$n = $null; $rc = $null
for ($i = 0; $i -lt 30 -and (-not $n -or -not $rc); $i++) {
    if (-not $n)  { $n  = @((Llamar 'GET' '/notificaciones/mias' 'paciente').Datos) | Where-Object { $_.turnoId -eq $id } | Select-Object -First 1 }
    if (-not $rc) { $rc = @((Llamar 'GET' '/reclamos' 'admin').Datos) | Where-Object { $_.turnoId -eq $id } | Select-Object -First 1 }
    if (-not $n -or -not $rc) { Start-Sleep -Seconds 2 }
}
if ($n)  { Bien "Notificacion: $($n.mensaje)" } else { Mal 'No aparecio la notificacion.' }
if ($rc) { Bien "Reclamo: estado $($rc.estado), numeroPresentacion $($rc.numeroPresentacion)" } else { Mal 'No aparecio el reclamo.' }
$cuantas = @(@((Llamar 'GET' '/notificaciones/mias' 'paciente').Datos) | Where-Object { $_.turnoId -eq $id }).Count
if ($cuantas -eq 1) { Bien 'Una sola notificacion para el turno (UNIQUE en notificaciones.turnoid).' } else { Mal "Hay $cuantas notificaciones para el turno." }

Write-Host ''
Write-Host '  Que decir: el mensaje se publico con los consumidores caidos y el servidor se reinicio; como las' -ForegroundColor Gray
Write-Host '  suscripciones son durables, Artemis lo guardo en su journal y lo entrego al volver.' -ForegroundColor Gray
