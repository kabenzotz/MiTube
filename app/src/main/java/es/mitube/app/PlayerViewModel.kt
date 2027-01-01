package es.mitube.app

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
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
 * El reproductor de flujos directos vive aquí; el embed de YouTube es solo UI.
 */
class PlayerViewModel(app: Application) : AndroidViewModel(app) {

    private val repo = LibraryRepository(MiTubeDatabase.create(app))

    val player: ExoPlayer = ExoPlayer.Builder(app).build()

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
        player.addListener(object : Player.Listener {

            override fun onPlaybackStateChanged(playbackState: Int) {
                _hasMedia.value = player.mediaItemCount > 0
                when (playbackState) {
                    Player.STATE_BUFFERING -> _status.value = "Cargando vídeo..."
                    Player.STATE_READY -> _status.value = "Vídeo preparado"
                    Player.STATE_ENDED -> _status.value = "Reproducción finalizada"
                    Player.STATE_IDLE -> {
                        val error = player.playerError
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
        })
    }

    fun setStatus(value: String) {
        _status.value = value
    }

    fun setUrl(value: String) {
        _url.value = value
    }

    fun openFromLibrary(value: String) {
        _url.value = value
    }

    /** Reproduce la URL indicada. Devuelve sin efecto si no es válida. */
    fun play() {
        val candidate = _url.value.trim()
        if (candidate.isBlank()) {
            _status.value = "Introduce una URL"
            return
        }

        val videoId = extractYouTubeId(candidate)
        if (videoId != null) {
            player.pause()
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
            player.stop()
            player.clearMediaItems()
            player.setMediaItem(MediaItem.fromUri(candidate))
            _status.value = "Preparando vídeo..."
            player.prepare()
            player.playWhenReady = true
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
        player.volume = value
    }

    fun setSpeed(value: Float) {
        _speed.value = value
        player.setPlaybackSpeed(value)
    }

    fun pause() {
        player.pause()
    }

    private fun recordPlay(candidate: String) {
        viewModelScope.launch { repo.recordPlay(mediaKeyFor(candidate), candidate) }
    }

    override fun onCleared() {
        player.release()
        super.onCleared()
    }
}
