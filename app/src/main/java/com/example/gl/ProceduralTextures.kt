package com.example.gl

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RadialGradient
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.opengl.GLES30
import android.opengl.GLUtils
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

data class TextureSet(
    val wallHouse: Int,
    val wallYard: Int,
    val wallHotel: Int,
    val wallCemetery: Int,
    val wallChurch: Int,
    val wallSewer: Int,
    val floorHouse: Int,
    val floorYard: Int,
    val floorHotel: Int,
    val floorCemetery: Int,
    val floorChurch: Int,
    val floorSewer: Int,
    val ceilingIndoors: Int,
    val ceilingChurch: Int,
    val ceilingSewer: Int,
    val ceilingSky: Int,
    val door: Int,
    val doorLocked: Int,
    val prop: Int,
    val propWood: Int,
    val propRust: Int,
    val book: Int,
    val key: Int,
    val slendrina: Int,
    val exitPortal: Int,
    val rat: Int,
    val batWing: Int
) {
    fun allIds(): IntArray = intArrayOf(
        wallHouse, wallYard, wallHotel, wallCemetery, wallChurch, wallSewer,
        floorHouse, floorYard, floorHotel, floorCemetery, floorChurch, floorSewer,
        ceilingIndoors, ceilingChurch, ceilingSewer, ceilingSky,
        door, doorLocked, prop, propWood, propRust,
        book, key, slendrina, exitPortal, rat, batWing
    )
}

object ProceduralTextures {

    const val SLENDRINA_ASSET_PATH = "assets/aistudio/Gemini_Generated_Image_vipyruvipyruvipy_de71a99a.jpeg"

    fun loadSlendrinaPortraitBitmap(context: Context?, maxDimPx: Int = 384): Bitmap? {
        if (context == null) return null
        return try {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            context.assets.open(SLENDRINA_ASSET_PATH).use { stream ->
                BitmapFactory.decodeStream(stream, null, bounds)
            }
            var sampleSize = 1
            val longest = maxOf(bounds.outWidth, bounds.outHeight)
            if (longest > maxDimPx && maxDimPx > 0) {
                while ((longest / (sampleSize * 2)) >= maxDimPx) {
                    sampleSize *= 2
                }
            }
            val decodeOpts = BitmapFactory.Options().apply {
                inSampleSize = sampleSize
                inPreferredConfig = Bitmap.Config.ARGB_8888
            }
            context.assets.open(SLENDRINA_ASSET_PATH).use { stream ->
                BitmapFactory.decodeStream(stream, null, decodeOpts)
            }
        } catch (_: Throwable) {
            null
        }
    }

    fun createAll(context: Context? = null): TextureSet {
        return TextureSet(
            wallHouse = uploadBitmap(
                makeWallpaper(
                    base = Color.rgb(72, 58, 49),
                    stripe = Color.rgb(46, 36, 31),
                    wainscot = Color.rgb(32, 20, 14)
                ),
                repeat = true,
                useMipmap = true
            ),
            wallYard = uploadBitmap(makeStoneWall(), repeat = true, useMipmap = true),
            wallHotel = uploadBitmap(
                makeWallpaper(
                    base = Color.rgb(78, 30, 36),
                    stripe = Color.rgb(50, 18, 22),
                    wainscot = Color.rgb(28, 16, 14)
                ),
                repeat = true,
                useMipmap = true
            ),
            wallCemetery = uploadBitmap(makeCemeteryWall(), repeat = true, useMipmap = true),
            wallChurch = uploadBitmap(makeChurchWall(), repeat = true, useMipmap = true),
            wallSewer = uploadBitmap(makeSewerWall(), repeat = true, useMipmap = true),
            floorHouse = uploadBitmap(makeWoodPlanks(Color.rgb(62, 41, 27), Color.rgb(28, 17, 11)), repeat = true, useMipmap = true),
            floorYard = uploadBitmap(makeGroundYard(), repeat = true, useMipmap = true),
            floorHotel = uploadBitmap(makeHotelCarpet(), repeat = true, useMipmap = true),
            floorCemetery = uploadBitmap(makeCemeteryGround(), repeat = true, useMipmap = true),
            floorChurch = uploadBitmap(makeChurchFlagstones(), repeat = true, useMipmap = true),
            floorSewer = uploadBitmap(makeSewerFloor(), repeat = true, useMipmap = true),
            ceilingIndoors = uploadBitmap(makePlasterCeiling(), repeat = true, useMipmap = true),
            ceilingChurch = uploadBitmap(makeChurchVaultCeiling(), repeat = true, useMipmap = true),
            ceilingSewer = uploadBitmap(makeSewerCeiling(), repeat = true, useMipmap = true),
            ceilingSky = uploadBitmap(makeNightSky(), repeat = true, useMipmap = true),
            door = uploadBitmap(makeDoor(locked = false), repeat = false, useMipmap = true),
            doorLocked = uploadBitmap(makeDoor(locked = true), repeat = false, useMipmap = true),
            prop = uploadBitmap(makePropStone(), repeat = true, useMipmap = true),
            propWood = uploadBitmap(makeDarkOakProp(), repeat = true, useMipmap = true),
            propRust = uploadBitmap(makeRustedIronProp(), repeat = true, useMipmap = true),
            book = uploadBitmap(makeOccultBook(), repeat = false, useMipmap = true),
            key = uploadBitmap(makeBrassKey(), repeat = false, useMipmap = true),
            slendrina = uploadBitmap(makeSlendrinaSprite(context), repeat = false, useMipmap = false),
            exitPortal = uploadBitmap(makeExitSeal(), repeat = false, useMipmap = true),
            rat = uploadBitmap(makeRatFurTexture(), repeat = false, useMipmap = true),
            batWing = uploadBitmap(makeBatWingTexture(), repeat = false, useMipmap = true)
        )
    }

    private fun uploadBitmap(bmp: Bitmap, repeat: Boolean, useMipmap: Boolean): Int {
        val texIds = IntArray(1)
        GLES30.glGenTextures(1, texIds, 0)
        val id = texIds[0]
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, id)
        val wrap = if (repeat) GLES30.GL_REPEAT else GLES30.GL_CLAMP_TO_EDGE
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_S, wrap)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_T, wrap)
        GLES30.glTexParameteri(
            GLES30.GL_TEXTURE_2D,
            GLES30.GL_TEXTURE_MIN_FILTER,
            if (useMipmap) GLES30.GL_LINEAR_MIPMAP_LINEAR else GLES30.GL_LINEAR
        )
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MAG_FILTER, GLES30.GL_LINEAR)
        GLUtils.texImage2D(GLES30.GL_TEXTURE_2D, 0, bmp, 0)
        if (useMipmap) {
            GLES30.glGenerateMipmap(GLES30.GL_TEXTURE_2D)
        }
        bmp.recycle()
        return id
    }

    private fun makeWallpaper(base: Int, stripe: Int, wainscot: Int): Bitmap {
        val size = 512
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        c.drawColor(base)
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        p.color = stripe
        for (x in 0 until size step 48) {
            c.drawRect(x.toFloat(), 0f, (x + 18).toFloat(), size * 0.68f, p)
        }
        // Subtle Victorian damask diamond motifs along stripes
        val motif = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(46, 210, 185, 145)
            style = Paint.Style.STROKE
            strokeWidth = 2.5f
        }
        for (y in 24 until (size * 0.65f).toInt() step 64) {
            for (x in 24 until size step 48) {
                val path = Path().apply {
                    moveTo(x.toFloat(), (y - 12).toFloat())
                    lineTo((x + 10).toFloat(), y.toFloat())
                    lineTo(x.toFloat(), (y + 12).toFloat())
                    lineTo((x - 10).toFloat(), y.toFloat())
                    close()
                }
                c.drawPath(path, motif)
            }
        }
        // Damp stains, mildew, and peeling cracks
        val rng = Random(base)
        for (i in 0 until 140) {
            p.color = Color.argb(rng.nextInt(18, 62), 10, 8, 8)
            c.drawCircle(rng.nextFloat() * size, rng.nextFloat() * size, rng.nextFloat() * 28f + 6f, p)
        }
        val crack = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(95, 18, 12, 10)
            strokeWidth = 2f
            style = Paint.Style.STROKE
        }
        for (i in 0 until 14) {
            var cx = rng.nextFloat() * size
            var cy = rng.nextFloat() * size * 0.65f
            val path = Path().apply { moveTo(cx, cy) }
            repeat(5) {
                cx += rng.nextFloat() * 34f - 17f
                cy += rng.nextFloat() * 36f + 6f
                path.lineTo(cx, cy)
            }
            c.drawPath(path, crack)
        }

        // Wood wainscoting on lower third with depth shadow & beveled panels
        p.color = wainscot
        c.drawRect(0f, size * 0.68f, size.toFloat(), size.toFloat(), p)
        val railHighlight = Paint().apply {
            color = Color.rgb(92, 64, 42)
            strokeWidth = 6f
        }
        c.drawLine(0f, size * 0.68f, size.toFloat(), size * 0.68f, railHighlight)
        val railShadow = Paint().apply {
            color = Color.rgb(16, 10, 8)
            strokeWidth = 6f
        }
        c.drawLine(0f, size * 0.695f, size.toFloat(), size * 0.695f, railShadow)

        val panelTrim = Paint().apply {
            style = Paint.Style.STROKE
            strokeWidth = 4f
            color = Color.rgb(74, 50, 33)
        }
        val panelShadow = Paint().apply {
            style = Paint.Style.STROKE
            strokeWidth = 4f
            color = Color.rgb(18, 11, 8)
        }
        for (x in 0 until size step 128) {
            c.drawRect(x + 14f, size * 0.74f, x + 114f, size * 0.94f, panelTrim)
            c.drawRect(x + 18f, size * 0.75f, x + 110f, size * 0.93f, panelShadow)
        }
        return bmp
    }

    private fun makeStoneWall(): Bitmap {
        val size = 512
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        c.drawColor(Color.rgb(22, 25, 29)) // deep mortar
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        val rng = Random(99)
        for (row in 0 until 8) {
            val y = row * 64f
            val offset = if (row % 2 == 0) 0f else 64f
            for (col in -1 until 5) {
                val x = col * 128f + offset
                val shade = rng.nextInt(46, 82)
                p.shader = LinearGradient(
                    x, y + 4f, x, y + 60f,
                    Color.rgb(shade + 12, shade + 16, shade + 20),
                    Color.rgb(shade - 10, shade - 6, shade - 2),
                    Shader.TileMode.CLAMP
                )
                c.drawRoundRect(x + 4f, y + 4f, x + 124f, y + 60f, 8f, 8f, p)
                p.shader = null
            }
        }
        // Surface grit & creeping damp moss
        for (i in 0 until 220) {
            p.color = Color.argb(rng.nextInt(25, 65), 14, 16, 18)
            c.drawCircle(rng.nextFloat() * size, rng.nextFloat() * size, rng.nextFloat() * 7f + 2f, p)
        }
        for (i in 0 until 48) {
            p.color = Color.argb(rng.nextInt(40, 88), 32, 68, 40)
            c.drawCircle(rng.nextFloat() * size, rng.nextFloat() * size, rng.nextFloat() * 26f + 8f, p)
        }
        return bmp
    }

    private fun makeWoodPlanks(light: Int, dark: Int): Bitmap {
        val size = 512
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        c.drawColor(light)
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        val rng = Random(17)
        for (row in 0 until 8) {
            val y = row * 64f
            p.color = Color.argb(rng.nextInt(20, 75), 18, 10, 6)
            c.drawRect(0f, y, size.toFloat(), y + 64f, p)

            // Fine wood grain streaks
            val grain = Paint().apply {
                color = Color.argb(36, 22, 12, 8)
                strokeWidth = 2f
            }
            for (g in 0 until 6) {
                val gy = y + 8f + g * 9f + rng.nextFloat() * 3f
                c.drawLine(0f, gy, size.toFloat(), gy, grain)
            }

            // Plank seam + subtle highlight
            p.color = dark
            p.strokeWidth = 4f
            c.drawLine(0f, y, size.toFloat(), y, p)
            val jointX = ((row * 193) % 400) + 56f
            c.drawLine(jointX, y, jointX, y + 64f, p)

            // Nail heads near plank joint
            p.color = Color.rgb(20, 18, 18)
            c.drawCircle(jointX - 10f, y + 14f, 3.5f, p)
            c.drawCircle(jointX - 10f, y + 50f, 3.5f, p)
            c.drawCircle(jointX + 10f, y + 14f, 3.5f, p)
            c.drawCircle(jointX + 10f, y + 50f, 3.5f, p)
        }
        return bmp
    }

    private fun makeGroundYard(): Bitmap {
        val size = 512
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        c.drawColor(Color.rgb(24, 30, 26))
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        val rng = Random(303)
        for (i in 0 until 520) {
            val g = rng.nextInt(22, 58)
            p.color = Color.argb(135, g - 8, g + 4, g - 10)
            c.drawCircle(rng.nextFloat() * size, rng.nextFloat() * size, rng.nextFloat() * 14f + 3f, p)
        }
        // Scattered dark stones & wet mud patches
        for (i in 0 until 75) {
            val s = rng.nextInt(38, 66)
            p.color = Color.argb(115, s, s + 2, s + 6)
            c.drawOval(
                RectF(
                    rng.nextFloat() * size,
                    rng.nextFloat() * size,
                    0f, 0f
                ).apply {
                    right = left + rng.nextFloat() * 18f + 6f
                    bottom = top + rng.nextFloat() * 12f + 4f
                },
                p
            )
        }
        return bmp
    }

    private fun makeHotelCarpet(): Bitmap {
        val size = 512
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        c.drawColor(Color.rgb(66, 16, 22))
        val gold = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(112, 80, 38)
            style = Paint.Style.STROKE
            strokeWidth = 4f
        }
        val inner = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(120, 152, 114, 54)
            style = Paint.Style.STROKE
            strokeWidth = 2f
        }
        for (y in 0 until size step 128) {
            for (x in 0 until size step 128) {
                val path = Path().apply {
                    moveTo(x + 64f, y + 12f)
                    lineTo(x + 116f, y + 64f)
                    lineTo(x + 64f, y + 116f)
                    lineTo(x + 12f, y + 64f)
                    close()
                }
                c.drawPath(path, gold)
                c.drawCircle(x + 64f, y + 64f, 18f, inner)
            }
        }
        val rng = Random(515)
        val stain = Paint()
        for (i in 0 until 75) {
            stain.color = Color.argb(52, 14, 6, 8)
            c.drawCircle(rng.nextFloat() * size, rng.nextFloat() * size, rng.nextFloat() * 34f + 8f, stain)
        }
        return bmp
    }

    private fun makePlasterCeiling(): Bitmap {
        val size = 512
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        c.drawColor(Color.rgb(34, 30, 33))
        val rng = Random(77)
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        for (i in 0 until 95) {
            p.color = Color.argb(48, 14, 11, 14)
            c.drawCircle(rng.nextFloat() * size, rng.nextFloat() * size, rng.nextFloat() * 38f + 10f, p)
        }
        val seam = Paint().apply {
            color = Color.argb(70, 16, 13, 15)
            strokeWidth = 3f
        }
        for (k in 128 until size step 128) {
            c.drawLine(k.toFloat(), 0f, k.toFloat(), size.toFloat(), seam)
            c.drawLine(0f, k.toFloat(), size.toFloat(), k.toFloat(), seam)
        }
        return bmp
    }

    private fun makeNightSky(): Bitmap {
        val size = 512
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        c.drawColor(Color.rgb(8, 13, 25))
        val rng = Random(888)
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        // Eerie moonlit cloud wisps
        for (i in 0 until 26) {
            p.color = Color.argb(rng.nextInt(14, 36), 38, 52, 78)
            c.drawOval(
                RectF(
                    rng.nextFloat() * size,
                    rng.nextFloat() * size,
                    0f, 0f
                ).apply {
                    right = left + rng.nextFloat() * 140f + 50f
                    bottom = top + rng.nextFloat() * 44f + 16f
                },
                p
            )
        }
        for (i in 0 until 130) {
            val b = rng.nextInt(140, 245)
            p.color = Color.rgb(b, b, 255)
            c.drawCircle(rng.nextFloat() * size, rng.nextFloat() * size, rng.nextFloat() * 2.2f + 0.6f, p)
        }
        // Pale crescent moon
        p.color = Color.argb(215, 224, 234, 255)
        c.drawCircle(372f, 128f, 26f, p)
        p.color = Color.rgb(10, 16, 30)
        c.drawCircle(382f, 122f, 22f, p)
        return bmp
    }

    private fun makeDoor(locked: Boolean): Bitmap {
        val size = 512
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        c.drawColor(if (locked) Color.rgb(68, 22, 22) else Color.rgb(78, 48, 30))

        // Vertical wood grain streaks
        val grain = Paint().apply {
            color = Color.argb(38, 20, 10, 6)
            strokeWidth = 3f
        }
        for (x in 16 until size step 18) {
            c.drawLine(x.toFloat(), 0f, x.toFloat(), size.toFloat(), grain)
        }

        val frame = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(34, 18, 10)
            style = Paint.Style.STROKE
            strokeWidth = 18f
        }
        c.drawRect(14f, 14f, 498f, 498f, frame)
        frame.strokeWidth = 9f
        val bevel = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(95, 130, 88, 58)
            style = Paint.Style.STROKE
            strokeWidth = 4f
        }
        val panels = listOf(
            RectF(64f, 52f, 226f, 232f),
            RectF(286f, 52f, 448f, 232f),
            RectF(64f, 276f, 226f, 456f),
            RectF(286f, 276f, 448f, 456f)
        )
        for (r in panels) {
            c.drawRect(r, frame)
            c.drawRect(r.left + 8f, r.top + 8f, r.right - 8f, r.bottom - 8f, bevel)
        }

        // Iron strap hinges
        val iron = Paint().apply { color = Color.rgb(28, 30, 34) }
        c.drawRect(18f, 102f, 108f, 124f, iron)
        c.drawRect(18f, 388f, 108f, 410f, iron)

        // Brass doorknob & keyhole escutcheon
        c.drawRoundRect(410f, 238f, 454f, 306f, 8f, 8f, iron)
        val brass = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(224, 180, 86) }
        c.drawCircle(432f, 260f, 18f, brass)

        if (locked) {
            val lockPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.rgb(220, 48, 60)
                style = Paint.Style.FILL
            }
            c.drawRoundRect(208f, 222f, 304f, 314f, 12f, 12f, lockPaint)
            val shackle = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.rgb(240, 196, 98)
                style = Paint.Style.STROKE
                strokeWidth = 14f
            }
            c.drawCircle(256f, 212f, 32f, shackle)
        }
        return bmp
    }

    private fun makePropStone(): Bitmap {
        val size = 256
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        c.drawColor(Color.rgb(54, 48, 46))
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(32, 28, 26)
            style = Paint.Style.STROKE
            strokeWidth = 7f
        }
        c.drawRect(6f, 6f, 250f, 250f, p)
        c.drawLine(6f, 84f, 250f, 84f, p)
        c.drawLine(6f, 170f, 250f, 170f, p)
        val highlight = Paint().apply {
            color = Color.argb(65, 118, 106, 96)
            style = Paint.Style.STROKE
            strokeWidth = 3f
        }
        c.drawRect(14f, 14f, 242f, 242f, highlight)
        return bmp
    }

    private fun makeOccultBook(): Bitmap {
        val size = 512
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        c.drawColor(Color.TRANSPARENT)

        val aura = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = RadialGradient(256f, 256f, 236f, Color.argb(185, 228, 42, 62), Color.TRANSPARENT, Shader.TileMode.CLAMP)
        }
        c.drawCircle(256f, 256f, 236f, aura)

        val cover = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(142, 20, 32) }
        c.drawRoundRect(112f, 84f, 400f, 428f, 26f, 26f, cover)

        val pages = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(230, 214, 182) }
        c.drawRect(368f, 104f, 400f, 408f, pages)

        val trim = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(232, 186, 90)
            style = Paint.Style.STROKE
            strokeWidth = 10f
        }
        c.drawRoundRect(136f, 108f, 364f, 404f, 16f, 16f, trim)
        c.drawCircle(250f, 256f, 54f, trim)
        c.drawLine(250f, 184f, 250f, 328f, trim)
        c.drawLine(182f, 256f, 318f, 256f, trim)
        return bmp
    }

    private fun makeBrassKey(): Bitmap {
        val size = 512
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        c.drawColor(Color.TRANSPARENT)

        val aura = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = RadialGradient(256f, 256f, 224f, Color.argb(165, 240, 192, 82), Color.TRANSPARENT, Shader.TileMode.CLAMP)
        }
        c.drawCircle(256f, 256f, 224f, aura)

        val brass = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(238, 192, 86)
            style = Paint.Style.STROKE
            strokeWidth = 26f
            strokeCap = Paint.Cap.ROUND
        }
        c.drawCircle(256f, 148f, 60f, brass)
        c.drawLine(256f, 208f, 256f, 412f, brass)
        c.drawLine(256f, 336f, 324f, 336f, brass)
        c.drawLine(256f, 388f, 312f, 388f, brass)
        return bmp
    }

    internal fun makeSlendrinaSprite(context: Context? = null): Bitmap {
        val w = 384
        val h = 640
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        c.drawColor(Color.TRANSPARENT)

        // Warm demonic candlelight & crimson aura around the nun chihuahua
        val aura = Paint().apply {
            shader = RadialGradient(
                w * 0.5f, h * 0.34f, w * 0.65f,
                intArrayOf(
                    Color.argb(185, 205, 32, 28),
                    Color.argb(100, 118, 22, 18),
                    Color.TRANSPARENT
                ),
                floatArrayOf(0f, 0.55f, 1f),
                Shader.TileMode.CLAMP
            )
        }
        c.drawRect(0f, 0f, w.toFloat(), h.toFloat(), aura)

        // Flowing tattered black nun habit / cassock from shoulders down to jagged hem
        val habitPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                w * 0.5f, h * 0.30f, w * 0.5f, h * 0.98f,
                intArrayOf(
                    Color.rgb(18, 16, 20),
                    Color.rgb(14, 12, 16),
                    Color.argb(30, 10, 8, 12)
                ),
                floatArrayOf(0f, 0.68f, 1f),
                Shader.TileMode.CLAMP
            )
        }
        val habitPath = Path().apply {
            moveTo(w * 0.20f, h * 0.32f)
            lineTo(w * 0.80f, h * 0.32f)
            lineTo(w * 0.92f, h * 0.92f)
            lineTo(w * 0.78f, h * 0.97f)
            lineTo(w * 0.66f, h * 0.89f)
            lineTo(w * 0.54f, h * 0.98f)
            lineTo(w * 0.42f, h * 0.90f)
            lineTo(w * 0.28f, h * 0.98f)
            lineTo(w * 0.16f, h * 0.91f)
            lineTo(w * 0.08f, h * 0.95f)
            close()
        }
        c.drawPath(habitPath, habitPaint)

        val foldPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(95, 48, 40, 44)
            strokeWidth = 4f
            style = Paint.Style.STROKE
        }
        c.drawLine(w * 0.34f, h * 0.44f, w * 0.26f, h * 0.88f, foldPaint)
        c.drawLine(w * 0.66f, h * 0.44f, w * 0.74f, h * 0.88f, foldPaint)

        val sourcePortrait = loadSlendrinaPortraitBitmap(context)
        if (sourcePortrait != null) {
            val layerBounds = RectF(0f, 0f, w.toFloat(), h * 0.68f)
            val saved = c.saveLayer(layerBounds, null)
            val srcRect = Rect(
                (sourcePortrait.width * 0.16f).toInt(),
                (sourcePortrait.height * 0.02f).toInt(),
                (sourcePortrait.width * 0.84f).toInt(),
                (sourcePortrait.height * 0.98f).toInt()
            )
            val dstRect = RectF(w * 0.08f, h * 0.02f, w * 0.92f, h * 0.60f)
            c.drawBitmap(sourcePortrait, srcRect, dstRect, Paint(Paint.FILTER_BITMAP_FLAG))

            val maskPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_IN)
                shader = RadialGradient(
                    w * 0.5f, h * 0.31f, w * 0.44f,
                    intArrayOf(Color.BLACK, Color.BLACK, Color.TRANSPARENT),
                    floatArrayOf(0f, 0.62f, 1f),
                    Shader.TileMode.CLAMP
                )
            }
            c.drawRect(layerBounds, maskPaint)
            c.restoreToCount(saved)
            sourcePortrait.recycle()
        } else {
            drawProceduralChihuahuaNunHead(c, w, h)
        }

        // Weathered wooden cross pendant resting on the black habit below the white collar
        val cordPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(72, 52, 36)
            strokeWidth = 4f
        }
        c.drawLine(w * 0.38f, h * 0.45f, w * 0.50f, h * 0.55f, cordPaint)
        c.drawLine(w * 0.62f, h * 0.45f, w * 0.50f, h * 0.55f, cordPaint)

        val crossPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(122, 92, 60)
            strokeWidth = 10f
            strokeCap = Paint.Cap.SQUARE
        }
        c.drawLine(w * 0.50f, h * 0.54f, w * 0.50f, h * 0.67f, crossPaint)
        c.drawLine(w * 0.44f, h * 0.585f, w * 0.56f, h * 0.585f, crossPaint)

        return bmp
    }

    private fun drawProceduralChihuahuaNunHead(c: Canvas, w: Int, h: Int) {
        val furDark = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(92, 62, 40) }
        val furTan = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(176, 138, 96) }
        val wimple = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(214, 206, 194) }
        val veil = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(16, 14, 18) }

        val leftEar = Path().apply {
            moveTo(w * 0.32f, h * 0.14f)
            lineTo(w * 0.12f, h * 0.03f)
            lineTo(w * 0.24f, h * 0.24f)
            close()
        }
        val rightEar = Path().apply {
            moveTo(w * 0.68f, h * 0.14f)
            lineTo(w * 0.88f, h * 0.03f)
            lineTo(w * 0.76f, h * 0.24f)
            close()
        }
        c.drawPath(leftEar, furDark)
        c.drawPath(rightEar, furDark)

        c.drawOval(w * 0.20f, h * 0.09f, w * 0.80f, h * 0.45f, veil)
        c.drawOval(w * 0.27f, h * 0.12f, w * 0.73f, h * 0.46f, wimple)
        c.drawOval(w * 0.31f, h * 0.16f, w * 0.69f, h * 0.40f, furTan)

        val redEye = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(232, 18, 28) }
        val pupil = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(18, 4, 6) }
        c.drawCircle(w * 0.41f, h * 0.25f, 16f, redEye)
        c.drawCircle(w * 0.59f, h * 0.25f, 16f, redEye)
        c.drawCircle(w * 0.41f, h * 0.25f, 6f, pupil)
        c.drawCircle(w * 0.59f, h * 0.25f, 6f, pupil)

        c.drawOval(w * 0.45f, h * 0.28f, w * 0.55f, h * 0.315f, pupil)
        c.drawOval(w * 0.38f, h * 0.32f, w * 0.62f, h * 0.39f, pupil)
        val fang = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(235, 224, 198)
            strokeWidth = 5f
        }
        c.drawLine(w * 0.42f, h * 0.33f, w * 0.43f, h * 0.365f, fang)
        c.drawLine(w * 0.58f, h * 0.33f, w * 0.57f, h * 0.365f, fang)
    }

    private fun makeExitSeal(): Bitmap {
        val size = 512
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        c.drawColor(Color.TRANSPARENT)

        val aura = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = RadialGradient(256f, 256f, 240f, Color.argb(220, 86, 224, 198), Color.TRANSPARENT, Shader.TileMode.CLAMP)
        }
        c.drawCircle(256f, 256f, 240f, aura)

        val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(225, 255, 244)
            style = Paint.Style.STROKE
            strokeWidth = 12f
        }
        c.drawCircle(256f, 256f, 174f, ring)
        c.drawCircle(256f, 256f, 112f, ring)

        // Arcane star rays inside seal
        val rune = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(190, 180, 255, 232)
            style = Paint.Style.STROKE
            strokeWidth = 6f
        }
        for (i in 0 until 8) {
            val a = i * (Math.PI / 4.0)
            val x1 = (256.0 + cos(a) * 112.0).toFloat()
            val y1 = (256.0 + sin(a) * 112.0).toFloat()
            val x2 = (256.0 + cos(a) * 174.0).toFloat()
            val y2 = (256.0 + sin(a) * 174.0).toFloat()
            c.drawLine(x1, y1, x2, y2, rune)
        }
        return bmp
    }

    private fun makeCemeteryWall(): Bitmap {
        val size = 512
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        c.drawColor(Color.rgb(20, 24, 28))
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        val rng = Random(404)

        // Lower weathered granite wall base
        for (row in 4 until 8) {
            val y = row * 64f
            val offset = if (row % 2 == 0) 0f else 64f
            for (col in -1 until 5) {
                val x = col * 128f + offset
                val shade = rng.nextInt(42, 74)
                p.shader = LinearGradient(
                    x, y + 4f, x, y + 60f,
                    Color.rgb(shade + 10, shade + 12, shade + 18),
                    Color.rgb(shade - 10, shade - 8, shade - 4),
                    Shader.TileMode.CLAMP
                )
                c.drawRoundRect(x + 4f, y + 4f, x + 124f, y + 60f, 6f, 6f, p)
                p.shader = null
            }
        }

        // Upper gothic wrought-iron railing against night mist
        p.color = Color.rgb(12, 16, 22)
        c.drawRect(0f, 0f, size.toFloat(), 256f, p)
        val iron = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(34, 38, 44)
            strokeWidth = 10f
        }
        c.drawLine(0f, 44f, size.toFloat(), 44f, iron)
        c.drawLine(0f, 226f, size.toFloat(), 226f, iron)
        for (x in 24 until size step 48) {
            c.drawLine(x.toFloat(), 14f, x.toFloat(), 252f, iron)
            // Spearhead finial tip
            val tip = Path().apply {
                moveTo(x.toFloat(), 2f)
                lineTo((x - 10).toFloat(), 24f)
                lineTo((x + 10).toFloat(), 24f)
                close()
            }
            c.drawPath(tip, iron)
        }
        // Lichen & moss patches along granite
        for (i in 0 until 65) {
            p.color = Color.argb(rng.nextInt(35, 85), 42, 72, 48)
            c.drawCircle(rng.nextFloat() * size, 240f + rng.nextFloat() * 270f, rng.nextFloat() * 18f + 5f, p)
        }
        return bmp
    }

    private fun makeCemeteryGround(): Bitmap {
        val size = 512
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        c.drawColor(Color.rgb(22, 26, 24))
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        val rng = Random(616)
        for (i in 0 until 420) {
            val shade = rng.nextInt(20, 48)
            p.color = Color.argb(135, shade - 4, shade + 4, shade - 6)
            c.drawCircle(rng.nextFloat() * size, rng.nextFloat() * size, rng.nextFloat() * 15f + 4f, p)
        }
        // Cracked wet slate cobblestones & dead autumn leaves
        for (i in 0 until 32) {
            val cx = rng.nextFloat() * size
            val cy = rng.nextFloat() * size
            p.color = Color.rgb(52, 56, 60)
            c.drawRoundRect(cx, cy, cx + rng.nextFloat() * 44f + 22f, cy + rng.nextFloat() * 28f + 18f, 6f, 6f, p)
        }
        for (i in 0 until 45) {
            p.color = Color.argb(120, rng.nextInt(65, 95), rng.nextInt(42, 60), 22)
            c.drawOval(
                RectF(rng.nextFloat() * size, rng.nextFloat() * size, 0f, 0f).apply {
                    right = left + 9f; bottom = top + 5f
                },
                p
            )
        }
        return bmp
    }

    private fun makeChurchWall(): Bitmap {
        val size = 512
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        c.drawColor(Color.rgb(34, 31, 29))
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        val rng = Random(707)
        for (row in 0 until 10) {
            val y = row * 51.2f
            val off = if (row % 2 == 0) 0f else 64f
            for (col in -1 until 5) {
                val x = col * 128f + off
                val shade = rng.nextInt(54, 86)
                p.color = Color.rgb(shade + 8, shade + 4, shade - 2)
                c.drawRect(x + 3f, y + 3f, x + 125f, y + 48f, p)
            }
        }
        // Gothic lancet stained-glass window inset in center-upper wall
        val arch = Path().apply {
            moveTo(192f, 248f)
            lineTo(192f, 118f)
            quadTo(256f, 24f, 320f, 118f)
            lineTo(320f, 248f)
            close()
        }
        p.shader = LinearGradient(
            256f, 36f, 256f, 248f,
            intArrayOf(Color.rgb(36, 62, 112), Color.rgb(108, 30, 42), Color.rgb(122, 86, 32)),
            floatArrayOf(0f, 0.55f, 1f),
            Shader.TileMode.CLAMP
        )
        c.drawPath(arch, p)
        p.shader = null
        val lead = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(16, 14, 16)
            style = Paint.Style.STROKE
            strokeWidth = 6f
        }
        c.drawPath(arch, lead)
        c.drawLine(256f, 52f, 256f, 248f, lead)
        c.drawLine(192f, 148f, 320f, 148f, lead)
        c.drawLine(192f, 198f, 320f, 198f, lead)

        // Candle soot stains near base
        val soot = Paint().apply {
            shader = LinearGradient(
                0f, 380f, 0f, 512f,
                Color.TRANSPARENT, Color.argb(145, 10, 8, 8),
                Shader.TileMode.CLAMP
            )
        }
        c.drawRect(0f, 380f, size.toFloat(), size.toFloat(), soot)
        return bmp
    }

    private fun makeChurchFlagstones(): Bitmap {
        val size = 512
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        c.drawColor(Color.rgb(20, 18, 18))
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        val rng = Random(808)
        for (row in 0 until 8) {
            for (col in 0 until 8) {
                val even = (row + col) % 2 == 0
                val v = if (even) rng.nextInt(48, 66) else rng.nextInt(26, 38)
                p.color = Color.rgb(v + 4, v, v - 3)
                c.drawRect(col * 64f + 2f, row * 64f + 2f, (col + 1) * 64f - 2f, (row + 1) * 64f - 2f, p)
            }
        }
        val crack = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(105, 10, 9, 9)
            strokeWidth = 2.5f
            style = Paint.Style.STROKE
        }
        for (i in 0 until 24) {
            val sx = rng.nextFloat() * size
            val sy = rng.nextFloat() * size
            c.drawLine(sx, sy, sx + rng.nextFloat() * 48f - 24f, sy + rng.nextFloat() * 48f - 24f, crack)
        }
        return bmp
    }

    private fun makeChurchVaultCeiling(): Bitmap {
        val size = 512
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        c.drawColor(Color.rgb(22, 19, 20))
        val rib = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(46, 38, 34)
            strokeWidth = 14f
            style = Paint.Style.STROKE
        }
        c.drawLine(0f, 0f, 512f, 512f, rib)
        c.drawLine(512f, 0f, 0f, 512f, rib)
        c.drawRect(8f, 8f, 504f, 504f, rib)
        val boss = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(74, 58, 42) }
        c.drawCircle(256f, 256f, 26f, boss)
        return bmp
    }

    private fun makeSewerWall(): Bitmap {
        val size = 512
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        c.drawColor(Color.rgb(18, 22, 18))
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        val rng = Random(909)
        for (row in 0 until 16) {
            val y = row * 32f
            val off = if (row % 2 == 0) 0f else 32f
            for (col in -1 until 9) {
                val x = col * 64f + off
                val r = rng.nextInt(36, 62)
                val g = rng.nextInt(40, 64)
                val b = rng.nextInt(28, 44)
                p.color = Color.rgb(r, g, b)
                c.drawRoundRect(x + 2f, y + 2f, x + 62f, y + 30f, 3f, 3f, p)
            }
        }
        // Wet algae waterline slime near floor + vertical rust leaks
        val slime = Paint().apply {
            shader = LinearGradient(
                0f, 320f, 0f, 512f,
                intArrayOf(Color.TRANSPARENT, Color.argb(145, 22, 54, 24), Color.argb(215, 14, 38, 16)),
                floatArrayOf(0f, 0.55f, 1f),
                Shader.TileMode.CLAMP
            )
        }
        c.drawRect(0f, 320f, size.toFloat(), size.toFloat(), slime)
        for (i in 0 until 26) {
            val rx = rng.nextFloat() * size
            p.color = Color.argb(95, 72, 34, 14)
            c.drawRect(rx, rng.nextFloat() * 140f, rx + rng.nextFloat() * 8f + 3f, 512f, p)
        }
        return bmp
    }

    private fun makeSewerFloor(): Bitmap {
        val size = 512
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        // Wet concrete ledges flanking central sewage water channel
        c.drawColor(Color.rgb(34, 40, 36))
        val rng = Random(1010)
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        for (i in 0 until 180) {
            val s = rng.nextInt(24, 52)
            p.color = Color.argb(115, s, s + 8, s + 2)
            c.drawCircle(rng.nextFloat() * size, rng.nextFloat() * size, rng.nextFloat() * 18f + 4f, p)
        }
        // Central dark murky sewage water stream
        val water = Paint().apply {
            shader = LinearGradient(
                148f, 0f, 364f, 0f,
                intArrayOf(
                    Color.argb(40, 12, 26, 18),
                    Color.rgb(10, 26, 20),
                    Color.rgb(16, 38, 28),
                    Color.rgb(10, 26, 20),
                    Color.argb(40, 12, 26, 18)
                ),
                floatArrayOf(0f, 0.18f, 0.5f, 0.82f, 1f),
                Shader.TileMode.CLAMP
            )
        }
        c.drawRect(148f, 0f, 364f, size.toFloat(), water)
        // Iron grate bars across channel
        val grate = Paint().apply {
            color = Color.rgb(28, 24, 22)
            strokeWidth = 7f
        }
        for (y in 24 until size step 48) {
            c.drawLine(170f, y.toFloat(), 342f, y.toFloat(), grate)
        }
        return bmp
    }

    private fun makeSewerCeiling(): Bitmap {
        val size = 512
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        c.drawColor(Color.rgb(22, 26, 22))
        val rng = Random(1111)
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        for (i in 0 until 120) {
            p.color = Color.argb(75, 10, 14, 10)
            c.drawCircle(rng.nextFloat() * size, rng.nextFloat() * size, rng.nextFloat() * 32f + 8f, p)
        }
        // Overhead rusted drainage pipes
        val pipe = Paint().apply {
            shader = LinearGradient(0f, 0f, 0f, 36f, Color.rgb(66, 36, 22), Color.rgb(28, 16, 12), Shader.TileMode.REPEAT)
        }
        c.drawRect(0f, 110f, size.toFloat(), 146f, pipe)
        c.drawRect(0f, 366f, size.toFloat(), 402f, pipe)
        return bmp
    }

    private fun makeDarkOakProp(): Bitmap {
        val size = 256
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        c.drawColor(Color.rgb(46, 28, 18))
        val grain = Paint().apply {
            color = Color.rgb(24, 14, 9)
            strokeWidth = 3f
        }
        for (x in 8 until size step 14) {
            c.drawLine(x.toFloat(), 0f, x.toFloat(), size.toFloat(), grain)
        }
        val trim = Paint().apply {
            color = Color.rgb(68, 44, 28)
            style = Paint.Style.STROKE
            strokeWidth = 6f
        }
        c.drawRect(8f, 8f, 248f, 248f, trim)
        return bmp
    }

    private fun makeRustedIronProp(): Bitmap {
        val size = 256
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        c.drawColor(Color.rgb(40, 34, 30))
        val rng = Random(1212)
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        for (i in 0 until 140) {
            p.color = Color.argb(rng.nextInt(45, 110), rng.nextInt(64, 112), rng.nextInt(30, 52), 16)
            c.drawCircle(rng.nextFloat() * size, rng.nextFloat() * size, rng.nextFloat() * 14f + 3f, p)
        }
        val flange = Paint().apply {
            color = Color.rgb(26, 28, 30)
            strokeWidth = 10f
        }
        c.drawLine(0f, 64f, 256f, 64f, flange)
        c.drawLine(0f, 192f, 256f, 192f, flange)
        return bmp
    }

    private fun makeRatFurTexture(): Bitmap {
        val size = 256
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        c.drawColor(Color.rgb(74, 62, 54))
        val rng = Random(1337)
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        // Wet matted dark sewer-rat fur strands
        for (i in 0 until 900) {
            val v = rng.nextInt(36, 98)
            p.color = Color.argb(165, v + 8, v, v - 8)
            p.strokeWidth = 1.6f
            val x = rng.nextFloat() * size
            val y = rng.nextFloat() * size
            c.drawLine(x, y, x + 8f + rng.nextFloat() * 8f, y + (rng.nextFloat() - 0.5f) * 4f, p)
        }
        // Subtle darker dorsal spine stripe
        val spine = Paint().apply {
            shader = LinearGradient(
                0f, 80f, 0f, 176f,
                intArrayOf(Color.TRANSPARENT, Color.argb(135, 28, 22, 18), Color.TRANSPARENT),
                floatArrayOf(0f, 0.5f, 1f),
                Shader.TileMode.CLAMP
            )
        }
        c.drawRect(0f, 80f, size.toFloat(), 176f, spine)
        return bmp
    }

    private fun makeBatWingTexture(): Bitmap {
        val size = 256
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        c.drawColor(Color.rgb(26, 22, 24))
        val rng = Random(2048)
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        for (i in 0 until 260) {
            val v = rng.nextInt(18, 48)
            p.color = Color.argb(120, v + 6, v + 2, v)
            c.drawCircle(rng.nextFloat() * size, rng.nextFloat() * size, rng.nextFloat() * 14f + 4f, p)
        }
        // Subtle radial wing-finger bone ribs & leathery membrane veins
        val rib = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(155, 58, 44, 38)
            strokeWidth = 5f
        }
        c.drawLine(0f, 24f, 256f, 24f, rib)
        c.drawLine(0f, 24f, 232f, 168f, rib)
        c.drawLine(0f, 24f, 148f, 244f, rib)
        c.drawLine(0f, 24f, 44f, 248f, rib)
        return bmp
    }
}
