package com.example.gl

import android.content.Context
import android.opengl.GLES30
import android.opengl.GLSurfaceView
import android.opengl.Matrix
import android.util.Log
import com.example.data.GameMap
import com.example.data.VrRefreshRate
import com.example.game.CELL_SIZE
import com.example.game.CellType
import com.example.game.CollectibleKind
import com.example.game.GameEngine
import com.example.game.GamePhase
import com.example.game.LevelData
import com.example.game.WALL_HEIGHT
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.opengles.GL10
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

class HorrorRenderer(
    private val engine: GameEngine,
    private val context: Context? = null,
    private val onFrameTick: () -> Unit
) : GLSurfaceView.Renderer {

    @Volatile var refreshRate: VrRefreshRate = VrRefreshRate.HZ_72

    private var surfaceWidth = 1
    private var surfaceHeight = 1

    private var worldProgram = 0
    private var hudProgram = 0
    private var dustProgram = 0
    private var postProgram = 0
    private var textures: TextureSet? = null

    private var builtLevelRef: LevelData? = null
    private var wallVbo = 0
    private var wallVertexCount = 0
    private var floorVbo = 0
    private var floorVertexCount = 0
    private var ceilingVbo = 0
    private var ceilingVertexCount = 0
    private var propVbo = 0
    private var propVertexCount = 0
    private var dustVbo = 0
    private var dustVertexCount = 0

    private var unitDoorVbo = 0
    private var unitBoxVbo = 0
    private var unitBillboardVbo = 0
    private var reticleVbo = 0

    // Offscreen eye FBO for Oculus Go Fresnel barrel/chromatic pre-warp + emissive bloom
    private var eyeFbo = 0
    private var eyeFboTex = 0
    private var eyeDepthRb = 0
    private var eyeFboWidth = 0
    private var eyeFboHeight = 0
    private var eyeFboReady = false

    // World Uniform locations
    private var uMvpLoc = 0
    private var uMvLoc = 0
    private var uModelLoc = 0
    private var uTexLoc = 0
    private var uFlashOnLoc = 0
    private var uFlashFlickerLoc = 0
    private var uFogColorLoc = 0
    private var uFogDensityLoc = 0
    private var uEmissiveLoc = 0
    private var uTintLoc = 0
    private var uBumpStrengthLoc = 0
    private var uSpecularStrengthLoc = 0
    private var uApplyAoLoc = 0
    private var uWallHeightLoc = 0
    private var uExitPosLoc = 0
    private var uExitGlowLoc = 0
    private var uSlendrinaPosLoc = 0
    private var uSlendrinaGlowLoc = 0
    private var uStaticLoc = 0
    private var uDamageTintLoc = 0
    private var uTimeLoc = 0
    private var uVrVigLoc = 0
    private var uEyeViewportLoc = 0
    private var uColorVibrancyLoc = 0
    private var uWaterRippleLoc = 0

    // Dust particle uniforms
    private var uDustMvpLoc = 0
    private var uDustTimeLoc = 0
    private var uDustColorLoc = 0

    // Post-process uniforms
    private var uPostTexLoc = 0
    private var uPostTexelLoc = 0
    private var uPostTimeLoc = 0
    private var uPostStaticLoc = 0
    private var uPostDamageLoc = 0
    private var uPostVibrancyLoc = 0
    private var uPostK1Loc = 0
    private var uPostK2Loc = 0
    private var uPostChromaticLoc = 0

    // HUD uniforms
    private var uHudColorLoc = 0
    private var uHudMvpLoc = 0

    private val projMatrix = FloatArray(16)
    private val viewMatrix = FloatArray(16)
    private val modelMatrix = FloatArray(16)
    private val mvMatrix = FloatArray(16)
    private val mvpMatrix = FloatArray(16)
    private val vpMatrix = FloatArray(16)

    private var lastNs = System.nanoTime()

    override fun onSurfaceCreated(gl: GL10?, config: EGLConfig?) {
        try {
            GLES30.glEnable(GLES30.GL_DEPTH_TEST)
            GLES30.glEnable(GLES30.GL_BLEND)
            GLES30.glBlendFunc(GLES30.GL_SRC_ALPHA, GLES30.GL_ONE_MINUS_SRC_ALPHA)

            worldProgram = createProgram(WORLD_VERT_SHADER, WORLD_FRAG_SHADER)
            uMvpLoc = GLES30.glGetUniformLocation(worldProgram, "uMVP")
            uMvLoc = GLES30.glGetUniformLocation(worldProgram, "uMV")
            uModelLoc = GLES30.glGetUniformLocation(worldProgram, "uModel")
            uTexLoc = GLES30.glGetUniformLocation(worldProgram, "uTex")
            uFlashOnLoc = GLES30.glGetUniformLocation(worldProgram, "uFlashOn")
            uFlashFlickerLoc = GLES30.glGetUniformLocation(worldProgram, "uFlashFlicker")
            uFogColorLoc = GLES30.glGetUniformLocation(worldProgram, "uFogColor")
            uFogDensityLoc = GLES30.glGetUniformLocation(worldProgram, "uFogDensity")
            uEmissiveLoc = GLES30.glGetUniformLocation(worldProgram, "uEmissive")
            uTintLoc = GLES30.glGetUniformLocation(worldProgram, "uTint")
            uBumpStrengthLoc = GLES30.glGetUniformLocation(worldProgram, "uBumpStrength")
            uSpecularStrengthLoc = GLES30.glGetUniformLocation(worldProgram, "uSpecularStrength")
            uApplyAoLoc = GLES30.glGetUniformLocation(worldProgram, "uApplyAo")
            uWallHeightLoc = GLES30.glGetUniformLocation(worldProgram, "uWallHeight")
            uExitPosLoc = GLES30.glGetUniformLocation(worldProgram, "uExitPos")
            uExitGlowLoc = GLES30.glGetUniformLocation(worldProgram, "uExitGlow")
            uSlendrinaPosLoc = GLES30.glGetUniformLocation(worldProgram, "uSlendrinaPos")
            uSlendrinaGlowLoc = GLES30.glGetUniformLocation(worldProgram, "uSlendrinaGlow")
            uStaticLoc = GLES30.glGetUniformLocation(worldProgram, "uStaticAmount")
            uDamageTintLoc = GLES30.glGetUniformLocation(worldProgram, "uDamageTint")
            uTimeLoc = GLES30.glGetUniformLocation(worldProgram, "uTime")
            uVrVigLoc = GLES30.glGetUniformLocation(worldProgram, "uVrVignette")
            uEyeViewportLoc = GLES30.glGetUniformLocation(worldProgram, "uEyeViewport")
            uColorVibrancyLoc = GLES30.glGetUniformLocation(worldProgram, "uColorVibrancy")
            uWaterRippleLoc = GLES30.glGetUniformLocation(worldProgram, "uWaterRipple")

            dustProgram = createProgram(DUST_VERT_SHADER, DUST_FRAG_SHADER)
            uDustMvpLoc = GLES30.glGetUniformLocation(dustProgram, "uMVP")
            uDustTimeLoc = GLES30.glGetUniformLocation(dustProgram, "uTime")
            uDustColorLoc = GLES30.glGetUniformLocation(dustProgram, "uColor")

            postProgram = createProgram(POST_VERT_SHADER, POST_FRAG_SHADER)
            uPostTexLoc = GLES30.glGetUniformLocation(postProgram, "uTex")
            uPostTexelLoc = GLES30.glGetUniformLocation(postProgram, "uTexelSize")
            uPostTimeLoc = GLES30.glGetUniformLocation(postProgram, "uTime")
            uPostStaticLoc = GLES30.glGetUniformLocation(postProgram, "uStaticAmount")
            uPostDamageLoc = GLES30.glGetUniformLocation(postProgram, "uDamageTint")
            uPostVibrancyLoc = GLES30.glGetUniformLocation(postProgram, "uColorVibrancy")
            uPostK1Loc = GLES30.glGetUniformLocation(postProgram, "uK1")
            uPostK2Loc = GLES30.glGetUniformLocation(postProgram, "uK2")
            uPostChromaticLoc = GLES30.glGetUniformLocation(postProgram, "uChromatic")

            hudProgram = createProgram(HUD_VERT_SHADER, HUD_FRAG_SHADER)
            uHudColorLoc = GLES30.glGetUniformLocation(hudProgram, "uColor")
            uHudMvpLoc = GLES30.glGetUniformLocation(hudProgram, "uMVP")

            textures = ProceduralTextures.createAll(context)
            createUnitPrimitives()
            builtLevelRef = null
            lastNs = System.nanoTime()
        } catch (t: Throwable) {
            Log.e("HorrorRenderer", "onSurfaceCreated failed", t)
        }
    }

    override fun onSurfaceChanged(gl: GL10?, width: Int, height: Int) {
        try {
            surfaceWidth = width.coerceAtLeast(1)
            surfaceHeight = height.coerceAtLeast(1)
            val eyeW = (surfaceWidth / 2).coerceAtLeast(1)
            setupEyeFbo(eyeW, surfaceHeight)
        } catch (t: Throwable) {
            Log.e("HorrorRenderer", "onSurfaceChanged failed", t)
            eyeFboReady = false
        }
    }

    override fun onDrawFrame(gl: GL10?) {
        try {
            val now = System.nanoTime()
            val dt = ((now - lastNs) / 1_000_000_000.0f).coerceIn(0.001f, 0.05f)
            lastNs = now

            engine.tick(dt, headBobScale = 0.25f)
            onFrameTick()

            if (worldProgram == 0) {
                GLES30.glClearColor(0.015f, 0.012f, 0.018f, 1f)
                GLES30.glClear(GLES30.GL_COLOR_BUFFER_BIT or GLES30.GL_DEPTH_BUFFER_BIT)
                return
            }

            val level = engine.level
            if (builtLevelRef !== level) {
                rebuildStaticGeometry(level)
                builtLevelRef = level
            }

            val map = level.map
            val halfW = (surfaceWidth / 2).coerceAtLeast(1)
            val rightW = (surfaceWidth - halfW).coerceAtLeast(1)
            val leftAspect = halfW.toFloat() / surfaceHeight.toFloat()
            val rightAspect = rightW.toFloat() / surfaceHeight.toFloat()
            val halfIpd = OculusGoDisplayProfile.HALF_IPD_METERS

            if (eyeFboReady && postProgram != 0) {
                GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, 0)
                GLES30.glViewport(0, 0, surfaceWidth, surfaceHeight)
                GLES30.glClearColor(0.015f, 0.012f, 0.018f, 1f)
                GLES30.glClear(GLES30.GL_COLOR_BUFFER_BIT or GLES30.GL_DEPTH_BUFFER_BIT)

                // Left Eye -> Offscreen FBO -> Oculus Go Fresnel Post-Process
                renderEyeToFboAndBlit(
                    targetX = 0, targetW = halfW, targetH = surfaceHeight,
                    aspect = leftAspect, eyeOffset = -halfIpd, map = map
                )
                // Right Eye -> Offscreen FBO -> Oculus Go Fresnel Post-Process
                renderEyeToFboAndBlit(
                    targetX = halfW, targetW = rightW, targetH = surfaceHeight,
                    aspect = rightAspect, eyeOffset = halfIpd, map = map
                )
            } else {
                GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, 0)
                GLES30.glClearColor(map.fogColorR, map.fogColorG, map.fogColorB, 1f)
                GLES30.glClear(GLES30.GL_COLOR_BUFFER_BIT or GLES30.GL_DEPTH_BUFFER_BIT)

                GLES30.glViewport(0, 0, halfW, surfaceHeight)
                renderEyeScene(
                    vpX = 0f, vpY = 0f, vpW = halfW.toFloat(), vpH = surfaceHeight.toFloat(),
                    aspect = leftAspect, eyeOffset = -halfIpd, applyInlineVignette = true
                )
                GLES30.glViewport(halfW, 0, rightW, surfaceHeight)
                renderEyeScene(
                    vpX = halfW.toFloat(), vpY = 0f, vpW = rightW.toFloat(), vpH = surfaceHeight.toFloat(),
                    aspect = rightAspect, eyeOffset = halfIpd, applyInlineVignette = true
                )
            }

            // Thin soft-obsidian divider (minimizes Fresnel god rays)
            if (hudProgram != 0) {
                GLES30.glViewport(0, 0, surfaceWidth, surfaceHeight)
                drawCenterDivider()
            }
        } catch (t: Throwable) {
            Log.e("HorrorRenderer", "onDrawFrame error", t)
        }
    }

    private fun renderEyeToFboAndBlit(
        targetX: Int,
        targetW: Int,
        targetH: Int,
        aspect: Float,
        eyeOffset: Float,
        map: GameMap
    ) {
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, eyeFbo)
        GLES30.glViewport(0, 0, eyeFboWidth, eyeFboHeight)
        GLES30.glClearColor(map.fogColorR, map.fogColorG, map.fogColorB, 1f)
        GLES30.glClear(GLES30.GL_COLOR_BUFFER_BIT or GLES30.GL_DEPTH_BUFFER_BIT)

        renderEyeScene(
            vpX = 0f, vpY = 0f, vpW = eyeFboWidth.toFloat(), vpH = eyeFboHeight.toFloat(),
            aspect = aspect, eyeOffset = eyeOffset, applyInlineVignette = false
        )

        // Blit to screen eye viewport with Oculus Go Fresnel lens warp, bloom & chromatic correction
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, 0)
        GLES30.glViewport(targetX, 0, targetW, targetH)
        GLES30.glDisable(GLES30.GL_DEPTH_TEST)
        GLES30.glUseProgram(postProgram)
        GLES30.glActiveTexture(GLES30.GL_TEXTURE0)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, eyeFboTex)
        GLES30.glUniform1i(uPostTexLoc, 0)
        GLES30.glUniform2f(uPostTexelLoc, 1f / eyeFboWidth.toFloat(), 1f / eyeFboHeight.toFloat())
        GLES30.glUniform1f(uPostTimeLoc, engine.elapsedTime)
        GLES30.glUniform1f(uPostStaticLoc, engine.stareIntensity)
        GLES30.glUniform1f(uPostDamageLoc, ((100f - engine.sanity) / 100f).coerceIn(0f, 1f))
        GLES30.glUniform1f(uPostVibrancyLoc, OculusGoDisplayProfile.vibrancyFor(refreshRate))
        GLES30.glUniform1f(uPostK1Loc, OculusGoDisplayProfile.FRESNEL_DISTORTION_K1)
        GLES30.glUniform1f(uPostK2Loc, OculusGoDisplayProfile.FRESNEL_DISTORTION_K2)
        GLES30.glUniform1f(uPostChromaticLoc, OculusGoDisplayProfile.FRESNEL_CHROMATIC_SHIFT)

        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, reticleVbo)
        GLES30.glEnableVertexAttribArray(0)
        GLES30.glVertexAttribPointer(0, 2, GLES30.GL_FLOAT, false, 2 * 4, 0)
        GLES30.glDrawArrays(GLES30.GL_TRIANGLES, 0, 6)
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, 0)
        GLES30.glEnable(GLES30.GL_DEPTH_TEST)

        if (engine.phase == GamePhase.PLAYING) {
            drawCenterReticle(aspect)
        }
    }

    private fun renderEyeScene(
        vpX: Float,
        vpY: Float,
        vpW: Float,
        vpH: Float,
        aspect: Float,
        eyeOffset: Float,
        applyInlineVignette: Boolean
    ) {
        val texSet = textures ?: return
        val level = engine.level
        val map = level.map

        val fov = OculusGoDisplayProfile.calculateVerticalFovDeg(aspect)
        Matrix.perspectiveM(projMatrix, 0, fov, aspect, 0.1f, 55f)

        val yaw = engine.totalYawRad
        val pitch = engine.totalPitchRad
        val shake = engine.screenShake
        val shakeX = if (shake > 0f) sin(engine.elapsedTime * 57f) * shake else 0f
        val shakeY = if (shake > 0f) cos(engine.elapsedTime * 63f) * shake else 0f

        val bobY = sin(engine.bobPhase) * 0.045f * 0.25f
        val eyeY = 1.62f + bobY + shakeY
        val rightX = -sin(yaw)
        val rightZ = cos(yaw)

        val camX = engine.playerX + rightX * eyeOffset + shakeX
        val camZ = engine.playerZ + rightZ * eyeOffset

        val lookX = cos(pitch) * cos(yaw)
        val lookY = sin(pitch)
        val lookZ = cos(pitch) * sin(yaw)

        val roll = engine.headRollRad
        val upX = -sin(roll) * rightX
        val upY = cos(roll)
        val upZ = -sin(roll) * rightZ

        Matrix.setLookAtM(
            viewMatrix, 0,
            camX, eyeY, camZ,
            camX + lookX, eyeY + lookY, camZ + lookZ,
            upX, upY, upZ
        )
        Matrix.multiplyMM(vpMatrix, 0, projMatrix, 0, viewMatrix, 0)

        GLES30.glUseProgram(worldProgram)
        GLES30.glUniform1i(uTexLoc, 0)
        GLES30.glUniform1f(uFlashOnLoc, if (engine.flashlightOn) 1f else 0f)
        GLES30.glUniform1f(uFlashFlickerLoc, engine.flashlightFlicker)
        GLES30.glUniform3f(uFogColorLoc, map.fogColorR, map.fogColorG, map.fogColorB)
        GLES30.glUniform1f(uFogDensityLoc, map.fogDensity)
        GLES30.glUniform1f(uWallHeightLoc, level.wallHeight)
        val exitUnlocked = engine.booksCollected >= map.targetBooks
        GLES30.glUniform3f(uExitPosLoc, level.exitX, 0.85f, level.exitZ)
        GLES30.glUniform1f(uExitGlowLoc, if (exitUnlocked) 1.35f else 0.35f)
        GLES30.glUniform3f(uSlendrinaPosLoc, engine.slendrinaX, 1.3f, engine.slendrinaZ)
        GLES30.glUniform1f(
            uSlendrinaGlowLoc,
            if (engine.slendrinaActive) (0.75f + 0.75f * engine.stareIntensity) else 0f
        )
        GLES30.glUniform1f(uStaticLoc, engine.stareIntensity)
        GLES30.glUniform1f(uDamageTintLoc, ((100f - engine.sanity) / 100f).coerceIn(0f, 1f))
        GLES30.glUniform1f(uTimeLoc, engine.elapsedTime)
        GLES30.glUniform1f(uVrVigLoc, if (applyInlineVignette) 1f else 0f)
        GLES30.glUniform4f(uEyeViewportLoc, vpX, vpY, vpW, vpH)
        GLES30.glUniform1f(uColorVibrancyLoc, OculusGoDisplayProfile.vibrancyFor(refreshRate))
        GLES30.glUniform1f(uWaterRippleLoc, 0f)

        Matrix.setIdentityM(modelMatrix, 0)
        Matrix.multiplyMM(mvMatrix, 0, viewMatrix, 0, modelMatrix, 0)
        Matrix.multiplyMM(mvpMatrix, 0, projMatrix, 0, mvMatrix, 0)
        GLES30.glUniformMatrix4fv(uModelLoc, 1, false, modelMatrix, 0)
        GLES30.glUniformMatrix4fv(uMvLoc, 1, false, mvMatrix, 0)
        GLES30.glUniformMatrix4fv(uMvpLoc, 1, false, mvpMatrix, 0)
        GLES30.glUniform1f(uEmissiveLoc, 0f)
        GLES30.glUniform3f(uTintLoc, 1f, 1f, 1f)

        val wallTex = when (map) {
            GameMap.HOUSE -> texSet.wallHouse
            GameMap.YARD -> texSet.wallYard
            GameMap.HOTEL -> texSet.wallHotel
            GameMap.CEMETERY -> texSet.wallCemetery
            GameMap.CHURCH -> texSet.wallChurch
            GameMap.SEWER -> texSet.wallSewer
        }
        val floorTex = when (map) {
            GameMap.HOUSE -> texSet.floorHouse
            GameMap.YARD -> texSet.floorYard
            GameMap.HOTEL -> texSet.floorHotel
            GameMap.CEMETERY -> texSet.floorCemetery
            GameMap.CHURCH -> texSet.floorChurch
            GameMap.SEWER -> texSet.floorSewer
        }
        val ceilTex = when {
            level.outdoors -> texSet.ceilingSky
            map == GameMap.CHURCH -> texSet.ceilingChurch
            map == GameMap.SEWER -> texSet.ceilingSewer
            else -> texSet.ceilingIndoors
        }
        val propTex = when (map) {
            GameMap.HOUSE, GameMap.HOTEL -> texSet.propWood
            GameMap.SEWER -> texSet.propRust
            else -> texSet.prop
        }

        // Walls with strong relief bump + architectural corner AO
        GLES30.glUniform1f(uBumpStrengthLoc, 0.85f)
        GLES30.glUniform1f(
            uSpecularStrengthLoc,
            when (map) {
                GameMap.SEWER -> 0.52f
                GameMap.YARD, GameMap.CEMETERY -> 0.36f
                else -> 0.22f
            }
        )
        GLES30.glUniform1f(uApplyAoLoc, 1f)
        drawStaticBatch(wallVbo, wallVertexCount, wallTex)

        // Floors (animated glistening water ripples on Sewer floor)
        GLES30.glUniform1f(uBumpStrengthLoc, if (level.isWetFloor) 0.80f else 0.65f)
        GLES30.glUniform1f(
            uSpecularStrengthLoc,
            when {
                level.isWetFloor -> 0.78f
                map == GameMap.HOTEL -> 0.14f
                else -> 0.34f
            }
        )
        GLES30.glUniform1f(uApplyAoLoc, 0.45f)
        GLES30.glUniform1f(uWaterRippleLoc, if (level.isWetFloor) 1f else 0f)
        drawStaticBatch(floorVbo, floorVertexCount, floorTex)
        GLES30.glUniform1f(uWaterRippleLoc, 0f)

        // Ceilings / Night Sky
        GLES30.glUniform1f(uBumpStrengthLoc, 0.30f)
        GLES30.glUniform1f(uSpecularStrengthLoc, if (map == GameMap.SEWER) 0.28f else 0.08f)
        GLES30.glUniform1f(uApplyAoLoc, if (level.outdoors) 0f else 0.7f)
        if (level.outdoors) {
            GLES30.glUniform1f(uEmissiveLoc, 0.68f)
        }
        drawStaticBatch(ceilingVbo, ceilingVertexCount, ceilTex)
        GLES30.glUniform1f(uEmissiveLoc, 0f)

        // Props & Architectural trim
        GLES30.glUniform1f(uBumpStrengthLoc, 0.75f)
        GLES30.glUniform1f(uSpecularStrengthLoc, if (map == GameMap.SEWER) 0.46f else 0.28f)
        GLES30.glUniform1f(uApplyAoLoc, 0.6f)
        drawStaticBatch(propVbo, propVertexCount, propTex)

        // Dynamic doors
        GLES30.glUniform1f(uBumpStrengthLoc, 0.90f)
        GLES30.glUniform1f(uSpecularStrengthLoc, 0.42f)
        GLES30.glUniform1f(uApplyAoLoc, 0.4f)
        val doorH = minOf(WALL_HEIGHT, level.wallHeight)
        for (door in level.doors) {
            val cellX = door.gx * CELL_SIZE
            val cellZ = door.gz * CELL_SIZE
            Matrix.setIdentityM(modelMatrix, 0)
            if (door.isHorizontal) {
                Matrix.translateM(modelMatrix, 0, cellX, 0f, cellZ + CELL_SIZE * 0.5f)
                Matrix.rotateM(modelMatrix, 0, -door.openProgress * 88f, 0f, 1f, 0f)
                Matrix.scaleM(modelMatrix, 0, CELL_SIZE, doorH, 0.14f)
            } else {
                Matrix.translateM(modelMatrix, 0, cellX + CELL_SIZE * 0.5f, 0f, cellZ)
                Matrix.rotateM(modelMatrix, 0, door.openProgress * 88f, 0f, 1f, 0f)
                Matrix.rotateM(modelMatrix, 0, -90f, 0f, 1f, 0f)
                Matrix.scaleM(modelMatrix, 0, CELL_SIZE, doorH, 0.14f)
            }
            Matrix.multiplyMM(mvMatrix, 0, viewMatrix, 0, modelMatrix, 0)
            Matrix.multiplyMM(mvpMatrix, 0, projMatrix, 0, mvMatrix, 0)
            GLES30.glUniformMatrix4fv(uModelLoc, 1, false, modelMatrix, 0)
            GLES30.glUniformMatrix4fv(uMvLoc, 1, false, mvMatrix, 0)
            GLES30.glUniformMatrix4fv(uMvpLoc, 1, false, mvpMatrix, 0)
            val highlighted = engine.isHighlightedDoor(door)
            GLES30.glUniform1f(uEmissiveLoc, if (highlighted) 0.28f else 0f)
            GLES30.glUniform3f(uTintLoc, 1f, if (highlighted) 1.18f else 1f, 1f)
            drawUnitBuffer(unitDoorVbo, 36, if (door.isLocked) texSet.doorLocked else texSet.door)
        }

        // Articulated 3D Sewer Rats scurrying in tunnels
        if (level.rats.isNotEmpty() && unitBoxVbo != 0) {
            drawRats(level, texSet, camX, camZ)
        }

        // Articulated 3D Cemetery Bats flying overhead
        if (level.bats.isNotEmpty() && unitBoxVbo != 0) {
            drawBats(level, texSet, camX, camZ)
        }

        // Draw billboarded items & floating atmospheric dust
        GLES30.glDepthMask(false)
        GLES30.glUniform1f(uBumpStrengthLoc, 0f)
        GLES30.glUniform1f(uSpecularStrengthLoc, 0.25f)
        GLES30.glUniform1f(uApplyAoLoc, 0f)

        // Exit Seal
        run {
            val pulse = 0.55f + 0.45f * sin(engine.elapsedTime * 3.5f)
            drawBillboard(
                x = level.exitX,
                y = 0.72f + pulse * 0.08f,
                z = level.exitZ,
                scaleX = 1.18f,
                scaleY = 1.18f,
                camX = camX,
                camZ = camZ,
                texId = texSet.exitPortal,
                emissive = if (exitUnlocked) 1.05f else 0.18f,
                tintR = if (exitUnlocked) 0.42f else 0.50f,
                tintG = if (exitUnlocked) 1.08f else 0.52f,
                tintB = if (exitUnlocked) 0.88f else 0.62f
            )
        }

        // Books & Keys
        for (item in level.collectibles) {
            if (item.collected) continue
            val bob = sin(engine.elapsedTime * 2.6f + item.phaseOffset) * 0.08f
            val highlighted = engine.isHighlightedTarget(item)
            val isBook = item.kind == CollectibleKind.BOOK
            drawBillboard(
                x = item.x,
                y = 0.95f + bob,
                z = item.z,
                scaleX = if (isBook) 0.64f else 0.52f,
                scaleY = if (isBook) 0.64f else 0.52f,
                camX = camX,
                camZ = camZ,
                texId = if (isBook) texSet.book else texSet.key,
                emissive = if (highlighted) 1.05f else 0.56f,
                tintR = 1f,
                tintG = if (highlighted) 1.25f else 1f,
                tintB = 1f
            )
        }

        // Slendrina Stalker (Demonic Chihuahua-Nun)
        if (engine.slendrinaActive && engine.slendrinaAlpha > 0.02f) {
            val hover = sin(engine.elapsedTime * 4.2f) * 0.03f
            drawBillboard(
                x = engine.slendrinaX,
                y = 1.24f + hover,
                z = engine.slendrinaZ,
                scaleX = 1.40f,
                scaleY = 2.32f,
                camX = camX,
                camZ = camZ,
                texId = texSet.slendrina,
                emissive = 0.66f + 0.46f * engine.stareIntensity,
                tintR = 1f,
                tintG = 1f - 0.30f * engine.stareIntensity,
                tintB = 1f - 0.32f * engine.stareIntensity
            )
        }

        // 3D Atmospheric Dust Motes / Ash Embers for VR depth
        drawDustParticles(map)

        GLES30.glDepthMask(true)

        if (!eyeFboReady && engine.phase == GamePhase.PLAYING) {
            drawCenterReticle(aspect)
        }
    }

    private fun drawDustParticles(map: GameMap) {
        if (dustVbo == 0 || dustVertexCount <= 0) return
        GLES30.glUseProgram(dustProgram)
        GLES30.glUniformMatrix4fv(uDustMvpLoc, 1, false, vpMatrix, 0)
        GLES30.glUniform1f(uDustTimeLoc, engine.elapsedTime)
        val r = when {
            engine.stareIntensity > 0.1f -> 0.92f
            map == GameMap.YARD || map == GameMap.CEMETERY -> 0.68f
            map == GameMap.SEWER -> 0.62f
            else -> 0.85f
        }
        val g = when {
            engine.stareIntensity > 0.1f -> 0.35f
            map == GameMap.YARD || map == GameMap.CEMETERY -> 0.78f
            map == GameMap.SEWER -> 0.76f
            else -> 0.79f
        }
        val b = when {
            engine.stareIntensity > 0.1f -> 0.35f
            map == GameMap.YARD || map == GameMap.CEMETERY -> 0.88f
            map == GameMap.SEWER -> 0.64f
            else -> 0.70f
        }
        GLES30.glUniform4f(uDustColorLoc, r, g, b, 0.34f)

        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, dustVbo)
        val stride = 4 * 4
        GLES30.glEnableVertexAttribArray(0)
        GLES30.glVertexAttribPointer(0, 3, GLES30.GL_FLOAT, false, stride, 0)
        GLES30.glEnableVertexAttribArray(1)
        GLES30.glVertexAttribPointer(1, 1, GLES30.GL_FLOAT, false, stride, 3 * 4)
        GLES30.glDrawArrays(GLES30.GL_TRIANGLES, 0, dustVertexCount)
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, 0)
    }

    private fun drawBillboard(
        x: Float,
        y: Float,
        z: Float,
        scaleX: Float,
        scaleY: Float,
        camX: Float,
        camZ: Float,
        texId: Int,
        emissive: Float,
        tintR: Float,
        tintG: Float,
        tintB: Float
    ) {
        val angleDeg = atan2(camX - x, camZ - z) * 180f / PI.toFloat()
        Matrix.setIdentityM(modelMatrix, 0)
        Matrix.translateM(modelMatrix, 0, x, y, z)
        Matrix.rotateM(modelMatrix, 0, angleDeg, 0f, 1f, 0f)
        Matrix.scaleM(modelMatrix, 0, scaleX, scaleY, 1f)

        Matrix.multiplyMM(mvMatrix, 0, viewMatrix, 0, modelMatrix, 0)
        Matrix.multiplyMM(mvpMatrix, 0, projMatrix, 0, mvMatrix, 0)
        GLES30.glUniformMatrix4fv(uModelLoc, 1, false, modelMatrix, 0)
        GLES30.glUniformMatrix4fv(uMvLoc, 1, false, mvMatrix, 0)
        GLES30.glUniformMatrix4fv(uMvpLoc, 1, false, mvpMatrix, 0)
        GLES30.glUniform1f(uEmissiveLoc, emissive)
        GLES30.glUniform3f(uTintLoc, tintR, tintG, tintB)
        drawUnitBuffer(unitBillboardVbo, 6, texId)
    }

    private fun drawRats(level: LevelData, texSet: TextureSet, camX: Float, camZ: Float) {
        GLES30.glUniform1f(uBumpStrengthLoc, 0.45f)
        GLES30.glUniform1f(uSpecularStrengthLoc, 0.52f)
        GLES30.glUniform1f(uApplyAoLoc, 0f)

        for (rat in level.rats) {
            val dx = rat.x - camX
            val dz = rat.z - camZ
            if (dx * dx + dz * dz > 484f) continue // cull beyond 22m

            val s = rat.scale
            val deg = 90f - rat.yawRad * 180f / PI.toFloat()
            val stride = sin(rat.runPhase)
            val bob = kotlin.math.abs(stride) * 0.016f * s
            val headNod = sin(rat.runPhase * 1.4f) * 6f
            val tailWag = sin(rat.runPhase * 0.75f) * 22f

            fun drawPart(
                lx: Float, ly: Float, lz: Float,
                sx: Float, sy: Float, sz: Float,
                rotY: Float = 0f,
                rotX: Float = 0f,
                tintR: Float = 1f, tintG: Float = 1f, tintB: Float = 1f,
                emissive: Float = 0f
            ) {
                Matrix.setIdentityM(modelMatrix, 0)
                Matrix.translateM(modelMatrix, 0, rat.x, bob, rat.z)
                Matrix.rotateM(modelMatrix, 0, deg, 0f, 1f, 0f)
                Matrix.translateM(modelMatrix, 0, lx * s, ly * s, lz * s)
                if (rotY != 0f) Matrix.rotateM(modelMatrix, 0, rotY, 0f, 1f, 0f)
                if (rotX != 0f) Matrix.rotateM(modelMatrix, 0, rotX, 1f, 0f, 0f)
                Matrix.scaleM(modelMatrix, 0, sx * s, sy * s, sz * s)
                Matrix.multiplyMM(mvMatrix, 0, viewMatrix, 0, modelMatrix, 0)
                Matrix.multiplyMM(mvpMatrix, 0, projMatrix, 0, mvMatrix, 0)
                GLES30.glUniformMatrix4fv(uModelLoc, 1, false, modelMatrix, 0)
                GLES30.glUniformMatrix4fv(uMvLoc, 1, false, mvMatrix, 0)
                GLES30.glUniformMatrix4fv(uMvpLoc, 1, false, mvpMatrix, 0)
                GLES30.glUniform1f(uEmissiveLoc, emissive)
                GLES30.glUniform3f(uTintLoc, tintR, tintG, tintB)
                drawUnitBuffer(unitBoxVbo, 36, texSet.rat)
            }

            // Arched furry torso + plump rear haunches
            drawPart(0f, 0.078f, -0.01f, 0.115f, 0.095f, 0.22f, rotX = -4f)
            drawPart(0f, 0.072f, -0.09f, 0.128f, 0.088f, 0.12f, tintR = 0.88f, tintG = 0.86f, tintB = 0.84f)

            // Tapered head & twitching pointed snout
            drawPart(0f, 0.085f, 0.13f, 0.082f, 0.068f, 0.11f, rotX = headNod)
            drawPart(0f, 0.072f, 0.195f, 0.046f, 0.042f, 0.068f, rotX = headNod, tintR = 1.05f, tintG = 0.88f, tintB = 0.85f)

            // Pinkish inner ears
            drawPart(-0.036f, 0.124f, 0.105f, 0.022f, 0.040f, 0.016f, rotY = -20f, tintR = 1.25f, tintG = 0.78f, tintB = 0.78f)
            drawPart(0.036f, 0.124f, 0.105f, 0.022f, 0.040f, 0.016f, rotY = 20f, tintR = 1.25f, tintG = 0.78f, tintB = 0.78f)

            // Glinting dark-red sewer rat eyes that catch flashlight beams
            drawPart(-0.032f, 0.098f, 0.165f, 0.014f, 0.014f, 0.014f, tintR = 1.5f, tintG = 0.35f, tintB = 0.25f, emissive = 0.55f)
            drawPart(0.032f, 0.098f, 0.165f, 0.014f, 0.014f, 0.014f, tintR = 1.5f, tintG = 0.35f, tintB = 0.25f, emissive = 0.55f)

            // 4 scurrying animated legs
            val fl = stride * 0.032f
            val fr = -stride * 0.032f
            drawPart(-0.052f, 0.028f, 0.06f + fl, 0.022f, 0.055f, 0.028f, tintR = 1.15f, tintG = 0.82f, tintB = 0.80f)
            drawPart(0.052f, 0.028f, 0.06f + fr, 0.022f, 0.055f, 0.028f, tintR = 1.15f, tintG = 0.82f, tintB = 0.80f)
            drawPart(-0.058f, 0.030f, -0.09f + fr, 0.026f, 0.058f, 0.032f, tintR = 1.15f, tintG = 0.82f, tintB = 0.80f)
            drawPart(0.058f, 0.030f, -0.09f + fl, 0.026f, 0.058f, 0.032f, tintR = 1.15f, tintG = 0.82f, tintB = 0.80f)

            // 2-segment scaly whipping tail
            drawPart(0f, 0.044f, -0.20f, 0.020f, 0.018f, 0.14f, rotY = tailWag, rotX = 12f, tintR = 1.32f, tintG = 0.85f, tintB = 0.82f)
            drawPart(
                lx = -sin(tailWag * PI.toFloat() / 180f) * 0.065f,
                ly = 0.026f,
                lz = -0.32f,
                sx = 0.013f, sy = 0.013f, sz = 0.13f,
                rotY = tailWag * 1.6f, rotX = 6f,
                tintR = 1.35f, tintG = 0.86f, tintB = 0.84f
            )
        }
    }

    private fun drawBats(level: LevelData, texSet: TextureSet, camX: Float, camZ: Float) {
        GLES30.glUniform1f(uBumpStrengthLoc, 0.35f)
        GLES30.glUniform1f(uSpecularStrengthLoc, 0.22f)
        GLES30.glUniform1f(uApplyAoLoc, 0f)

        for (bat in level.bats) {
            val dx = bat.x - camX
            val dz = bat.z - camZ
            if (dx * dx + dz * dz > 676f) continue // cull beyond 26m

            val s = bat.scale
            val deg = 90f - bat.yawRad * 180f / PI.toFloat()
            val flapSin = sin(bat.flapPhase)
            val flapDeg = flapSin * 44f
            val tipDeg = sin(bat.flapPhase - 0.55f) * 32f
            val bob = -flapSin * 0.028f * s
            val pitchDeg = if (bat.swoopTimer > 0f) 14f else 6f

            fun drawBatPart(
                lx: Float, ly: Float, lz: Float,
                sx: Float, sy: Float, sz: Float,
                rotZ: Float = 0f,
                rotY: Float = 0f,
                rotX: Float = 0f,
                tintR: Float = 1f, tintG: Float = 1f, tintB: Float = 1f,
                emissive: Float = 0f
            ) {
                Matrix.setIdentityM(modelMatrix, 0)
                Matrix.translateM(modelMatrix, 0, bat.x, bat.y + bob, bat.z)
                Matrix.rotateM(modelMatrix, 0, deg, 0f, 1f, 0f)
                Matrix.rotateM(modelMatrix, 0, pitchDeg, 1f, 0f, 0f)
                Matrix.translateM(modelMatrix, 0, lx * s, ly * s, lz * s)
                if (rotZ != 0f) Matrix.rotateM(modelMatrix, 0, rotZ, 0f, 0f, 1f)
                if (rotY != 0f) Matrix.rotateM(modelMatrix, 0, rotY, 0f, 1f, 0f)
                if (rotX != 0f) Matrix.rotateM(modelMatrix, 0, rotX, 1f, 0f, 0f)
                Matrix.scaleM(modelMatrix, 0, sx * s, sy * s, sz * s)
                Matrix.multiplyMM(mvMatrix, 0, viewMatrix, 0, modelMatrix, 0)
                Matrix.multiplyMM(mvpMatrix, 0, projMatrix, 0, mvMatrix, 0)
                GLES30.glUniformMatrix4fv(uModelLoc, 1, false, modelMatrix, 0)
                GLES30.glUniformMatrix4fv(uMvLoc, 1, false, mvMatrix, 0)
                GLES30.glUniformMatrix4fv(uMvpLoc, 1, false, mvpMatrix, 0)
                GLES30.glUniform1f(uEmissiveLoc, emissive)
                GLES30.glUniform3f(uTintLoc, tintR, tintG, tintB)
                drawUnitBuffer(unitBoxVbo, 36, texSet.batWing)
            }

            // Furry bat torso & head
            drawBatPart(0f, 0f, 0f, 0.088f, 0.068f, 0.145f)
            drawBatPart(0f, 0.015f, 0.095f, 0.068f, 0.058f, 0.072f)

            // Upright pointed bat ears
            drawBatPart(-0.024f, 0.060f, 0.092f, 0.018f, 0.044f, 0.018f, rotZ = 14f, tintR = 1.15f, tintG = 0.85f, tintB = 0.85f)
            drawBatPart(0.024f, 0.060f, 0.092f, 0.018f, 0.044f, 0.018f, rotZ = -14f, tintR = 1.15f, tintG = 0.85f, tintB = 0.85f)

            // Glinting amber-crimson bat eyes
            drawBatPart(-0.024f, 0.024f, 0.128f, 0.014f, 0.014f, 0.014f, tintR = 1.6f, tintG = 0.55f, tintB = 0.25f, emissive = 0.60f)
            drawBatPart(0.024f, 0.024f, 0.128f, 0.014f, 0.014f, 0.014f, tintR = 1.6f, tintG = 0.55f, tintB = 0.25f, emissive = 0.60f)

            // Articulated Left Wing (inner arm + outer membrane tip)
            val flapRad = flapDeg * PI.toFloat() / 180f
            val innerMidX = 0.042f + cos(flapRad) * 0.115f
            val innerMidY = 0.010f + sin(flapRad) * 0.115f
            drawBatPart(-innerMidX, innerMidY, -0.01f, 0.22f, 0.014f, 0.175f, rotZ = -flapDeg, rotY = -8f)

            val tipRad = (flapDeg + tipDeg) * PI.toFloat() / 180f
            val elbowX = 0.042f + cos(flapRad) * 0.225f
            val elbowY = 0.010f + sin(flapRad) * 0.225f
            val tipMidX = elbowX + cos(tipRad) * 0.105f
            val tipMidY = elbowY + sin(tipRad) * 0.105f
            drawBatPart(-tipMidX, tipMidY, -0.025f, 0.21f, 0.010f, 0.135f, rotZ = -(flapDeg + tipDeg), rotY = -16f, tintR = 0.92f, tintG = 0.88f, tintB = 0.88f)

            // Articulated Right Wing (inner arm + outer membrane tip)
            drawBatPart(innerMidX, innerMidY, -0.01f, 0.22f, 0.014f, 0.175f, rotZ = flapDeg, rotY = 8f)
            drawBatPart(tipMidX, tipMidY, -0.025f, 0.21f, 0.010f, 0.135f, rotZ = flapDeg + tipDeg, rotY = 16f, tintR = 0.92f, tintG = 0.88f, tintB = 0.88f)

            // Tucked tail membrane
            drawBatPart(0f, -0.008f, -0.098f, 0.068f, 0.012f, 0.068f, rotX = -10f)
        }
    }

    private fun drawStaticBatch(vbo: Int, vertexCount: Int, texId: Int) {
        if (vbo == 0 || vertexCount <= 0) return
        drawUnitBuffer(vbo, vertexCount, texId)
    }

    private fun drawUnitBuffer(vbo: Int, vertexCount: Int, texId: Int) {
        GLES30.glActiveTexture(GLES30.GL_TEXTURE0)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, texId)
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, vbo)

        val stride = 8 * 4
        GLES30.glEnableVertexAttribArray(0)
        GLES30.glVertexAttribPointer(0, 3, GLES30.GL_FLOAT, false, stride, 0)
        GLES30.glEnableVertexAttribArray(1)
        GLES30.glVertexAttribPointer(1, 3, GLES30.GL_FLOAT, false, stride, 3 * 4)
        GLES30.glEnableVertexAttribArray(2)
        GLES30.glVertexAttribPointer(2, 2, GLES30.GL_FLOAT, false, stride, 6 * 4)

        GLES30.glDrawArrays(GLES30.GL_TRIANGLES, 0, vertexCount)
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, 0)
    }

    private fun drawCenterReticle(aspect: Float) {
        GLES30.glDisable(GLES30.GL_DEPTH_TEST)
        GLES30.glUseProgram(hudProgram)
        val hasTarget = engine.snapshot().promptText != null
        val size = if (hasTarget) 0.017f else 0.009f

        Matrix.setIdentityM(mvpMatrix, 0)
        Matrix.scaleM(mvpMatrix, 0, size / aspect, size, 1f)
        GLES30.glUniformMatrix4fv(uHudMvpLoc, 1, false, mvpMatrix, 0)
        if (hasTarget) {
            GLES30.glUniform4f(uHudColorLoc, 0.92f, 0.74f, 0.34f, 0.92f)
        } else {
            GLES30.glUniform4f(uHudColorLoc, 0.92f, 0.88f, 0.85f, 0.55f)
        }
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, reticleVbo)
        GLES30.glEnableVertexAttribArray(0)
        GLES30.glVertexAttribPointer(0, 2, GLES30.GL_FLOAT, false, 2 * 4, 0)
        GLES30.glDrawArrays(GLES30.GL_TRIANGLES, 0, 6)
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, 0)
        GLES30.glEnable(GLES30.GL_DEPTH_TEST)
    }

    private fun drawCenterDivider() {
        GLES30.glDisable(GLES30.GL_DEPTH_TEST)
        GLES30.glUseProgram(hudProgram)
        Matrix.setIdentityM(mvpMatrix, 0)
        Matrix.scaleM(mvpMatrix, 0, 0.003f, 1.0f, 1f)
        GLES30.glUniformMatrix4fv(uHudMvpLoc, 1, false, mvpMatrix, 0)
        GLES30.glUniform4f(uHudColorLoc, 0.04f, 0.032f, 0.045f, 1f)
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, reticleVbo)
        GLES30.glEnableVertexAttribArray(0)
        GLES30.glVertexAttribPointer(0, 2, GLES30.GL_FLOAT, false, 2 * 4, 0)
        GLES30.glDrawArrays(GLES30.GL_TRIANGLES, 0, 6)
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, 0)
        GLES30.glEnable(GLES30.GL_DEPTH_TEST)
    }

    private fun setupEyeFbo(width: Int, height: Int) {
        deleteEyeFbo()
        val w = width.coerceIn(64, 2048)
        val h = height.coerceIn(64, 2048)

        val fboArr = IntArray(1)
        val texArr = IntArray(1)
        val rbArr = IntArray(1)
        GLES30.glGenFramebuffers(1, fboArr, 0)
        GLES30.glGenTextures(1, texArr, 0)
        GLES30.glGenRenderbuffers(1, rbArr, 0)

        eyeFbo = fboArr[0]
        eyeFboTex = texArr[0]
        eyeDepthRb = rbArr[0]

        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, eyeFboTex)
        GLES30.glTexImage2D(
            GLES30.GL_TEXTURE_2D, 0, GLES30.GL_RGBA8,
            w, h, 0, GLES30.GL_RGBA, GLES30.GL_UNSIGNED_BYTE, null
        )
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MIN_FILTER, GLES30.GL_LINEAR)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MAG_FILTER, GLES30.GL_LINEAR)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_S, GLES30.GL_CLAMP_TO_EDGE)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_T, GLES30.GL_CLAMP_TO_EDGE)

        GLES30.glBindRenderbuffer(GLES30.GL_RENDERBUFFER, eyeDepthRb)
        GLES30.glRenderbufferStorage(GLES30.GL_RENDERBUFFER, GLES30.GL_DEPTH_COMPONENT16, w, h)

        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, eyeFbo)
        GLES30.glFramebufferTexture2D(
            GLES30.GL_FRAMEBUFFER, GLES30.GL_COLOR_ATTACHMENT0,
            GLES30.GL_TEXTURE_2D, eyeFboTex, 0
        )
        GLES30.glFramebufferRenderbuffer(
            GLES30.GL_FRAMEBUFFER, GLES30.GL_DEPTH_ATTACHMENT,
            GLES30.GL_RENDERBUFFER, eyeDepthRb
        )

        val status = GLES30.glCheckFramebufferStatus(GLES30.GL_FRAMEBUFFER)
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, 0)
        if (status == GLES30.GL_FRAMEBUFFER_COMPLETE) {
            eyeFboWidth = w
            eyeFboHeight = h
            eyeFboReady = true
        } else {
            Log.w("HorrorRenderer", "Offscreen eye FBO incomplete ($status), falling back to direct render")
            deleteEyeFbo()
        }
    }

    private fun deleteEyeFbo() {
        eyeFboReady = false
        if (eyeFbo != 0) GLES30.glDeleteFramebuffers(1, intArrayOf(eyeFbo), 0)
        if (eyeFboTex != 0) GLES30.glDeleteTextures(1, intArrayOf(eyeFboTex), 0)
        if (eyeDepthRb != 0) GLES30.glDeleteRenderbuffers(1, intArrayOf(eyeDepthRb), 0)
        eyeFbo = 0
        eyeFboTex = 0
        eyeDepthRb = 0
        eyeFboWidth = 0
        eyeFboHeight = 0
    }

    private fun rebuildStaticGeometry(level: LevelData) {
        deleteVbos()
        val walls = ArrayList<Float>(16384)
        val floors = ArrayList<Float>(16384)
        val ceilings = ArrayList<Float>(16384)
        val props = ArrayList<Float>(6144)
        val dust = ArrayList<Float>(2048)

        val wallH = level.wallHeight
        val ceilH = if (level.outdoors) 9.5f else level.wallHeight

        for (gz in 0 until level.height) {
            for (gx in 0 until level.width) {
                val x0 = gx * CELL_SIZE
                val z0 = gz * CELL_SIZE
                val x1 = x0 + CELL_SIZE
                val z1 = z0 + CELL_SIZE
                val cell = level.cellAt(gx, gz)

                if (cell == CellType.WALL) {
                    if (level.cellAt(gx, gz - 1) != CellType.WALL) addQuad(walls, x1, 0f, z0, x0, 0f, z0, x0, wallH, z0, x1, wallH, z0, 0f, 0f, -1f)
                    if (level.cellAt(gx, gz + 1) != CellType.WALL) addQuad(walls, x0, 0f, z1, x1, 0f, z1, x1, wallH, z1, x0, wallH, z1, 0f, 0f, 1f)
                    if (level.cellAt(gx - 1, gz) != CellType.WALL) addQuad(walls, x0, 0f, z0, x0, 0f, z1, x0, wallH, z1, x0, wallH, z0, -1f, 0f, 0f)
                    if (level.cellAt(gx + 1, gz) != CellType.WALL) addQuad(walls, x1, 0f, z1, x1, 0f, z0, x1, wallH, z0, x1, wallH, z1, 1f, 0f, 0f)
                } else {
                    addQuad(floors, x0, 0f, z1, x0, 0f, z0, x1, 0f, z0, x1, 0f, z1, 0f, 1f, 0f)
                    if (!level.outdoors) {
                        addQuad(ceilings, x0, ceilH, z0, x0, ceilH, z1, x1, ceilH, z1, x1, ceilH, z0, 0f, -1f, 0f)
                    }
                    if (cell == CellType.PROP) {
                        when {
                            level.outdoors -> {
                                // Gothic tombstone / cross / obelisk with stepped plinth
                                addBox(props, x0 + 0.55f, 0f, z0 + 0.55f, x1 - 0.55f, 0.28f, z1 - 0.55f)
                                addBox(props, x0 + 0.78f, 0.28f, z0 + 0.92f, x1 - 0.78f, 1.62f, z1 - 0.92f)
                                addBox(props, x0 + 0.58f, 1.08f, z0 + 0.96f, x1 - 0.58f, 1.28f, z1 - 0.96f)
                            }
                            level.map == GameMap.CHURCH && ((gx + gz) % 2 == 0) -> {
                                // Carved dark oak church pew bench
                                addBox(props, x0 + 0.35f, 0f, z0 + 0.78f, x1 - 0.35f, 0.48f, z1 - 0.78f)
                                addBox(props, x0 + 0.35f, 0.48f, z0 + 1.38f, x1 - 0.35f, 1.12f, z1 - 0.78f)
                                addBox(props, x0 + 0.32f, 0f, z0 + 0.72f, x0 + 0.50f, 0.95f, z1 - 0.72f)
                                addBox(props, x1 - 0.50f, 0f, z0 + 0.72f, x1 - 0.32f, 0.95f, z1 - 0.72f)
                            }
                            level.map == GameMap.SEWER -> {
                                // Rusted drainage pipe column with bolted flange collars
                                addBox(props, x0 + 0.62f, 0f, z0 + 0.62f, x1 - 0.62f, 0.22f, z1 - 0.62f)
                                addBox(props, x0 + 0.86f, 0.22f, z0 + 0.86f, x1 - 0.86f, wallH, z1 - 0.86f)
                                addBox(props, x0 + 0.72f, 1.22f, z0 + 0.72f, x1 - 0.72f, 1.38f, z1 - 0.72f)
                                addBox(props, x0 + 0.72f, 2.32f, z0 + 0.72f, x1 - 0.72f, 2.48f, z1 - 0.72f)
                            }
                            else -> {
                                // Architectural pedestal + pillar + crown cap
                                addBox(props, x0 + 0.55f, 0f, z0 + 0.55f, x1 - 0.55f, 0.26f, z1 - 0.55f)
                                addBox(props, x0 + 0.76f, 0.26f, z0 + 0.76f, x1 - 0.76f, wallH - 0.24f, z1 - 0.76f)
                                addBox(props, x0 + 0.58f, wallH - 0.24f, z0 + 0.58f, x1 - 0.58f, wallH, z1 - 0.58f)
                            }
                        }
                    }
                }
            }
        }

        // Architectural door jambs, lintels, and wall transoms so doors sit framed flush inside walls
        val doorH = minOf(WALL_HEIGHT, wallH)
        for (door in level.doors) {
            val x0 = door.gx * CELL_SIZE
            val z0 = door.gz * CELL_SIZE
            val x1 = x0 + CELL_SIZE
            val z1 = z0 + CELL_SIZE
            if (door.isHorizontal) {
                addBox(props, x0, 0f, z0 + CELL_SIZE * 0.41f, x0 + 0.14f, doorH, z0 + CELL_SIZE * 0.59f)
                addBox(props, x1 - 0.14f, 0f, z0 + CELL_SIZE * 0.41f, x1, doorH, z0 + CELL_SIZE * 0.59f)
                addBox(props, x0, doorH - 0.16f, z0 + CELL_SIZE * 0.40f, x1, doorH, z0 + CELL_SIZE * 0.60f)
            } else {
                addBox(props, x0 + CELL_SIZE * 0.41f, 0f, z0, x0 + CELL_SIZE * 0.59f, doorH, z0 + 0.14f)
                addBox(props, x0 + CELL_SIZE * 0.41f, 0f, z1 - 0.14f, x0 + CELL_SIZE * 0.59f, doorH, z1)
                addBox(props, x0 + CELL_SIZE * 0.40f, doorH - 0.16f, z0, x0 + CELL_SIZE * 0.60f, doorH, z1)
            }
            if (wallH > doorH + 0.05f) {
                addBox(walls, x0, doorH, z0, x1, wallH, z1)
            }
        }

        if (level.outdoors) {
            val maxW = level.width * CELL_SIZE
            val maxH = level.height * CELL_SIZE
            addQuad(ceilings, 0f, ceilH, 0f, 0f, ceilH, maxH, maxW, ceilH, maxH, maxW, ceilH, 0f, 0f, -1f, 0f)
        }

        // Populate floating 3D dust motes / ash embers across open cells for stereoscopic depth
        val rng = Random(level.map.ordinal * 919 + 42)
        for (gz in 1 until level.height - 1) {
            for (gx in 1 until level.width - 1) {
                if (level.cellAt(gx, gz) != CellType.WALL && rng.nextFloat() < 0.48f) {
                    repeat(2) {
                        val px = (gx + 0.18f + rng.nextFloat() * 0.64f) * CELL_SIZE
                        val py = 0.35f + rng.nextFloat() * (wallH - 0.65f)
                        val pz = (gz + 0.18f + rng.nextFloat() * 0.64f) * CELL_SIZE
                        val phase = rng.nextFloat() * 6.283f
                        addDustMote(dust, px, py, pz, 0.022f, phase)
                    }
                }
            }
        }

        wallVertexCount = walls.size / 8
        wallVbo = uploadBuffer(walls)
        floorVertexCount = floors.size / 8
        floorVbo = uploadBuffer(floors)
        ceilingVertexCount = ceilings.size / 8
        ceilingVbo = uploadBuffer(ceilings)
        propVertexCount = props.size / 8
        propVbo = uploadBuffer(props)
        dustVertexCount = dust.size / 4
        dustVbo = uploadBuffer(dust)
    }

    private fun addDustMote(out: MutableList<Float>, x: Float, y: Float, z: Float, r: Float, phase: Float) {
        // Crossed quads so particle is visible from every VR viewing angle
        fun pushP(px: Float, py: Float, pz: Float) {
            out.add(px); out.add(py); out.add(pz); out.add(phase)
        }
        pushP(x - r, y - r, z); pushP(x + r, y - r, z); pushP(x + r, y + r, z)
        pushP(x - r, y - r, z); pushP(x + r, y + r, z); pushP(x - r, y + r, z)
        pushP(x, y - r, z - r); pushP(x, y - r, z + r); pushP(x, y + r, z + r)
        pushP(x, y - r, z - r); pushP(x, y + r, z + r); pushP(x, y + r, z - r)
    }

    private fun createUnitPrimitives() {
        val doorVerts = ArrayList<Float>(36 * 8)
        addBox(doorVerts, 0f, 0f, -0.5f, 1f, 1f, 0.5f)
        unitDoorVbo = uploadBuffer(doorVerts)

        val boxVerts = ArrayList<Float>(36 * 8)
        addBox(boxVerts, -0.5f, -0.5f, -0.5f, 0.5f, 0.5f, 0.5f)
        unitBoxVbo = uploadBuffer(boxVerts)

        val bbVerts = ArrayList<Float>(6 * 8)
        addQuad(bbVerts, -0.5f, -0.5f, 0f, 0.5f, -0.5f, 0f, 0.5f, 0.5f, 0f, -0.5f, 0.5f, 0f, 0f, 0f, 1f)
        unitBillboardVbo = uploadBuffer(bbVerts)

        val ret = floatArrayOf(
            -1f, -1f, 1f, -1f, 1f, 1f,
            -1f, -1f, 1f, 1f, -1f, 1f
        )
        reticleVbo = uploadRawFloatArray(ret)
    }

    private fun addBox(out: MutableList<Float>, x0: Float, y0: Float, z0: Float, x1: Float, y1: Float, z1: Float) {
        addQuad(out, x0, y0, z1, x1, y0, z1, x1, y1, z1, x0, y1, z1, 0f, 0f, 1f)
        addQuad(out, x1, y0, z0, x0, y0, z0, x0, y1, z0, x1, y1, z0, 0f, 0f, -1f)
        addQuad(out, x0, y0, z0, x0, y0, z1, x0, y1, z1, x0, y1, z0, -1f, 0f, 0f)
        addQuad(out, x1, y0, z1, x1, y0, z0, x1, y1, z0, x1, y1, z1, 1f, 0f, 0f)
        addQuad(out, x0, y1, z1, x1, y1, z1, x1, y1, z0, x0, y1, z0, 0f, 1f, 0f)
        addQuad(out, x0, y0, z0, x1, y0, z0, x1, y0, z1, x0, y0, z1, 0f, -1f, 0f)
    }

    private fun addQuad(
        out: MutableList<Float>,
        x0: Float, y0: Float, z0: Float,
        x1: Float, y1: Float, z1: Float,
        x2: Float, y2: Float, z2: Float,
        x3: Float, y3: Float, z3: Float,
        nx: Float, ny: Float, nz: Float
    ) {
        pushVertex(out, x0, y0, z0, nx, ny, nz, 0f, 1f)
        pushVertex(out, x1, y1, z1, nx, ny, nz, 1f, 1f)
        pushVertex(out, x2, y2, z2, nx, ny, nz, 1f, 0f)

        pushVertex(out, x0, y0, z0, nx, ny, nz, 0f, 1f)
        pushVertex(out, x2, y2, z2, nx, ny, nz, 1f, 0f)
        pushVertex(out, x3, y3, z3, nx, ny, nz, 0f, 0f)
    }

    private fun pushVertex(
        out: MutableList<Float>,
        x: Float, y: Float, z: Float,
        nx: Float, ny: Float, nz: Float,
        u: Float, v: Float
    ) {
        out.add(x); out.add(y); out.add(z)
        out.add(nx); out.add(ny); out.add(nz)
        out.add(u); out.add(v)
    }

    private fun uploadBuffer(list: List<Float>): Int {
        if (list.isEmpty()) return 0
        return uploadRawFloatArray(list.toFloatArray())
    }

    private fun uploadRawFloatArray(data: FloatArray): Int {
        val buf: FloatBuffer = ByteBuffer.allocateDirect(data.size * 4)
            .order(ByteOrder.nativeOrder())
            .asFloatBuffer()
            .put(data)
        buf.position(0)
        val vbo = IntArray(1)
        GLES30.glGenBuffers(1, vbo, 0)
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, vbo[0])
        GLES30.glBufferData(GLES30.GL_ARRAY_BUFFER, data.size * 4, buf, GLES30.GL_STATIC_DRAW)
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, 0)
        return vbo[0]
    }

    private fun deleteVbos() {
        val ids = intArrayOf(wallVbo, floorVbo, ceilingVbo, propVbo, dustVbo).filter { it != 0 }.toIntArray()
        if (ids.isNotEmpty()) GLES30.glDeleteBuffers(ids.size, ids, 0)
        wallVbo = 0; floorVbo = 0; ceilingVbo = 0; propVbo = 0; dustVbo = 0
    }

    fun release() {
        deleteVbos()
        deleteEyeFbo()
        val unitIds = intArrayOf(unitDoorVbo, unitBoxVbo, unitBillboardVbo, reticleVbo).filter { it != 0 }.toIntArray()
        if (unitIds.isNotEmpty()) GLES30.glDeleteBuffers(unitIds.size, unitIds, 0)
        textures?.let {
            val texIds = it.allIds()
            GLES30.glDeleteTextures(texIds.size, texIds, 0)
        }
        textures = null
    }

    private fun createProgram(vertSrc: String, fragSrc: String): Int {
        val vs = compileShader(GLES30.GL_VERTEX_SHADER, vertSrc.trimIndent())
        val fs = compileShader(GLES30.GL_FRAGMENT_SHADER, fragSrc.trimIndent())
        if (vs == 0 || fs == 0) {
            if (vs != 0) GLES30.glDeleteShader(vs)
            if (fs != 0) GLES30.glDeleteShader(fs)
            return 0
        }
        val prog = GLES30.glCreateProgram()
        if (prog == 0) return 0
        GLES30.glAttachShader(prog, vs)
        GLES30.glAttachShader(prog, fs)
        GLES30.glLinkProgram(prog)
        val status = IntArray(1)
        GLES30.glGetProgramiv(prog, GLES30.GL_LINK_STATUS, status, 0)
        GLES30.glDeleteShader(vs)
        GLES30.glDeleteShader(fs)
        if (status[0] == 0) {
            Log.e("HorrorRenderer", "Program link failed: ${GLES30.glGetProgramInfoLog(prog)}")
            GLES30.glDeleteProgram(prog)
            return 0
        }
        return prog
    }

    private fun compileShader(type: Int, src: String): Int {
        val shader = GLES30.glCreateShader(type)
        if (shader == 0) return 0
        GLES30.glShaderSource(shader, src)
        GLES30.glCompileShader(shader)
        val status = IntArray(1)
        GLES30.glGetShaderiv(shader, GLES30.GL_COMPILE_STATUS, status, 0)
        if (status[0] == 0) {
            Log.e("HorrorRenderer", "Shader compile failed: ${GLES30.glGetShaderInfoLog(shader)}")
            GLES30.glDeleteShader(shader)
            return 0
        }
        return shader
    }

    companion object {
        private const val WORLD_VERT_SHADER = """
            #version 300 es
            layout(location = 0) in vec3 aPos;
            layout(location = 1) in vec3 aNormal;
            layout(location = 2) in vec2 aUv;
            uniform mat4 uMVP;
            uniform mat4 uMV;
            uniform mat4 uModel;
            out vec3 vViewPos;
            out vec3 vViewNormal;
            out vec3 vWorldPos;
            out vec2 vUv;
            void main() {
                vec4 vp = uMV * vec4(aPos, 1.0);
                vViewPos = vp.xyz;
                vViewNormal = normalize((uMV * vec4(aNormal, 0.0)).xyz);
                vWorldPos = (uModel * vec4(aPos, 1.0)).xyz;
                vUv = aUv;
                gl_Position = uMVP * vec4(aPos, 1.0);
            }
        """

        private const val WORLD_FRAG_SHADER = """
            #version 300 es
            precision mediump float;
            in vec3 vViewPos;
            in vec3 vViewNormal;
            in vec3 vWorldPos;
            in vec2 vUv;
            uniform sampler2D uTex;
            uniform float uFlashOn;
            uniform float uFlashFlicker;
            uniform vec3 uFogColor;
            uniform float uFogDensity;
            uniform float uEmissive;
            uniform vec3 uTint;
            uniform float uBumpStrength;
            uniform float uSpecularStrength;
            uniform float uApplyAo;
            uniform float uWallHeight;
            uniform vec3 uExitPos;
            uniform float uExitGlow;
            uniform vec3 uSlendrinaPos;
            uniform float uSlendrinaGlow;
            uniform float uStaticAmount;
            uniform float uDamageTint;
            uniform float uTime;
            uniform float uVrVignette;
            uniform vec4 uEyeViewport;
            uniform float uColorVibrancy;
            uniform float uWaterRipple;
            out vec4 fragColor;

            void main() {
                vec4 tex = texture(uTex, vUv);
                if (tex.a < 0.08) discard;

                float dist = length(vViewPos);
                vec3 dirToCam = normalize(-vViewPos + vec3(0.0, 0.0, 0.0001));
                vec3 N = normalize(vViewNormal + vec3(0.0, 0.0001, 0.0));

                // Tangent-free procedural relief bump from texture luminance gradients
                if (uBumpStrength > 0.01) {
                    float luma = dot(tex.rgb, vec3(0.299, 0.587, 0.114));
                    vec3 dpdx = dFdx(vViewPos);
                    vec3 dpdy = dFdy(vViewPos);
                    float dldx = dFdx(luma);
                    float dldy = dFdy(luma);
                    vec3 surfGrad = normalize(cross(dpdy, N) * dldx + cross(N, dpdx) * dldy + vec3(0.0001));
                    N = normalize(N - surfGrad * (uBumpStrength * 0.35));
                }

                // Animated wet sewage ripples on Sewer floor channel
                float waterBoost = 1.0;
                if (uWaterRipple > 0.5) {
                    float w1 = sin(vWorldPos.x * 9.5 + uTime * 2.4) * cos(vWorldPos.z * 8.5 - uTime * 1.9);
                    float w2 = cos(vWorldPos.x * 16.0 - uTime * 3.1) * sin(vWorldPos.z * 14.0 + uTime * 2.7);
                    N = normalize(N + vec3(w1 * 0.12, 0.0, w2 * 0.12));
                    waterBoost = 1.0 + (w1 + w2) * 0.25;
                }

                float ndotl = max(dot(N, dirToCam), 0.18);

                // Dual-cone realistic flashlight with Blinn-Phong specular sheen
                vec3 rayDir = normalize(vViewPos + vec3(0.0, 0.0, -0.0001));
                float spotCos = dot(rayDir, vec3(0.0, 0.0, -1.0));
                float outerCone = smoothstep(0.73, 0.94, spotCos);
                float innerHotspot = smoothstep(0.92, 0.992, spotCos);
                float cone = outerCone * 0.72 + innerHotspot * 0.65;
                float atten = 1.0 / (1.0 + 0.048 * dist + 0.018 * dist * dist);
                float flashlight = uFlashOn * uFlashFlicker * cone * atten * 2.25;

                // Subtle specular sheen under flashlight beam
                vec3 H = normalize(dirToCam + vec3(0.0, 0.0, 1.0));
                float spec = pow(max(dot(N, H), 0.0), 28.0) * uSpecularStrength * waterBoost * flashlight;

                // Dynamic Exit Portal spectral cyan point light
                float dExit = length(uExitPos - vWorldPos);
                float exitLight = (uExitGlow / (1.0 + 0.35 * dExit * dExit));

                // Dynamic Slendrina demonic crimson point light
                float dSlend = length(uSlendrinaPos - vWorldPos);
                float slendLight = (uSlendrinaGlow / (1.0 + 0.28 * dSlend * dSlend));

                // Vertical architectural Ambient Occlusion near floor & ceiling corners
                float floorAo = smoothstep(0.0, 0.42, vWorldPos.y);
                float ceilAo = smoothstep(uWallHeight, uWallHeight - 0.38, vWorldPos.y);
                float ao = mix(1.0, 0.56 + 0.44 * floorAo * ceilAo, uApplyAo);

                float ambient = (0.08 + 0.05 * ndotl) * ao;
                vec3 lightColor = vec3(ambient + flashlight * ndotl + uEmissive)
                    + vec3(0.24, 0.88, 0.76) * exitLight
                    + vec3(0.92, 0.12, 0.14) * slendLight;
                vec3 lit = tex.rgb * uTint * lightColor + vec3(0.98, 0.94, 0.86) * spec;

                // Exponential horror distance fog
                float fog = 1.0 - exp(-dist * uFogDensity);
                vec3 col = mix(lit, uFogColor, clamp(fog * (1.0 - uEmissive * 0.55), 0.0, 1.0));

                if (uVrVignette > 0.5) {
                    if (uStaticAmount > 0.01) {
                        float grain = fract(sin(dot(gl_FragCoord.xy + uTime * 31.0, vec2(12.9898, 78.233))) * 43758.5453);
                        col = mix(col, vec3(grain * 0.85, grain * 0.22, grain * 0.22), uStaticAmount * 0.42);
                    }
                    if (uDamageTint > 0.05) {
                        col = mix(col, col * vec3(1.35, 0.45, 0.45), uDamageTint * 0.45);
                    }
                    vec2 eyeUv = ((gl_FragCoord.xy - uEyeViewport.xy) / max(uEyeViewport.zw, vec2(1.0))) * 2.0 - 1.0;
                    float r2 = dot(eyeUv, eyeUv);
                    float lensVignette = smoothstep(1.62, 0.55, r2);
                    col *= mix(0.70, 1.0, lensVignette);
                    float luma = dot(col, vec3(0.299, 0.587, 0.114));
                    col = mix(vec3(luma), col, uColorVibrancy);
                    col = clamp(col * 0.94 + vec3(0.014, 0.012, 0.016), 0.0, 0.94);
                }
                fragColor = vec4(col, tex.a);
            }
        """

        private const val DUST_VERT_SHADER = """
            #version 300 es
            layout(location = 0) in vec3 aPos;
            layout(location = 1) in float aPhase;
            uniform mat4 uMVP;
            uniform float uTime;
            out float vAlpha;
            void main() {
                vec3 drift = vec3(
                    sin(uTime * 0.7 + aPhase) * 0.14,
                    cos(uTime * 0.55 + aPhase * 1.3) * 0.11,
                    sin(uTime * 0.65 + aPhase * 0.8) * 0.14
                );
                vAlpha = 0.55 + 0.45 * sin(uTime * 1.8 + aPhase);
                gl_Position = uMVP * vec4(aPos + drift, 1.0);
            }
        """

        private const val DUST_FRAG_SHADER = """
            #version 300 es
            precision mediump float;
            in float vAlpha;
            uniform vec4 uColor;
            out vec4 fragColor;
            void main() {
                fragColor = vec4(uColor.rgb, uColor.a * vAlpha);
            }
        """

        private const val POST_VERT_SHADER = """
            #version 300 es
            layout(location = 0) in vec2 aPos;
            out vec2 vUv;
            void main() {
                vUv = aPos * 0.5 + 0.5;
                gl_Position = vec4(aPos, 0.0, 1.0);
            }
        """

        private const val POST_FRAG_SHADER = """
            #version 300 es
            precision mediump float;
            in vec2 vUv;
            uniform sampler2D uTex;
            uniform vec2 uTexelSize;
            uniform float uTime;
            uniform float uStaticAmount;
            uniform float uDamageTint;
            uniform float uColorVibrancy;
            uniform float uK1;
            uniform float uK2;
            uniform float uChromatic;
            out vec4 fragColor;

            vec2 warpUv(vec2 centered, float r2, float scale) {
                float factor = 1.0 + (uK1 * r2 + uK2 * r2 * r2) * scale;
                return centered * factor * 0.5 + 0.5;
            }

            void main() {
                vec2 centered = vUv * 2.0 - 1.0;
                float r2 = dot(centered, centered);

                // Subtle Oculus Go Next-Gen Fresnel barrel & RGB chromatic dispersion pre-warp
                vec2 uvG = warpUv(centered, r2, 1.0);
                if (uvG.x < 0.0 || uvG.x > 1.0 || uvG.y < 0.0 || uvG.y > 1.0) {
                    fragColor = vec4(0.014, 0.012, 0.016, 1.0);
                    return;
                }
                float disp = uChromatic + uStaticAmount * 0.012;
                vec2 uvR = clamp(warpUv(centered, r2, 1.0 + disp * 8.0), 0.0, 1.0);
                vec2 uvB = clamp(warpUv(centered, r2, 1.0 - disp * 8.0), 0.0, 1.0);

                float r = texture(uTex, uvR).r;
                float g = texture(uTex, uvG).g;
                float b = texture(uTex, uvB).b;
                vec3 col = vec3(r, g, b);

                // Soft 4-tap emissive bloom for glowing books, keys, exit seal & Slendrina eyes
                vec2 bOff = uTexelSize * 2.5;
                vec3 bloom = (
                    texture(uTex, clamp(uvG + vec2(bOff.x, 0.0), 0.0, 1.0)).rgb +
                    texture(uTex, clamp(uvG - vec2(bOff.x, 0.0), 0.0, 1.0)).rgb +
                    texture(uTex, clamp(uvG + vec2(0.0, bOff.y), 0.0, 1.0)).rgb +
                    texture(uTex, clamp(uvG - vec2(0.0, bOff.y), 0.0, 1.0)).rgb
                ) * 0.25;
                vec3 bright = max(bloom - vec3(0.46), vec3(0.0));
                col += bright * 0.52;

                // Slendrina stare static & crimson danger edge
                if (uStaticAmount > 0.01) {
                    float grain = fract(sin(dot(gl_FragCoord.xy + uTime * 31.0, vec2(12.9898, 78.233))) * 43758.5453);
                    col = mix(col, vec3(grain * 0.85, grain * 0.22, grain * 0.22), uStaticAmount * 0.42);
                }
                if (uDamageTint > 0.05) {
                    col = mix(col, col * vec3(1.35, 0.45, 0.45), uDamageTint * 0.45 * smoothstep(0.25, 1.2, r2));
                }

                // Filmic soft tone curve + Fast-Switch RGB LCD vibrancy + Fresnel god-ray ceiling
                col = col / (col + vec3(0.18)) * 1.16;
                float luma = dot(col, vec3(0.299, 0.587, 0.114));
                col = mix(vec3(luma), col, uColorVibrancy);

                float lensMask = smoothstep(1.68, 0.62, r2);
                col *= mix(0.68, 1.0, lensMask);
                col = clamp(col * 0.94 + vec3(0.014, 0.012, 0.016), 0.0, 0.94);

                fragColor = vec4(col, 1.0);
            }
        """

        private const val HUD_VERT_SHADER = """
            #version 300 es
            layout(location = 0) in vec2 aPos;
            uniform mat4 uMVP;
            void main() {
                gl_Position = uMVP * vec4(aPos, 0.0, 1.0);
            }
        """

        private const val HUD_FRAG_SHADER = """
            #version 300 es
            precision mediump float;
            uniform vec4 uColor;
            out vec4 fragColor;
            void main() {
                fragColor = uColor;
            }
        """
    }
}
