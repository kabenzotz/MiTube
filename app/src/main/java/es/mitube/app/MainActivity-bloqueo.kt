package es.mitube.app

import android.Manifest
import android.content.pm.PackageManager
import android.content.pm.ActivityInfo
import android.content.res.Configuration
import android.os.Build
import android.os.Bundle
import android.view.OrientationEventListener
import android.content.Context
import android.net.Uri
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import android.webkit.WebChromeClient
import android.webkit.CookieManager
import java.io.ByteArrayInputStream
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.media3.ui.PlayerView

private const val PLAYER_PAGE = "https://kabenzotz.github.io/MiTube/"
private val YtBlack = Color(0xFF0F0F0F)
private val YtSurface = Color(0xFF212121)
private val YtMuted = Color(0xFFAAAAAA)
private val YtRed = Color(0xFFFF0033)

class MainActivity : ComponentActivity() {
    private val vm: PlayerViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 1)

        setContent {
            MaterialTheme(colorScheme = darkColorScheme(
                primary = YtRed,
                onPrimary = Color.White,
                background = YtBlack,
                surface = YtBlack,
                surfaceVariant = YtSurface,
                onSurface = Color.White,
                onSurfaceVariant = YtMuted
            )) { MiTubeScreen(vm) }
        }
    }
}

/**
 * Bloqueo ligero de publicidad y rastreadores para las peticiones realizadas
 * dentro del WebView de MiTube. No puede eliminar todos los anuncios de YouTube:
 * algunos se sirven desde los mismos dominios que el vídeo.
 */
private class MiTubeAdBlockClient : WebViewClient() {
    private val blockedHosts = listOf(
        "doubleclick.net",
        "googleadservices.com",
        "googlesyndication.com",
        "google-analytics.com",
        "adservice.google.com",
        "adnxs.com",
        "adform.net"
    )

    private val blockedUrlParts = listOf(
        "/pagead/",
        "/api/stats/ads",
        "/ptracking",
        "googleads.g.doubleclick",
        "securepubads",
        "adservice"
    )

    private fun shouldBlock(rawUrl: String): Boolean {
        val uri = runCatching { Uri.parse(rawUrl) }.getOrNull() ?: return false
        val host = uri.host?.lowercase() ?: return false
        val hostBlocked = blockedHosts.any { host == it || host.endsWith(".$it") }
        val urlLower = rawUrl.lowercase()
        return hostBlocked || blockedUrlParts.any { urlLower.contains(it) }
    }

    override fun shouldInterceptRequest(
        view: WebView?,
        request: WebResourceRequest?
    ): WebResourceResponse? {
        val url = request?.url?.toString() ?: return null
        if (!shouldBlock(url)) return null
        return WebResourceResponse(
            "text/plain",
            "utf-8",
            204,
            "Blocked",
            emptyMap(),
            ByteArrayInputStream(ByteArray(0))
        )
    }
}

private fun createMiTubePlayerWebView(
    context: Context,
    videoId: String
): WebView {
    return WebView(context).apply {
        settings.javaScriptEnabled = true
        settings.domStorageEnabled = true
        settings.mediaPlaybackRequiresUserGesture = false
        settings.loadsImagesAutomatically = true
        settings.allowFileAccess = false
        settings.allowContentAccess = false
        webChromeClient = WebChromeClient()
        webViewClient = MiTubeAdBlockClient()
        CookieManager.getInstance().setAcceptCookie(true)
        CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)
        loadUrl("$PLAYER_PAGE?v=$videoId")
    }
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
    var query by rememberSaveable { mutableStateOf("") }
    var fullScreen by remember { mutableStateOf(false) }
    var speedMenu by remember { mutableStateOf(false) }
    var selectedCategory by rememberSaveable { mutableStateOf("Todo") }
    val isFavorite = url.isNotBlank() && favorites.any { it.mediaKey == mediaKeyFor(url.trim()) }

    DisposableEffect(activity) {
        onDispose {
            activity?.let {
                WindowInsetsControllerCompat(it.window, it.window.decorView).show(WindowInsetsCompat.Type.systemBars())
                WindowCompat.setDecorFitsSystemWindows(it.window, true)
                it.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
            }
        }
    }

    DisposableEffect(fullScreen, activity) {
        val currentActivity = activity
        val window = currentActivity?.window
        var orientationListener: OrientationEventListener? = null
        if (currentActivity != null && window != null) {
            val controller = WindowInsetsControllerCompat(window, window.decorView)
            if (fullScreen) {
                if (currentActivity.resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE) {
                    currentActivity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_FULL_SENSOR
                } else {
                    currentActivity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
                    orientationListener = object : OrientationEventListener(currentActivity) {
                        private var startingOrientation: Int? = null
                        override fun onOrientationChanged(orientation: Int) {
                            if (orientation == ORIENTATION_UNKNOWN) return
                            val current = when {
                                orientation >= 315 || orientation < 45 -> 0
                                orientation < 135 -> 90
                                orientation < 225 -> 180
                                else -> 270
                            }
                            if (startingOrientation == null) startingOrientation = current
                            else if (current != startingOrientation) {
                                currentActivity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_FULL_SENSOR
                                disable()
                            }
                        }
                    }.also { it.enable() }
                }
                WindowCompat.setDecorFitsSystemWindows(window, false)
                controller.hide(WindowInsetsCompat.Type.systemBars())
                controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            } else {
                controller.show(WindowInsetsCompat.Type.systemBars())
                WindowCompat.setDecorFitsSystemWindows(window, true)
                currentActivity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
            }
        }
        onDispose { orientationListener?.disable() }
    }

    BackHandler(enabled = fullScreen) { fullScreen = false }

    Column(Modifier.fillMaxSize().background(YtBlack)) {
        if (!fullScreen) {
            YtTopBar(
                onSearch = { tab = "BUSCAR" },
                onProfile = { tab = "FAVORITOS" }
            )
        }

        when (tab) {
            "INICIO" -> {
                val categories = listOf("Todo", "Música", "Videojuegos", "Noticias", "Directo", "Podcasts", "Deportes", "Cocina")
                if (!fullScreen) {
                    Row(
                        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(start = 12.dp, bottom = 10.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        categories.forEach { category ->
                            val selected = selectedCategory == category
                            Surface(
                                color = if (selected) Color.White else YtSurface,
                                shape = RoundedCornerShape(8.dp),
                                modifier = Modifier.clickable {
                                    selectedCategory = category
                                    if (category != "Todo") vm.search(category)
                                }
                            ) {
                                Text(category, color = if (selected) Color.Black else Color.White,
                                    style = MaterialTheme.typography.labelLarge,
                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 9.dp))
                            }
                        }
                    }
                }
                if (results.isEmpty()) {
                    LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(bottom = 12.dp)) {
                        item {
                            Column(Modifier.fillMaxWidth().padding(horizontal = 22.dp, vertical = 54.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                                Box(Modifier.size(68.dp).clip(CircleShape).background(YtSurface), contentAlignment = Alignment.Center) {
                                    Text("▶", color = YtRed, style = MaterialTheme.typography.headlineLarge)
                                }
                                Spacer(Modifier.height(18.dp))
                                Text("¿Qué quieres ver hoy?", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                                Spacer(Modifier.height(7.dp))
                                Text("Busca vídeos o elige una categoría para empezar.", color = YtMuted)
                                Spacer(Modifier.height(18.dp))
                                Button(onClick = { tab = "BUSCAR" }, shape = RoundedCornerShape(20.dp)) { Text("Buscar vídeos") }
                            }
                        }
                    }
                } else {
                    LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(bottom = 12.dp)) {
                        items(results, key = { it.videoId }) { result ->
                            VideoFeedCard(
                                videoId = result.videoId,
                                title = result.title,
                                channel = result.channel,
                                onClick = {
                                    val link = "https://youtu.be/${result.videoId}"
                                    vm.openFromLibrary(link)
                                    vm.play()
                                    tab = "REPRODUCTOR"
                                }
                            )
                        }
                    }
                }
            }
            "BUSCAR" -> {
                Column(Modifier.fillMaxSize()) {
                    Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        OutlinedTextField(
                            value = query,
                            onValueChange = { query = it },
                            modifier = Modifier.weight(1f),
                            singleLine = true,
                            shape = RoundedCornerShape(24.dp),
                            placeholder = { Text("Buscar en YouTube") }
                        )
                        Spacer(Modifier.width(8.dp))
                        FilledIconButton(onClick = { vm.search(query) }) { Text("⌕", style = MaterialTheme.typography.titleLarge) }
                    }
                    Text(status, color = YtMuted, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp))
                    LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(bottom = 12.dp)) {
                        items(results, key = { it.videoId }) { result ->
                            VideoFeedCard(result.videoId, result.title, result.channel) {
                                val link = "https://youtu.be/${result.videoId}"
                                vm.openFromLibrary(link); vm.play(); tab = "REPRODUCTOR"
                            }
                        }
                    }
                }
            }
            "REPRODUCTOR" -> {
                Column(Modifier.fillMaxSize().padding(if (fullScreen) 0.dp else 12.dp)) {
                    if (!fullScreen) {
                        OutlinedTextField(value = url, onValueChange = vm::setUrl, label = { Text("URL del vídeo") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
                        Spacer(Modifier.height(8.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(onClick = { vm.play() }) { Text("REPRODUCIR") }
                            OutlinedButton(onClick = vm::toggleFavorite) { Text(if (isFavorite) "GUARDADO" else "GUARDAR") }
                        }
                        Text(status, color = YtMuted, modifier = Modifier.padding(vertical = 8.dp))
                    }
                    val yt = youtubeId
                    if (yt != null) {
                        AndroidView(
                            modifier = if (fullScreen) Modifier.fillMaxSize()
                                else Modifier.fillMaxWidth().weight(1f),
                            factory = { ctx ->
                                createMiTubePlayerWebView(ctx, yt).apply { tag = "$PLAYER_PAGE?v=$yt" }
                            },
                            update = { webView ->
                                val expected = "$PLAYER_PAGE?v=$yt"
                                if (webView.tag != expected) {
                                    webView.tag = expected
                                    webView.loadUrl(expected)
                                }
                            }
                        )
                        if (!fullScreen) {
                            Text(
                                "Bloqueo de anuncios y rastreadores activo · SponsorBlock en los segmentos compatibles",
                                color = YtMuted,
                                style = MaterialTheme.typography.bodySmall,
                                modifier = Modifier.padding(top = 8.dp)
                            )
                        }
                    } else {
                        AndroidView(
                            modifier = if (fullScreen) Modifier.fillMaxSize() else Modifier.fillMaxWidth().height(230.dp),
                            factory = { ctx -> PlayerView(ctx).apply { player = ctrl; useController = true; controllerAutoShow = true; setShowBuffering(PlayerView.SHOW_BUFFERING_ALWAYS) } },
                            update = { it.player = ctrl }
                        )
                        if (!fullScreen) {
                            Button(onClick = { fullScreen = true }, enabled = hasMedia, modifier = Modifier.fillMaxWidth()) { Text("⛶  PANTALLA COMPLETA") }
                            Text("Volumen: ${(volume * 100).toInt()}%")
                            Slider(value = volume, onValueChange = vm::setVolume, valueRange = 0f..1f)
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text("Velocidad: ${speed}x", Modifier.weight(1f))
                                Box {
                                    OutlinedButton(onClick = { speedMenu = true }) { Text("CAMBIAR") }
                                    DropdownMenu(expanded = speedMenu, onDismissRequest = { speedMenu = false }) {
                                        listOf(0.25f, 0.5f, 0.75f, 1f, 1.25f, 1.5f, 1.75f, 2f).forEach { value ->
                                            DropdownMenuItem(text = { Text("${value}x") }, onClick = { vm.setSpeed(value); speedMenu = false })
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
            "FAVORITOS" -> {
                Column(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
                    Text("Vídeos guardados", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, modifier = Modifier.padding(vertical = 12.dp))
                    LazyColumn {
                        items(favorites, key = { it.mediaKey }) { item ->
                            LibraryRow(item.url, onOpen = { vm.openFromLibrary(item.url); tab = "REPRODUCTOR" }, onRemove = { vm.removeFavorite(item.mediaKey) })
                        }
                    }
                }
            }
            "HISTORIAL" -> {
                Column(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
                    Row(Modifier.fillMaxWidth().padding(vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text("Historial", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                        if (history.isNotEmpty()) TextButton(onClick = vm::clearHistory) { Text("BORRAR") }
                    }
                    LazyColumn {
                        items(history, key = { it.mediaKey }) { item ->
                            LibraryRow(item.url, onOpen = { vm.openFromLibrary(item.url); tab = "REPRODUCTOR" }, onRemove = { vm.removeHistory(item.mediaKey) })
                        }
                    }
                }
            }
        }

        if (!fullScreen) {
            NavigationBar(containerColor = YtBlack, contentColor = Color.White, tonalElevation = 0.dp) {
                val destinations = listOf(
                    Triple("INICIO", "⌂", "Inicio"),
                    Triple("BUSCAR", "⌕", "Buscar"),
                    Triple("REPRODUCTOR", "+", "Crear"),
                    Triple("FAVORITOS", "♡", "Suscripciones"),
                    Triple("HISTORIAL", "◉", "Tú")
                )
                destinations.forEach { (destination, symbol, label) ->
                    NavigationBarItem(
                        selected = tab == destination,
                        onClick = { tab = destination },
                        icon = { Text(symbol, style = MaterialTheme.typography.titleLarge) },
                        label = { Text(label, maxLines = 1) },
                        colors = NavigationBarItemDefaults.colors(selectedIconColor = Color.White, selectedTextColor = Color.White,
                            unselectedIconColor = YtMuted, unselectedTextColor = YtMuted, indicatorColor = YtSurface)
                    )
                }
            }
        }
    }
}

@Composable
private fun YtTopBar(onSearch: () -> Unit, onProfile: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().height(58.dp).padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(width = 31.dp, height = 22.dp).clip(RoundedCornerShape(7.dp)).background(YtRed), contentAlignment = Alignment.Center) {
                Text("▶", color = Color.White, style = MaterialTheme.typography.labelMedium)
            }
            Spacer(Modifier.width(7.dp))
            Text("MiTube", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.ExtraBold)
        }
        TextButton(onClick = onSearch, contentPadding = PaddingValues(horizontal = 8.dp)) { Text("⌕", style = MaterialTheme.typography.headlineSmall, color = Color.White) }
        TextButton(onClick = onProfile, contentPadding = PaddingValues(horizontal = 4.dp)) {
            Box(Modifier.size(30.dp).clip(CircleShape).background(Color(0xFF555555)), contentAlignment = Alignment.Center) { Text("M", color = Color.White, fontWeight = FontWeight.Bold) }
        }
    }
}

@Composable
private fun VideoFeedCard(videoId: String, title: String, channel: String, onClick: () -> Unit) {
    Column(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(bottom = 18.dp)) {
        Box {
            VideoThumbnail(
                url = "https://i.ytimg.com/vi/$videoId/hqdefault.jpg",
                modifier = Modifier.fillMaxWidth().aspectRatio(16f / 9f).clip(RoundedCornerShape(0.dp))
            )
        }
        Row(Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, top = 10.dp), verticalAlignment = Alignment.Top) {
            Box(Modifier.size(38.dp).clip(CircleShape).background(YtSurface), contentAlignment = Alignment.Center) {
                Text(channel.trim().take(1).uppercase().ifBlank { "▶" }, color = Color.White, fontWeight = FontWeight.Bold)
            }
            Spacer(Modifier.width(11.dp))
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis, color = Color.White)
                Spacer(Modifier.height(4.dp))
                Text(channel, style = MaterialTheme.typography.bodySmall, color = YtMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Text("⋮", color = YtMuted, style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(start = 8.dp))
        }
    }
}

@Composable
private fun LibraryRow(text: String, onOpen: () -> Unit, onRemove: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(vertical = 7.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
        Text(text, modifier = Modifier.weight(1f), maxLines = 2, overflow = TextOverflow.Ellipsis, color = Color.White)
        TextButton(onClick = onOpen) { Text("Abrir") }
        TextButton(onClick = onRemove) { Text("Quitar") }
    }
}
