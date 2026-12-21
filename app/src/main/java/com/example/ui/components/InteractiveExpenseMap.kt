package com.example.ui.components

import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.LruCache
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.LocationOn
import androidx.compose.material.icons.rounded.MyLocation
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.example.data.ExpenseItem
import com.example.ui.theme.AmountRowStyle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.TimeUnit
import kotlin.math.PI
import kotlin.math.atan
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.ln
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sinh
import kotlin.math.tan

private object MapTileCache {
    private val client = OkHttpClient.Builder()
        .connectTimeout(6, TimeUnit.SECONDS)
        .readTimeout(8, TimeUnit.SECONDS)
        .build()

    private val memoryCache = object : LruCache<String, Bitmap>(64) {}

    suspend fun fetchTile(dark: Boolean, z: Int, x: Int, y: Int): Bitmap? {
        val style = if (dark) "dark_all" else "rastertiles/voyager"
        val key = "$style/$z/$x/$y"
        memoryCache.get(key)?.let { return it }
        return withContext(Dispatchers.IO) {
            try {
                val url = "https://basemaps.cartocdn.com/$style/$z/$x/$y.png"
                val request = Request.Builder()
                    .url(url)
                    .header("User-Agent", "DayLedger/1.0 (Android)")
                    .build()
                client.newCall(request).execute().use { resp ->
                    if (!resp.isSuccessful) return@withContext null
                    val bytes = resp.body?.bytes() ?: return@withContext null
                    val bmp = BitmapFactory.decodeByteArray(bytes, 0, bytes.size) ?: return@withContext null
                    memoryCache.put(key, bmp)
                    bmp
                }
            } catch (_: Exception) {
                null
            }
        }
    }
}

private const val TILE_SIZE = 256.0

private fun latToWorldY(lat: Double, zoom: Int): Double {
    val clamped = lat.coerceIn(-85.0511, 85.0511)
    val rad = Math.toRadians(clamped)
    val n = 2.0.pow(zoom.toDouble())
    return (1.0 - ln(tan(rad) + 1.0 / cos(rad)) / PI) / 2.0 * n * TILE_SIZE
}

private fun lngToWorldX(lng: Double, zoom: Int): Double {
    val n = 2.0.pow(zoom.toDouble())
    return (lng + 180.0) / 360.0 * n * TILE_SIZE
}

private fun worldXToLng(wx: Double, zoom: Int): Double {
    val n = 2.0.pow(zoom.toDouble())
    return (wx / (n * TILE_SIZE)) * 360.0 - 180.0
}

private fun worldYToLat(wy: Double, zoom: Int): Double {
    val n = 2.0.pow(zoom.toDouble())
    val merc = PI * (1.0 - 2.0 * (wy / (n * TILE_SIZE)))
    return Math.toDegrees(atan(sinh(merc)))
}

@Composable
fun InteractiveExpenseMap(
    expenses: List<ExpenseItem>,
    darkTheme: Boolean,
    defaultCurrency: String,
    selectedExpense: ExpenseItem?,
    onSelectExpense: (ExpenseItem?) -> Unit,
    modifier: Modifier = Modifier,
) {
    val mapped = remember(expenses) { expenses.filter { it.hasLocation } }
    val context = LocalContext.current
    val density = LocalDensity.current

    var zoom by remember { mutableIntStateOf(if (mapped.size == 1) 14 else 11) }
    var centerLat by remember {
        mutableDoubleStateOf(mapped.firstOrNull()?.latitude ?: 37.7749)
    }
    var centerLng by remember {
        mutableDoubleStateOf(mapped.firstOrNull()?.longitude ?: -122.4194)
    }

    // Re-center when user taps an expense chip externally
    LaunchedEffect(selectedExpense?.id) {
        if (selectedExpense != null && selectedExpense.hasLocation) {
            centerLat = selectedExpense.latitude!!
            centerLng = selectedExpense.longitude!!
            if (zoom < 12) zoom = 13
        }
    }

    fun recenterToAll() {
        if (mapped.isEmpty()) return
        centerLat = mapped.mapNotNull { it.latitude }.average()
        centerLng = mapped.mapNotNull { it.longitude }.average()
        zoom = if (mapped.size == 1) 14 else {
            val latSpan = (mapped.mapNotNull { it.latitude }.max() - mapped.mapNotNull { it.latitude }.min())
            val lngSpan = (mapped.mapNotNull { it.longitude }.max() - mapped.mapNotNull { it.longitude }.min())
            val span = maxOf(latSpan, lngSpan)
            when {
                span < 0.01 -> 14
                span < 0.05 -> 13
                span < 0.15 -> 11
                span < 0.6 -> 9
                span < 3.0 -> 7
                else -> 4
            }
        }
    }

    LaunchedEffect(mapped.size) {
        if (mapped.isNotEmpty() && selectedExpense == null) {
            recenterToAll()
        }
    }

    val tileBitmaps = remember(darkTheme) { mutableStateMapOf<String, Bitmap>() }
    val bgColor = if (darkTheme) Color(0xFF0E141B) else Color(0xFFECEFE9)
    val gridColor = if (darkTheme) Color(0xFF1F2A36) else Color(0xFFD6DDD2)

    BoxWithConstraints(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(22.dp))
            .background(bgColor)
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(22.dp))
            .pointerInput(zoom) {
                detectTransformGestures { _, pan, gestureZoom, _ ->
                    val wx = lngToWorldX(centerLng, zoom) - pan.x.toDouble()
                    val wy = latToWorldY(centerLat, zoom) - pan.y.toDouble()
                    val maxWorld = TILE_SIZE * 2.0.pow(zoom.toDouble())
                    centerLng = worldXToLng(((wx % maxWorld) + maxWorld) % maxWorld, zoom)
                    centerLat = worldYToLat(wy.coerceIn(0.0, maxWorld), zoom).coerceIn(-82.0, 82.0)

                    if (gestureZoom > 1.18f && zoom < 18) {
                        zoom += 1
                    } else if (gestureZoom < 0.84f && zoom > 2) {
                        zoom -= 1
                    }
                }
            }
    ) {
        val widthPx = with(density) { maxWidth.toPx() }.toDouble()
        val heightPx = with(density) { maxHeight.toPx() }.toDouble()
        val centerWx = lngToWorldX(centerLng, zoom)
        val centerWy = latToWorldY(centerLat, zoom)
        val topLeftWx = centerWx - widthPx / 2.0
        val topLeftWy = centerWy - heightPx / 2.0
        val maxTiles = 1 shl zoom

        val minTx = floor(topLeftWx / TILE_SIZE).toInt()
        val maxTx = floor((topLeftWx + widthPx) / TILE_SIZE).toInt()
        val minTy = floor(topLeftWy / TILE_SIZE).toInt().coerceAtLeast(0)
        val maxTy = floor((topLeftWy + heightPx) / TILE_SIZE).toInt().coerceAtMost(maxTiles - 1)

        // Fetch visible tiles
        LaunchedEffect(darkTheme, zoom, minTx, maxTx, minTy, maxTy) {
            for (tx in minTx..maxTx) {
                val wrappedTx = ((tx % maxTiles) + maxTiles) % maxTiles
                for (ty in minTy..maxTy) {
                    val key = "$darkTheme/$zoom/$wrappedTx/$ty"
                    if (!tileBitmaps.containsKey(key)) {
                        val bmp = MapTileCache.fetchTile(darkTheme, zoom, wrappedTx, ty)
                        if (bmp != null) {
                            tileBitmaps[key] = bmp
                        }
                    }
                }
            }
        }

        // Raster tile + subtle fallback cartographic grid Canvas
        Canvas(modifier = Modifier.fillMaxSize()) {
            // Subtle contour/grid lines when tiles haven't loaded yet
            val dash = PathEffect.dashPathEffect(floatArrayOf(6f, 8f), 0f)
            val step = 64f
            var gx = (-(topLeftWx % step)).toFloat()
            while (gx < size.width) {
                drawLine(gridColor, Offset(gx, 0f), Offset(gx, size.height), strokeWidth = 1f, pathEffect = dash)
                gx += step
            }
            var gy = (-(topLeftWy % step)).toFloat()
            while (gy < size.height) {
                drawLine(gridColor, Offset(0f, gy), Offset(size.width, gy), strokeWidth = 1f, pathEffect = dash)
                gy += step
            }

            // Draw cached CartoDB map tiles
            for (tx in minTx..maxTx) {
                val wrappedTx = ((tx % maxTiles) + maxTiles) % maxTiles
                for (ty in minTy..maxTy) {
                    val key = "$darkTheme/$zoom/$wrappedTx/$ty"
                    val bmp = tileBitmaps[key] ?: continue
                    val drawX = (tx * TILE_SIZE - topLeftWx).roundToInt()
                    val drawY = (ty * TILE_SIZE - topLeftWy).roundToInt()
                    drawImage(
                        image = bmp.asImageBitmap(),
                        dstOffset = IntOffset(drawX, drawY),
                        dstSize = IntSize(TILE_SIZE.roundToInt() + 1, TILE_SIZE.roundToInt() + 1)
                    )
                }
            }
        }

        // Interactive Expense Pins
        mapped.forEach { expense ->
            val lat = expense.latitude ?: return@forEach
            val lng = expense.longitude ?: return@forEach
            val px = lngToWorldX(lng, zoom) - topLeftWx
            val py = latToWorldY(lat, zoom) - topLeftWy
            if (px in -48.0..(widthPx + 48.0) && py in -48.0..(heightPx + 48.0)) {
                val isSelected = selectedExpense?.id == expense.id
                val pinColor = expense.categoryEnum.color
                val xDp = with(density) { (px.toFloat()).toDp() }
                val yDp = with(density) { (py.toFloat()).toDp() }

                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .offset(x = xDp - 24.dp, y = yDp - 24.dp)
                        .size(48.dp)
                        .clickable { onSelectExpense(if (isSelected) null else expense) }
                        .testTag("map_pin_${expense.id}")
                ) {
                    if (isSelected) {
                        Box(
                            modifier = Modifier
                                .size(38.dp)
                                .clip(CircleShape)
                                .background(pinColor.copy(alpha = 0.28f))
                        )
                    }
                    Surface(
                        color = pinColor,
                        shape = CircleShape,
                        shadowElevation = if (isSelected) 8.dp else 4.dp,
                        modifier = Modifier
                            .size(if (isSelected) 24.dp else 18.dp)
                            .border(2.5.dp, Color.White, CircleShape)
                    ) {}
                }
            }
        }

        // Top-left live stats badge
        Surface(
            color = MaterialTheme.colorScheme.surface.copy(alpha = 0.92f),
            shape = RoundedCornerShape(50),
            shadowElevation = 2.dp,
            modifier = Modifier
                .align(Alignment.TopStart)
                .padding(12.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.LocationOn,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    text = if (mapped.isEmpty()) "No pinned purchases yet" else "${mapped.size} pinned • z$zoom",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
        }

        // Right-side map zoom & recenter controls (48dp touch targets)
        Column(
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(12.dp)
        ) {
            Surface(
                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.94f),
                shape = RoundedCornerShape(14.dp),
                shadowElevation = 3.dp
            ) {
                Column {
                    IconButton(
                        onClick = { if (zoom < 18) zoom += 1 },
                        modifier = Modifier.testTag("map_zoom_in")
                    ) {
                        Icon(Icons.Rounded.Add, contentDescription = "Zoom in", modifier = Modifier.size(20.dp))
                    }
                    Box(
                        Modifier
                            .width(36.dp)
                            .height(1.dp)
                            .align(Alignment.CenterHorizontally)
                            .background(MaterialTheme.colorScheme.outlineVariant)
                    )
                    IconButton(
                        onClick = { if (zoom > 2) zoom -= 1 },
                        modifier = Modifier.testTag("map_zoom_out")
                    ) {
                        Icon(Icons.Rounded.Remove, contentDescription = "Zoom out", modifier = Modifier.size(20.dp))
                    }
                }
            }
            Surface(
                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.94f),
                shape = CircleShape,
                shadowElevation = 3.dp
            ) {
                IconButton(
                    onClick = { recenterToAll() },
                    modifier = Modifier.testTag("map_recenter")
                ) {
                    Icon(
                        Icons.Rounded.MyLocation,
                        contentDescription = "Fit all expenses on map",
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
        }

        // Bottom Selected Expense Detail Card
        AnimatedVisibility(
            visible = selectedExpense != null,
            enter = slideInVertically { it } + fadeIn(),
            exit = slideOutVertically { it } + fadeOut(),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .padding(12.dp)
        ) {
            selectedExpense?.let { exp ->
                Surface(
                    color = MaterialTheme.colorScheme.surface,
                    shape = RoundedCornerShape(18.dp),
                    shadowElevation = 8.dp,
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(18.dp))
                ) {
                    Column(modifier = Modifier.padding(14.dp)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .size(38.dp)
                                    .clip(RoundedCornerShape(11.dp))
                                    .background(exp.categoryEnum.color.copy(alpha = 0.16f))
                            ) {
                                Icon(
                                    imageVector = exp.categoryEnum.icon(),
                                    contentDescription = exp.category,
                                    tint = exp.categoryEnum.color,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                            Spacer(Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = exp.merchant,
                                    style = MaterialTheme.typography.titleMedium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "${exp.category} • ${formatShortDate(exp.spentAtMillis)}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Text(
                                text = formatMoney(exp.amount, exp.currency.ifBlank { defaultCurrency }),
                                style = AmountRowStyle,
                                color = MaterialTheme.colorScheme.primary
                            )
                            IconButton(onClick = { onSelectExpense(null) }) {
                                Icon(Icons.Rounded.Close, contentDescription = "Close pin details", modifier = Modifier.size(18.dp))
                            }
                        }
                        if (exp.locationName.isNotBlank()) {
                            Spacer(Modifier.height(6.dp))
                            Text(
                                text = exp.locationName,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Spacer(Modifier.height(8.dp))
                        Button(
                            onClick = {
                                val lat = exp.latitude ?: return@Button
                                val lng = exp.longitude ?: return@Button
                                val q = Uri.encode("${exp.merchant} ${exp.locationName}".trim())
                                val uri = Uri.parse("geo:$lat,$lng?q=$lat,$lng($q)")
                                val intent = Intent(Intent.ACTION_VIEW, uri).apply {
                                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                }
                                try {
                                    context.startActivity(intent)
                                } catch (_: Exception) {
                                    // No maps app installed
                                }
                            },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.primaryContainer,
                                contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                            ),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(Icons.AutoMirrored.Rounded.OpenInNew, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Open in Maps", fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }
        }
    }
}
