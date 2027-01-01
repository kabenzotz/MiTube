package es.mitube.app

import android.annotation.SuppressLint
import android.content.pm.ActivityInfo
import android.content.res.Configuration
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.OrientationEventListener
import android.webkit.JavascriptInterface
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.media3.ui.PlayerView

class MainActivity : ComponentActivity() {

    private val vm: PlayerViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        setContent {
            MaterialTheme {
                MiTubeScreen(vm)
            }
        }
    }

    override fun onStop() {
        super.onStop()
        // Temporal: la reproducción en segundo plano se cambia en el siguiente punto.
        vm.pause()
    }
}

/** HTML con el IFrame Player API de YouTube. Se carga con baseUrl de youtube.com. */
private fun youTubeHtml(videoId: String): String = """
    <!doctype html>
    <html><head>
    <meta name="viewport" content="width=device-width, initial-scale=1">
    <style>html,body{margin:0;height:100%;background:#000;overflow:hidden}
    #player,iframe{width:100%;height:100%;border:0}</style>
    </head><body>
    <div id="player"></div>
    <script src="https://www.youtube.com/iframe_api"></script>
    <script>
      var player;
      function onYouTubeIframeAPIReady() {
        player = new YT.Player('player', {
          videoId: '$videoId',
          playerVars: { playsinline: 1, rel: 0, origin: 'https://www.youtube.com' },
          events: {
            onStateChange: function (e) { MiTube.onStateChange(e.data); },
            onError: function (e) { MiTube.onError(e.data); }
          }
        });
      }
    </script>
    </body></html>
""".trimIndent()

/** Puente entre JavaScript (hilo del WebView) y el estado de la app (hilo principal). */
private class YouTubeBridge(private val vm: PlayerViewModel) {
    private val main = Handler(Looper.getMainLooper())

    @JavascriptInterface
    fun onStateChange(state: Int) {
        main.post {
            when (state) {
                1 -> vm.setStatus("Reproduciendo")
                2 -> vm.setStatus("Pausado")
                3 -> vm.setStatus("Cargando vídeo...")
                0 -> vm.setStatus("Reproducción finalizada")
            }
        }
    }

    @JavascriptInterface
    fun onError(code: Int) {
        main.post { vm.setStatus(youTubeErrorText(code)) }
    }
}

private fun youTubeErrorText(code: Int): String = when (code) {
    2 -> "ID de vídeo no válido"
    5 -> "Error del reproductor de YouTube"
    100 -> "Vídeo no encontrado o privado"
    101, 150 -> "El autor no permite reproducir este vídeo fuera de YouTube"
    else -> "Error de YouTube ($code)"
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
fun YouTubePlayer(videoId: String, vm: PlayerViewModel) {
    AndroidView(
        modifier = Modifier.fillMaxSize(),
        factory = { context ->
            WebView(context).apply {
                settings.javaScriptEnabled = true
                settings.domStorageEnabled = true
                settings.mediaPlaybackRequiresUserGesture = false
                // Sin la marca de WebView en el User-Agent para que YouTube no lo bloquee.
                settings.userAgentString = settings.userAgentString
                    .replace("; wv", "")
                    .replace("Version/4.0 ", "")
                webChromeClient = WebChromeClient()
                webViewClient = WebViewClient()
                addJavascriptInterface(YouTubeBridge(vm), "MiTube")
                loadDataWithBaseURL(
                    "https://www.youtube.com",
                    youTubeHtml(videoId),
                    "text/html",
                    "utf-8",
                    null
                )
            }
        }
    )
}

@Composable
fun MiTubeScreen(vm: PlayerViewModel) {

    val context = LocalContext.current
    val activity = context as? ComponentActivity

    val url by vm.url.collectAsState()
    val status by vm.status.collectAsState()
    val youtubeId by vm.youtubeId.collectAsState()
    val hasMedia by vm.hasMedia.collectAsState()
    val volume by vm.volume.collectAsState()
    val speed by vm.speed.collectAsState()
    val favorites by vm.favorites.collectAsState()
    val history by vm.history.collectAsState()

    var tab by rememberSaveable { mutableStateOf("REPRODUCTOR") }
    var fullScreen by remember { mutableStateOf(false) }
    var speedMenu by remember { mutableStateOf(false) }

    val isFavorite = url.isNotBlank() &&
        favorites.any { it.mediaKey == mediaKeyFor(url.trim()) }

    DisposableEffect(activity) {
        onDispose {
            activity?.let { currentActivity ->
                val window = currentActivity.window
                WindowInsetsControllerCompat(window, window.decorView)
                    .show(WindowInsetsCompat.Type.systemBars())
                WindowCompat.setDecorFitsSystemWindows(window, true)
                currentActivity.requestedOrientation =
                    ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
            }
        }
    }

    // Pantalla completa empieza en horizontal y luego sigue el giro del dispositivo.
    DisposableEffect(fullScreen, activity) {
        val currentActivity = activity
        val window = currentActivity?.window
        var orientationListener: OrientationEventListener? = null

        if (currentActivity != null && window != null) {
            val controller = WindowInsetsControllerCompat(window, window.decorView)

            if (fullScreen) {
                if (
                    currentActivity.resources.configuration.orientation ==
                    Configuration.ORIENTATION_LANDSCAPE
                ) {
                    currentActivity.requestedOrientation =
                        ActivityInfo.SCREEN_ORIENTATION_FULL_SENSOR
                } else {
                    currentActivity.requestedOrientation =
                        ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE

                    orientationListener =
                        object : OrientationEventListener(currentActivity) {
                            private var startingOrientation: Int? = null

                            override fun onOrientationChanged(orientation: Int) {
                                if (orientation == ORIENTATION_UNKNOWN) return

                                val currentOrientation = when {
                                    orientation >= 315 || orientation < 45 -> 0
                                    orientation < 135 -> 90
                                    orientation < 225 -> 180
                                    else -> 270
                                }

                                if (startingOrientation == null) {
                                    startingOrientation = currentOrientation
                                } else if (currentOrientation != startingOrientation) {
                                    currentActivity.requestedOrientation =
                                        ActivityInfo.SCREEN_ORIENTATION_FULL_SENSOR
                                    disable()
                                }
                            }
                        }.also { it.enable() }
                }

                WindowCompat.setDecorFitsSystemWindows(window, false)
                controller.hide(WindowInsetsCompat.Type.systemBars())
                controller.systemBarsBehavior =
                    WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE

            } else {
                controller.show(WindowInsetsCompat.Type.systemBars())
                WindowCompat.setDecorFitsSystemWindows(window, true)
                currentActivity.requestedOrientation =
                    ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
            }
        }

        onDispose {
            orientationListener?.disable()
        }
    }

    BackHandler(enabled = fullScreen) {
        fullScreen = false
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .then(if (fullScreen) Modifier else Modifier.padding(16.dp))
    ) {

        if (!fullScreen) {

            Text(
                text = "MiTube",
                style = MaterialTheme.typography.headlineMedium
            )

            Spacer(modifier = Modifier.height(12.dp))

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("REPRODUCTOR", "FAVORITOS", "HISTORIAL").forEach { item ->
                    Button(
                        onClick = {
                            fullScreen = false
                            tab = item
                        }
                    ) {
                        Text(item)
                    }
                }
            }

            Spacer(modifier = Modifier.height(16.dp))
        }

        if (tab == "REPRODUCTOR") {

            if (!fullScreen) {

                OutlinedTextField(
                    value = url,
                    onValueChange = vm::setUrl,
                    label = { Text("URL del vídeo") },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true
                )

                Spacer(modifier = Modifier.height(8.dp))

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {

                    Button(onClick = vm::play) {
                        Text("REPRODUCIR")
                    }

                    Button(onClick = vm::toggleFavorite) {
                        Text(if (isFavorite) "QUITAR" else "GUARDAR")
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))

                Text(text = status, style = MaterialTheme.typography.bodyMedium)

                Spacer(modifier = Modifier.height(10.dp))
            }

            val yt = youtubeId

            if (yt != null) {

                // key(): al cambiar de vídeo se crea un WebView nuevo.
                // Antes, el embed no se recargaba y seguía mostrando el primer vídeo.
                key(yt) {
                    Box(
                        modifier = if (fullScreen) Modifier.fillMaxSize()
                        else Modifier.fillMaxWidth().height(230.dp)
                    ) {
                        YouTubePlayer(videoId = yt, vm = vm)

                        if (fullScreen) {
                            Button(
                                onClick = { fullScreen = false },
                                modifier = Modifier.align(Alignment.TopEnd).padding(12.dp)
                            ) {
                                Text("SALIR")
                            }
                        }
                    }
                }

                if (!fullScreen) {
                    Spacer(modifier = Modifier.height(8.dp))

                    Button(
                        onClick = { fullScreen = true },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("⛶ PANTALLA COMPLETA")
                    }
                }

            } else {

                // Este AndroidView permanece en el mismo sitio; solo cambia de tamaño.
                Box(
                    modifier = if (fullScreen) Modifier.fillMaxSize()
                    else Modifier.fillMaxWidth().height(230.dp)
                ) {

                    AndroidView(
                        modifier = Modifier.fillMaxSize(),
                        factory = { ctx ->
                            PlayerView(ctx).apply {
                                player = vm.player
                                useController = true
                                controllerAutoShow = true
                                setShowBuffering(PlayerView.SHOW_BUFFERING_ALWAYS)
                            }
                        },
                        update = { view -> view.player = vm.player }
                    )

                    if (fullScreen) {
                        Button(
                            onClick = { fullScreen = false },
                            modifier = Modifier.align(Alignment.TopEnd).padding(12.dp)
                        ) {
                            Text("SALIR")
                        }
                    }
                }

                if (!fullScreen) {

                    Spacer(modifier = Modifier.height(8.dp))

                    Button(
                        onClick = { fullScreen = true },
                        enabled = hasMedia,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("⛶ PANTALLA COMPLETA")
                    }

                    Spacer(modifier = Modifier.height(8.dp))

                    Text(text = "Volumen: ${(volume * 100).toInt()}%")

                    Slider(
                        value = volume,
                        onValueChange = vm::setVolume,
                        valueRange = 0f..1f
                    )

                    Row(verticalAlignment = Alignment.CenterVertically) {

                        Text(
                            text = "Velocidad: ${speed}x",
                            modifier = Modifier.weight(1f)
                        )

                        Box {
                            Button(onClick = { speedMenu = true }) {
                                Text("CAMBIAR")
                            }

                            DropdownMenu(
                                expanded = speedMenu,
                                onDismissRequest = { speedMenu = false }
                            ) {
                                listOf(0.25f, 0.5f, 0.75f, 1f, 1.25f, 1.5f, 1.75f, 2f)
                                    .forEach { value ->
                                        DropdownMenuItem(
                                            text = { Text("${value}x") },
                                            onClick = {
                                                vm.setSpeed(value)
                                                speedMenu = false
                                            }
                                        )
                                    }
                            }
                        }
                    }
                }
            }

        } else if (tab == "FAVORITOS") {

            Text(
                text = "Vídeos guardados",
                style = MaterialTheme.typography.titleLarge
            )

            LazyColumn {
                items(favorites, key = { it.mediaKey }) { item ->
                    LibraryRow(
                        text = item.url,
                        onOpen = {
                            vm.openFromLibrary(item.url)
                            tab = "REPRODUCTOR"
                        },
                        onRemove = { vm.removeFavorite(item.mediaKey) }
                    )
                }
            }

        } else if (tab == "HISTORIAL") {

            Text(
                text = "Historial de reproducción",
                style = MaterialTheme.typography.titleLarge
            )

            if (history.isNotEmpty()) {
                Button(onClick = vm::clearHistory) {
                    Text("BORRAR TODO")
                }
            }

            LazyColumn {
                items(history, key = { it.mediaKey }) { item ->
                    LibraryRow(
                        text = item.url,
                        onOpen = {
                            vm.openFromLibrary(item.url)
                            tab = "REPRODUCTOR"
                        },
                        onRemove = { vm.removeHistory(item.mediaKey) }
                    )
                }
            }
        }
    }
}

@Composable
private fun LibraryRow(text: String, onOpen: () -> Unit, onRemove: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(text = text, modifier = Modifier.weight(1f))
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            Button(onClick = onOpen) { Text("Abrir") }
            TextButton(onClick = onRemove) { Text("Quitar") }
        }
    }
}
