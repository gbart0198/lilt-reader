package dev.lilt

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.*
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import kotlin.math.*
import kotlin.random.Random

/** Colors of one side, light or dark. [chip] fills what is selected; [accent] marks what can be tapped. */
class Shade(val page: Color, val tint: Color, val ink: Color, val muted: Color, val accent: Color, val onAccent: Color,
            val chip: Color = accent, val onChip: Color = onAccent)

/** Discover is always dark, behind photographs. */
class Deck(val page: Color, val ink: Color, val accent: Color)

/**
 * A look for the whole app: colors, letters, corners and the art that stands in for missing photographs.
 * Apart from Lilt's own, each follows the design principles of a company whose work the reader likes.
 * No logos, and only openly licensed letters: where a company's typeface is its own, a free one near it.
 */
enum class Look(
    val title: String, val after: String, val idea: String,
    val light: Shade, val dark: Shade, val deck: Deck,
    val banner: FontFamily, val display: FontFamily, val label: FontFamily, val body: FontFamily,
    private val corner: Float, private val pill: Dp?,
    /** Small headings: spaced capitals, or plain words. */
    val caps: Boolean = false,
    /** Those headings struck through with marker. */
    val block: Boolean = false,
    /** Outlines instead of fills. */
    val hairline: Boolean = false,
    val titleSize: Int = 42
) {
    Lilt("Lilt", "", "Plum ink, warm paper and a sunset over the lake",
        Shade(Color(0xFFFAF7F0), Color(0xFFEEE9E2), Color(0xFF271F2C), Color(0xFF706670), Color(0xFF832F4F), Color.White),
        Shade(Color(0xFF201C24), Color(0xFF362E38), Color(0xFFFFF8EF), Color(0xFFC4B8BD), Color(0xFFFFA48D), Color(0xFF43132A)),
        Deck(Color(0xFF22182C), Color(0xFFFFF8EF), Color(0xFFFFA088)),
        Faces.newsreader, Faces.newsreader, Faces.dmsans, Faces.newsreader, 1f, null, caps = true),
    // Material: color with a job, soft tonal fills, generous rounding, one friendly geometric sans.
    Primary("Primary", "Google", "Round shapes, tonal color and four bright primaries",
        Shade(Color.White, Color(0xFFF0F4F9), Color(0xFF1F1F1F), Color(0xFF444746), Color(0xFF0B57D0), Color.White,
            Color(0xFFC2E7FF), Color(0xFF001D35)),
        Shade(Color(0xFF131314), Color(0xFF282A2C), Color(0xFFE3E3E3), Color(0xFFC4C7C5), Color(0xFFA8C7FA), Color(0xFF062E6F),
            Color(0xFF004A77), Color(0xFFC2E7FF)),
        Deck(Color(0xFF131314), Color.White, Color(0xFFA8C7FA)),
        Faces.google, Faces.google, Faces.google, Faces.google, 1.35f, null),
    // Paper and ink first, clay only where it matters, a bookish serif, shapes cut by hand.
    Clay("Clay", "Claude", "Ivory paper, a bookish serif and one touch of clay",
        Shade(Color(0xFFFAF9F5), Color(0xFFF0EEE6), Color(0xFF141413), Color(0xFF5E5D59), Color(0xFFB04E2F), Color.White,
            Color(0xFF141413), Color(0xFFFAF9F5)),
        Shade(Color(0xFF262624), Color(0xFF3A3A37), Color(0xFFFAF9F5), Color(0xFFB8B6AD), Color(0xFFE58B6D), Color(0xFF1F1E1D),
            Color(0xFFFAF9F5), Color(0xFF141413)),
        Deck(Color(0xFF1F1E1D), Color(0xFFFAF9F5), Color(0xFFE58B6D)),
        Faces.serif, Faces.serif, Faces.hanken, Faces.serif, .75f, 12.dp),
    // Nothing that doesn't have to be there: black on white, quiet grays, round controls, color only in the art.
    Plain("Plain", "OpenAI", "Black on white, quiet grays and soft light",
        Shade(Color.White, Color(0xFFF4F4F4), Color(0xFF0D0D0D), Color(0xFF5D5D5D), Color(0xFF0D0D0D), Color.White),
        Shade(Color(0xFF181818), Color(0xFF303030), Color(0xFFF3F3F3), Color(0xFFB4B4B4), Color.White, Color(0xFF0D0D0D)),
        Deck(Color.Black, Color.White, Color(0xFF99CEFF)),
        Faces.geist, Faces.geist, Faces.geist, Faces.geist, 1f, null),
    // A tool at night, made of thin red lines: monospace labels, blocks of marker, dots for shading.
    Signal("Signal", "Anomaly", "Terminal type, red marker and dithered moons",
        Shade(Color(0xFFFAFAFA), Color(0xFFEDEDEC), Color(0xFF161616), Color(0xFF636363), Color(0xFFC8102E), Color.White,
            Color(0xFF161616), Color(0xFFFAFAFA)),
        Shade(Color(0xFF090909), Color(0xFF1B1918), Color(0xFFF2F2EF), Color(0xFF9B9DA3), Color(0xFFFF4A62), Color(0xFF0A0A0A),
            Color(0xFFED2344), Color(0xFF0A0A0A)),
        Deck(Color(0xFF090909), Color(0xFFF2F2EF), Color(0xFFFF4A62)),
        Faces.mono, Faces.inter, Faces.mono, Faces.mono, .12f, 2.dp, caps = true, block = true, titleSize = 38),
    // Dense, exact and dark by nature: hairlines instead of fills, tight letters, a cool glow.
    Orbit("Orbit", "Linear", "Midnight, hairlines and a cool indigo glow",
        Shade(Color(0xFFFCFCFD), Color(0xFFF0F1F4), Color(0xFF16171A), Color(0xFF5F636B), Color(0xFF4F5BC4), Color.White,
            Color(0xFF23252A), Color(0xFFF7F8F8)),
        Shade(Color(0xFF08090A), Color(0xFF1C1D20), Color(0xFFF7F8F8), Color(0xFF9197A1), Color(0xFF99A2FF), Color(0xFF08090A),
            Color(0xFFE6E6E6), Color(0xFF08090A)),
        Deck(Color(0xFF08090A), Color(0xFFF7F8F8), Color(0xFF99A2FF)),
        Faces.inter, Faces.inter, Faces.inter, Faces.inter, .5f, 8.dp, hairline = true, titleSize = 32);

    fun shade(isDark: Boolean) = if (isDark) dark else light
    fun round(size: Dp): Shape = RoundedCornerShape(size * corner)
    val control: Shape = if (pill == null) CircleShape else RoundedCornerShape(pill)
    /** Corner of a filled control this tall. */
    fun bend(height: Dp) = pill?.coerceAtMost(height / 2) ?: (height / 2)
}

/** Follow the phone, or stay light or dark. */
enum class Daylight(val title: String) { Auto("Match phone"), Light("Light"), Dark("Dark") }

private fun family(resource: Int) = FontFamily(
    *listOf(400, 500, 600, 700).map { weight ->
        Font(resource, FontWeight(weight), variationSettings = FontVariation.Settings(FontVariation.weight(weight)))
    }.toTypedArray()
)

private object Faces {
    val newsreader = family(R.font.newsreader)
    val dmsans = family(R.font.dmsans)
    val google = family(R.font.googlesans)
    val serif = family(R.font.liltserif)
    val hanken = family(R.font.hanken)
    val geist = family(R.font.geist)
    val inter = family(R.font.inter)
    val mono = family(R.font.jetbrains)
}

val LocalLook = staticCompositionLocalOf { Look.Lilt }
val LocalDark = staticCompositionLocalOf { false }

val Banner: FontFamily @Composable @ReadOnlyComposable get() = LocalLook.current.banner
val Display: FontFamily @Composable @ReadOnlyComposable get() = LocalLook.current.display
val Sans: FontFamily @Composable @ReadOnlyComposable get() = LocalLook.current.label
val Pill: Shape @Composable @ReadOnlyComposable get() = LocalLook.current.control
@Composable @ReadOnlyComposable fun round(size: Dp): Shape = LocalLook.current.round(size)

@Composable @ReadOnlyComposable
fun face(choice: Face): FontFamily = when (choice) {
    Face.Theme -> LocalLook.current.body
    Face.Serif -> LocalLook.current.body.takeIf { it === Faces.serif } ?: Faces.newsreader
    Face.Sans -> LocalLook.current.let { look -> if (look == Look.Signal) look.display else look.body.takeIf { it !== Faces.serif && it !== Faces.newsreader } ?: look.label }
}

/** What stands in for a photograph. Drawn from [seed], so a story keeps its picture. [quiet] leaves room for a letter. */
@Composable
fun Art(seed: Int, topic: String, modifier: Modifier, look: Look = LocalLook.current, quiet: Boolean = false) {
    if (look == Look.Lilt) {
        // Vary placeholder prints even when a publisher never supplies photographs.
        val art = if (seed % 3 == 0) illustration(topic) else illustration(topics[seed.mod(topics.size)])
        Image(painterResource(art), null, modifier, contentScale = ContentScale.Crop)
    } else Box(modifier.clipToBounds()) {
        // Drawn once and kept, at no more detail than a phone shows behind text.
        Spacer(Modifier.fillMaxSize().drawWithCache {
            val scale = min(1f, 1000f / max(size.width, size.height))
            val fit = Size(max(1f, size.width * scale), max(1f, size.height * scale))
            val print = ImageBitmap(ceil(fit.width).toInt(), ceil(fit.height).toInt())
            CanvasDrawScope().draw(this, layoutDirection, Canvas(print), fit) {
                val random = Random(seed)
                when (look) {
                    Look.Primary -> primaries(random)
                    Look.Clay -> cutouts(random, quiet)
                    Look.Plain -> softLight(random)
                    Look.Signal -> dither(random)
                    else -> orbits(random)
                }
            }
            onDrawBehind { drawImage(print, dstSize = IntSize(ceil(size.width).toInt(), ceil(size.height).toInt())) }
        })
    }
}

private fun DrawScope.primaries(random: Random) {
    val hues = listOf(0xFF4285F4, 0xFFEA4335, 0xFFFBBC04, 0xFF34A853).map { Color(it) }.shuffled(random)
    val pale = listOf(0xFFD3E3FD, 0xFFFAD2CF, 0xFFFEEFC3, 0xFFCEEAD6).map { Color(it) }.shuffled(random)
    drawRect(pale[0])
    val unit = min(size.width, size.height)
    drawCircle(pale[1], unit * .62f, Offset(size.width * (.15f + .7f * random.nextFloat()), size.height * .85f))
    rotate(random.nextInt(8) * 45f) {
        drawRoundRect(hues[0], Offset(size.width * .5f, center.y - unit * .16f), Size(max(size.width, size.height), unit * .32f), CornerRadius(unit * .16f))
    }
    drawCircle(hues[1], unit * .25f, Offset(size.width * .3f, size.height * (.25f + .2f * random.nextFloat())))
    rotate(random.nextInt(4) * 90f) {
        drawArc(hues[2], 0f, 180f, true, Offset(center.x - unit * .05f, center.y + unit * .06f), Size(unit * .56f, unit * .56f))
    }
    drawCircle(hues[3], unit * .09f, Offset(size.width * .74f, size.height * .2f))
}

private fun DrawScope.cutouts(random: Random, quiet: Boolean) {
    val paper = listOf(0xFFE3DACC, 0xFFCBCADB, 0xFFBCD1CA, 0xFFEBC9B7, 0xFFD97757).map { Color(it) }[random.nextInt(5)]
    drawRect(paper)
    val unit = min(size.width, size.height)
    // A shape cut with scissors: a circle that isn't quite.
    val points = List(9) { i ->
        val turn = i * 2 * PI / 9
        val reach = unit * (.3f + .1f * random.nextFloat())
        Offset(center.x + (cos(turn) * reach).toFloat(), center.y + (sin(turn) * reach).toFloat())
    }
    val shape = Path().apply {
        fun middle(a: Offset, b: Offset) = Offset((a.x + b.x) / 2, (a.y + b.y) / 2)
        val first = middle(points.last(), points.first())
        moveTo(first.x, first.y)
        points.forEachIndexed { i, p -> middle(p, points[(i + 1) % points.size]).let { quadraticTo(p.x, p.y, it.x, it.y) } }
        close()
    }
    drawPath(shape, if (paper == Color(0xFFD97757)) Color(0xFFFAF9F5) else Color(0xFFD97757))
    if (quiet) return
    // And a line drawn over it without lifting the pen.
    val loops = 3 + random.nextInt(3)
    val line = Path().apply {
        for (i in 0..120) {
            val t = i / 120f
            val x = size.width * (.12f + .76f * t) + unit * .1f * sin(t * loops * 2 * PI).toFloat()
            val y = center.y + unit * (.14f * cos(t * loops * 2 * PI).toFloat() + .1f * (t - .5f))
            if (i == 0) moveTo(x, y) else lineTo(x, y)
        }
    }
    drawPath(line, Color(0xFF141413), style = Stroke(unit * .028f, cap = StrokeCap.Round, join = StrokeJoin.Round))
}

private fun DrawScope.softLight(random: Random) {
    val tones = listOf(0xFF99CEFF, 0xFFFFC2A1, 0xFFCDB8FA, 0xFFFFB3C7, 0xFFFFE08A, 0xFFA8E0BE).map { Color(it) }.shuffled(random)
    drawRect(tones[0])
    val reach = max(size.width, size.height)
    for (i in 1..4) {
        val at = Offset(size.width * random.nextFloat(), size.height * random.nextFloat())
        drawCircle(Brush.radialGradient(listOf(tones[i], tones[i].copy(alpha = 0f)), at, reach * .75f), reach * .75f, at)
    }
    val sun = Offset(size.width * (.3f + .4f * random.nextFloat()), size.height * .4f)
    drawCircle(Brush.radialGradient(listOf(Color.White.copy(alpha = .85f), Color.White.copy(alpha = 0f)), sun, reach * .3f), reach * .3f, sun)
}

private fun DrawScope.dither(random: Random) {
    drawRect(Color(0xFF0C0B0B))
    val unit = min(size.width, size.height)
    val cells = 34
    val step = unit / cells
    val middle = Offset(size.width * (.38f + .24f * random.nextFloat()), size.height * .46f)
    val reach = unit * .36f
    val light = random.nextFloat() * 2 * PI
    val crater = Offset(middle.x + reach * (random.nextFloat() - .5f), middle.y + reach * (random.nextFloat() - .5f))
    var y = step / 2
    while (y < size.height) {
        var x = step / 2
        while (x < size.width) {
            val dx = (x - middle.x) / reach
            val dy = (y - middle.y) / reach
            val away = dx * dx + dy * dy
            if (away < 1) {
                val depth = sqrt(1 - away)
                val lit = (dx * cos(light) * .7 + dy * sin(light) * .7 + depth * .6).coerceIn(.06, 1.0).toFloat()
                val hole = hypot(x - crater.x, y - crater.y) < reach * .2f
                drawCircle(if (hole) Color(0xFFED2344) else Color(0xFFD9D8D4), step * .52f * (if (hole) .9f else lit), Offset(x, y))
            } else if (random.nextInt(60) == 0) drawCircle(Color(0xFF6B6967), step * .14f, Offset(x, y))
            x += step
        }
        y += step
    }
    val thin = max(1f, unit * .008f)
    drawCircle(Color(0xFFED2344), reach * .3f, crater, style = Stroke(thin * 1.6f))
    for (side in listOf(-1, 1)) {
        drawLine(Color(0xFFED2344), crater + Offset(side * reach * .2f, 0f), crater + Offset(side * reach * .42f, 0f), thin * 1.6f)
        drawLine(Color(0xFFED2344), crater + Offset(0f, side * reach * .2f), crater + Offset(0f, side * reach * .42f), thin * 1.6f)
    }
}

private fun DrawScope.orbits(random: Random) {
    val glow = listOf(0xFF5E6AD2, 0xFF4EA7FC, 0xFF8B5CF6, 0xFF26B5CE).map { Color(it) }[random.nextInt(4)]
    drawRect(Brush.verticalGradient(listOf(Color(0xFF16171B), Color(0xFF08090A))))
    val reach = max(size.width, size.height)
    val star = Offset(size.width * (.2f + .6f * random.nextFloat()), size.height * (.1f + .3f * random.nextFloat()))
    drawCircle(Brush.radialGradient(listOf(glow.copy(alpha = .75f), glow.copy(alpha = .16f), glow.copy(alpha = 0f)), star, reach * .62f), reach * .62f, star)
    val hair = max(1f, min(size.width, size.height) * .006f)
    for (i in 1..6) drawCircle(Color.White.copy(alpha = .3f - i * .035f), reach * (.05f + .115f * i), star, style = Stroke(hair))
    for (i in 1..3) {
        val turn = random.nextFloat() * 2 * PI
        val ring = reach * (.05f + .115f * (i + 1))
        drawCircle(Color.White, hair * 3.2f, star + Offset((cos(turn) * ring).toFloat(), (sin(turn) * ring).toFloat()))
    }
    drawCircle(Color.White, hair * 5, star)
}
