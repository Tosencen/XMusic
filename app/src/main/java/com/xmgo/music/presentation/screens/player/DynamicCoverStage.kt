@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)

package com.xmgo.music.presentation.screens.player

import androidx.collection.FloatFloatPair
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalView
import kotlinx.coroutines.launch
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.Text
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.graphics.shapes.Cubic
import androidx.graphics.shapes.Morph
import androidx.graphics.shapes.MutableCubic
import androidx.graphics.shapes.RoundedPolygon
import coil3.compose.AsyncImage
import coil3.compose.AsyncImagePainter
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * 播放页动态封面（参考 myMusic `CoverStage` 的设计思路自行实现）：
 *
 * - 播放时从圆角方形形变到按歌曲 key 稳定的异形花瓣，暂停时缓慢退回圆角方形；
 * - 外轮廓 40 秒一圈旋转，画面本身保持正向（只旋转 DstOut 遮罩），
 *   暂停时转回最近的直角；
 * - 后面垫一层放大模糊的同图光晕，播放时缓慢呼吸；
 * - 换歌时新图加载完成后盖在旧图上淡入，不闪空白帧；
 * - 系统「移除动画」开启时降级为静态方形封面。
 */
@Composable
fun DynamicCoverStage(
    artwork: Any?,
    title: String,
    songKey: String,
    playing: Boolean,
    modifier: Modifier = Modifier
) {
    val reduceMotion = systemAnimationsOff(LocalView.current)
    val paused = MaterialShapes.Square
    val playingShape = remember(songKey) { shapeForSong(songKey) }
    val target = if (playing && !reduceMotion) playingShape else paused

    val stage = remember { CoverMorphState(paused) }
    LaunchedEffect(stage, target, reduceMotion) {
        stage.morphTo(target, if (reduceMotion) null else spring(dampingRatio = 0.82f, stiffness = 190f))
    }
    val spin = playing && !reduceMotion
    LaunchedEffect(stage, spin, reduceMotion) {
        if (reduceMotion) {
            stage.angle = 0f
        } else if (spin) {
            var last = withFrameNanos { it }
            while (true) {
                withFrameNanos { now ->
                    stage.angle = (stage.angle + (now - last) / 1_000_000_000f * 360f / SPIN_PERIOD_S) % 360f
                    last = now
                }
            }
        } else {
            // 圆角方形四向对称，回到最近的直角就是正向
            val rest = (stage.angle / 90f).roundToInt() * 90f
            animate(stage.angle, rest, animationSpec = spring(dampingRatio = 0.9f, stiffness = 140f)) { v, _ ->
                stage.angle = v
            }
        }
    }

    // 播放时缓慢呼吸的光晕（无假节拍：只做低频慢包络，不伪造跟拍）
    val breathe by rememberInfiniteTransition(label = "coverHalo").animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(2_800)),
        label = "breathe"
    )
    val haloScale = if (playing && !reduceMotion) 1.32f + 0.06f * breathe else 1.3f
    val haloAlpha = if (playing && !reduceMotion) 0.48f + 0.1f * breathe else 0.36f

    Box(modifier = modifier, contentAlignment = Alignment.Center) {
        // 光晕层：同图放大模糊，画在封面边界外，父布局不裁剪
        if (artwork != null) {
            AsyncImage(
                model = artwork,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        scaleX = haloScale
                        scaleY = haloScale
                        alpha = haloAlpha
                    }
                    .blur(36.dp)
                    // GPU blur 的边缘是钳制的（不羽化），放大 1.3 后矩形硬边会横穿屏幕
                    // （实测在屏幕中段 y≈1408 全宽硬切，标题被切成一半亮一半黑）。
                    // 参考 myMusic 的光晕（圆形裁边 + 四周透明），这里用 DstIn 径向遮罩
                    // 把四边羽化到全透明：遮罩在缩放层内，跟着光晕一起放大。
                    .graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen)
                    .drawWithCache {
                        val radius = size.minDimension / 2f
                        onDrawWithContent {
                            drawContent()
                            drawRect(
                                brush = Brush.radialGradient(
                                    colorStops = arrayOf(
                                        0.5f to Color.White,
                                        1f to Color.Transparent,
                                    ),
                                    center = center,
                                    radius = radius,
                                ),
                                blendMode = BlendMode.DstIn,
                            )
                        }
                    }
            )
        }
        // 封面层：离屏合成 + DstOut 擦掉形状外像素，只旋转外轮廓遮罩
        Box(
            Modifier
                .fillMaxSize()
                .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                .drawWithCache {
                    val shape = Path()
                    val outside = Path()
                    val frame = Rect(-size.width / 2f, -size.height / 2f, size.width * 1.5f, size.height * 1.5f)
                    val scratch = MutableCubic()
                    var builtMorph: Morph? = null
                    var builtProgress = Float.NaN
                    onDrawWithContent {
                        val morph = stage.morph
                        val progress = stage.drawProgress
                        if (morph !== builtMorph || progress != builtProgress) {
                            morph.fillPath(progress, shape, scratch, size.width, size.height)
                            outside.rewind()
                            outside.fillType = PathFillType.EvenOdd
                            outside.addRect(frame)
                            outside.addPath(shape)
                            builtMorph = morph
                            builtProgress = progress
                        }
                        drawContent()
                        rotate(stage.angle) {
                            drawPath(outside, Color.Black, blendMode = BlendMode.DstOut)
                        }
                    }
                }
        ) {
            CoverImageSwap(artwork = artwork, title = title)
        }
    }
}

/** 换歌封面交叉淡入：新图加载完成后盖在旧图上淡入，加载中保留旧图不闪空白。 */
@Composable
private fun CoverImageSwap(artwork: Any?, title: String) {
    val swap = remember { CoverSwapState(artwork) }
    val scope = rememberCoroutineScope()
    LaunchedEffect(artwork) { swap.show(artwork) }
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        // 首字占位垫底
        Text(
            text = title.trim().firstOrNull()?.toString() ?: "♪",
            color = Color.White.copy(alpha = 0.7f),
            fontSize = 88.sp,
            fontWeight = FontWeight.Black,
            textAlign = TextAlign.Center
        )
        for (item in listOfNotNull(swap.previous, swap.current)) {
            key(item) {
                AsyncImage(
                    model = item,
                    contentDescription = "封面",
                    contentScale = ContentScale.Crop,
                    onState = { state ->
                        if (item == swap.current &&
                            (state is AsyncImagePainter.State.Success || state is AsyncImagePainter.State.Error)
                        ) {
                            scope.launch { swap.reveal() }
                        }
                    },
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer { alpha = if (item == swap.current) swap.fade.value else 1f }
                )
            }
        }
    }
}

@Stable
private class CoverSwapState(initial: Any?) {
    var current by mutableStateOf(initial)
        private set
    var previous by mutableStateOf<Any?>(null)
        private set
    val fade = Animatable(1f)

    suspend fun show(next: Any?) {
        if (next == current) return
        when {
            next == null -> {
                previous = null
                current = null
                fade.snapTo(1f)
            }
            next == previous -> {
                previous = null
                current = next
                fade.snapTo(1f)
            }
            else -> {
                previous = current
                current = next
                fade.snapTo(0f)
            }
        }
    }

    suspend fun reveal() {
        if (fade.value < 1f) {
            fade.animateTo(1f, animationSpec = tween(260))
            previous = null
        }
    }
}

/** 按歌曲 key 稳定选一种花瓣形状（同歌重进播放页形状不变，切歌才换）。 */
private fun shapeForSong(key: String): RoundedPolygon =
    SHAPES[abs(key.hashCode()) % SHAPES.size]

private val SHAPES: List<RoundedPolygon> = listOf(
    MaterialShapes.Cookie12Sided,
    MaterialShapes.Cookie9Sided,
    MaterialShapes.Cookie7Sided,
    MaterialShapes.Sunny,
    MaterialShapes.SoftBurst,
    MaterialShapes.Clover8Leaf
).map(::fitForRotation)

/** 按形变进度把 Morph 输出成 Compose Path（复用 scratch 避免逐帧分配）。 */
private fun Morph.fillPath(progress: Float, path: Path, scratch: MutableCubic, width: Float, height: Float) {
    path.rewind()
    var first = true
    forEachCubic(progress, scratch) { c ->
        if (first) {
            path.moveTo(c.anchor0X * width, c.anchor0Y * height)
            first = false
        }
        path.cubicTo(
            c.control0X * width, c.control0Y * height,
            c.control1X * width, c.control1Y * height,
            c.anchor1X * width, c.anchor1Y * height
        )
    }
    path.close()
}

/** 把多边形缩放到外接半径 0.5，旋转时不会越出正方形边界。 */
private fun fitForRotation(polygon: RoundedPolygon): RoundedPolygon {
    val cx = polygon.centerX
    val cy = polygon.centerY
    var maxSq = 0f
    for (cubic in polygon.cubics) maxSq = maxOf(maxSq, cubic.farDistanceSq(cx, cy))
    if (maxSq <= 0f) return polygon
    val scale = 0.5f / sqrt(maxSq)
    return polygon.transformed { x, y ->
        FloatFloatPair((x - cx) * scale + 0.5f, (y - cy) * scale + 0.5f)
    }
}

/** 三次贝塞尔到 (cx, cy) 的最远距离平方：控制点会高估外沿，按采样点算。 */
private fun Cubic.farDistanceSq(cx: Float, cy: Float): Float {
    var max = 0f
    for (i in 0..8) {
        val t = i / 8f
        val u = 1f - t
        val a = u * u * u
        val b = 3f * u * u * t
        val c = 3f * u * t * t
        val d = t * t * t
        val x = a * anchor0X + b * control0X + c * control1X + d * anchor1X - cx
        val y = a * anchor0Y + b * control0Y + c * control1Y + d * anchor1Y - cy
        max = maxOf(max, x * x + y * y)
    }
    return max
}

private const val SPIN_PERIOD_S = 40f

/** 系统「移除动画」开启时降级为静态封面。 */
private fun systemAnimationsOff(view: android.view.View): Boolean =
    android.provider.Settings.Global.getFloat(
        view.context.contentResolver,
        android.provider.Settings.Global.ANIMATOR_DURATION_SCALE,
        1f
    ) == 0f

/** 形变与旋转状态：Morph、进度、角度都只在绘制阶段读取，逐帧不触发重组。 */
@Stable
private class CoverMorphState(initial: RoundedPolygon) {
    var morph by mutableStateOf(Morph(initial, initial))
        private set
    private val progress = Animatable(1f)
    private var from = initial
    private var to = initial
    var angle by mutableFloatStateOf(0f)

    val drawProgress: Float get() = progress.value.coerceIn(-0.05f, 1.05f)

    suspend fun morphTo(target: RoundedPolygon, spec: AnimationSpec<Float>?) {
        if (target === to) return
        from = if (progress.value >= 0.999f) to else from
        to = target
        morph = Morph(from, to)
        if (spec == null) progress.snapTo(1f)
        else progress.animateTo(1f, animationSpec = spec)
    }
}
