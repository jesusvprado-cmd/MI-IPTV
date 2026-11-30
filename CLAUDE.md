# MI-IPTV (Pepino IPTV): guía para Claude

Reproductor IPTV para Android TV (Mi Box), tablet y móvil. Kotlin + Jetpack Compose + Media3/ExoPlayer. No trae canales: usa la lista del usuario (Xtream Codes o M3U). Todo va en español: textos, comentarios y mensajes de commit.

## Publicar = push a `main`
- Un push a `main` publica la versión: CI compila, firma y crea la Release `vN`. Las teles y móviles de casa se actualizan solos desde la app (`data/Updater.kt`). No fusiones en `main` una rama que no haya pasado CI.
- Un push a cualquier otra rama solo compila y pasa las pruebas, sin publicar nada. Así se comprueban los cambios.
- El número de versión lo pone CI con el número de ejecución (`-PbuildNumber`). No hay que subirlo a mano.

## Comprobar cambios
- En la sesión en la nube no hay Android SDK: no lances `./gradlew` aquí ni intentes instalar el SDK. Sube los cambios a la rama de trabajo y consulta CI:
  - Estado: `gh api 'repos/jesusvprado-cmd/MI-IPTV/actions/runs?branch=<rama>&per_page=1' --jq '.workflow_runs[0] | {id, status, conclusion}'`
  - Errores: `gh api repos/jesusvprado-cmd/MI-IPTV/actions/runs/<id>/jobs --jq '.jobs[0].id'`, y luego `gh api repos/jesusvprado-cmd/MI-IPTV/check-runs/<job_id>/annotations --jq '.[].message'` (o `…/actions/jobs/<job_id>/logs` para el log completo).
- CI pasa `LogoGoldenTest`, `SecureTest` y `ParsingTest` (en `app/src/test`). `ScreensTest`, que saca capturas de móvil, tablet y tele, solo corre desde el workflow manual «Capturas».
- `LogoGoldenTest` falla si cambia el nombre o el logo que se muestra de algún canal. Si el cambio es a propósito (`ChannelNames.kt`, `Logos.kt`), actualiza `app/src/test/resources/logos_golden.tsv` con el informe `app/build/logo-report.tsv`, que está en el artifact `informe-logos` del run.

## Mapa del código (`app/src/main/java/com/suso/miiptv/`)
- `data/`
  - `Repo.kt`: punto único de acceso a los datos; se usa siempre desde el hilo principal.
  - `Prefs.kt`: ajustes y listas guardadas.
  - `Models.kt`: modelos de datos.
  - Fuentes de listas y guía: `XtreamSource.kt`, `M3uSource.kt`, `XmlTvGuide.kt` (EPG).
  - `Http.kt`: el único `OkHttpClient`, con el modo «Solo con VPN» y el User-Agent. Todo el tráfico debe pasar por él.
  - `Secure.kt`: cifrado del PIN y de las copias de seguridad.
  - `Sync.kt`: envía los ajustes a otros aparatos por la wifi de casa.
  - `Logos.kt`: elige el logo de cada canal. Es grande; búscalo con grep.
  - `ChannelNames.kt`: limpia los nombres de los canales.
  - Otros: `Updater.kt` (actualizaciones), `WatchNext.kt` (fila de Android TV), `ReminderAlarms.kt` (avisos de la guía), `Maintenance.kt` (registro de errores).
- `player/`
  - `PlayerHolder.kt`: un único reproductor compartido por toda la app.
  - `PlayerCtl.kt`: la lógica del reproductor (~1.300 líneas; usa grep).
  - `PlayerScreen.kt`, `PlayerOverlays.kt`, `PlayerPanels.kt` (lista de canales, audio, subtítulos) y `PlayerTouch.kt` (gestos táctiles).
- `ui/`
  - Pantallas: `MainScreen` (menú superior), `HomeScreen`, `BrowseScreen` (directo, películas y series), `DetailScreens` (fichas), `GuideScreen` (EPG, ~950 líneas), `SearchScreen`, `SetupScreen`.
  - Ajustes: `SettingsScreen`, `SettingsSections`, `SettingsKit`, `CatOrderScreen`, `HiddenCatsScreen`, `SyncScreen`.
  - Estilo y navegación: `Theme.kt` (paleta «pepino»), `Focus.kt` (foco del mando), `Components.kt`.
- `vpn/`: `VpnManager.kt` (WireGuard solo para esta app) y `Warp.kt` (registro en Cloudflare WARP).

## Archivos que no hay que leer
`app/src/main/assets/iptv_logos.json` (1,3 MB), `iptv_channels.json` (0,8 MB) y `tvlogos.txt` (0,45 MB) son datos de logos. Los regenera `.github/scripts/logo_data.py` en cada compilación de CI. Si necesitas algo de ellos, búscalo con grep. Los logos hechos a mano están en `logos/` y se copian al APK.

## Cuidado
- Cada pantalla tiene que funcionar con el mando de la tele (cruceta y OK, con foco visible y recordado; ver `Focus.kt`) y también en táctil en móvil y tablet.
- La versión release pasa por R8 (minify). Si añades algo que use reflexión, añade sus reglas en `proguard-rules.pro`.
- `org.jellyfin.media3:media3-ffmpeg-decoder` va atado a la versión de Media3: al subir una, sube la otra.
- `app/pepino.p12` es la llave de firma (cifrada). Su contraseña es el secreto `SIGNING_PASSWORD` de GitHub. No la regeneres: si cambia, las actualizaciones no se instalan encima.
