package com.exmore.app.vault

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Paint
import android.graphics.Typeface
import android.view.accessibility.AccessibilityManager
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.IntSize
import com.exmore.app.R
import kotlin.math.hypot
import kotlin.math.min
import kotlin.random.Random

private val PrismNavy = Color(0xFF081524)
private val PrismHighlight = Color(0xFF122A44)
private val PrismGold = Color(0xFFE9BC73)
private val PrismTeal = Color(0xFF86CFD7)
private const val SceneWidth = 720f
private const val SceneHeight = 1560f
private val NotesTap = Offset(650f, 127f)
private val ShortcutTap = Offset(358f, 654f)

@Composable
internal fun vaultPrismMotionAllowed(): Boolean {
    val context = LocalContext.current
    return remember(context) {
        ValueAnimator.areAnimatorsEnabled() &&
            (context.getSystemService(Context.ACCESSIBILITY_SERVICE) as? AccessibilityManager)
                ?.isTouchExplorationEnabled != true
    }
}

/**
 * Only synthetic, static artwork is painted here. The locked gate is kept out of
 * composition while the scene plays; nothing displayed or captured from either app.
 */
@Composable
internal fun VaultPreUnlockPrism(
    entry: VaultPrismEntry,
    notesDark: Boolean,
    onBack: () -> Unit,
    onFinished: () -> Unit,
) {
    val progress = remember { Animatable(0f) }
    val latestFinished = androidx.compose.runtime.rememberUpdatedState(onFinished)
    val glyph = painterResource(R.drawable.exmore_vault_glyph)
    val brand = painterResource(R.drawable.exmore_header_icon)
    val scene = remember(entry) { VaultPrismScene(entry) }
    val paints = remember { VaultPrismPaints() }
    val density = LocalDensity.current
    val direction = LocalLayoutDirection.current
    // Generate one small artwork-only buffer once. Each moving shard draws this synthetic
    // plate, avoiding hundreds of vector/text calls per frame. Never capture a live UI.
    val originArtwork = remember(scene, paints, notesDark, glyph, brand, density, direction) {
        val art = ImageBitmap(360, 780)
        CanvasDrawScope().draw(density, direction, androidx.compose.ui.graphics.Canvas(art), Size(360f, 780f)) {
            withTransform({ scale(.5f, .5f, Offset.Zero) }) {
                drawPrismOrigin(scene, paints, notesDark, glyph, brand, 1f)
            }
        }
        art
    }

    BackHandler(onBack = onBack)
    LaunchedEffect(progress) {
        progress.animateTo(
            VaultPrismTimeline.END_MS.toFloat(),
            animationSpec = tween(VaultPrismTimeline.END_MS, easing = LinearEasing),
        )
        latestFinished.value()
    }
    Canvas(
        Modifier.fillMaxSize()
            .testTag("vault_pre_unlock_prism")
            .clearAndSetSemantics { }
            .pointerInput(Unit) {
                awaitPointerEventScope {
                    while (true) awaitPointerEvent().changes.forEach { it.consume() }
                }
            },
    ) {
        val actualWidth = size.width
        val actualHeight = size.height
        if (actualWidth <= 0f || actualHeight <= 0f) return@Canvas
        val x = actualWidth / SceneWidth
        val y = actualHeight / SceneHeight
        val unit = min(x, y)
        val ms = progress.value
        drawRect(Brush.verticalGradient(listOf(PrismHighlight, PrismNavy)))
        withTransform({ scale(x, y, Offset.Zero) }) {
            drawPrismScene(scene, paints, ms, originArtwork)
        }
        // The final emblem remains square even on a horizontal tablet/phone.
        val arrival = VaultPrismTimeline.ease(ms, 1_070, 1_340)
        if (arrival > 0f) {
            val diameter = 185 * unit * (.78f + .22f * arrival)
            val center = Offset(actualWidth * .5f, actualHeight * .164f)
            val arcAlpha = (1 - VaultPrismTimeline.ease(ms, 1_330, 1_500)) * arrival
            val radius = diameter * .61f
            if (arcAlpha > 0f) {
                drawArc(PrismGold.copy(alpha = arcAlpha * .7f), -94f, 250 * arrival, false,
                    center - Offset(radius, radius), Size(radius * 2, radius * 2),
                    style = Stroke(width = 2 * unit, cap = StrokeCap.Round))
            }
            drawPrismPainter(glyph, center, diameter, arrival)
        }
    }
}

private class VaultPrismPaints {
    val codes = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = Typeface.MONOSPACE
        textAlign = Paint.Align.CENTER
    }

    val chrome = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = Typeface.create("sans-serif", Typeface.BOLD)
    }
}

private data class PrismTile(
    val contour: Path,
    val center: Offset,
    val distance: Float,
    val movement: Offset,
    val tilt: Float,
)

private class VaultPrismScene(val entry: VaultPrismEntry) {
    val origin = if (entry == VaultPrismEntry.NOTES) NotesTap else ShortcutTap
    val tiles: List<PrismTile>
    val streams: List<List<String>>
    init {
        val random = Random(47)
        val points = List(7) { row ->
            List(5) { col ->
                Offset(
                    col * SceneWidth / 4 + if (col == 0 || col == 4) 0 else random.nextInt(-52, 53),
                    row * SceneHeight / 6 + if (row == 0 || row == 6) 0 else random.nextInt(-93, 94),
                )
            }
        }
        tiles = buildList {
            for (r in 0..5) for (c in 0..3) {
                val (a, b) = points[r].let { it[c] to it[c + 1] }
                val (d, e) = points[r + 1].let { it[c] to it[c + 1] }
                val polygons = if ((c + r) % 2 == 0) listOf(listOf(a, b, e), listOf(a, e, d))
                    else listOf(listOf(a, b, e, d))
                for (p in polygons) {
                    val center = Offset(p.map { it.x }.average().toFloat(), p.map { it.y }.average().toFloat())
                    val contour = Path().apply {
                        moveTo(p[0].x, p[0].y)
                        for (corner in p.drop(1)) lineTo(corner.x, corner.y)
                        close()
                    }
                    val distance = hypot(center.x - origin.x, center.y - origin.y)
                    val shift = Offset((center.x - 359) * .42f + random.nextInt(-62, 63),
                        (center.y - 429) * .21f + random.nextInt(26, 149))
                    add(PrismTile(contour, center, distance, shift, random.nextInt(-10, 11).toFloat()))
                }
            }
        }.sortedByDescending { it.distance }
        streams = List(12) {
            List(11) {
                val alphabet = "0123456789ABCDEF"
                "${alphabet[random.nextInt(alphabet.length)]}${alphabet[random.nextInt(alphabet.length)]}"
            }
        }
    }
}

private val lockSites = listOf(
    Offset(92f, 352f), Offset(306f, 405f), Offset(602f, 302f), Offset(518f, 606f),
    Offset(191f, 641f), Offset(620f, 870f), Offset(368f, 827f), Offset(90f, 980f),
    Offset(496f, 1098f), Offset(251f, 1158f), Offset(591f, 1304f),
)

private fun DrawScope.drawPrismScene(
    scene: VaultPrismScene,
    paints: VaultPrismPaints,
    ms: Float,
    originArtwork: ImageBitmap,
) {
    val opacity = VaultPrismTimeline.codesOpacity(ms)
    if (opacity > 0f) {
        val mesh = opacity * .09f
        for (col in 0..15) drawLine(PrismTeal.copy(alpha = mesh), Offset(col * 48f, 0f), Offset(col * 48f, SceneHeight), 1f)
        for (row in 0..32) drawLine(PrismTeal.copy(alpha = mesh), Offset(0f, row * 48f), Offset(SceneWidth, row * 48f), 1f)
        drawIntoCanvas { canvas ->
            for ((col, stream) in scene.streams.withIndex()) {
                val speed = .17f + (col % 4) * .058f
                val y = (col * 193f + (ms - 140) * speed + 1_900f) % 1_900f
                for ((row, word) in stream.withIndex()) {
                    val yy = (y - row * 48f + 1_900f) % 1_900f
                    if (yy > SceneHeight || yy < 20f) continue
                    paints.codes.textSize = if (row < 3) 26f else 21f
                    val yellow = (col + row) % 8 == 0
                    paints.codes.color = if (yellow) 0xFFE4C17E.toInt() else 0xFF7CC0C8.toInt()
                    paints.codes.alpha = (((if (row == 0) 176 else 99) * (1f - row / 12f)) * opacity).toInt()
                    canvas.nativeCanvas.drawText(word, 25f + col * 62f, yy, paints.codes)
                }
            }
        }
        lockSites.forEachIndexed { index, base ->
            val appear = VaultPrismTimeline.ease(ms, 205 + index * 19, 490 + index * 18)
            val alpha = (appear * (1 - VaultPrismTimeline.ease(ms, 1_060 + index * 6, 1_270 + index * 7))).coerceIn(0f, 1f)
            if (alpha > 0f) {
                val drift = VaultPrismTimeline.ease(ms, 180, 1_190)
                val pos = Offset(base.x, base.y + 66f * drift - 48f * (1 - appear))
                val key = index == 1 || index == 4 || index == 6 || index == 9
                if (key) drawPrismKey(pos, 1.03f + .44f * appear, PrismGold.copy(alpha = alpha * .93f))
                else drawPrismLock(pos, 1.01f + .41f * appear,
                    (if (index % 3 == 0) PrismGold else PrismTeal).copy(alpha = alpha * .82f))
            }
        }
    }
    if (!VaultPrismTimeline.showsFragments(ms)) return
    if (ms < 65) {
        drawImage(originArtwork, dstSize = IntSize(720, 1_560))
        val rim = 38f + VaultPrismTimeline.ease(ms, 0, 65) * 11f
        drawCircle(PrismGold, rim, scene.origin, style = Stroke(3f))
        return
    }
    for (tile in scene.tiles) {
        val n = (tile.distance / 1_250).coerceIn(0f, 1f)
        val drift = VaultPrismTimeline.ease(ms, 65 + (40 * n).toInt(), VaultPrismTimeline.SHATTER_END_MS)
        val solid = 1 - VaultPrismTimeline.ease(ms, 195 + (25 * n).toInt(), 270 + (15 * n).toInt())
        if (solid <= 0f) continue
        withTransform({
            translate(tile.movement.x * drift, tile.movement.y * drift)
            rotate(tile.tilt * drift, tile.center)
            scale(1 - .13f * drift, 1 - .13f * drift, tile.center)
        }) {
            clipPath(tile.contour) {
                drawImage(originArtwork, dstSize = IntSize(720, 1_560), alpha = solid)
            }
            val edge = VaultPrismTimeline.ease(ms, 65 + (30 * n).toInt(), 160) * solid
            if (edge > 0f) drawPath(tile.contour, PrismGold.copy(alpha = edge * .78f), style = Stroke(3f))
        }
    }
}

/** Notes and launcher motifs here never read, snapshot, or reproduce user content. */
private fun DrawScope.drawPrismOrigin(
    scene: VaultPrismScene,
    paints: VaultPrismPaints,
    notesDark: Boolean,
    glyph: Painter,
    brand: Painter,
    alpha: Float,
) {
    fun color(hex: Long) = Color(hex).copy(alpha = alpha)
    val all = Size(SceneWidth, SceneHeight)
    val textured = scene.entry == VaultPrismEntry.SHORTCUT
    val surface = if (notesDark || textured) 0xFF172A43 else 0xFFF2F4FA
    val panel = if (notesDark || textured) 0xFF213851 else 0xFFFAF7EF
    val ink = if (notesDark || textured) 0xFFD7E3EB else 0xFF183452
    drawRect(color(surface), size = all)
    if (textured) {
        drawRoundRect(color(panel), Offset(102f, 1_297f), Size(516f, 144f), CornerRadius(42f))
        repeat(4) {
            drawRoundRect(color(ink).copy(alpha = alpha * .22f), Offset(142f + it * 116f, 1_327f),
                Size(66f, 66f), CornerRadius(17f))
        }
        drawPrismPainter(glyph, scene.origin, 118f, alpha)
        drawIntoCanvas {
            paints.chrome.color = 0xFFD7E3EB.toInt()
            paints.chrome.alpha = (alpha * 255).toInt()
            paints.chrome.textSize = 28f
            paints.chrome.textAlign = Paint.Align.CENTER
            it.nativeCanvas.drawText("ExMore Vault", scene.origin.x, scene.origin.y + 105, paints.chrome)
        }
    } else {
        drawRect(color(panel), size = Size(SceneWidth, 175f))
        drawLine(color(ink).copy(alpha = alpha * .19f), Offset(0f, 175f), Offset(SceneWidth, 175f), 2f)
        drawPrismPainter(brand, Offset(66f, 127f), 58f, alpha)
        drawPrismPainter(glyph, scene.origin, 64f, alpha)
        drawIntoCanvas {
            paints.chrome.color = if (notesDark) 0xFFD7E3EB.toInt() else 0xFF183452.toInt()
            paints.chrome.alpha = (alpha * 255).toInt()
            paints.chrome.textAlign = Paint.Align.LEFT
            paints.chrome.textSize = 32f
            it.nativeCanvas.drawText("ExMore", 108f, 124f, paints.chrome)
            paints.chrome.textSize = 18f
            it.nativeCanvas.drawText("Life Planner", 108f, 153f, paints.chrome)
        }
        // Abstract bars only: no private notes, dates, titles, or identifiers.
        drawRoundRect(color(ink), Offset(40f, 230f), Size(142f, 14f), CornerRadius(7f))
        drawRoundRect(color(ink).copy(alpha = alpha * .3f), Offset(42f, 348f), Size(101f, 10f), CornerRadius(5f))
        drawRoundRect(color(ink).copy(alpha = alpha * .2f), Offset(42f, 443f), Size(193f, 12f), CornerRadius(6f))
        drawCircle(color(ink), 14f, Offset(552f, 239f), style = Stroke(4f))
        drawLine(color(ink), Offset(562f, 250f), Offset(573f, 262f), 4f, StrokeCap.Round)
        repeat(3) { drawCircle(color(ink), 3f, Offset(651f, 226f + it * 12f)) }
        drawRoundRect(color(0xFF846726), Offset(580f, 1_196f), Size(92f, 92f), CornerRadius(24f))
        drawLine(color(0xFFFFFFFF), Offset(608f, 1_242f), Offset(644f, 1_242f), 4f, StrokeCap.Round)
        drawLine(color(0xFFFFFFFF), Offset(626f, 1_224f), Offset(626f, 1_260f), 4f, StrokeCap.Round)
        drawRoundRect(color(panel), Offset(17f, 1_340f), Size(686f, 199f), CornerRadius(34f))
        repeat(5) {
            val left = 63f + 134 * it
            drawRoundRect(color(ink).copy(alpha = alpha * .76f), Offset(left, 1_390f), Size(28f, 24f), CornerRadius(5f))
            drawRoundRect(color(ink).copy(alpha = alpha * .48f), Offset(left - 14, 1_441f), Size(56f, 7f), CornerRadius(3.5f))
        }
    }
}

private fun DrawScope.drawPrismPainter(painter: Painter, center: Offset, total: Float, alpha: Float) {
    translate(center.x - total / 2, center.y - total / 2) {
        with(painter) { draw(Size(total, total), alpha) }
    }
}

private fun DrawScope.drawPrismKey(center: Offset, scale: Float, color: Color) {
    fun at(x: Float, y: Float) = center + Offset(x * scale, y * scale)
    val w = 3 * scale
    drawCircle(color, 8 * scale, at(-5f, -2f), style = Stroke(w))
    drawLine(color, at(3f, -2f), at(16f, -2f), w, StrokeCap.Round)
    drawLine(color, at(13f, -2f), at(13f, 4f), w, StrokeCap.Round)
    drawLine(color, at(8f, -2f), at(8f, 2f), w, StrokeCap.Round)
}

private fun DrawScope.drawPrismLock(center: Offset, scale: Float, color: Color) {
    fun at(x: Float, y: Float) = center + Offset(x * scale, y * scale)
    val w = 2.5f * scale
    drawArc(color, 180f, 180f, false, at(-8f, -18f), Size(16f * scale, 17f * scale), style = Stroke(w))
    drawRoundRect(color, at(-11f, -5f), Size(22f * scale, 16f * scale),
        CornerRadius(4 * scale), style = Stroke(w))
    drawCircle(color, 1.6f * scale, at(0f, 3f))
}
