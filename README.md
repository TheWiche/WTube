# WTube

Reproductor de vídeos de YouTube para Android y Android TV, nativo y sin anuncios. La cuenta es opcional.

## Qué hace

- Inicio con un vídeo destacado arriba y una fila para cada cosa: seguir viendo, para ti, suscripciones,
  tendencias, música, tecnología, gaming, noticias y en directo. El título de una fila la abre entera.
  Al deslizar hacia abajo llegan otros vídeos.
- Buscador arriba, con sugerencias, y páginas de canal.
- Shorts a pantalla completa: se pasa al siguiente deslizando hacia arriba y se pausa con un toque. El
  siguiente ya está preparado.
- Mantener pulsado un vídeo permite guardarlo, compartirlo o ir a su canal.
- Reproductor propio (Media3/ExoPlayer) con calidad, velocidad, pantalla completa, ventana flotante y reproductor mini.
- Todas las calidades que tenga el vídeo, hasta 4K y 60 fotogramas, si el teléfono puede decodificarlas. La
  automática no pasa de la resolución de la pantalla; en el menú del reproductor o en Ajustes («Calidad por
  defecto») se puede pedir más. Los vídeos en directo y los casos en que esto falle usan la lista HLS de
  YouTube, que llega a 1080p.
- Si YouTube niega un vídeo (pasa con algunos marcados «para niños», y a ratos con quien no ha iniciado
  sesión), se pide por una segunda vía, que llega a 1080p. No siempre lo consigue.
- Audio en segundo plano y con la pantalla apagada, con controles en la notificación. Al rato de no
  mirarse, el vídeo baja a la calidad mínima para gastar menos datos y vuelve al regresar.
- Precarga el siguiente vídeo para que empiece al instante.
- Suscripciones, guardados, historial y «seguir viendo», en el teléfono.
- Importa tus suscripciones desde Google Takeout (`subscriptions.csv`).
- Temporizador para pausar y enlaces de YouTube compartidos a la app.
- Se actualiza sola desde la propia app.

No incluye comentarios ni descargas de vídeos.

## En el televisor

El mismo APK sirve para el teléfono y para Android TV o Google TV: en un televisor arranca una interfaz
pensada para el mando.

- Menú de iconos a la izquierda. El vídeo señalado llena el fondo con sus datos y debajo están las mismas
  filas que en el teléfono; la última tarjeta de cada una la abre entera.
- Con los controles ocultos, OK pausa, izquierda y derecha retroceden y adelantan (manteniendo, más
  rápido) y arriba o abajo muestran los controles. También sirven las teclas multimedia del mando.
- En los controles están la calidad, la velocidad, el temporizador y los vídeos siguientes.
- En Shorts, arriba y abajo cambian de vídeo, OK pausa y a los lados están el canal y los botones.
- Mantener OK sobre un vídeo permite guardarlo o ir a su canal.
- Para iniciar sesión, la página de Google se maneja con un puntero que mueven las flechas.
- Al salir de la app, el vídeo se pausa. Se puede cambiar en Ajustes o en el propio reproductor.
- Si un aparato no se reconoce como televisor, actívalo en Biblioteca → Ajustes → «Modo televisor».

No se pueden importar suscripciones de Google Takeout desde el televisor.

## Con cuenta de YouTube (opcional)

Al iniciar sesión: tus recomendaciones y suscripciones en el inicio, Ver más tarde, vídeos que te gustan,
listas, historial, los botones «Me gusta», «Suscribirme» y «Guardar», y lo que veas cuenta para tu
historial y tus recomendaciones (se puede apagar en Ajustes).

Cómo funciona:

- Entras en la página de Google dentro de la app (es el único uso de una WebView). WTube no guarda tu
  contraseña: se queda con las cookies de sesión de YouTube, cifradas con una clave del teléfono y fuera de
  las copias de seguridad. La WebView se vacía al terminar.
- Las cookies solo se envían a youtube.com. Los vídeos se siguen pidiendo sin cuenta.
- «Cerrar sesión» borra las cookies del teléfono. Google sigue considerando abierta esa sesión: para
  anularla del todo, quita el dispositivo en la seguridad de tu cuenta (myaccount.google.com).

Ten en cuenta que YouTube no permite oficialmente apps de terceros con tu cuenta: podría restringirla, y
Google puede negarse a iniciar sesión dentro de una app. Conviene usar una cuenta secundaria.

## Actualizaciones

Al abrirse, la app mira el último release publicado en este repositorio. Si es más nuevo, lo ofrece, lo
descarga y comprueba que llegó entero y firmado con la misma clave; después se abre encima el instalador
de Android. La primera vez Android pide permiso para que WTube instale apps. También se puede buscar a
mano en Biblioteca → Ajustes → «Actualizaciones».

Para publicar una versión que las apps instaladas encuentren:

1. Sube `versionCode` y `versionName` en `app/build.gradle.kts` y compila con la clave del proyecto.
2. Crea un release (ni borrador ni preliminar) con la etiqueta `vX.Y.Z` y el APK adjunto. Lo que diga el
   release antes de «## Instalar» es lo que la app enseña como novedades.

La versión 0.6.0 y las anteriores no tienen actualizador: desde ellas hay que instalar la nueva a mano
una vez.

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
