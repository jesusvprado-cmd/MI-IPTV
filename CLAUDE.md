# Pepino IPTV — notas para Claude

Reproductor IPTV propio de Suso (paquete `com.suso.miiptv`) para Android TV, móvil y tablet.
Kotlin + Jetpack Compose, reproductor Media3 (ExoPlayer) con decodificador ffmpeg.

## Cómo trabajar con Suso

- Responde siempre en **castellano**, corto y claro, sin jerga técnica innecesaria.
- Si dice «dime qué te parece», «no hagas nada» o «antes de hacerlo dime»: solo opina, no cambies nada.
  Si pregunta algo («¿no crees?», «¿qué te parece?»), quiere opinión y opciones, sin cambiar nada. Solo «hazlo» es una orden.
- Tras cada cambio subido, dile **qué versión instalar** (ver «Versiones») y qué ha cambiado, en pocas líneas.
- Es muy sensible a que los **logos de canales** cambien sin querer: no toques `logos/`, `Logos.kt` ni
  `LogoTone.kt` salvo que lo pida. Si un cambio puede afectarlos, avísale antes.
- En la tele se usa con mando: cuida siempre el foco (dónde cae el cursor) y que nada se quede inaccesible.
  En móvil y tablet, con el dedo. Muchas pantallas tienen comportamiento distinto con `Device.touch`.

## Versiones y compilación (no hace falta compilar en el ordenador)

- Repositorio: `jesusvprado-cmd/MI-IPTV` (público, para que funcione la actualización desde la app).
- Cada push a `main` lanza el workflow **«Compilar APK»** (`.github/workflows/build.yml`): pruebas, compila,
  firma y publica `MiIPTV.apk` en Releases. El número de ejecución N es la versión **1.N**, y los aparatos la
  instalan con el actualizador de la app.
- En otras ramas solo compila y prueba, sin publicar.
- Ver cómo va: `gh run list -L1 -w build.yml` y `gh run watch <id> --exit-status`.
- Si falla, los errores de compilación están en las anotaciones del check-run
  (`gh api repos/jesusvprado-cmd/MI-IPTV/check-runs/<job-id>/annotations`).
- Pruebas que corre el CI: `LogoGoldenTest`, `SecureTest`, `ParsingTest` (en `app/src/test`).
- Firma: llave `app/pepino.p12` (cifrada). Su contraseña es el secreto de GitHub `SIGNING_PASSWORD`.
  **Nunca** escribas la contraseña en el código, en commits ni en mensajes.
- Cierres: cada versión publica `mapping.txt` en su release, para traducir las trazas del registro de errores
  (la app está ofuscada con R8). Para versiones antiguas está el workflow «Mapa de errores» (`mapa.yml`).
- Errores frecuentes al compilar: falta un import, o una API experimental sin `@OptIn(...)`.

## Aparatos de Suso

- **Mi Box 4 y Mi Box 3** (Android 9) en la tele: salida a 1080p 50 Hz. Prefiere el ajuste automático de
  frecuencia **apagado** (lo activa a mano si hace falta). Poca potencia: cuidado con animaciones pesadas.
- **Samsung Galaxy S23** (móvil) y **Redmi Pad SE** (tablet, Android 16).
- Su hermano usa un **Chromecast con Google TV**.
- Su lista es Xtream Codes por https. Tiene varias listas guardadas («Mis listas»).
- Ningún aparato está rooteado.

## Probar en los aparatos (adb por la wifi)

Si Suso lo pide, se puede instalar y probar cada versión directamente:

- adb en Windows: `winget install Google.PlatformTools`.
- **Mi Box:** opciones de desarrollador › depuración USB activada; conectar con `adb connect <IP>:5555`
  (la IP está en Ajustes › Red de la Mi Box).
- **Móvil/tablet:** depuración inalámbrica; la primera vez `adb pair <IP>:<puerto>` con el código que enseña.
- Instalar la última versión publicada:
  `gh release download -R jesusvprado-cmd/MI-IPTV -p MiIPTV.apk --clobber` y `adb install -r MiIPTV.apk`.
- Abrir la app: `adb shell monkey -p com.suso.miiptv 1`.
- Mando: `adb shell input keyevent DPAD_UP|DPAD_DOWN|DPAD_LEFT|DPAD_RIGHT|DPAD_CENTER|BACK`.
- Captura: `adb exec-out screencap -p > captura.png` (y mírala).
- Cierres: `adb logcat -d -b crash` o el registro de la app (Ajustes › Registro de errores).
- No desinstales la app ni borres sus datos sin preguntar: perdería la lista, favoritos y ajustes.

## Mapa del código (`app/src/main/java/com/suso/miiptv/`)

- `data/`
  - `Repo.kt`: centro de datos (listas, categorías con orden propio, caché, guía).
  - `Prefs.kt`: todos los ajustes; perfiles, favoritos, «Continuar viendo», listas guardadas.
  - `XtreamSource.kt`, `M3uSource.kt`: lectura de listas. `Http.kt`: red, caché en disco, mensajes de error.
  - `XmlTvGuide.kt`: guía XMLTV. `Secure.kt`: cifrado con la llave del aparato y de las copias.
  - `Maintenance.kt`: registro de errores y copia de seguridad. `Sync.kt`: enviar ajustes por la wifi.
  - `ReminderAlarms.kt`: avisos de la guía con la app cerrada. `Updater.kt`: actualizaciones desde GitHub.
  - `Logos.kt`, `ChannelNames.kt`: logos de canales (delicado).
- `ui/`: pantallas en Compose.
  - `App.kt`, `MainScreen.kt`, `State.kt`: navegación.
  - `HomeScreen.kt` (Inicio), `BrowseScreen.kt` (canales/pelis/series), `GuideScreen.kt` (guía),
    `DetailScreens.kt` (fichas), `SearchScreen.kt`.
  - `Settings*.kt` (ajustes), `CatOrderScreen.kt`, `HiddenCatsScreen.kt`, `SyncScreen.kt`.
  - `ItemMenu.kt`: menú al mantener pulsado (categorías, «Continuar viendo»); en carátulas, solo favorito.
  - `Components.kt`, `Theme.kt` (colores `C.*`, tamaños `Sz.*`), `Focus.kt` (foco con mando), `CatLabel.kt`.
- `player/`: reproductor (`PlayerActivity`, `PlayerCtl`, `PlayerHolder`, pantallas y paneles).
- `vpn/`: VPN propia de la app (WARP y WireGuard).

## Decisiones ya tomadas (no deshacer sin preguntar)

- Pulsación larga en una carátula o canal: solo añade/quita de favoritos (sin menú).
- Carátula con el cursor (como en Pepino+): sin marco, crece bastante (`POSTER_FOCUS_SCALE`) y título en verde.
- Menú de arriba: solo el logo, sin el nombre «Pepino IPTV».
- Rueda de Ajustes (menú de arriba) de líneas finas (`SettingsGear`); con la VPN conectada, el círculo del centro es
  un punto verde vivo.
- Películas y Series con mando: cuadrícula a todo el ancho con el título «‹ Categoría» arriba (sin el número de títulos); la
  lista de categorías va por encima y solo se ve con el cursor en ella (◀ desde la primera columna, que se
  maneja a mano en `BrowseScreen` porque la lista no está a la izquierda). TV y táctil siguen con la columna fija.
  Se prefirió cuadrícula a carrusel (categorías de cientos de títulos).
  Canales: solo aumento de tamaño, sin marco ni letra verde.
  Sección TV y Guía con mando: menú de categorías de 240 dp (antes 280; la Guía igual que TV) y 20 dp entre canales (antes 12), para que el del
  cursor no toque a sus vecinos al crecer; siguen 6 por fila del mismo tamaño.
- Guía: sin línea verde de «ahora» ni marca bajo las horas (tapaban texto). La hora actual la marca el sombreado: lo
  emitido (también la parte ya emitida del programa en curso) en gris oscuro y lo que falta más claro (`nowX`).
- Guía sin línea de ayuda («OK sobre lo que se emite ahora…», ni la del móvil «Toca un programa…»).
- Guía con mando: ◀ corto retrocede una hora; ◀ mantenido vuelve al grupo abierto del menú.
  Guía táctil: toda la parrilla se desliza a la vez con inercia; tocar el logo abre la programación en lista.
- Menús con el aspecto de Pepino+: la opción resaltada (menú de arriba, menú de Ajustes, categorías) lleva un
  recuadro redondeado tenue detrás (`C.focusFill`) y texto en verde, sin raya verde a la izquierda; sin línea
  bajo el menú de arriba. Igual en temporadas, episodios, botones en columna, menú de mantener pulsado y pistas
  del reproductor (`Modifier.focusVeil`; `FocusBar` ya solo deja el margen).
- Botones en fila (`TvButton`: Reproducir, corazón, Tráiler… y los de las ventanas): el del cursor va sobre un globo
  redondeado tenue y transparente (`C.focusFill`) con texto verde; los demás en gris sin fondo. El corazón, casi redondo.
- Episodios vistos: solo el tic verde, sin la palabra «visto».
- Carátulas sin el año al final del título («(2026)» fuera, `displayTitle`); el año va solo en la ficha.
- Categorías: sin «Series» delante en Series, ni «Cine»/«Saga» en Películas; mayúsculas convertidas a
  mayúscula inicial respetando siglas.
- Ordenar categorías en el móvil: tocar una y después tocar el sitio donde va.
- Inicio: en la cabecera, el título primero y debajo «Serie/Película · año · género · ★ nota»; botón «▶ Ver» o
  «▶ Continuar» (si ya se empezó). El título de la fila con el cursor va en verde, y en la fila de canales de Inicio
  el nombre del canal con el cursor también (en la sección TV, no).
- ▶ en la última carátula de una fila de Inicio o de una cuadrícula no hace nada (no sale a Ajustes).
- Guía: casillas en grises neutros (en emisión, algo más claras); la del cursor, recuadro más claro con texto verde, como en los menús. Nada de fondos verdes. Columna de canales solo con el logo (el nombre completo sale arriba, junto al horario); sin logo, el nombre dentro del recuadro.
- Fichas: título primero; debajo «año · duración · género · ★ nota», todo en gris (la nota al final y sin verde); en un relacionado, sin la línea «Vista
  previa · OK para abrir» (quitada a petición de Suso: OK abre sin que haga falta decirlo). Sinopsis de 2 líneas en películas y
  series (`PLOT_LINES`, con su hueco reservado aunque sea corta o no haya: los botones siempre a la misma altura, 32 dp
  debajo), sin dirección ni reparto: todo eso en el botón «Sinopsis» (antes «Leer más»). En la tele, imagen
  de fondo a pantalla completa (encuadrada arriba, oscurecida a la izquierda y abajo) y logo de TMDB en vez del título
  (si no hay, el título en texto), también al pasar por un relacionado, siempre en un hueco de la misma altura
  (`TITLE_BOX_H`) para que los botones no salten. Fichas ya pedidas en memoria 10 min (`Repo.peekDetail`) y logos ya
  buscados (`Tmdb.cached`): al abrir un relacionado sale todo a la vez, sin título en texto antes del logo, y carátulas relacionadas de 105 dp, 24 dp entre ellas y 24 dp encima
  para que al crecer no toquen «Títulos relacionados». Notas siempre con un decimal y coma («8,3», `ratingText`), también en Inicio (en gris, al final).
- Películas y Series con mando: ▼ desde el menú va a las carátulas; la lista de categorías solo con ◀.
- Carátulas como en Pepino+: solo crece la imagen con el cursor (el título de debajo baja lo que crece, sin
  agrandarse); debajo, solo el título (verde con el cursor), sin año (pantallas más limpias, a petición de Suso);
  única excepción, el episodio («T1 E4») en «Seguir viendo». Nada encima de la imagen: ni nota,
  ni calidad, ni «N», ni ✓ de vista, ni corazón de favoritos.
- «Continuar viendo»: abajo dentro de la carátula, sobre un degradado oscuro, solo «T2 E9» en series (nada en
  películas: ni año ni género ni nombre del episodio; «Siguiente · T2 E10» si toca el siguiente) y una barra de 2 dp verde
  sobre blanco tenue, con margen a los lados (como en Pepino+).
- Menús (arriba, Ajustes, categorías, rueda): texto en verde = la sección en la que estás; recuadro tenue (globo) =
  dónde está el cursor. Nunca negrita al pasar el cursor (en ningún menú, lista ni carátula).
  Un solo verde para todo eso: el suave (`C.gold`). El verde intenso solo para estados (VPN activa, interruptores).
- Películas y Series: al volver desde otra pestaña la cuadrícula empieza arriba (desde una ficha, se conserva).
- Ficha de película en el móvil/tablet en vertical (`CompactDetail`): imagen arriba con el logo sobre su parte de abajo,
  nota, 3 líneas de sinopsis, botones y justo debajo los relacionados; cabe sin deslizar en el S23 (imagen al 38 %).
  Botones en el teléfono: «Reproducir» con texto sobre globo tenue (`pill`) y el resto solo iconos de líneas
  (sinopsis, ♥, tráiler; `DetailIcons`). En la tele, como siempre.
  Con el dedo, tocar un relacionado abre su ficha (no lo reproduce).
  Teléfono en horizontal: imagen a la derecha (66 % del ancho, todo el alto, fundida a la izquierda) y texto/botones
  al 72 % de tamaño (`PhoneLandscapeScale`, baja la densidad); antes la imagen se ampliaba y el texto llenaba el alto.
- Sin `tmdb_id` del proveedor (casi todas las series): se busca en TMDB por el nombre y el año (`Tmdb.findId`, `tmdbs_`),
  para tener logo, edad y fondo. En series, el año del nombre («(2011)») pasa a la línea de datos.
  Mientras se busca el logo la primera vez, el hueco del título espera vacío (hasta 1,5 s; `logoPending`) en vez de
  enseñar el título en texto y cambiarlo; si ya se sabe que no hay logo, el texto sale al momento.
- Ficha de series: cabecera fija al 51 % del alto (antes 46 %; 54 % dejaba demasiado hueco), para que quepan las 2 líneas de sinopsis con el logo.
- Edad recomendada: solo la española de TMDB (`Tmdb.age`: release_dates / content_ratings, «ES»), como «+16» o «TP»,
  sin recuadro, en gris, antes de la nota: «2026 · 1:16h · Terror · +16 · ★ 6,2» (ficha y portada de Inicio). Sin
  española no se pone nada. Se guarda en el aparato (`tmdba_`), reintento a la semana si no hay.
- Fichas sin imagen de fondo del proveedor (muchos «Últimos añadidos»): el fondo de TMDB (`Tmdb.backdrop`, `tmdbb_`); si
  tampoco hay, la carátula vertical entera a la derecha y fundida (`HeroImage(poster = true)`), nunca ampliada a toda
  la pantalla. Mientras se espera a TMDB (solo la primera vez), sin imagen (no la carátula que luego cambiaba), y con el
  cursor parado medio segundo en una carátula ya se prepara su ficha (`DetailPrefetch`: datos, logo, edad y fondo).
- Títulos relacionados: OK sobre uno lo reproduce directamente (`Actions.playRelated`: película donde se dejó; serie,
  último episodio empezado o el primero). ▲ abre su ficha, con el cursor en Reproducir (`Actions.openRelated`). Desde la
  ficha original se apila (Atrás vuelve a ella); de relacionado en relacionado cada uno sustituye al anterior, así
  que un solo Atrás vuelve a la original. Sin título bajo esas carátulas: ya sale arriba al pasar el cursor. Las fichas de los 10 primeros
  relacionados se cargan por adelantado (`HeaderState.prefetch`) para que la información salga al momento. Títulos sin prefijos de lista («ES - »).
- Portada de Inicio: solo el título y «Serie/Película · año · género · ★ nota» (todo en gris) (sin duración, sinopsis ni etiquetas
  NUEVO/FHD), y los botones Ver y Más info.
- Portada de Inicio como en Pepino+: la imagen ocupa todo el ancho y se oscurece solo donde hay texto (a la izquierda,
  un poco arriba y fundida con el fondo abajo), encuadrada hacia arriba (`BiasAlignment(0, -0.7)`) para no cortar
  cabezas. La imagen baja 110 dp por detrás del principio de «Seguir viendo» (`HERO_BLEED`), más
  oscurecida ahí, sin mover las filas. En vez del título, su logo de TMDB (español; si no, inglés; si no, sin idioma; si no, el del idioma original), en un hueco
  fijo de 96 dp para que la nota y los botones no bailen. «Sin logo» se vuelve a mirar a la semana cuando hay
  «Clave de TMDB» en Ajustes › Contenido y el proveedor manda `tmdb_id`; si no, el título en texto. Los logos se
  guardan en el aparato (`Tmdb.kt`). Con clave, la portada solo enseña títulos con logo (`rememberHeroItems`: mira
  hasta 24 recientes y se queda con 8); si ninguno lo tiene, los de siempre. La clave nunca va en el código: el repositorio es público.
- Inicio con mando: la lista no se mueve sola con el cursor (`NoBringIntoView`); cada fila se coloca con un solo
  movimiento (`revealRow`, margen 14 %). La lista se mide 700 dp más alta que la pantalla (`HOME_PRECOMPOSE`) para que las filas
  de abajo estén preparadas (probado también por arriba, desplazando la lista: el cursor se perdía; no repetir): «TV en directo» paraba la Mi
  Box medio segundo a mitad del movimiento. El movimiento (0,6 s, arranque y frenada suaves) ignora la escala de
  animaciones del aparato (`smoothScroll`): la Mi Box de Suso la tiene a 0,5x y duraba la mitad.
- Inicio con mando: al subir al menú de arriba (Atrás desde una fila) la lista vuelve a la portada, así que al volver de
  otra pestaña empieza arriba. Al volver de una ficha o del reproductor se queda donde estaba.
- Filas de Inicio (todas): 24 dp entre carátulas, para que la del cursor no toque a sus vecinas al crecer.
- Portada de Inicio: debajo, solo puntitos quietos (el actual en verde); sin la barrita que se llenaba con el tiempo.
- Inicio: cada destacado de la portada dura 6 s, también en modo ligero (12 s se hacía muy lento, a petición de Suso).
- Mi Box: el «modo ligero» (automático en Mi Box) retrasa el título
  que se desplaza. Medir el rendimiento: `dumpsys gfxinfo` con un recorrido fijo de teclas (el primer ▼ en Películas
  cae en las categorías, no en las carátulas). En Android 9 no se pueden ver las marcas de Compose en la traza.
- Reproductor: el verde solo en el punto de la barra, el icono o la opción con el cursor y la ✓ de lo elegido (y el
  tiempo mientras se avanza). Título en blanco (no logo: varían mucho y series/canales necesitan texto); títulos de los
  paneles, números de canal y avisos en blanco o gris.
- Reproductor como Pepino+: sin textos de ayuda de teclas (ni en directo ni en películas). Barra fina (3 dp), lo
  visto en blanco y solo el punto en verde; tiempo visto a la izquierda y lo que queda («-12:34») a la derecha.
  Debajo, play/pausa y tres iconos de líneas (audio, subtítulos, reproducción, `PlayerIcons.kt`); cada uno abre
  su panel pequeño arriba a la izquierda (`OptionsPanel(column)`), sobre la película algo oscurecida, no un panel
  grande con todo. Con mando el cursor de los iconos es virtual (`icon` en `PlayerScreen`): en películas ▼ baja a
  Subtítulos, en directo ▶ va a Reproducción (ahí está el favorito); ◀ ▶ eligen, OK abre, ▲ ▼ o Atrás salen; al
  cerrar el panel el cursor vuelve a su icono. Menú abre Subtítulos (directo: Reproducción). En directo, ▲▼ solo cambian de canal con el
  reproductor limpio o con la barra que sale sola al zapear; si la barra se abrió con OK (o ▶), ▼ baja a los iconos
  y ▲ la cierra (`liveMenu`). Atrás con la barra a la vista (o en sus iconos) la esconde; con el reproductor limpio,
  sale (en directo y en películas). Las etiquetas FHD,
  5.1, DOLBY… ya no salen junto al título: están en la línea «Vídeo» del panel de Reproducción. Sin «Termina a las…»
  (lo que queda ya sale a la derecha de la barra).
- Sin «olor a IA», como en Pepino+:
  - Ajustes: sin título ni frase en cada apartado (en la tele el nombre solo va en verde en el menú de la izquierda;
    en el móvil sí, con «‹ Ajustes»). La mayoría de opciones sin línea gris; como mucho 6–8 palabras cuando el
    nombre no basta. Rótulos de grupo en gris y minúscula normal (nada de MAYÚSCULAS espaciadas). El valor de la
    derecha en gris, nunca en verde (un solo verde: el del cursor). Iconos del menú de líneas finas (`SetIcons`).
  - Ventanas de elegir: la opción elegida solo lleva la ✓ verde (sin circulitos), título sin negrita. Menú de
    mantener pulsado sin borde verde ni «Atrás para cerrar». Sin textos «OK para…» / «Atrás para…».
  - Arranque: solo logo y nombre sobre el fondo liso (sin lema, barra ni animaciones). Sin fondo difuminado con la
    carátula: un solo fondo liso. Insignias de carátulas sin extranegrita ni letras espaciadas.
  - Ningún marco verde en avisos ni ventanas (salir, avisos breves, siguiente episodio, teclado de números,
    recordatorio, código de envío, actualización).
- Cabecera de TV (junto a la pantalla pequeña): canal, programa actual con su barra, «Después…» y solo la línea de
  catalogación (`catalogLine`: primera línea corta de la descripción de la guía). Sin sinopsis (salía cortada), sin
  «Último canal visto» y sin «OK pantalla completa».
  La barra del programa en emisión, como la del reproductor pero más fina (`ProgramBar`: 2 dp, lo emitido en blanco y
  un punto verde de 8 dp), igual en la cabecera de TV, la guía y el directo.
- Canales ocultos (Ajustes › Contenido › Canales ocultos, `HiddenChannelsScreen`): canales sueltos que no se quieren
  ver («Portada» de Movistar España). No salen en TV, la guía, Inicio, favoritos ni el buscador: `Repo.items` los
  quita (salvo `withHidden = true`) y `Repo.visible` también. Se guardan en `hidden_ch`.
- Móvil: categorías de arriba (`CategoryChips`) como en la tele: la elegida con globo tenue y texto verde, las demás
  solo texto gris (nada de píldora verde rellena). Menú de abajo en vertical (`BottomNav`): solo iconos de líneas finas,
  todos a la misma altura y sin nombres (con el nombre bajo la activa saltaba); la activa, verde sobre el globo tenue.
- Descargar películas para ver sin conexión: descartado.
- Pepino+ (versión con AllDebrid): descartado; solo se mantiene Pepino IPTV.
