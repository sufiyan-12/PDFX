package com.utilityapps.pdfx.ui.home

import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import android.util.LruCache
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.BorderStroke
import androidx.compose.animation.core.*
import androidx.compose.foundation.Image
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import android.text.format.Formatter
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.utilityapps.pdfx.R
import com.utilityapps.pdfx.data.LibFile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

private val thumbs = LruCache<String, Bitmap>(32)

fun firstPage(path: String, width: Int = 360): Bitmap? = runCatching {
    ParcelFileDescriptor.open(File(path), ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
        PdfRenderer(pfd).use { r -> r.openPage(0).use { p ->
            Bitmap.createBitmap(width, width * p.height / p.width, Bitmap.Config.ARGB_8888).also { it.eraseColor(Color.WHITE); p.render(it, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY) }
        } }
    }
}.getOrNull() // encrypted or damaged PDFs fall back to the placeholder icon

/** First-page preview + name; tap opens the file. */
@Composable
@OptIn(ExperimentalFoundationApi::class)
fun RecentCard(f: LibFile, onLongClick: () -> Unit, onClick: () -> Unit) {
    val bmp by produceState(thumbs.get(f.path), f.path) {
        if (value == null) value = withContext(Dispatchers.IO) { firstPage(f.path) }?.also { thumbs.put(f.path, it) }
    }
    val primary = MaterialTheme.colorScheme.primary
    Card(Modifier.width(132.dp).combinedClickable(onLongClick = onLongClick, onClick = onClick), shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer), elevation = CardDefaults.cardElevation(6.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))) {
        Box(Modifier.fillMaxWidth().aspectRatio(1f / 1.414f).background(Brush.linearGradient(listOf(MaterialTheme.colorScheme.primaryContainer, MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.6f), MaterialTheme.colorScheme.surface))), contentAlignment = Alignment.Center) {
            bmp?.let { Image(it.asImageBitmap(), f.name, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
                ?: run {
                    // Soft rings + a breathing icon while the first page renders, or when it can't be rendered.
                    val t by rememberInfiniteTransition(label = "recent").animateFloat(0.9f, 1.1f, infiniteRepeatable(tween(900), RepeatMode.Reverse), label = "pulse")
                    Box(Modifier.size(96.dp).graphicsLayer { scaleX = t; scaleY = t }.background(primary.copy(alpha = 0.10f), CircleShape))
                    Box(Modifier.size(64.dp).graphicsLayer { scaleX = 2f - t; scaleY = 2f - t }.background(primary.copy(alpha = 0.14f), CircleShape))
                    Image(painterResource(R.drawable.ic_document), null, Modifier.size(36.dp).graphicsLayer { scaleX = t; scaleY = t })
                }
            if (f.size > 0) Text(Formatter.formatShortFileSize(LocalContext.current, f.size), Modifier.align(Alignment.TopEnd).padding(8.dp).background(MaterialTheme.colorScheme.surface.copy(alpha = 0.85f), RoundedCornerShape(8.dp)).padding(horizontal = 6.dp, vertical = 2.dp),
                style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Medium, color = MaterialTheme.colorScheme.onSurface)
            Text("PDF", Modifier.align(Alignment.TopStart).padding(8.dp).background(primary, RoundedCornerShape(8.dp)).padding(horizontal = 6.dp, vertical = 2.dp),
                style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onPrimary)
            // Fades in from the page so the 50% theme-colour band has no hard edge; minLines keeps every card the same height.
            Text(f.name, Modifier.align(Alignment.BottomCenter).fillMaxWidth().background(Brush.verticalGradient(listOf(androidx.compose.ui.graphics.Color.Transparent, primary.copy(alpha = 0.5f), primary.copy(alpha = 0.5f))))
                .padding(start = 10.dp, end = 10.dp, top = 18.dp, bottom = 8.dp),
                style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onPrimary, minLines = 2, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
    }
}
