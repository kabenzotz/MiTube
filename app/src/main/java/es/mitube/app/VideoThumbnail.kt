package es.mitube.app

import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.URL

private sealed interface ThumbState {
    data object Loading : ThumbState
    data class Ok(val bitmap: ImageBitmap) : ThumbState
    data class Error(val message: String) : ThumbState
}

/** Carátula de un vídeo. Si falla, muestra el motivo en vez de dejar el hueco vacío. */
@Composable
fun VideoThumbnail(url: String, modifier: Modifier = Modifier) {
    val state by produceState<ThumbState>(initialValue = ThumbState.Loading, key1 = url) {
        value = withContext(Dispatchers.IO) {
            try {
                val bmp = URL(url).openStream().use { BitmapFactory.decodeStream(it) }
                if (bmp != null) ThumbState.Ok(bmp.asImageBitmap())
                else ThumbState.Error("imagen no válida")
            } catch (e: Exception) {
                ThumbState.Error("${e.javaClass.simpleName}: ${e.message}")
            }
        }
    }

    Box(
        modifier = modifier.background(Color(0xFF2A2A2A)),
        contentAlignment = Alignment.Center
    ) {
        when (val s = state) {
            is ThumbState.Ok -> Image(
                bitmap = s.bitmap,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
            is ThumbState.Error -> Text(
                text = "Sin carátula: ${s.message}",
                color = Color.White,
                fontSize = 11.sp,
                textAlign = TextAlign.Center
            )
            ThumbState.Loading -> Unit
        }
    }
}
