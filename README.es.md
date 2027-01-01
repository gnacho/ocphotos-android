# ocphotos-android

<p align="center">
  <a href="README.es.md">Español</a> |
  <a href="README.md">English</a>
</p>

![release](https://img.shields.io/github/v/release/gnacho/ocphotos-android)

Cliente Android nativo de [ocphotos](https://github.com/gnacho/ocphotos), una
app de fotos para [OpenCloud](https://opencloud.eu) al estilo de Memories. Usa
la API REST de ocphotos que sirve [ocapps](https://github.com/gnacho/ocapps) en
`/ocphotos-api/api/`.

Kotlin + Jetpack Compose + MVVM. No es un fork de ningún cliente de Nextcloud:
es una implementación desde cero contra la API de ocphotos (la app
`nextcloud/memories` solo sirve de referencia funcional).

<p align="center">
  <picture>
    <source media="(prefers-color-scheme: dark)" srcset="assets/screenshot-timeline-es-dark.jpg">
    <source media="(prefers-color-scheme: light)" srcset="assets/screenshot-timeline-es-light.jpg">
    <img alt="Línea de tiempo de fotos agrupada por día, con selector de año" src="assets/screenshot-timeline-es-light.jpg" width="240">
  </picture>
  <picture>
    <source media="(prefers-color-scheme: dark)" srcset="assets/screenshot-info-es-dark.jpg">
    <source media="(prefers-color-scheme: light)" srcset="assets/screenshot-info-es-light.jpg">
    <img alt="Detalles de una foto: fecha, cámara, objetivo y exposición" src="assets/screenshot-info-es-light.jpg" width="240">
  </picture>
  <picture>
    <source media="(prefers-color-scheme: dark)" srcset="assets/screenshot-map-es-dark.jpg">
    <source media="(prefers-color-scheme: light)" srcset="assets/screenshot-map-es-light.jpg">
    <img alt="Mapa de España y Portugal con marcadores y las fotos hechas en Ronda" src="assets/screenshot-map-es-light.jpg" width="240">
  </picture>
</p>

<p align="center"><sub>Hechas en un emulador contra un servidor simulado con datos inventados. Siguen tu tema claro u oscuro.</sub></p>

## Instalación

Android 10 o posterior.

- **Cliente F-Droid** (F-Droid, Droid-ify, Neo Store...): añade el repositorio
  de las apps de cloudless.club, `https://fdroid.cloudless.club/repo`, con la
  huella `A48781F4D34B36BD22F64093BEFD5AA184047E42388758EFD7167FD224176F4A`,
  o abre [este enlace](fdroidrepos://fdroid.cloudless.club/repo?fingerprint=a48781f4d34b36bd22f64093befd5aa184047e42388758efd7167fd224176f4a)
  desde el móvil. Se mantiene en
  [gnacho/cloudless-fdroid](https://github.com/gnacho/cloudless-fdroid).
- **APK**: descárgalo de [la última release](../../releases/latest).

Los dos son el mismo APK firmado con la misma llave, así que puedes pasar de uno
a otro sin reinstalar.

## Características

- Línea de tiempo agrupada por día y mes, con miniaturas autenticadas
- Visor a pantalla completa con datos EXIF y acciones rápidas (favorito,
  archivar, etiquetar, añadir a un álbum, descargar, reproducir vídeo)
- Recuerdos ("tal día como hoy" y momentos destacados)
- Explorar (búsqueda)
- Mapa con grupos de fotos geolocalizadas (OpenStreetMap con osmdroid)
- Favoritos, Archivo, Etiquetas, Álbumes, Carpetas, Duplicados
- Caché local (Room) y sincronización periódica (WorkManager)
- Copia de seguridad de la cámara: sube las fotos y vídeos nuevos del móvil a OpenCloud por WebDAV
- Tema claro u oscuro, intervalo de sincronización configurable
- En inglés y en español

## Compilar

- Android SDK: `commandline-tools` + `platforms;android-37.0` +
  `build-tools;37.0.0` + `platform-tools` (ver `docs/mvp-spec.md`).
- `./gradlew :app:assembleDebug`
- `./gradlew :app:testDebugUnitTest` (tests unitarios en la JVM)
- `./gradlew :app:assembleRelease` (firmado si existe `keystore.properties`,
  sin firmar si no)

## Canal dev

Las builds de prueba son un canal de la misma app, no una app aparte: mismo
paquete (`app.ocphotos`) y misma clave de release, así que se instalan encima
de la estable y al revés. En Ajustes, "Canal de actualizaciones" elige dónde
busca el actualizador interno:

- **Estable** (por defecto): las releases de GitHub, como hasta ahora.
- **Dev**: todas las builds de `app.ocphotos` del repositorio F-Droid de
  arriba, estables y de prueba. Las de prueba pueden fallar. Volver a Estable
  no baja de versión: la app espera a la siguiente versión estable.

Las builds se comparan por versionCode, que se calcula desde el nombre de
versión en todos los tipos de build: `((X*100 + Y)*1000 + Z)*1000 + n`, con
n = 999 para la estable `X.Y.Z` y n = 1..998 para sus builds de prueba
`X.Y.Z-dev.n`. Así 0.2.28 es 2028999, 0.2.28-dev.3 es 2028003 y una versión
estable sustituye a todas las builds de prueba de su versión. F-Droid muestra
las builds `-dev` en su canal Beta.

- `./gradlew :app:assembleDev -PdevBuild=N` compila `<siguiente parche>-dev.N`
  (tras versionName 0.2.27: 0.2.28-dev.N), una build release con R8, firmada
  con la clave de release si existe `keystore.properties`
- `scripts/publish-dev.sh [--no-deploy]` elige N según el repositorio F-Droid,
  compila desde un árbol limpio, comprueba el firmante y la publica

## Uso

Inicia sesión con la URL de tu servidor OpenCloud, tu usuario y una contraseña
de aplicación (en OpenCloud son una frase de seis palabras, no el token
hexadecimal).

## Stack

AGP 9.4.1, Kotlin 2.4.21, Compose BOM 2026.09.00, KSP 2.3.9, Room 2.8.5,
Retrofit 3 + OkHttp 5 + kotlinx.serialization, Coil 3, osmdroid 6.1.20,
WorkManager. `compileSdk 37`, `minSdk 29`.

## Licencia

AGPL-3.0. Consulta [LICENSE](LICENSE).
