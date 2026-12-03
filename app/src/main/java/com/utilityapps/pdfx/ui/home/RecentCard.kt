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
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.Icon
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
fun RecentCard(f: LibFile, onLongClick: () -> Unit, modifier: Modifier = Modifier.width(132.dp), onClick: () -> Unit) {
    val bmp by produceState(thumbs.get(f.path), f.path) {
        if (value == null) value = withContext(Dispatchers.IO) { firstPage(f.path) }?.also { thumbs.put(f.path, it) }
    }
    val outline = MaterialTheme.colorScheme.outlineVariant
    Column(modifier.clip(RoundedCornerShape(16.dp)).combinedClickable(onLongClick = onLongClick, onClick = onClick), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Box(Modifier.fillMaxWidth().aspectRatio(1f / 1.414f).clip(RoundedCornerShape(12.dp)).background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .border(1.dp, outline, RoundedCornerShape(12.dp)), contentAlignment = Alignment.Center) {
            bmp?.let { Image(it.asImageBitmap(), f.name, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
                ?: Icon(painterResource(R.drawable.ic_document), null, Modifier.size(36.dp), tint = MaterialTheme.colorScheme.primary) // unrenderable (encrypted/damaged) or still loading
        }
        // minLines keeps every card the same height.
        Text(f.name, Modifier.padding(horizontal = 2.dp), style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Medium, color = MaterialTheme.colorScheme.onSurface, minLines = 2, maxLines = 2, overflow = TextOverflow.Ellipsis)
        if (f.size > 0) Text(Formatter.formatShortFileSize(LocalContext.current, f.size), Modifier.padding(horizontal = 2.dp), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
