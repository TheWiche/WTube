# WTube

Reproductor de vídeos de YouTube para Android, nativo y sin anuncios. La cuenta es opcional.

## Qué hace

- Inicio, tendencias, categorías, búsqueda con sugerencias y páginas de canal.
- Reproductor propio (Media3/ExoPlayer) con calidad, velocidad, pantalla completa, ventana flotante y reproductor mini.
- Audio en segundo plano y con la pantalla apagada, con controles en la notificación. Al rato de no
  mirarse, el vídeo baja a la calidad mínima para gastar menos datos y vuelve al regresar.
- Precarga el siguiente vídeo para que empiece al instante.
- Suscripciones, guardados, historial y «seguir viendo», en el teléfono.
- Importa tus suscripciones desde Google Takeout (`subscriptions.csv`).
- Temporizador para pausar y enlaces de YouTube compartidos a la app.

No incluye comentarios, Shorts ni descargas.

## Con cuenta de YouTube (opcional)

Al iniciar sesión: tus recomendaciones y suscripciones en el inicio, Ver más tarde, vídeos que te gustan,
listas, historial, los botones «Me gusta», «Suscribirme» y «Guardar», y lo que veas cuenta para tu
historial y tus recomendaciones (se puede apagar en Ajustes).

Cómo funciona:

- Entras en la página de Google dentro de la app (es el único uso de una WebView). WTube no guarda tu
  contraseña: se queda con las cookies de sesión de YouTube, cifradas con una clave del teléfono y fuera de
  las copias de seguridad. La WebView se vacía al terminar.
- También puedes elegir una cuenta de Google que ya esté en el teléfono, sin escribir la contraseña. Usa un
  mecanismo de Android sin documentación oficial (`weblogin:`), así que puede no funcionar; la app solo conoce
  la cuenta que elijas y guarda lo mismo que en el otro caso.
- Las cookies solo se envían a youtube.com. Los vídeos se siguen pidiendo sin cuenta.
- «Cerrar sesión» borra las cookies del teléfono. Google sigue considerando abierta esa sesión: para
  anularla del todo, quita el dispositivo en la seguridad de tu cuenta (myaccount.google.com).

Ten en cuenta que YouTube no permite oficialmente apps de terceros con tu cuenta: podría restringirla, y
Google puede negarse a iniciar sesión dentro de una app. Conviene usar una cuenta secundaria.

## Compilar

Necesita JDK 17 o superior y el SDK de Android (plataforma 36).

```bash
./gradlew :app:testDebugUnitTest
./gradlew :app:assembleRelease
```

El APK queda en `app/build/outputs/apk/release/`.

### Firma

Sin configuración, el APK se firma con la clave de depuración del equipo que lo compila. Para usar una
clave propia, crea `keystore.properties` en la raíz (no se sube al repositorio):

```properties
storeFile=/ruta/a/wtube.jks
storePassword=...
keyAlias=wtube
keyPassword=...
```

Android no permite actualizar una app firmada con otra clave: cambiar de clave obliga a desinstalar y
se pierden los datos locales.

### Pruebas contra YouTube

```bash
WTUBE_LIVE_TESTS=1 ./gradlew :app:testDebugUnitTest
```

`LivePlaybackTest` falla si la red sale por varias IP públicas, porque las direcciones de vídeo van
ligadas a la IP que las pidió.

## Si YouTube deja de funcionar

La extracción la hace [NewPipeExtractor](https://github.com/TeamNewPipe/NewPipeExtractor). Cuando YouTube
cambia algo, normalmente basta con subir su versión en `app/build.gradle.kts` y recompilar.

Problema conocido: YouTube a veces corta la reproducción pasado un rato con un error 403
([NewPipe #13824](https://github.com/TeamNewPipe/NewPipe/issues/13824)). La app pide direcciones nuevas y
continúa donde iba, pero puede notarse un corte.

## Licencia

[GPL-3.0](LICENSE), la misma que NewPipeExtractor. WTube no está afiliada a YouTube ni a Google.

La tipografía es Schibsted Grotesk, con
[licencia OFL](app/src/main/assets/licenses/SchibstedGrotesk-OFL.txt).
