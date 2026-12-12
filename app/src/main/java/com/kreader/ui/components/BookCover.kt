package com.kreader.ui.components

import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kreader.data.db.BookEntity
import com.kreader.ui.theme.LocalReaderColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/** Zero-saturation filter applied on top of covers as a final safety net (covers are stored gray already). */
private val GrayFilter = ColorFilter.colorMatrix(ColorMatrix().apply { setToSaturation(0f) })

/**
 * Book cover in grayscale. Without an embedded cover, draws a typographic placeholder
 * (title + format) like a plain cloth-bound book.
 */
@Composable
fun BookCover(book: BookEntity, modifier: Modifier = Modifier) {
    val colors = LocalReaderColors.current
    val shape = RoundedCornerShape(4.dp)
    val image by produceState<ImageBitmap?>(null, book.coverPath) {
        value = book.coverPath?.let { path ->
            withContext(Dispatchers.IO) {
                runCatching {
                    val f = File(path)
                    if (!f.exists()) null else BitmapFactory.decodeFile(path)?.asImageBitmap()
                }.getOrNull()
            }
        }
    }
    Box(
        modifier
            .aspectRatio(2f / 3f)
            .clip(shape)
            .background(colors.paper)
            .border(1.dp, colors.hairline, shape),
    ) {
        val img = image
        if (img != null) {
            Image(
                bitmap = img,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                colorFilter = if (colors.isDark) remember { invertedGray() } else GrayFilter,
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            Column(
                Modifier
                    .fillMaxSize()
                    .padding(10.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Box(Modifier.fillMaxWidth().height(1.dp).background(colors.secondaryInk))
                Text(
                    book.title,
                    fontFamily = FontFamily.Serif,
                    fontSize = 14.sp,
                    lineHeight = 17.sp,
                    textAlign = TextAlign.Center,
                    color = colors.ink,
                    maxLines = 5,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .weight(1f)
                        .padding(top = 14.dp),
                )
                Text(
                    book.format.name,
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.secondaryInk,
                )
                Box(Modifier.padding(top = 6.dp).fillMaxWidth().height(1.dp).background(colors.secondaryInk))
            }
        }
    }
}

/** Dark mode: show covers as inverted grayscale so they don't glare. */
private fun invertedGray(): ColorFilter {
    val m = ColorMatrix().apply { setToSaturation(0f) }
    val inv = ColorMatrix(
        floatArrayOf(
            -1f, 0f, 0f, 0f, 255f,
            0f, -1f, 0f, 0f, 255f,
            0f, 0f, -1f, 0f, 255f,
            0f, 0f, 0f, 1f, 0f,
        ),
    )
    m.timesAssign(inv)
    return ColorFilter.colorMatrix(m)
}

/** Thin monochrome progress bar. */
@Composable
fun ReadingProgressBar(progress: Float, modifier: Modifier = Modifier) {
    val colors = LocalReaderColors.current
    Box(
        modifier
            .fillMaxWidth()
            .height(3.dp)
            .clip(RoundedCornerShape(2.dp))
            .background(colors.hairline),
    ) {
        Box(
            Modifier
                .fillMaxWidth(progress.coerceIn(0f, 1f))
                .height(3.dp)
                .background(colors.ink),
        )
    }
}
