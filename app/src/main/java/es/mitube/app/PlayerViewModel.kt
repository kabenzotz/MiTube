package es.mitube.app

import android.app.Application
import android.content.ComponentName
import android.net.Uri
import androidx.core.content.ContextCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import es.mitube.app.data.FavoriteEntity
import es.mitube.app.data.HistoryEntity
import es.mitube.app.data.LibraryRepository
import es.mitube.app.data.MiTubeDatabase
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/**
 * Estado de la aplicación. Sobrevive a rotaciones y a la recreación de la Activity.
 * El audio/vídeo directo lo reproduce PlaybackService; aquí solo hay un MediaController.
 */
class PlayerViewModel(app: Application) : AndroidViewModel(app) {

    private val repo = LibraryRepository(MiTubeDatabase.create(app))

    private val _controller = MutableStateFlow<MediaController?>(null)
    val controller: StateFlow<MediaController?> = _controller.asStateFlow()

    private val _results = MutableStateFlow<List<YouTubeResult>>(emptyList())
    val results: StateFlow<List<YouTubeResult>> = _results.asStateFlow()

    private val _url = MutableStateFlow("")
    val url: StateFlow<String> = _url.asStateFlow()

    private val _status = MutableStateFlow("Listo para reproducir")
    val status: StateFlow<String> = _status.asStateFlow()

    private val _youtubeId = MutableStateFlow<String?>(null)
    val youtubeId: StateFlow<String?> = _youtubeId.asStateFlow()

    private val _hasMedia = MutableStateFlow(false)
    val hasMedia: StateFlow<Boolean> = _hasMedia.asStateFlow()

    private val _volume = MutableStateFlow(1f)
    val volume: StateFlow<Float> = _volume.asStateFlow()

    private val _speed = MutableStateFlow(1f)
    val speed: StateFlow<Float> = _speed.asStateFlow()

    val favorites: StateFlow<List<FavoriteEntity>> =
        repo.favorites.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val history: StateFlow<List<HistoryEntity>> =
        repo.history.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    init {
        val token = SessionToken(app, ComponentName(app, PlaybackService::class.java))
        val future = MediaController.Builder(app, token).buildAsync()
        future.addListener({
            val c = future.get()
            c.addListener(buildListener(c))
            _hasMedia.value = c.mediaItemCount > 0
            _controller.value = c
        }, ContextCompat.getMainExecutor(app))
    }

    private fun buildListener(c: MediaController) = object : Player.Listener {

        override fun onPlaybackStateChanged(playbackState: Int) {
            _hasMedia.value = c.mediaItemCount > 0
            when (playbackState) {
                Player.STATE_BUFFERING -> _status.value = "Cargando vídeo..."
                Player.STATE_READY -> _status.value = "Vídeo preparado"
                Player.STATE_ENDED -> _status.value = "Reproducción finalizada"
                Player.STATE_IDLE -> {
                    val error = c.playerError
                    _status.value = if (error != null) {
                        "Error al reproducir: ${error.errorCodeName}"
                    } else {
                        "Esperando contenido"
                    }
                }
            }
        }

        override fun onPlayerError(error: PlaybackException) {
            _status.value = "Error al reproducir: ${error.errorCodeName}"
        }

        override fun onIsPlayingChanged(isPlaying: Boolean) {
            if (isPlaying) _status.value = "Reproduciendo"
        }

        override fun onRenderedFirstFrame() {
            _status.value = "Vídeo en pantalla"
        }
    }

    fun setUrl(value: String) {
        _url.value = value
    }

    fun openFromLibrary(value: String) {
        _url.value = value
    }

    fun search(query: String) {
        val q = query.trim()
        if (q.isBlank()) {
            _status.value = "Escribe algo para buscar"
            return
        }
        viewModelScope.launch {
            _status.value = "Buscando..."
            try {
                _results.value = YouTubeSearch.search(q, BuildConfig.YOUTUBE_API_KEY)
                _status.value = "${_results.value.size} resultados"
            } catch (e: Exception) {
                _results.value = emptyList()
                _status.value = e.message ?: "Error de búsqueda"
            }
        }
    }

    fun setStatus(value: String) {
        _status.value = value
    }

    /** Reproduce la URL indicada. Los enlaces de YouTube los abre la Activity en una pestaña. */
    fun play() {
        val c = _controller.value ?: run {
            _status.value = "Iniciando reproductor..."
            return
        }
        val candidate = _url.value.trim()
        if (candidate.isBlank()) {
            _status.value = "Introduce una URL"
            return
        }

        val videoId = extractYouTubeId(candidate)
        if (videoId != null) {
            c.pause()
            _youtubeId.value = videoId
            _status.value = "Abriendo YouTube..."
            recordPlay(candidate)
            return
        }

        _youtubeId.value = null

        val uri = Uri.parse(candidate)
        if (uri.scheme != "http" && uri.scheme != "https") {
            _status.value = "URL no válida"
            return
        }

        try {
            c.stop()
            c.clearMediaItems()
            c.setMediaItem(MediaItem.fromUri(candidate))
            _status.value = "Preparando vídeo..."
            c.prepare()
            c.playWhenReady = true
            recordPlay(candidate)
        } catch (e: Exception) {
            _status.value = "Error: ${e.message}"
        }
    }

    fun toggleFavorite() {
        val candidate = _url.value.trim()
        if (candidate.isBlank()) {
            _status.value = "Introduce una URL"
            return
        }
        viewModelScope.launch {
            val saved = repo.toggleFavorite(mediaKeyFor(candidate), candidate)
            _status.value = if (saved) "Añadido a favoritos" else "Quitado de favoritos"
        }
    }

    fun removeFavorite(key: String) {
        viewModelScope.launch { repo.removeFavorite(key) }
    }

    fun removeHistory(key: String) {
        viewModelScope.launch { repo.removeHistory(key) }
    }

    fun clearHistory() {
        viewModelScope.launch { repo.clearHistory() }
    }

    fun setVolume(value: Float) {
        _volume.value = value
        _controller.value?.volume = value
    }

    fun setSpeed(value: Float) {
        _speed.value = value
        _controller.value?.setPlaybackSpeed(value)
    }

    fun pause() {
        _controller.value?.pause()
    }

    private fun recordPlay(candidate: String) {
        viewModelScope.launch { repo.recordPlay(mediaKeyFor(candidate), candidate) }
    }

    override fun onCleared() {
        // Solo se desconecta el controlador; el servicio sigue vivo para la reproducción.
        _controller.value?.release()
        super.onCleared()
    }
}
