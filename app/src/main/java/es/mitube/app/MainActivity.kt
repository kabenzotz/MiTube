package es.mitube.app

import android.Manifest
import android.annotation.SuppressLint
import android.content.pm.PackageManager
import android.os.Build
import android.content.pm.ActivityInfo
import android.content.res.Configuration
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.OrientationEventListener
import android.view.View
import android.webkit.CookieManager
import android.webkit.JavascriptInterface
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.webkit.WebViewClient
import android.content.Context
import android.net.Uri
import androidx.activity.ComponentActivity
import androidx.browser.customtabs.CustomTabsIntent
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.media3.ui.PlayerView

// Página pública (GitHub Pages, carpeta docs/ del repo) que aloja el reproductor de YouTube.
// YouTube acepta el embed desde un origen https real; desde un HTML local devuelve error 152.
private const val PLAYER_PAGE = "https://kabenzotz.github.io/MiTube/"

class MainActivity : ComponentActivity() {

    private val vm: PlayerViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // Android 13+: sin este permiso no se ve la notificación de reproducción.
        if (Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 1)
        }

        setContent {
            MaterialTheme(
                colorScheme = darkColorScheme(
                    primary = Color(0xFFFF3333),
                    onPrimary = Color.White,
                    background = Color(0xFF0F0F0F),
                    surface = Color(0xFF181818),
                    surfaceVariant = Color(0xFF272727)
                )
            ) {
                MiTubeScreen(vm)
            }
        }
    }

}

/** Abre la página del reproductor (con SponsorBlock) en una Chrome Custom Tab. */
fun openYouTubeInTab(context: Context, videoId: String) {
    CustomTabsIntent.Builder()
        .setShowTitle(true)
        .build()
        .launchUrl(context, Uri.parse("$PLAYER_PAGE?v=$videoId"))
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
    val ctrl by vm.controller.collectAsState()
    val results by vm.results.collectAsState()

    var tab by rememberSaveable { mutableStateOf("INICIO") }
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

            Row(
                modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("▶", color = Color(0xFFFF3333), style = MaterialTheme.typography.headlineMedium)
                    Spacer(Modifier.width(6.dp))
                    Text("MiTube", style = MaterialTheme.typography.headlineSmall)
                }
                TextButton(onClick = { tab = "BUSCAR" }) {
                    Text("⌕  Buscar vídeos")
                }
            }
            Divider(color = Color(0xFF303030))
            Spacer(modifier = Modifier.height(10.dp))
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

                    Button(onClick = {
                        vm.play()
                        extractYouTubeId(url.trim())?.let { openYouTubeInTab(context, it) }
                    }) {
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
                Button(
                    onClick = { openYouTubeInTab(context, yt) },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("ABRIR REPRODUCTOR")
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
                                player = ctrl
                                useController = true
                                controllerAutoShow = true
                                setShowBuffering(PlayerView.SHOW_BUFFERING_ALWAYS)
                            }
                        },
                        update = { view -> view.player = ctrl }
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

        } else if (tab == "BUSCAR" || tab == "INICIO") {

            var query by rememberSaveable { mutableStateOf("") }

            if (tab == "BUSCAR") {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    label = { Text("Buscar vídeos") },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true
                )
                Spacer(modifier = Modifier.height(8.dp))
                Button(onClick = { vm.search(query) }, modifier = Modifier.fillMaxWidth()) {
                    Text("BUSCAR EN YOUTUBE")
                }
            } else {
                Text("Explorar", style = MaterialTheme.typography.titleLarge)
                Text("Vídeos y búsquedas recientes", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }

            Spacer(modifier = Modifier.height(8.dp))
            Text(text = status, style = MaterialTheme.typography.bodyMedium)

            if (results.isEmpty() && tab == "INICIO") {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(top = 48.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text("▶", color = Color(0xFFFF3333), style = MaterialTheme.typography.displayMedium)
                    Spacer(Modifier.height(12.dp))
                    Text("Tu pantalla de inicio", style = MaterialTheme.typography.titleLarge)
                    Text("Busca un vídeo para empezar a explorar.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Spacer(Modifier.height(12.dp))
                    Button(onClick = { tab = "BUSCAR" }) { Text("BUSCAR VÍDEOS") }
                }
            }

            LazyColumn {
                items(results, key = { it.videoId }) { result ->
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                val link = "https://youtu.be/${result.videoId}"
                                vm.openFromLibrary(link)
                                vm.play()
                                openYouTubeInTab(context, result.videoId)
                                tab = "REPRODUCTOR"
                            }
                            .padding(bottom = 16.dp)
                    ) {
                        VideoThumbnail(
                            url = "https://i.ytimg.com/vi/${result.videoId}/mqdefault.jpg",
                            modifier = Modifier
                                .fillMaxWidth()
                                .aspectRatio(16f / 9f)
                                .clip(RoundedCornerShape(8.dp))
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text = result.title,
                            style = MaterialTheme.typography.titleSmall,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = result.channel,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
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

        if (!fullScreen) {
            Spacer(modifier = Modifier.height(8.dp))
            NavigationBar(containerColor = Color(0xFF181818)) {
                listOf(
                    Triple("INICIO", "⌂", "Inicio"),
                    Triple("BUSCAR", "⌕", "Buscar"),
                    Triple("REPRODUCTOR", "▶", "Ver"),
                    Triple("FAVORITOS", "♡", "Guardados"),
                    Triple("HISTORIAL", "◷", "Tú")
                ).forEach { (destination, symbol, label) ->
                    NavigationBarItem(
                        selected = tab == destination,
                        onClick = { tab = destination },
                        icon = { Text(symbol) },
                        label = { Text(label) },
                        colors = NavigationBarItemDefaults.colors(
                            selectedIconColor = Color(0xFFFF3333),
                            indicatorColor = Color(0xFF3A2020)
                        )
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
