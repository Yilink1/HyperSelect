package io.github.yilink1.hyperselect

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BlendMode
import android.graphics.BlendModeColorFilter
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.PorterDuff
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.drawable.Drawable
import android.graphics.drawable.DrawableWrapper
import androidx.core.content.ContextCompat
import kotlin.math.abs
import kotlin.math.roundToInt

object TileIconHelper {

    private data class IconMetrics(
        val isMonochrome: Boolean,
        val isLowContrast: Boolean,
        val hasContent: Boolean,
        val centerX: Float = 0.5f,
        val centerY: Float = 0.5f,
        val scale: Float = 1f
    )

    private fun fittedRect(iw: Int, ih: Int, boxSize: Float): RectF {
        if (iw <= 0 || ih <= 0 || iw == ih) {
            return RectF(0f, 0f, boxSize, boxSize)
        }
        val aspect = iw.toFloat() / ih.toFloat()
        val w: Float
        val h: Float
        if (aspect > 1f) {
            w = boxSize
            h = boxSize / aspect
        } else {
            h = boxSize
            w = boxSize * aspect
        }
        val dx = (boxSize - w) * 0.5f
        val dy = (boxSize - h) * 0.5f
        return RectF(dx, dy, dx + w, dy + h)
    }

    /** 一次离屏采样同时分析图标是否单色、相对卡片背景是否低对比度，以及去除透明留白后的视觉中心与缩放比。 */
    private fun analyzeIcon(original: Drawable, cardBgColor: Int? = null): IconMetrics {
        val sampleSize = 96
        val sampleBitmap = Bitmap.createBitmap(sampleSize, sampleSize, Bitmap.Config.ARGB_8888)
        try {
            val sampleCanvas = Canvas(sampleBitmap)
            val probe = original.constantState?.newDrawable()?.mutate() ?: original
            val prevBounds = if (probe === original) probe.copyBounds() else null
            val fit = fittedRect(probe.intrinsicWidth, probe.intrinsicHeight, sampleSize.toFloat())
            probe.setBounds(
                fit.left.roundToInt(),
                fit.top.roundToInt(),
                fit.right.roundToInt(),
                fit.bottom.roundToInt()
            )
            probe.draw(sampleCanvas)
            if (prevBounds != null) {
                probe.bounds = prevBounds
            }

            val pixels = IntArray(sampleSize * sampleSize)
            sampleBitmap.getPixels(pixels, 0, sampleSize, 0, 0, sampleSize, sampleSize)

            val bgR = cardBgColor?.let { Color.red(it) } ?: 0
            val bgG = cardBgColor?.let { Color.green(it) } ?: 0
            val bgB = cardBgColor?.let { Color.blue(it) } ?: 0

            var coloredCount = 0
            var contrastingCount = 0
            var monoVisibleCount = 0
            var boundsVisibleCount = 0
            var minX = sampleSize
            var minY = sampleSize
            var maxX = -1
            var maxY = -1

            for (y in 0 until sampleSize) {
                val rowOffset = y * sampleSize
                for (x in 0 until sampleSize) {
                    val pixel = pixels[rowOffset + x]
                    val alpha = Color.alpha(pixel)
                    if (alpha > 24) {
                        boundsVisibleCount++
                        if (x < minX) minX = x
                        if (x > maxX) maxX = x
                        if (y < minY) minY = y
                        if (y > maxY) maxY = y
                    }
                    if (alpha > 40) {
                        monoVisibleCount++
                        val r = Color.red(pixel)
                        val g = Color.green(pixel)
                        val b = Color.blue(pixel)
                        // 有明显色彩偏离说明是彩色像素，允许极少数抗锯齿杂边
                        if (maxOf(r, g, b) - minOf(r, g, b) > 20) {
                            coloredCount++
                        }
                        if (cardBgColor != null) {
                            val diff = maxOf(abs(r - bgR), abs(g - bgG), abs(b - bgB))
                            if (diff >= 48) {
                                contrastingCount++
                            }
                        }
                    }
                }
            }

            val isMonochrome = monoVisibleCount > 0 && coloredCount * 20 <= monoVisibleCount
            val isLowContrast = cardBgColor != null && monoVisibleCount > 0 &&
                contrastingCount * 100 < monoVisibleCount * 15
            if (boundsVisibleCount == 0 || minX > maxX || minY > maxY) {
                return IconMetrics(
                    isMonochrome = isMonochrome,
                    isLowContrast = isLowContrast,
                    hasContent = false
                )
            }

            val nx0 = minX.toFloat() / sampleSize
            val ny0 = minY.toFloat() / sampleSize
            val nx1 = (maxX + 1).toFloat() / sampleSize
            val ny1 = (maxY + 1).toFloat() / sampleSize
            val cw = nx1 - nx0
            val ch = ny1 - ny0
            val bboxArea = ((maxX - minX + 1) * (maxY - minY + 1)).coerceAtLeast(1)
            val bboxFill = boundsVisibleCount.toFloat() / bboxArea

            // 实心方块/满底图标在视觉上比镂空线条图标更重，轻微下调目标占比以达到光学一致
            val opticalFill = when {
                bboxFill > 0.75f -> 0.78f
                bboxFill > 0.55f -> 0.88f - (bboxFill - 0.55f) * 0.5f
                else -> 0.88f
            }
            val maxSpan = maxOf(cw, ch).coerceAtLeast(0.01f)
            val scale = (opticalFill / maxSpan).coerceIn(0.70f, 2.2f)

            return IconMetrics(
                isMonochrome = isMonochrome,
                isLowContrast = isLowContrast,
                hasContent = true,
                centerX = (nx0 + nx1) * 0.5f,
                centerY = (ny0 + ny1) * 0.5f,
                scale = scale
            )
        } finally {
            sampleBitmap.recycle()
        }
    }

    /** 保持原始矢量/位图锐利度，仅通过重算子 Drawable 绘制边界统一视觉尺寸与居中对齐。 */
    private class NormalizedTileDrawable(
        wrapped: Drawable,
        private val contentCenterX: Float,
        private val contentCenterY: Float,
        private val scale: Float,
        private val intrinsicSize: Int
    ) : DrawableWrapper(wrapped) {

        override fun getIntrinsicWidth(): Int = intrinsicSize
        override fun getIntrinsicHeight(): Int = intrinsicSize
        override fun getConstantState(): ConstantState? = null

        override fun onBoundsChange(bounds: Rect) {
            val w = bounds.width().toFloat()
            val h = bounds.height().toFloat()
            if (w <= 0f || h <= 0f) {
                super.onBoundsChange(bounds)
                return
            }
            val child = drawable ?: return
            val box = minOf(w, h)
            val boxLeft = bounds.left + (w - box) * 0.5f
            val boxTop = bounds.top + (h - box) * 0.5f

            val base = fittedRect(child.intrinsicWidth, child.intrinsicHeight, box)
            val targetCenterX = boxLeft + box * 0.5f
            val targetCenterY = boxTop + box * 0.5f
            val srcCenterX = contentCenterX * box
            val srcCenterY = contentCenterY * box

            val left = (targetCenterX + (base.left - srcCenterX) * scale).roundToInt()
            val top = (targetCenterY + (base.top - srcCenterY) * scale).roundToInt()
            val right = (targetCenterX + (base.right - srcCenterX) * scale).roundToInt()
            val bottom = (targetCenterY + (base.bottom - srcCenterY) * scale).roundToInt()
            child.setBounds(left, top, right, bottom)
        }

        override fun draw(canvas: Canvas) {
            val save = canvas.save()
            canvas.clipRect(bounds)
            super.draw(canvas)
            canvas.restoreToCount(save)
        }
    }

    /** 判断图标是否只含灰度像素（单色遮罩），不修改原 Drawable。 */
    fun isMonochrome(original: Drawable): Boolean {
        return runCatching { analyzeIcon(original).isMonochrome }.getOrDefault(false)
    }

    /**
     * 快捷设置磁贴图标通常是单色遮罩，系统下拉面板会按主题重新着色；
     * 同时各家图标自带透明留白不一，这里统一归一化可见区域尺寸与居中对齐。
     */
    fun processTileIcon(context: Context, original: Drawable): Drawable {
        return runCatching {
            val cardBg = ContextCompat.getColor(context, R.color.hyper_card_bg)
            val metrics = analyzeIcon(original, cardBg)
            val prepared = (original.constantState?.newDrawable(context.resources)?.mutate()
                ?: original.mutate())
            if (metrics.isMonochrome || metrics.isLowContrast) {
                val textColor = ContextCompat.getColor(context, R.color.hyper_text_primary)
                prepared.setTint(textColor)
                prepared.setTintMode(PorterDuff.Mode.SRC_IN)
                prepared.colorFilter = BlendModeColorFilter(textColor, BlendMode.SRC_IN)
            }
            if (!metrics.hasContent) {
                prepared
            } else {
                val intrinsicPx = (28 * context.resources.displayMetrics.density).roundToInt().coerceAtLeast(1)
                NormalizedTileDrawable(
                    wrapped = prepared,
                    contentCenterX = metrics.centerX,
                    contentCenterY = metrics.centerY,
                    scale = metrics.scale,
                    intrinsicSize = intrinsicPx
                )
            }
        }.getOrDefault(original)
    }
}
