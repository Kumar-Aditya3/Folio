package com.folio.reader.ui.theme

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.*
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlin.math.*
import kotlin.time.TimeSource

/** A book supplies a seed, while every field also has its own continuous motion. */
object FolioFieldScene {
    internal val identity = MutableStateFlow("")
    fun select(key: String) { identity.value = key }
}

internal fun FolioFieldKind.isOpticalField(): Boolean = when (this) {
    FolioFieldKind.WindowShadows, FolioFieldKind.FlutedGlass, FolioFieldKind.EmbossedPaper, FolioFieldKind.Chladni -> true
    else -> false
}

internal fun chladniMode(key: String): Float = ((key.hashCode().toLong() and 0xffffL) / 65535f) * 6f

internal fun chladniValue(x: Float, y: Float, mode: Float): Float {
    val n = 2f + mode * .5f
    val m = 3f + mode
    return cos(n * PI.toFloat() * x) * cos(m * PI.toFloat() * y) -
        cos(m * PI.toFloat() * x) * cos(n * PI.toFloat() * y)
}

/** All opaque colors share the body's contrast band, including highlights and particles. */
@Immutable
internal data class OpticalFieldPaint(val top: Color, val bottom: Color, val first: Color,
    val second: Color, val light: Color, val shade: Color, val grain: Color, val dark: Boolean)

private fun fieldTone(base: Color, pigment: Color, ink: Color, share: Float): Color {
    fun ratio(color: Color): Float {
        val a = ink.luminance(); val b = color.luminance()
        return (maxOf(a,b) + .05f) / (minOf(a,b) + .05f)
    }
    val target = minOf(6.2f, ratio(base))
    var low = 0f
    var high = share.coerceIn(0f,1f)
    repeat(12) {
        val middle = (low + high) / 2f
        if (ratio(mixOklab(base, pigment, middle)) >= target) low = middle else high = middle
    }
    return mixOklab(base, pigment, low)
}

internal fun opticalFieldPaint(colors: FolioColors, top: Color, bottom: Color,
    pools: List<Color>, intensity: Float): OpticalFieldPaint {
    val amount = intensity.coerceIn(0f,1f)
    val a = materialStock(top,.08f); val b = materialStock(bottom,.08f)
    val base = mixOklab(a,b,.5f)
    val ink = colors.onSurface
    val firstHue = mixOklab(colors.primary, pools.firstOrNull() ?: colors.primary,.15f)
    val secondHue = mixOklab(colors.secondaryAccent, pools.getOrNull(1) ?: colors.secondaryAccent,.15f)
    return OpticalFieldPaint(a,b,
        fieldTone(base,mixOklab(ink,firstHue,amount),ink,.30f + .36f * amount),
        fieldTone(base,mixOklab(ink,secondHue,amount),ink,.24f + .40f * amount),
        fieldTone(base,ink,ink,.45f),
        fieldTone(base,if(luminanceOf(base)<.5f) Color.Black else ink,ink,.18f),
        fieldTone(base,mixOklab(ink,colors.accentAnnotation,.48f * amount),ink,.72f),
        luminanceOf(base)<.5f)
}

@Composable
internal fun FolioOpticalField(kind: FolioFieldKind, top: Color, bottom: Color, pools: List<Color>,
    animate: Boolean, emphasis: Float, modifier: Modifier = Modifier, preview: Boolean = false) {
    val motion = LocalMotion.current
    val moving = animate && !motion.reduced && LocalFolioWindowVisible.current &&
        emphasis > 0f && motion.fieldSpeedFactor > 0f
    val scene by FolioFieldScene.identity.collectAsState()
    val pattern = remember { Animatable(chladniMode(scene)) }
    LaunchedEffect(scene, moving, motion.fieldSpeedFactor) {
        val target = chladniMode(scene)
        if (moving) pattern.animateTo(target,tween((1800f / motion.fieldSpeedFactor.coerceAtLeast(.25f)).toInt().coerceIn(450,4000)))
        else pattern.snapTo(target)
    }
    val time = remember(kind) { mutableFloatStateOf(0f) }
    LaunchedEffect(kind, moving, motion.fieldSpeedFactor, preview) {
        if (!moving) return@LaunchedEffect
        val start = time.floatValue
        val mark = TimeSource.Monotonic.markNow()
        while (true) {
            delay(if (preview) 67 else 50)
            // Elapsed time keeps movement at its authored speed even when a frame arrives late.
            time.floatValue = start + mark.elapsedNow().inWholeMilliseconds / 1000f * motion.fieldSpeedFactor
        }
    }
    val colors = FolioTheme.colors
    val paint = remember(colors,top,bottom,pools,motion.fieldIntensityFactor,preview) {
        opticalFieldPaint(colors,top,bottom,pools,if(preview) 1f else motion.fieldIntensityFactor)
    }
    val scale = if(preview) 1f else motion.fieldScaleFactor.coerceIn(.5f,2f)
    val light = LocalFolioLight.current ?: FolioLight.Default
    OpticalFieldArtwork(kind,paint,{time.floatValue},{pattern.value},emphasis,scale,light,preview,modifier)
}

/** Production artwork is also rendered at controlled times for visual and motion regression checks. */
@Composable
internal fun OpticalFieldArtwork(kind: FolioFieldKind, paint: OpticalFieldPaint, seconds: () -> Float,
    mode: () -> Float, emphasis: Float, scale: Float, light: FolioLight, preview: Boolean,
    modifier: Modifier = Modifier) {
    Box(modifier.clipToBounds().drawWithCache {
        val base = Brush.verticalGradient(listOf(paint.top,paint.bottom))
        onDrawBehind {
            clipRect {
            drawRect(base)
            if (size.minDimension <= 0f || emphasis <= 0f) return@clipRect
            val presence = .65f + .35f * emphasis.coerceIn(0f,1f)
            val time = seconds() * (kind.fieldSpeed() ?: 1f)
            when(kind) {
                FolioFieldKind.WindowShadows -> windowLight(paint,time,presence,scale,light)
                FolioFieldKind.FlutedGlass -> flutedLight(paint,time,presence,scale)
                FolioFieldKind.EmbossedPaper -> paperFolds(paint,time,presence,scale,preview)
                FolioFieldKind.Chladni -> nodalGrains(paint,time,mode(),presence,scale,preview)
                else -> Unit
            }
            }
        }
    })
}

private fun DrawScope.pool(center: Offset, radius: Float, color: Color, alpha: Float) {
    drawCircle(Brush.radialGradient(listOf(color.copy(alpha=alpha),color.copy(alpha=alpha*.45f),Color.Transparent),
        center=center,radius=radius),radius=radius,center=center)
}

private fun DrawScope.windowLight(p: OpticalFieldPaint, t: Float, a: Float, scale: Float, light: FolioLight) {
    val drift = sin(t) * size.width * .23f
    pool(Offset(size.width*(.12f+light.sourceX*.65f+.25f*sin(t*.7f)),size.height*(.36f+.15f*cos(t*.8f))),
        size.maxDimension*.80f,p.first,.85f*a)
    pool(Offset(size.width*(.75f+.18f*cos(t*.9f)),size.height*.78f),size.maxDimension*.55f,p.second,.65f*a)
    rotate(-24f + 4f*sin(t*.35f),center) {
        val pitch = size.width*.52f*scale
        for(index in -3..3) {
            val x = index*pitch + drift
            val width = pitch*.34f
            val tone = if(p.dark) p.light else p.shade
            drawRect(Brush.horizontalGradient(listOf(Color.Transparent,tone.copy(alpha=.68f*a),
                tone.copy(alpha=.78f*a),Color.Transparent),x,x+width),
                Offset(x,-size.height),Size(width,size.height*3f))
        }
        val cross = size.height*(.45f+.11f*sin(t*.6f))
        drawRect(Brush.verticalGradient(listOf(Color.Transparent,p.shade.copy(alpha=.65f*a),Color.Transparent),
            cross,cross+size.height*.075f),Offset(-size.width,cross),Size(size.width*3f,size.height*.075f))
    }
}

private fun DrawScope.flutedLight(p: OpticalFieldPaint, t: Float, a: Float, scale: Float) {
    val count = (7f/scale).roundToInt().coerceIn(4,14)
    val width = size.width/count
    for(index in 0 until count) {
        val x = index*width
        clipRect(x,0f,x+width,size.height) {
            val lens = sin(index*.75f+t*.55f)*width*.7f
            pool(Offset(size.width*(.5f+.56f*sin(t*.8f))+lens,
                size.height*(.45f+.32f*cos(t*.63f))),size.maxDimension*.65f,p.first,.92f*a)
            pool(Offset(size.width*(.5f+.58f*cos(t*.6f))-lens,
                size.height*(.60f+.33f*sin(t*.9f))),size.maxDimension*.57f,p.second,.88f*a)
            val glint = x+width*(.28f+.20f*sin(t+index*.42f))
            drawRect(Brush.horizontalGradient(listOf(p.shade.copy(alpha=.25f*a),Color.Transparent,
                p.light.copy(alpha=.45f*a),Color.Transparent,p.shade.copy(alpha=.35f*a)),x,x+width),
                Offset(x,0f),Size(width,size.height))
            drawRect(Brush.horizontalGradient(listOf(Color.Transparent,p.light.copy(alpha=.45f*a),Color.Transparent),
                glint-width*.15f,glint+width*.15f),Offset(glint-width*.15f,0f),Size(width*.3f,size.height))
        }
    }
}

private fun DrawScope.paperFolds(p: OpticalFieldPaint, t: Float, a: Float, scale: Float, preview: Boolean) {
    pool(Offset(size.width*(.35f+.3f*sin(t*.65f)),size.height*(.4f+.3f*cos(t*.75f))),
        size.maxDimension*.8f,p.first,.50f*a)
    val count = if(preview) 4 else (7f/scale).roundToInt().coerceIn(4,12)
    val gap = size.height/count
    val wave = gap*.27f
    for(index in -2..count+2) {
        val y = index*gap+sin(t*.8f+index*.5f)*gap*.22f
        val phase = t+index*.42f
        val path = Path().apply {
            moveTo(-size.width*.15f,y)
            cubicTo(size.width*.22f,y+sin(phase)*wave*2f,
                size.width*.65f,y+cos(phase*.8f)*wave*2.2f,size.width*1.15f,y+sin(phase+.8f)*wave)
        }
        // Broad shaded shoulders give the paper depth; the fine catch follows the moving fold.
        drawPath(path,Brush.verticalGradient(listOf(Color.Transparent,p.shade.copy(alpha=.55f*a),Color.Transparent),
            y-gap*.24f,y+gap*.24f),style=Stroke(gap*.34f))
        drawPath(path,p.second.copy(alpha=.50f*a),style=Stroke(if(preview) 1.5.dp.toPx() else 2.dp.toPx()))
        translate(top=1.7.dp.toPx()) { drawPath(path,p.light.copy(alpha=.68f*a),style=Stroke(.9.dp.toPx())) }
    }
}

private fun grainUnit(index: Int): Float {
    var value = index * 0x45d9f3b
    value = (value xor (value ushr 16)) * 0x45d9f3b
    return ((value xor (value ushr 16)) and 0xffffff) / 16777215f
}

private fun DrawScope.nodalGrains(p: OpticalFieldPaint, t: Float, seed: Float, a: Float, scale: Float, preview: Boolean) {
    pool(Offset(size.width*(.5f+.28f*sin(t*.4f)),size.height*(.45f+.30f*cos(t*.5f))),
        size.maxDimension*.7f,p.second,.44f*a)
    val mode = seed + .55f*sin(t*.55f)
    val n = (2f+mode*.5f)/scale
    val m = (3f+mode)/scale
    val pi = PI.toFloat()
    val points = ArrayList<Offset>()
    repeat(if(preview) 220 else 1400) { index ->
        // Unaligned seeds and tangential drift avoid the old scan-line/grid artifact.
        var x = grainUnit(index*2+37) + .035f*sin(t*.9f+index*.31f)
        var y = grainUnit(index*2+113) + .035f*cos(t*.8f+index*.27f)
        repeat(4) {
            val nx=n*pi*x; val mx=m*pi*x; val ny=n*pi*y; val my=m*pi*y
            val value=cos(nx)*cos(my)-cos(mx)*cos(ny)
            val dx=-n*pi*sin(nx)*cos(my)+m*pi*sin(mx)*cos(ny)
            val dy=-m*pi*cos(nx)*sin(my)+n*pi*cos(mx)*sin(ny)
            val strength=(dx*dx+dy*dy).coerceAtLeast(.01f)
            x=(x-(value*dx/strength).coerceIn(-.07f,.07f)).coerceIn(0f,1f)
            y=(y-(value*dy/strength).coerceIn(-.07f,.07f)).coerceIn(0f,1f)
        }
        points += Offset(x*size.width,y*size.height)
    }
    drawPoints(points,PointMode.Points,p.grain.copy(alpha=.13f*a),strokeWidth=3.3.dp.toPx(),cap=StrokeCap.Round)
    drawPoints(points,PointMode.Points,p.grain.copy(alpha=.90f*a),strokeWidth=1.25.dp.toPx(),cap=StrokeCap.Round)
}
