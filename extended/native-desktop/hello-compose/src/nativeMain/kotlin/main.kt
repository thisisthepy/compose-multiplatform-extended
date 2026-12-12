package hellocompose

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicText
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.renderComposeScene
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.usePinned
import org.jetbrains.skia.Bitmap
import org.jetbrains.skia.EncodedImageFormat
import platform.posix.fclose
import platform.posix.fopen
import platform.posix.fwrite

private const val WIDTH = 480
private const val HEIGHT = 120

/**
 * Composes a line of text off screen and counts the pixels it inked.
 *
 * Text is the part of Compose that reaches furthest into the native code: a font manager, a
 * shaper and Skia's raster backend. When that half of the program is missing or linked wrong,
 * the program fails to link, crashes on the first draw, or draws nothing; this catches all three.
 */
fun main(args: Array<String>) {
    val image = renderComposeScene(WIDTH, HEIGHT) {
        Column(Modifier.fillMaxSize().background(Color.White).padding(16.dp)) {
            BasicText("Compose, linked by MSVC", style = TextStyle(color = Color.Black, fontSize = 32.sp))
        }
    }
    val bitmap = Bitmap.makeFromImage(image)
    var inked = 0
    for (y in 0 until HEIGHT) for (x in 0 until WIDTH) {
        val argb = bitmap.getColor(x, y)
        val luminance = ((argb shr 16 and 0xFF) + (argb shr 8 and 0xFF) + (argb and 0xFF)) / 3
        if (luminance < 128) inked++
    }
    println("hello from Compose on Kotlin/Native: ${WIDTH}x$HEIGHT, $inked dark pixels")

    args.indexOf("--png").takeIf { it >= 0 && it + 1 < args.size }?.let { writePng(image.encodeToData(EncodedImageFormat.PNG)!!.bytes, args[it + 1]) }

    if (args.contains("--self-check")) {
        // A 32 sp line of 23 characters inks a few thousand pixels; a blank or failed draw inks none.
        check(inked > 1000) { "the text inked $inked dark pixels, expected more than 1000" }
        println("self-check ok")
    }
}

@OptIn(ExperimentalForeignApi::class)
private fun writePng(bytes: ByteArray, path: String) {
    val file = fopen(path, "wb") ?: error("cannot open $path")
    try {
        bytes.usePinned { fwrite(it.addressOf(0), 1u, bytes.size.toULong(), file) }
    } finally {
        fclose(file)
    }
    println("wrote $path")
}
