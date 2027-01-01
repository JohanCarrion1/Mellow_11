# Mellow

<img src="app/src/main/res/drawable-nodpi/mellow_icon_fallback.webp" width="128" alt="Ala dorada de Mellow">

Mellow es una aplicación de música para Android, Windows y Linux. Permite buscar y reproducir música, organizar playlists y gestionar favoritos y descargas.

Las tres plataformas se compilan desde `main`. Para descargar el APK de Android, el EXE de Windows o el DEB de Linux, abre la última [compilación de GitHub Actions](https://github.com/JohanCarrion1/Mellow_11/actions/workflows/build-apk.yml?query=branch%3Amain) y elige el archivo en **Artifacts**.

La secuencia de versiones y la configuración de firma permanente están documentadas en [UPDATES.md](UPDATES.md).

## Funcionalidades

- **Cuenta**: inicio de sesión y sincronización de la biblioteca desde los ajustes del perfil.
- **Inicio (Descubrir)**: recomendaciones con "Reproducir todo".
- **Búsqueda unificada**: resultados de distintos catálogos, con prioridad para coincidencias de canción y artista y carga por páginas.
- **Reproductor (Media3/ExoPlayer)**: servicio en primer plano, notificación de medios, mini-reproductor, pantalla completa con color de portada, aleatorio, repetición y cola de reproducción visible (saltar/eliminar pistas).
- **Silencios e intros**. Activa «Saltar silencios» en Ajustes → Reproducción para acortar el silencio inicial y hasta ocho segundos de silencio final. Las pausas entre notas se conservan. Para saltar una intro musical, abre ⋮ en el reproductor en el segundo deseado y elige «Empezar aquí». El punto se guarda en el dispositivo y funciona independientemente del interruptor de silencios. Usa «Quitar inicio» para borrarlo.
- **Persistencia de reproducción**: aleatorio, repetición y última cola se restauran al abrir la app (reanuda en pausa).
- **Biblioteca**: favoritos, playlists, álbumes y artistas en lista o cuadrícula, con búsqueda, orden y accesos a descargas e historial. Los álbumes se muestran cuando las canciones guardadas tienen ese dato.
- **YouTube Music**: desde Biblioteca, autoriza el acceso de solo lectura a las playlists disponibles para tu cuenta de YouTube y ábrelas en el servicio oficial.
- **Copias de playlists**: guarda una playlist como JSON desde su pantalla de detalle. Restáurala como una lista nueva desde **Biblioteca → Importar playlist**. El archivo guarda los datos de las canciones y omite el audio, las credenciales y los enlaces de reproducción temporales.
- **Descargas**: escucha sin conexión en la app o exportación a Música/Beatly como MP3. Desde **Tus favoritas → Descargar**, procesa archivos que ya están disponibles en el dispositivo.
- **Perfil y actividad**. Toca el avatar para consultar las últimas 100 canciones distintas del historial local. Filtra por favoritas o repetidas, explora artistas y álbumes, reproduce el resultado o comparte un resumen.
- **Privacidad e historial**. Permite pausar y borrar búsquedas y escuchas por separado. La cola se sigue guardando para reanudar la reproducción.
- **Biblioteca y listas**. Elige cuadrícula o lista, orden alfabético o reciente, portadas compactas y visibilidad de la duración.
- **Ajustes**: cuenta y sincronización, reproducción, descargas y uso de datos. Los catálogos se configuran desde Avanzado.

## Stack

- Kotlin + Jetpack Compose + Material 3
- Media3 / ExoPlayer
- Room + DataStore
- Koin (DI)
- Retrofit + OkHttp + kotlinx.serialization
- Coil
- SplashScreen API
- MVVM + Clean Architecture por features

## Tema

- Fondo oscuro cálido `#100D0B`
- Acento dorado `#CF9C60`

## Requisitos

- JDK 17+
- Android SDK (platform 35, build-tools 35.0.0)
- Gradle wrapper incluido

## Configuración

1. Copia `.env.example` a `.env` en la raíz y completa los valores (`AUTH_DEFAULT_EMAIL`, `AUTH_DEFAULT_PASSWORD`, `PIXABAY_BASE_URL`, `UPPBEAT_BASE_URL`, `UPPBEAT_SEARCH_PATH`, `UPPBEAT_TOKEN`, etc.).
2. (Opcional) Coloca `app/google-services.json` si usas Firebase.
3. Compila:

```
./gradlew :app:assembleDebug
```

La conexión de YouTube requiere habilitar **YouTube Data API v3** en el proyecto de Google Cloud que registra el cliente OAuth de Android de Mellow. Registra `com.beatly.app` con la huella SHA-1 del certificado con que firmas el APK y habilita el alcance `https://www.googleapis.com/auth/youtube.readonly` en la pantalla de consentimiento. Si el proyecto está en pruebas, añade a sus usuarios de prueba. La API permite consultar las playlists que pone a disposición para la cuenta.

Release local minificado y sin firma por defecto:

```
./gradlew :app:assembleRelease
```

### Firma de los APK en GitHub Actions

La compilación de compatibilidad usa el certificado de depuración histórico para que Android
pueda actualizar las instalaciones existentes. GitHub Releases publica su APK y el archivo
`SHA256SUMS.txt` de la misma ejecución. La clave de compatibilidad está en el repositorio.

Para generar un APK de producción, configura el entorno protegido `beatly-release` en GitHub con
los secretos `BEATLY_RELEASE_KEYSTORE_B64`, `BEATLY_RELEASE_STORE_PASSWORD`,
`BEATLY_RELEASE_KEY_ALIAS` y `BEATLY_RELEASE_KEY_PASSWORD`. Registra la huella pública de esa
clave en la variable del entorno `BEATLY_RELEASE_CERTIFICATE_SHA256`. Ejecuta el flujo
**Mellow - APK verificado** con `private_signing` activado desde una rama de confianza. Actions
verifica la huella y entrega el APK de producción como artefacto para revisión.

Una instalación con el certificado de depuración requiere una migración para pasar al certificado
privado. Prepara una copia de la biblioteca y los archivos que el usuario deba conservar antes de
cambiar el certificado en el canal de distribución.

## Estado

Completo por fases (0–10): setup, diseño, red/datos, reproducción, biblioteca, descargas, ajustes y preparación de release.

## Código fuente y licencia

Mellow se distribuye bajo [GPLv3](LICENSE). La integración utiliza
[NewPipe Extractor](https://github.com/TeamNewPipe/NewPipeExtractor/tree/v0.27.1). Los créditos se incluyen
en el APK en `assets/licenses/`.

Para obtener el código de una versión distribuida y el árbol completo de N-Zik:

```sh
git clone --recurse-submodules --branch v1.1.37 https://github.com/JohanCarrion1/Mellow_11.git
```

El submódulo `vendor/n-zik` fija el código fuente original de N-Zik. Mellow
sigue compilándose con su proyecto Android. Esta versión integra el
extractor NewPipe, búsqueda por enlaces de YouTube, importación de
playlists públicas y CSV de N-Zik (canciones de YouTube),
descargas por playlist dentro de la app y calidad de descarga configurable.
