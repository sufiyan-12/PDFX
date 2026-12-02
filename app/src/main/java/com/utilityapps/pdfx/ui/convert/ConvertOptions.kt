package com.utilityapps.pdfx.ui.convert

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.utilityapps.pdfx.R
import com.utilityapps.pdfx.engine.convert.ImgFormat
import com.utilityapps.pdfx.engine.convert.ResizeSpec
import com.utilityapps.pdfx.engine.convert.TextPdfOptions

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun <T> Chips(title: Int, items: List<Pair<T, String>>, selected: T, onSelect: (T) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(stringResource(title))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) { items.forEach { (v, l) -> FilterChip(selected == v, { onSelect(v) }, { Text(l) }) } }
    }
}

@Composable
fun TextPdfOptionsUi(o: TextPdfOptions, onChange: (TextPdfOptions) -> Unit, modifier: Modifier = Modifier) = Column(modifier, Arrangement.spacedBy(16.dp)) {
    Chips(R.string.cv_page_size, listOf(true to "A4", false to "Letter"), o.pageWidthPt == 595) {
        onChange(if (it) o.copy(pageWidthPt = 595, pageHeightPt = 842) else o.copy(pageWidthPt = 612, pageHeightPt = 792))
    }
    Chips(R.string.cv_font_size, listOf(10f, 12f, 14f, 18f).map { it to "${it.toInt()}" }, o.fontSizePt) { onChange(o.copy(fontSizePt = it)) }
    Chips(R.string.cv_margin, listOf(24 to stringResource(R.string.cv_small), 40 to stringResource(R.string.cv_normal), 64 to stringResource(R.string.cv_wide)), o.marginPt) { onChange(o.copy(marginPt = it)) }
}

/** Target size in KB; presets are ImageTools.SizePresetsKb (1024 = 1 MB). */
@Composable
fun CompressTargetUi(kb: Int, onChange: (Int) -> Unit, modifier: Modifier = Modifier) = Column(modifier) {
    Chips(R.string.cv_under, listOf(20, 50, 100, 200, 500, 1024).map { it to if (it == 1024) "1 MB" else "$it KB" }, kb, onChange)
}

@Composable
fun ResizeUi(spec: ResizeSpec, onChange: (ResizeSpec) -> Unit, modifier: Modifier = Modifier) = Column(modifier, Arrangement.spacedBy(16.dp)) {
    Chips(R.string.cv_longest_side, listOf(640, 1080, 1920, 3000).map { ResizeSpec.LongestSide(it) as ResizeSpec to "$it px" }, spec, onChange)
    Chips(R.string.cv_percent, listOf(75, 50, 25).map { ResizeSpec.Percent(it) as ResizeSpec to "$it%" }, spec, onChange)
}

@Composable
fun FormatUi(f: ImgFormat, onChange: (ImgFormat) -> Unit, modifier: Modifier = Modifier) = Column(modifier) {
    Chips(R.string.cv_format, ImgFormat.entries.map { it to it.name }, f, onChange)
}
