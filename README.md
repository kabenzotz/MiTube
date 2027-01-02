# MiTube — proyecto Android

Aplicación Android nativa en Kotlin + Jetpack Compose, con AndroidX Media3/ExoPlayer y dependencia NewPipeExtractor.

## Compilación automática con GitHub Actions

El workflow `.github/workflows/android-apk.yml` compila un APK de depuración automáticamente cuando:

- haces `push` a `main` o `master`;
- abres/actualizas un Pull Request hacia esas ramas;
- ejecutas manualmente el workflow desde GitHub → Actions → **Compilar APK MiTube**.

### Descargar el APK

1. Sube el contenido de esta carpeta a un repositorio GitHub.
2. Abre la pestaña **Actions** del repositorio.
3. Entra en la ejecución más reciente de **Compilar APK MiTube**.
4. En la sección **Artifacts**, descarga `MiTube-debug-apk`.
5. Descomprime el ZIP y encontrarás `app-debug.apk`.

El APK de depuración sirve para instalar y probar. No es una versión firmada para distribución pública en Google Play.

## Compilación local

Requisitos: JDK 17, Android SDK 36 y Gradle 8.13.

```bash
gradle :app:assembleDebug
```

Salida: `app/build/outputs/apk/debug/app-debug.apk`.

## Estado funcional de esta versión

- Interfaz Android nativa con nombre MiTube.
- Reproducción Media3 de URLs directas HTTP(S) de audio/vídeo.
- YouTube se reproduce con el reproductor embebido oficial en un WebView. Cada vídeo nuevo crea un WebView nuevo.
- NewPipeExtractor se ha quitado de las dependencias porque no se usa y arrastraba una versión de Kotlin incompatible. Si se decide extraer flujos, hay que volver a añadirla con una versión compatible.
- La lógica de reproducción está en `PlayerViewModel`; la interfaz en `MainActivity.kt`.
- Favoritos e historial se guardan en una base de datos local (Room). El historial muestra cada vídeo una sola vez y se limita a 500 entradas.
- La reproducción en segundo plano todavía no está implementada.
- No integra SDK publicitario ni solicita anuncios.

No se debe presentar esta versión como una app completa equivalente a YouTube o SmartTube. Respeta las condiciones de uso y los derechos de autor del contenido y las plataformas.

## Cambios de interfaz (opción A)

- Tema oscuro con acento rojo, inspirado en la navegación clásica de YouTube.
- Cabecera MiTube con acceso rápido a búsqueda.
- Navegación inferior: Inicio, Buscar, Ver, Guardados e Historial.
- Pantalla de inicio para entrar a explorar y acceder a las búsquedas.

## Publicidad y límites

- SponsorBlock ya integrado en la página web del reproductor: permite saltar segmentos comunitarios como patrocinios dentro del vídeo, intros y outros.
- Esta versión no incorpora todavía un bloqueador de peticiones publicitarias a nivel de red.
- El reproductor se abre en Chrome Custom Tabs, donde MiTube no puede interceptar de forma fiable las peticiones de anuncios.
- Los anuncios servidos por la propia infraestructura de YouTube no se pueden garantizar como bloqueados. No se debe anunciar esta versión como "YouTube sin anuncios".
