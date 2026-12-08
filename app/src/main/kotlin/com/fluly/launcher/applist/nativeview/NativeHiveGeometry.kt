package com.fluly.launcher.applist.nativeview

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * 蜂窝（环形）布局的一个格位。
 *
 * 位置按「轴向坐标 → 笛卡尔」换算，再减去盘心（包围盒中点）让盘心落在视口中心。
 * `centerX/centerY` 是**相对盘心**的偏移，不含平移量 —— 平移是整台盘共享的
 * [NativeHiveGeometry.panX] / [panY]。
 */
internal data class NativeHivePlacement(
    val position: Int,
    val ring: Int,
    val q: Int,
    val r: Int,
    val centerX: Float,
    val centerY: Float,
)

/**
 * 蜂窝（环形）：以屏幕中心为原点，按 1 / 6 / 12 / 18 … 的环容量向外生长。
 *
 * ## 与 [NativeStaggeredGridGeometry] 的区别
 *
 * 那个「错位蜂窝」是**行列错位**的六边晶格，内容按行向下排、靠纵向滚动；这个是
 * **中心向外**的环状蜂窝，圆周方向没有自然的「滚动轴」，只能二维平移。两者几何
 * 完全不同，只是都长着六边形的样子。
 *
 * ## 为什么是「一张可拖的地图」而不是「一屏放完」
 *
 * 环状内容是一个圆盘：一维滚动只能看到上下两段，横向那两段永远够不着。所以这里的
 * 交互模型是**自由二维平移** —— 图标保持设置尺寸铺满整张盘，屏幕只显示其中一块，
 * 手指拖动 / 表冠纵向移动视野，松手带惯性与边界回弹。
 *
 * 早期版本试过「反解图标尺寸把整张盘塞进屏幕」，结果是应用一多图标就缩成一片点阵，
 * 既认不出也点不中，而且「全可见」意味着平移没有余地 —— 表冠和拖动全成了空操作。
 * 现在这条路的代价是外环在屏幕外，但那正是「地图」的语义：走两步就看到了。
 *
 * ## 缩放与平移是两层，不能合并
 *
 * [zoom] 是**视口变换**：格点间距、图标尺寸、平移量全部乘上它。所以它不能改
 * `pitch` / `iconSizePx` —— 那会让盘面在缩放时重新排布（间距变了 = 换了一张盘），
 * 而真正的缩放应该像相机推拉：盘不动，只是看得更近。
 *
 * 缩放与平移的次序也固定为 `(格点 + 平移) × zoom`（与参考实现的 `HoneycombRender`
 * 一致）。反过来的话，缩放中心会被平移量推着走，双指按在某个图标上放大时它会跑。
 *
 * ## 坐标
 *
 * 轴向坐标取 `x = (q + r/2) · pitch`、`y = r · (√3/2) · pitch`，与设计规范一致：
 * 同一行水平排开、相邻行错开半个步长。六条方向上的邻居距离都等于 `pitch`。
 */
internal class NativeHiveGeometry private constructor(
    val viewportWidthPx: Int,
    override val viewportHeightPx: Int,
    /** 格子的图标边长。就是配置里的值，不随应用数量做任何压缩。 */
    val iconSizePx: Float,
    /** 格心间距。 */
    val pitchPx: Float,
    /** 盘心（内容包围盒中点）相对格点原点的偏移。 */
    val clusterCenterX: Float,
    val clusterCenterY: Float,
    /** 内容包围盒尺寸（含图标边长）。 */
    val contentWidthPx: Float,
    val contentHeightPx: Float,
    val placements: List<NativeHivePlacement>,
    /** 轴向坐标 → adapter 位置。反向命中（触点 → 格位）用它做常数时间查表。 */
    private val positionByAxial: Map<Long, Int>,
) : NativeAppGridGeometry {

    /**
     * 盘心相对视口中心的平移量。
     *
     * 交互只改写这一个状态和 [zoom]：拖动与表冠改平移、双指改缩放，几何的其余部分
     * 在应用数量与配置不变时是常量，所以都不重建几何 —— 平移只挪子 View。
     *
     * 写成 `var` 而不是「每次返回新实例」，是因为实现会被 `fillMissing` /
     * `layoutChild` 在每帧读取；重建实例会重新分配上百个 placement。
     *
     * 拖动时会短暂超出 [maxPanX] / [maxPanY]（手指带阻力），松手由 LayoutManager
     * 弹回；渲染层不做 clamp，否则「拉过头再弹回」的手感就没了。捏合时则直接钳住：
     * 缩放锚点已经算好了 pan，再叠一层阻力会让焦点漂。
     */
    var panX: Float = 0f
        private set
    var panY: Float = 0f
        private set

    /**
     * 视口缩放。1 为基础尺寸，[HIVE_MIN_ZOOM] ~ [HIVE_MAX_ZOOM] 是常态区间。
     *
     * 双指捏合时可能短暂越出这个区间（手指带阻力），松手由 LayoutManager 弹回。
     * 与 [panX] 一样，几何的其余部分都是常量 —— 缩放只改这一个数，不重建实例。
     */
    var zoom: Float = 1f
        private set

    /**
     * 盘心最多能偏出视口中心多远（未缩放的几何单位）。
     *
     * 取「内容比视口宽出来的那一半」再加半个图标：内容本来就小于视口时不许拖
     * （0），否则盘会被拖得离开屏幕、却没有更多内容可看。
     *
     * 视口除以 [zoom] 是关键：放大后内容在屏幕上更大，要看到同一条边缘就得挪得更远
     * （几何单位里的边界也更大）；缩小到内容装得下时边界自然收到 0。
     */
    val maxPanX: Float
        get() = max(
            0f,
            (contentWidthPx - viewportWidthPx / zoom) / 2f + iconSizePx * HIVE_PAN_BLEED_RATIO,
        )

    val maxPanY: Float
        get() = max(
            0f,
            (contentHeightPx - viewportHeightPx / zoom) / 2f + iconSizePx * HIVE_PAN_BLEED_RATIO,
        )

    fun setPan(x: Float, y: Float) {
        panX = x
        panY = y
    }

    fun setZoom(value: Float) {
        if (!value.isFinite() || value <= 0f) return
        zoom = value
    }

    /**
     * 内容整张盘都装得下时，平移没有意义 —— 拖动会被钳死、表冠也无事可做。
     *
     * 判据用**缩放后的内容与视口的原始尺寸**，不含 [maxPanX] 里那半个图标的余量：
     * 那点余量只是为了让最外圈能拖到屏心附近，内容本来就不溢出时不该因此认为
     * 「可平移」。缩小到 0.48 时 170 个应用的盘也可能整张进屏，那时就该把手势还给外层。
     */
    fun panHasRoom(): Boolean =
        contentWidthPx * zoom > viewportWidthPx || contentHeightPx * zoom > viewportHeightPx

    override val itemCount: Int
        get() = placements.size

    /** 轴向坐标对应的格位；该格不存在（外环没铺满）时返回 -1。 */
    fun positionAtAxial(q: Int, r: Int): Int =
        positionByAxial[axialKey(q, r)] ?: -1

    override val itemWidthPx: Float
        get() = iconSizePx

    override val itemHeightPx: Float
        get() = iconSizePx

    // 二维平移不走 scrollOffset；基类的滚动度量对它恒为 0。
    override val minimumScrollOffsetPx: Float
        get() = 0f

    override val maximumScrollOffsetPx: Float
        get() = 0f

    // placement 的坐标在 create 里已经减过盘心；这里叠视口平移，再整体乘缩放。
    override fun centerX(position: Int): Float =
        viewportWidthPx / 2f + (placements[position].centerX + panX) * zoom

    override fun screenCenterY(position: Int, scrollOffsetPx: Float): Float =
        viewportHeightPx / 2f + (placements[position].centerY + panY) * zoom + scrollOffsetPx

    /**
     * 全部格位都交给 RecyclerView attach，可见性由 [NativeHiveLayoutManager] 在
     * 绘制期按屏幕范围剔除。
     *
     * 不能用「连续 index 区间」表达可见集合：螺旋序里屏幕内的格位是环状分布，
     * 对应到 position 上是好几段不连续的区间。
     */
    override fun visiblePositionBounds(
        scrollOffsetPx: Float,
        extraLayoutSpacePx: Float,
        output: IntArray,
    ) {
        require(output.size >= 2)
        if (placements.isEmpty()) {
            output[0] = -1
            output[1] = -1
            return
        }
        output[0] = 0
        output[1] = placements.lastIndex
    }

    companion object {
        fun create(
            itemCount: Int,
            viewportWidthPx: Int,
            viewportHeightPx: Int,
            iconSizePx: Float,
            gapRatio: Float = HIVE_GAP_RATIO,
            /** 重建几何时带上的当前缩放：视口/配置变化不该把用户的缩放重置回 1。 */
            zoom: Float = 1f,
        ): NativeHiveGeometry {
            require(itemCount >= 0)
            require(viewportWidthPx > 0 && viewportHeightPx > 0)
            val icon = iconSizePx.takeIf { it.isFinite() && it > 0f } ?: 1f
            val pitch = icon * gapRatio.coerceIn(1.05f, 2f)
            val raw = hiveSlots(itemCount).map { slot ->
                val x = (slot.q + slot.r / 2f) * pitch
                val y = slot.r * HIVE_ROW_RATIO * pitch
                Triple(slot, x, y)
            }
            val minX = raw.minOfOrNull { it.second } ?: 0f
            val maxX = raw.maxOfOrNull { it.second } ?: 0f
            val minY = raw.minOfOrNull { it.third } ?: 0f
            val maxY = raw.maxOfOrNull { it.third } ?: 0f
            // 最外环不满时盘不是中心对称的（170 个应用的第 7 环只铺了 43 格），
            // 用包围盒中点而不是原点当盘心，否则平移量为 0 时视觉重心会偏。
            val clusterCenterX = (minX + maxX) / 2f
            val clusterCenterY = (minY + maxY) / 2f
            val placements = raw.map { (slot, x, y) ->
                NativeHivePlacement(
                    position = slot.position,
                    ring = slot.ring,
                    q = slot.q,
                    r = slot.r,
                    centerX = x - clusterCenterX,
                    centerY = y - clusterCenterY,
                )
            }
            return NativeHiveGeometry(
                viewportWidthPx = viewportWidthPx,
                viewportHeightPx = viewportHeightPx,
                iconSizePx = icon,
                pitchPx = pitch,
                clusterCenterX = clusterCenterX,
                clusterCenterY = clusterCenterY,
                contentWidthPx = (maxX - minX) + icon,
                contentHeightPx = (maxY - minY) + icon,
                placements = placements,
                positionByAxial = placements.associate { axialKey(it.q, it.r) to it.position },
            ).also { it.setZoom(zoom.coerceIn(HIVE_MIN_ZOOM, HIVE_MAX_ZOOM)) }
        }

        private fun axialKey(q: Int, r: Int): Long =
            (q.toLong() shl 32) xor (r.toLong() and 0xffffffffL)
    }
}

internal data class HiveSlot(
    val position: Int,
    val ring: Int,
    val q: Int,
    val r: Int,
)

/**
 * 生成 `count` 个格位：环号从小到大，环内按「从 12 点方向顺时针」的极角排序。
 *
 * 环容量是 1 / 6 / 12 / 18 …（第 k 环 6k 个），所以 7 个应用正好铺满内两环。
 * 注意晶格本身有 60° 的六重对称：横向成行时顶点落在 0°/60°…，12 点方向正好落在
 * 两个顶点之间，因此「12 点起顺时针」的实际含义是**从 12 点后最近的那个格位开始**。
 */
internal fun hiveSlots(count: Int): List<HiveSlot> {
    if (count <= 0) return emptyList()
    val result = ArrayList<HiveSlot>(count)
    result += HiveSlot(position = 0, ring = 0, q = 0, r = 0)
    var ring = 1
    while (result.size < count) {
        val ringSlots = ringCoordinates(ring)
            .sortedBy { clockwiseFromTop(it.first, it.second) }
        for ((q, r) in ringSlots) {
            if (result.size >= count) break
            result += HiveSlot(position = result.size, ring = ring, q = q, r = r)
        }
        ring++
    }
    return result
}

/** 第 [ring] 环的全部轴向坐标（6·ring 个）。 */
internal fun ringCoordinates(ring: Int): List<Pair<Int, Int>> {
    if (ring <= 0) return listOf(0 to 0)
    val out = ArrayList<Pair<Int, Int>>(6 * ring)
    for (q in -ring..ring) {
        val rMin = max(-ring, -q - ring)
        val rMax = min(ring, -q + ring)
        for (r in rMin..rMax) {
            val distance = max(abs(q), max(abs(r), abs(q + r)))
            if (distance == ring) out += q to r
        }
    }
    return out
}

/** 极角：以屏幕正上方为 0，顺时针递增，落在 `[0, 2π)`。 */
private fun clockwiseFromTop(q: Int, r: Int): Double {
    val x = q + r / 2.0
    val y = r * HIVE_ROW_RATIO.toDouble()
    val angle = atan2(y, x) - (-PI / 2.0)
    val wrapped = angle % (2 * PI)
    return if (wrapped < 0) wrapped + 2 * PI else wrapped
}

/**
 * 环形蜂窝子项的绘制期视觉：径向鱼眼。
 *
 * 与错位蜂窝那套按「行」触发、与星环那套按「上下边缘」触发不同，环状布局的衰减
 * 半径是**二维**的：离屏幕中心越远越小、越淡、越往中心收。三条系数 0.42 / 0.26 /
 * 0.16 直接来自设计规范，缩放承担绝大部分立体感。
 *
 * 半径取短边的 0.84 —— 覆盖整个屏幕（半屏只有 0.5 短边）。也就是说屏幕边缘的图标
 * 只缩 5% 左右，越靠角落越明显。这条曲线是「中心轻微放大」而不是「隧道」：平顶区
 * 0.18 让最内两环大小几乎一致，不会出现「正中间那个特别大」的假焦点。
 *
 * `d²` 归一化后省掉开方。
 */
internal fun nativeHiveChildVisual(
    centerX: Float,
    centerY: Float,
    viewportWidth: Float,
    viewportHeight: Float,
    config: NativeAppListConfig,
    output: NativeSpatialChildVisual = NativeSpatialChildVisual(),
): NativeSpatialChildVisual {
    if (
        viewportWidth <= 0f || viewportHeight <= 0f ||
        !centerX.isFinite() || !centerY.isFinite()
    ) {
        return output.set(1f, 1f, 0f, 0f, 0f, 1f)
    }
    val strength = config.fisheyeStrength
        .takeIf(Float::isFinite)
        ?.coerceIn(0f, 1f)
        ?: 0f
    if (!config.fisheyeEnabled || strength <= 0f) {
        return output.set(1f, 1f, 0f, 0f, 0f, 1f)
    }
    val radius = min(viewportWidth, viewportHeight) * HIVE_FISHEYE_RADIUS_FRACTION
    if (radius <= 0f) return output.set(1f, 1f, 0f, 0f, 0f, 1f)
    val dx = centerX - viewportWidth / 2f
    val dy = centerY - viewportHeight / 2f
    val normalized = (dx * dx + dy * dy) / (radius * radius)
    val t = ((normalized - HIVE_FISHEYE_FLAT) / (1f - HIVE_FISHEYE_FLAT)).coerceIn(0f, 1f)
    val eased = t * t * (3f - 2f * t) * strength
    val scale = 1f - HIVE_FISHEYE_SQUASH * eased
    val alpha = 1f - HIVE_FISHEYE_FADE * eased
    val pull = HIVE_FISHEYE_PULL * eased
    return output.set(
        scale = scale,
        alpha = alpha.coerceIn(0.24f, 1f),
        translationX = -dx * pull,
        translationY = -dy * pull,
        blurRadiusPx = 0f,
        saturation = 1f,
    )
}

/** 格心间距 / 图标边长。0.3 的可见缝隙，56dp 基准下约 16.8dp。 */
internal const val HIVE_GAP_RATIO: Float = 1.3f

/** 六边形的高 / 边长比：√3 / 2。 */
internal const val HIVE_ROW_RATIO: Float = 0.8660254f

/**
 * 平移边界在「内容比视口多出来的那一半」之外再放宽的余量，按图标边长的比例。
 *
 * 0.55 让最外一圈能拖到接近屏幕中心：不然边缘那一格的图标只能停在屏幕边，手指
 * 够不着它的中间。
 */
internal const val HIVE_PAN_BLEED_RATIO: Float = 0.55f

/**
 * 手指拖过边界后的跟随比例。
 *
 * 与 iOS / Wear 的惯用手感一致：越界部分只跟 34%，松开手指再弹回。硬钳死会让
 * 「已经到底了」和「这一下没推动」分辨不出来。
 */
internal const val HIVE_DRAG_RESISTANCE: Float = 0.34f

/** 松手回弹 / 表冠滚动的动画时长。表冠 378ms 与参考实现的滚动手感对齐。 */
internal const val HIVE_ROTARY_ANIM_MS: Int = 378

/** 惯性滚动时允许越界多少（交给 OverScroller 自己弹回），按图标边长的比例。 */
internal const val HIVE_FLING_OVERSCROLL_RATIO: Float = 0.72f

/** 惯性摩擦系数乘数。比系统默认更早停下 —— 手表的盘面小，滑太远会晕。 */
internal const val HIVE_FLING_FRICTION_SCALE: Float = 0.55f

/** 缩放下限 / 上限，与参考实现的 `viewportZoom` 区间一致。 */
internal const val HIVE_MIN_ZOOM: Float = 0.48f
internal const val HIVE_MAX_ZOOM: Float = 1.38f

/**
 * 捏合比例到缩放的幂次。
 *
 * 小于 1 是「手比屏幕慢」：`ScaleGestureDetector` 报的是两指间距的原始比例，手表屏幕
 * 小、两指本来就贴得近，1:1 映射会让 0.48~1.38 的区间两下就滑到底。0.86 让同样的
 * 捏合幅度只走 86% 的缩放，微调更容易。
 */
internal const val HIVE_ZOOM_RATE: Float = 0.86f

/** 越出缩放区间后的跟随比例。和拖动一样，留出「到头了」的手感。 */
internal const val HIVE_ZOOM_RESISTANCE: Float = 0.22f

/** 松手后缩放回弹的最短时长；幅度越大越久，上限再加 [HIVE_ZOOM_ANIM_EXTRA_MS]。 */
internal const val HIVE_ZOOM_ANIM_MIN_MS: Int = 170
internal const val HIVE_ZOOM_ANIM_EXTRA_MS: Int = 90

/**
 * 捏合时保持 [focusOffsetPx] 处的内容不动所需的新平移量。
 *
 * 屏幕坐标是 `中心 + (格点 + 平移) × zoom`。要让焦点下的格点 `p` 在缩放前后落在
 * 同一像素：`(p + pan0)·z0 = (p + pan1)·z1`，解出 `pan1 = pan0 + 焦点偏移·(1/z1 − 1/z0)`。
 * 结果与 `p` 无关，所以整张盘会像被两根手指「捏住」一样一起缩放，而不是绕屏幕中心。
 */
internal fun hivePinchPan(
    pan: Float,
    focusOffsetPx: Float,
    fromZoom: Float,
    toZoom: Float,
): Float {
    if (fromZoom <= 0f || toZoom <= 0f) return pan
    return pan + focusOffsetPx * (1f / toZoom - 1f / fromZoom)
}

/** 越出 0.48~1.38 的部分只跟 22%，交给松手时的回弹。 */
internal fun hiveZoomResisted(raw: Float): Float = when {
    raw < HIVE_MIN_ZOOM -> HIVE_MIN_ZOOM + (raw - HIVE_MIN_ZOOM) * HIVE_ZOOM_RESISTANCE
    raw > HIVE_MAX_ZOOM -> HIVE_MAX_ZOOM + (raw - HIVE_MAX_ZOOM) * HIVE_ZOOM_RESISTANCE
    else -> raw
}

/** 鱼眼衰减半径，占短边的比例。0.84 覆盖整个屏幕，仅角落明显衰减。 */
internal const val HIVE_FISHEYE_RADIUS_FRACTION: Float = 0.84f

/** 中心平顶区：归一化距离小于它不衰减。 */
internal const val HIVE_FISHEYE_FLAT: Float = 0.18f

internal const val HIVE_FISHEYE_SQUASH: Float = 0.42f
internal const val HIVE_FISHEYE_FADE: Float = 0.26f
internal const val HIVE_FISHEYE_PULL: Float = 0.16f

/** 把格心与图标尺寸四舍五入成整数像素，避免相邻格子差 1px 的抖动。 */
internal fun NativeHiveGeometry.layoutSizePx(): Int =
    iconSizePx.roundToInt().coerceAtLeast(1)
