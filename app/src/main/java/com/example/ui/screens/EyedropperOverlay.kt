package com.example.ui.screens

import android.graphics.Bitmap
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Colorize
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.ui.theme.JetBrainsMonoFamily

/**
 * #68: Interactive CSS Eyedropper / Color Picker over a captured WebView viewport bitmap.
 */
@Composable
fun EyedropperOverlayDialog(
    bitmap: Bitmap,
    onCopyHex: (String) -> Unit,
    onDismiss: () -> Unit
) {
    var boxSize by remember { mutableStateOf(IntSize(1, 1)) }
    var pointerPos by remember { mutableStateOf(Offset(0.5f, 0.5f)) } // normalized [0..1]
    var sampledColorInt by remember(bitmap) {
        mutableStateOf(bitmap.getPixel(bitmap.width / 2, bitmap.height / 2))
    }

    fun updateSample(offsetPx: Offset) {
        val normX = (offsetPx.x / boxSize.width.coerceAtLeast(1)).coerceIn(0f, 0.999f)
        val normY = (offsetPx.y / boxSize.height.coerceAtLeast(1)).coerceIn(0f, 0.999f)
        pointerPos = Offset(normX, normY)
        val px = (normX * bitmap.width).toInt().coerceIn(0, bitmap.width - 1)
        val py = (normY * bitmap.height).toInt().coerceIn(0, bitmap.height - 1)
        sampledColorInt = bitmap.getPixel(px, py)
    }

    val hexString = remember(sampledColorInt) {
        String.format("#%06X", 0xFFFFFF and sampledColorInt)
    }
    val rgbString = remember(sampledColorInt) {
        val r = android.graphics.Color.red(sampledColorInt)
        val g = android.graphics.Color.green(sampledColorInt)
        val b = android.graphics.Color.blue(sampledColorInt)
        "rgb($r, $g, $b)"
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black)
                .statusBarsPadding()
                .navigationBarsPadding()
        ) {
            Image(
                bitmap = bitmap.asImageBitmap(),
                contentDescription = "Pipette couleur",
                contentScale = ContentScale.FillBounds,
                modifier = Modifier
                    .fillMaxSize()
                    .onSizeChanged { boxSize = it }
                    .pointerInput(Unit) {
                        detectTapGestures { offset -> updateSample(offset) }
                    }
                    .pointerInput(Unit) {
                        detectDragGestures { change, _ ->
                            change.consume()
                            updateSample(change.position)
                        }
                    }
            )

            Canvas(modifier = Modifier.fillMaxSize()) {
                val cx = pointerPos.x * size.width
                val cy = pointerPos.y * size.height
                drawCircle(
                    color = Color(sampledColorInt),
                    radius = 28f,
                    center = Offset(cx, cy)
                )
                drawCircle(
                    color = Color.White,
                    radius = 30f,
                    center = Offset(cx, cy),
                    style = Stroke(width = 4f)
                )
                drawCircle(
                    color = Color.Black,
                    radius = 33f,
                    center = Offset(cx, cy),
                    style = Stroke(width = 2f)
                )
            }

            Surface(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .padding(16.dp),
                shape = RoundedCornerShape(22.dp),
                color = MaterialTheme.colorScheme.surface,
                tonalElevation = 8.dp,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
            ) {
                Row(
                    modifier = Modifier.padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(44.dp)
                            .clip(CircleShape)
                            .background(Color(sampledColorInt))
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(Icons.Default.Colorize, null, modifier = Modifier.size(16.dp))
                            Text(
                                text = hexString,
                                fontFamily = JetBrainsMonoFamily,
                                fontWeight = FontWeight.Bold,
                                style = MaterialTheme.typography.titleMedium
                            )
                        }
                        Text(
                            text = "$rgbString • Touchez ou glissez sur la page",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Button(
                        onClick = { onCopyHex(hexString) },
                        modifier = Modifier.testTag("eyedropper_copy_btn")
                    ) {
                        Icon(Icons.Default.ContentCopy, null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.size(4.dp))
                        Text("Copier")
                    }
                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier.testTag("eyedropper_close_btn")
                    ) {
                        Icon(Icons.Default.Close, contentDescription = "Fermer la pipette")
                    }
                }
            }
        }
    }
}
