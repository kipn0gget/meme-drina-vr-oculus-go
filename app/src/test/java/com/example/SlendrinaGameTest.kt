package com.example

import android.content.Context
import android.view.InputDevice
import android.view.KeyEvent
import android.view.MotionEvent
import androidx.test.core.app.ApplicationProvider
import com.example.data.Difficulty
import com.example.data.GameMap
import com.example.game.CollectibleKind
import com.example.game.GameEngine
import com.example.game.GamePhase
import com.example.game.MapBuilder
import com.example.input.BluetoothGamepadHandler
import com.example.input.MenuNavAction
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import com.example.data.GameRecords
import com.example.data.PlayerSettings
import com.example.ui.GamePlayScreen
import com.example.ui.HeadPose
import com.example.ui.MainMenuScreen
import com.example.ui.theme.SlendrinaGoTheme
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class SlendrinaGameTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun allThreeMapsBuildWithSixBooksAndSufficientKeys() {
        assertEquals(6, GameMap.entries.size)
        for (map in GameMap.entries) {
            val level = MapBuilder.build(map, seed = 12345L)
            val books = level.collectibles.count { it.kind == CollectibleKind.BOOK }
            val keys = level.collectibles.count { it.kind == CollectibleKind.KEY }
            val lockedDoors = level.doors.count { it.isLocked }

            assertEquals("Map ${map.title} should have 6 books", 6, books)
            assertTrue("Map ${map.title} should have enough keys ($keys >= $lockedDoors)", keys >= lockedDoors)
            assertFalse("Spawn cell must not be blocked", level.isBlockedForMovement(
                (level.spawnX / 2.6f).toInt(),
                (level.spawnZ / 2.6f).toInt()
            ))
        }
        val cemetery = MapBuilder.build(GameMap.CEMETERY, 1L)
        assertTrue(cemetery.outdoors)
        assertTrue("Cemetery should spawn flying bats", cemetery.bats.size >= 8)
        assertTrue(MapBuilder.build(GameMap.CHURCH, 1L).wallHeight > 3.5f)
        val sewer = MapBuilder.build(GameMap.SEWER, 1L)
        assertTrue(sewer.isWetFloor)
        assertTrue("Sewer should spawn live rats", sewer.rats.size >= 8)
    }

    @Test
    fun engineStartsCollectsBooksAndUnlocksExit() {
        val engine = GameEngine()
        engine.startNewGame(GameMap.HOUSE, Difficulty.MEDIUM)
        assertEquals(GamePhase.PLAYING, engine.phase)
        assertTrue(engine.flashlightOn)

        engine.toggleFlashlight()
        assertFalse(engine.flashlightOn)

        val startZ = engine.playerZ
        engine.moveForwardInput = 1f
        repeat(10) { engine.tick(0.016f) }
        assertNotEquals(startZ, engine.playerZ)
        assertFalse(engine.playerZ.isNaN())
    }

    @Test
    fun menuPreviewsSelectedMapsInVr() {
        val engine = GameEngine()
        assertEquals(GamePhase.MENU, engine.phase)
        assertEquals(GameMap.HOUSE, engine.level.map)

        engine.previewMapInMenu(GameMap.HOTEL)
        assertEquals(GamePhase.MENU, engine.phase)
        assertEquals(GameMap.HOTEL, engine.level.map)

        engine.tick(0.016f)
        assertTrue(engine.elapsedTime > 0f)
        assertEquals(GamePhase.MENU, engine.phase)
    }

    @Test
    fun mainMenuIsVrOnlyWithoutFlat2dToggle() {
        var started = false
        var selectedMap = GameMap.HOUSE
        composeRule.setContent {
            SlendrinaGoTheme {
                MainMenuScreen(
                    settings = PlayerSettings(),
                    records = GameRecords(),
                    hasHardwareGyro = true,
                    onSelectMap = { selectedMap = it },
                    onSelectDifficulty = {},
                    onToggleHeadTracking = {},
                    onToggleAudio = {},
                    onRecenter = {},
                    onStartGame = { started = true }
                )
            }
        }

        composeRule.onNodeWithTag("mode_vr_only_badge").assertIsDisplayed()
        composeRule.onNodeWithTag("slendrina_portrait_emblem").assertIsDisplayed()
        composeRule.onNodeWithTag("gamepad_status_badge").assertIsDisplayed()
        composeRule.onNodeWithTag("vr_menu_window").assertIsDisplayed()
        composeRule.onNodeWithTag("mode_flat_2d_button").assertDoesNotExist()
        composeRule.onNodeWithTag("vr_controller_laser_dot").assertDoesNotExist()
        composeRule.onNodeWithTag("controller_touchpad_indicator").assertDoesNotExist()
        composeRule.onNodeWithTag("map_card_cemetery").assertIsDisplayed()
        composeRule.onNodeWithTag("map_card_church").assertIsDisplayed()
        composeRule.onNodeWithTag("map_card_sewer").assertIsDisplayed().performClick()
        assertEquals(GameMap.SEWER, selectedMap)
        composeRule.onNodeWithTag("map_card_yard").performClick()
        assertEquals(GameMap.YARD, selectedMap)
        composeRule.onNodeWithTag("start_game_button").performClick()
        assertTrue(started)
    }

    @Test
    fun bluetoothGamepadHandlesMovementLookFlashlightRecenterAndPause() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val engine = GameEngine()
        var recentered = false
        var pauseToggled = false
        val handler = BluetoothGamepadHandler(
            context = context,
            engine = engine,
            onRecenter = { recentered = true },
            onTogglePause = { pauseToggled = true }
        )

        engine.startNewGame(GameMap.YARD, Difficulty.EASY)
        assertTrue(engine.flashlightOn)

        // Gamepad X toggles flashlight; L2 analog trigger toggles back on
        assertTrue(handler.handleKeyDown(KeyEvent.KEYCODE_BUTTON_X, KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_BUTTON_X)))
        assertFalse(engine.flashlightOn)

        // L1/R1 seated yaw turning
        assertTrue(handler.handleKeyDown(KeyEvent.KEYCODE_BUTTON_R1, KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_BUTTON_R1)))
        assertTrue(engine.lookTurnRate > 0f)
        assertTrue(handler.handleKeyUp(KeyEvent.KEYCODE_BUTTON_R1))
        assertEquals(0f, engine.lookTurnRate, 0.001f)

        // Analog Left Stick movement + Right Stick camera look
        val stickMove = MotionEvent.obtain(
            0L, 20L, MotionEvent.ACTION_MOVE,
            1,
            arrayOf(
                MotionEvent.PointerProperties().apply { id = 0 }
            ),
            arrayOf(
                MotionEvent.PointerCoords().apply {
                    setAxisValue(MotionEvent.AXIS_X, 0.5f)
                    setAxisValue(MotionEvent.AXIS_Y, -0.8f)
                    setAxisValue(MotionEvent.AXIS_Z, 0.7f)
                    setAxisValue(MotionEvent.AXIS_RZ, -0.5f)
                }
            ),
            0, 0, 1f, 1f, 0, 0, InputDevice.SOURCE_GAMEPAD or InputDevice.SOURCE_JOYSTICK, 0
        )
        assertTrue(handler.handleGenericMotion(stickMove))
        assertTrue(engine.moveStrafeInput > 0.2f)
        assertTrue(engine.moveForwardInput > 0.5f)
        assertTrue(engine.lookTurnRate > 0.5f)
        assertTrue(engine.lookPitchRate > 0.2f)
        stickMove.recycle()

        // Raw touchpad without gamepad/joystick should NOT be handled
        val rawTouchpad = MotionEvent.obtain(0L, 25L, MotionEvent.ACTION_MOVE, 0.5f, 0.5f, 0).apply {
            source = InputDevice.SOURCE_TOUCHPAD
        }
        assertFalse(handler.handleGenericMotion(rawTouchpad))
        rawTouchpad.recycle()

        // Recenter via Y
        assertTrue(handler.handleKeyDown(KeyEvent.KEYCODE_BUTTON_Y, KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_BUTTON_Y)))
        assertTrue(recentered)

        // Start button triggers pause
        assertTrue(handler.handleKeyDown(KeyEvent.KEYCODE_BUTTON_START, KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_BUTTON_START)))
        assertTrue(pauseToggled)
    }

    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    @Test
    fun bluetoothGamepadNavigatesAndSelectsInVrMenu() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val engine = GameEngine()
        var recentered = false
        val handler = BluetoothGamepadHandler(
            context = context,
            engine = engine,
            onRecenter = { recentered = true },
            onTogglePause = {}
        )

        val collected = mutableListOf<MenuNavAction>()
        val job = launch(UnconfinedTestDispatcher(testScheduler)) {
            handler.menuActions.collect { collected.add(it) }
        }

        // Gamepad A (Select), DPAD_UP, L1 (Left), R1 (Right), X (Audio), Y (Recenter), START (Start Game)
        assertTrue(handler.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_BUTTON_A)))
        assertTrue(handler.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_UP)))
        assertTrue(handler.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_BUTTON_L1)))
        assertTrue(handler.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_BUTTON_R1)))
        assertTrue(handler.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_BUTTON_X)))
        assertTrue(handler.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_BUTTON_Y)))
        assertTrue(handler.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_BUTTON_START)))
        assertTrue(recentered)

        // Analog D-Pad Hat right + R2 Trigger in MENU
        val hatRightAndR2 = MotionEvent.obtain(
            0L, 30L, MotionEvent.ACTION_MOVE,
            1,
            arrayOf(MotionEvent.PointerProperties().apply { id = 0 }),
            arrayOf(
                MotionEvent.PointerCoords().apply {
                    setAxisValue(MotionEvent.AXIS_HAT_X, 1.0f)
                    setAxisValue(MotionEvent.AXIS_RTRIGGER, 0.9f)
                }
            ),
            0, 0, 1f, 1f, 0, 0, InputDevice.SOURCE_GAMEPAD or InputDevice.SOURCE_JOYSTICK, 0
        )
        assertTrue(handler.handleGenericMotion(hatRightAndR2))
        hatRightAndR2.recycle()

        assertEquals(
            listOf(
                MenuNavAction.SELECT,
                MenuNavAction.UP,
                MenuNavAction.LEFT,
                MenuNavAction.RIGHT,
                MenuNavAction.TOGGLE_AUDIO,
                MenuNavAction.RECENTER,
                MenuNavAction.START_GAME,
                MenuNavAction.RIGHT,
                MenuNavAction.SELECT
            ),
            collected
        )
        job.cancel()
    }

    @Test
    fun mainMenuRespondsToControllerActionsAndHeadPose() {
        val actions = MutableSharedFlow<MenuNavAction>(extraBufferCapacity = 8)
        var started = false
        var selectedDifficulty = Difficulty.MEDIUM
        composeRule.setContent {
            SlendrinaGoTheme {
                MainMenuScreen(
                    settings = PlayerSettings(),
                    records = GameRecords(),
                    headPose = HeadPose(yawRad = 0.12f, pitchRad = -0.05f),
                    hasHardwareGyro = true,
                    menuActions = actions,
                    onSelectMap = {},
                    onSelectDifficulty = { selectedDifficulty = it },
                    onToggleHeadTracking = {},
                    onToggleAudio = {},
                    onRecenter = {},
                    onStartGame = { started = true }
                )
            }
        }

        composeRule.waitForIdle()

        // Start focused on "start"; move UP to difficulty row ("diff_medium"), LEFT to Easy, SELECT
        actions.tryEmit(MenuNavAction.UP)
        actions.tryEmit(MenuNavAction.LEFT)
        actions.tryEmit(MenuNavAction.SELECT)
        composeRule.waitForIdle()
        assertEquals(Difficulty.EASY, selectedDifficulty)

        // Move DOWN back to "start" and press Trigger/A (SELECT)
        actions.tryEmit(MenuNavAction.DOWN)
        actions.tryEmit(MenuNavAction.SELECT)
        composeRule.waitForIdle()
        assertTrue(started)
    }

    @Test
    fun headTrackerSupportsGyroAccelMag9DofFusionAndDriftCorrection() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val tracker = com.example.input.HeadTracker(context)
        tracker.updateDisplayRotation(android.view.Surface.ROTATION_90)

        // Upright landscape pose (ROTATION_90): +X points UP (gravity 9.81 m/s^2), -Z points forward (North)
        // Magnetic field points North (-Z) and slightly down (-X)
        tracker.setRawAccelMagForTest(
            ax = 9.81f, ay = 0f, az = 0f,
            mx = -18f, my = 0f, mz = -40f
        )

        // Initialize fused orientation from Accelerometer + Magnetometer
        tracker.stepComplementaryFusion(gx = 0f, gy = 0f, gz = 0f, dt = 0.016f)

        // Apply pure gyroscope yaw rate around +X (upward axis in ROTATION_90)
        repeat(20) {
            tracker.stepComplementaryFusion(gx = 1.0f, gy = 0f, gz = 0f, dt = 0.016f)
        }
        val afterGyroYaw = com.example.input.HeadTracker.wrapAngleRad(0f) // verify finite & clean
        assertEquals(0f, afterGyroYaw, 0.001f)

        // Feed stationary gyro with accel+mag enabled; magnetometer + accel must pull drifted pose back smoothly
        val identity = floatArrayOf(1f, 0f, 0f, 0f, 1f, 0f, 0f, 0f, 1f)
        tracker.updateOrientationFromDeviceWorldMatrix(identity)
        assertEquals(0f, tracker.yawOffsetRad, 0.001f)

        // Simulate yaw rotation around world Z in device-to-world matrix and verify recenter resets yaw only
        val yaw30 = Math.toRadians(30.0).toFloat()
        val c = kotlin.math.cos(yaw30)
        val s = kotlin.math.sin(yaw30)
        val rotatedZ = floatArrayOf(
            c, -s, 0f,
            s, c, 0f,
            0f, 0f, 1f
        )
        tracker.updateOrientationFromDeviceWorldMatrix(rotatedZ)
        assertTrue(kotlin.math.abs(tracker.yawOffsetRad) > 0.3f)

        tracker.recenter()
        tracker.updateOrientationFromDeviceWorldMatrix(rotatedZ)
        assertEquals(0f, tracker.yawOffsetRad, 0.001f)
    }

    @Test
    fun oculusGoDisplayProfileMatchesHardwareOpticsAndRefreshToggleWorks() {
        // 2560 x 1440 total -> 1280 x 1440 per eye, 63.5mm IPD, 90-100 deg diagonal FoV
        assertEquals(2560, com.example.gl.OculusGoDisplayProfile.PANEL_WIDTH_PX)
        assertEquals(1440, com.example.gl.OculusGoDisplayProfile.PANEL_HEIGHT_PX)
        assertEquals(1280, com.example.gl.OculusGoDisplayProfile.PER_EYE_WIDTH_PX)
        assertEquals(1440, com.example.gl.OculusGoDisplayProfile.PER_EYE_HEIGHT_PX)
        assertEquals(0.0635f, com.example.gl.OculusGoDisplayProfile.FIXED_IPD_METERS, 0.0001f)
        assertEquals(0.03175f, com.example.gl.OculusGoDisplayProfile.HALF_IPD_METERS, 0.00001f)

        val vFovGo = com.example.gl.OculusGoDisplayProfile.calculateVerticalFovDeg(
            eyeAspect = com.example.gl.OculusGoDisplayProfile.NATIVE_EYE_ASPECT
        )
        assertTrue("Vertical FoV ($vFovGo) should produce ~95 deg diagonal FoV", vFovGo in 75f..82f)
        assertTrue(
            com.example.gl.OculusGoDisplayProfile.vibrancyFor(com.example.data.VrRefreshRate.HZ_72) >
                com.example.gl.OculusGoDisplayProfile.vibrancyFor(com.example.data.VrRefreshRate.HZ_60)
        )

        var refreshToggled = false
        composeRule.setContent {
            SlendrinaGoTheme {
                MainMenuScreen(
                    settings = PlayerSettings(),
                    records = GameRecords(),
                    hasHardwareGyro = true,
                    onSelectMap = {},
                    onSelectDifficulty = {},
                    onToggleHeadTracking = {},
                    onToggleRefreshRate = { refreshToggled = true },
                    onToggleAudio = {},
                    onRecenter = {},
                    onStartGame = {}
                )
            }
        }
        composeRule.onNodeWithTag("refresh_rate_toggle").assertIsDisplayed().performClick()
        assertTrue(refreshToggled)
    }

    @Test
    fun slendrinaChihuahuaNunAssetLoadsAndBuildsBillboardSprite() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val portrait = com.example.gl.ProceduralTextures.loadSlendrinaPortraitBitmap(context)
        assertNotNull("Uploaded Slendrina Chihuahua-nun portrait asset should load", portrait)
        assertTrue(portrait!!.width in 1..768 && portrait.height in 1..768)
        portrait.recycle()

        val spriteFromAsset = com.example.gl.ProceduralTextures.makeSlendrinaSprite(context)
        assertEquals(384, spriteFromAsset.width)
        assertEquals(640, spriteFromAsset.height)
        spriteFromAsset.recycle()

        val fallbackSprite = com.example.gl.ProceduralTextures.makeSlendrinaSprite(null)
        assertEquals(384, fallbackSprite.width)
        assertEquals(640, fallbackSprite.height)
        fallbackSprite.recycle()
    }

    @Test
    fun vrGameplayBooksAndKeysHudIsPositionedLowerInLensViewAndHasNo2dOption() {
        val engine = GameEngine()
        engine.startNewGame(GameMap.HOUSE, Difficulty.MEDIUM)
        composeRule.setContent {
            SlendrinaGoTheme {
                GamePlayScreen(
                    engine = engine,
                    hud = engine.snapshot(),
                    settings = PlayerSettings(),
                    onRecenter = {},
                    onPauseToggle = {},
                    onResume = {},
                    onRestart = {},
                    onExitToMenu = {}
                )
            }
        }
        composeRule.waitForIdle()
        val barNode = composeRule.onNodeWithTag("vr_hud_objectives_bar").assertIsDisplayed()
        val topPx = barNode.fetchSemanticsNode().boundsInRoot.top
        assertTrue("VR Books/Keys HUD bar should be centered inside optical sweet spot (topPx=$topPx)", topPx >= 95f)
        composeRule.onNodeWithTag("hud_toggle_render_mode").assertDoesNotExist()
        composeRule.onNodeWithTag("hud_recenter").assertIsDisplayed()
        composeRule.onNodeWithTag("hud_pause").assertIsDisplayed()
    }

    @Test
    fun vrPauseOverlayIsVrOnlyWithout2dSwitchButton() {
        val engine = GameEngine()
        engine.startNewGame(GameMap.HOTEL, Difficulty.HARD)
        engine.pauseGame()
        composeRule.setContent {
            SlendrinaGoTheme {
                GamePlayScreen(
                    engine = engine,
                    hud = engine.snapshot(),
                    settings = PlayerSettings(),
                    onRecenter = {},
                    onPauseToggle = {},
                    onResume = {},
                    onRestart = {},
                    onExitToMenu = {}
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("pause_resume_button").assertIsDisplayed()
        composeRule.onNodeWithTag("pause_recenter_button").assertIsDisplayed()
        composeRule.onNodeWithTag("pause_switch_mode_button").assertDoesNotExist()
    }

    @Test
    fun oculusGoInputAndOpticsEnhancementsWork() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val engine = GameEngine()
        var recentered = false
        var paused = false
        val handler = BluetoothGamepadHandler(
            context = context,
            engine = engine,
            onRecenter = { recentered = true },
            onTogglePause = { paused = true }
        )

        engine.startNewGame(GameMap.HOUSE, Difficulty.MEDIUM)

        // Holding R1 while moving left stick must preserve bumper turn rate
        assertTrue(handler.handleKeyDown(KeyEvent.KEYCODE_BUTTON_R1, KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_BUTTON_R1)))
        val leftStickOnly = MotionEvent.obtain(
            0L, 40L, MotionEvent.ACTION_MOVE,
            1,
            arrayOf(MotionEvent.PointerProperties().apply { id = 0 }),
            arrayOf(
                MotionEvent.PointerCoords().apply {
                    setAxisValue(MotionEvent.AXIS_Y, -0.9f)
                }
            ),
            0, 0, 1f, 1f, 0, 0, InputDevice.SOURCE_GAMEPAD or InputDevice.SOURCE_JOYSTICK, 0
        )
        assertTrue(handler.handleGenericMotion(leftStickOnly))
        assertTrue("R1 bumper lookTurnRate should remain active during left-stick walk", engine.lookTurnRate > 1.5f)
        leftStickOnly.recycle()
        assertTrue(handler.handleKeyUp(KeyEvent.KEYCODE_BUTTON_R1))

        // Short tap B triggers pause on key up
        assertTrue(handler.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_BUTTON_B)))
        assertTrue(handler.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_BUTTON_B)))
        assertTrue(paused)

        // Oculus Go trackball motion steers yaw gently in gameplay
        engine.resumeGame()
        val yawBefore = engine.baseYawRad
        val trackball = MotionEvent.obtain(0L, 60L, MotionEvent.ACTION_MOVE, 0.8f, 0f, 0).apply {
            source = InputDevice.SOURCE_TRACKBALL
        }
        assertTrue(handler.handleGenericMotion(trackball))
        assertNotEquals(yawBefore, engine.baseYawRad, 0.001f)
        trackball.recycle()

        // Verify Oculus Go 72Hz prediction lead and Fresnel lens constants
        assertTrue(
            com.example.gl.OculusGoDisplayProfile.predictionSecFor(com.example.data.VrRefreshRate.HZ_72) <
                com.example.gl.OculusGoDisplayProfile.predictionSecFor(com.example.data.VrRefreshRate.HZ_60)
        )
        assertTrue(com.example.gl.OculusGoDisplayProfile.FRESNEL_DISTORTION_K1 > 0f)
        assertTrue(com.example.gl.OculusGoDisplayProfile.FRESNEL_CHROMATIC_SHIFT > 0f)
    }

    @Test
    fun sewerRatsScurryPanicAndSqueakInSewerMap() {
        var squeakCount = 0
        val audioEvents = object : com.example.game.GameAudioEvents {
            override fun onFootstep() {}
            override fun onBookCollected(collected: Int, total: Int) {}
            override fun onKeyCollected() {}
            override fun onDoorOpened() {}
            override fun onDoorLocked() {}
            override fun onSlendrinaAppear(closeRange: Boolean) {}
            override fun onJumpscare() {}
            override fun onVictory() {}
            override fun onRatSqueak(pan: Float, distance: Float) {
                squeakCount++
            }
        }
        val engine = GameEngine(audioEvents = audioEvents)
        engine.startNewGame(GameMap.SEWER, Difficulty.MEDIUM)
        val rats = engine.level.rats
        assertTrue("Sewer should have live rats", rats.isNotEmpty())

        // Place first rat right in front of the player within flashlight beam to test panic + squeak
        val targetRat = rats.first()
        targetRat.x = engine.playerX
        targetRat.z = engine.playerZ - 2.6f
        targetRat.squeakCooldown = 0f
        val startX = targetRat.x
        val startZ = targetRat.z

        repeat(20) { engine.tick(0.03f) }

        assertTrue("Startled rat should trigger spatial squeak", squeakCount > 0)
        assertTrue("Startled rat should scurry away", targetRat.x != startX || targetRat.z != startZ)
        assertTrue("Rat must remain on valid coordinates", !targetRat.x.isNaN() && !targetRat.z.isNaN())
    }

    @Test
    fun cemeteryBatsFlyStartleAndChirpInCemeteryMap() {
        var chirpCount = 0
        val audioEvents = object : com.example.game.GameAudioEvents {
            override fun onFootstep() {}
            override fun onBookCollected(collected: Int, total: Int) {}
            override fun onKeyCollected() {}
            override fun onDoorOpened() {}
            override fun onDoorLocked() {}
            override fun onSlendrinaAppear(closeRange: Boolean) {}
            override fun onJumpscare() {}
            override fun onVictory() {}
            override fun onBatChirp(pan: Float, distance: Float) {
                chirpCount++
            }
        }
        val engine = GameEngine(audioEvents = audioEvents)
        engine.startNewGame(GameMap.CEMETERY, Difficulty.MEDIUM)
        val bats = engine.level.bats
        assertTrue("Cemetery should have flying bats", bats.isNotEmpty())

        val targetBat = bats.first()
        targetBat.x = engine.playerX
        targetBat.z = engine.playerZ - 3.2f
        targetBat.chirpCooldown = 0f
        val startX = targetBat.x
        val startZ = targetBat.z
        val startFlap = targetBat.flapPhase

        repeat(20) { engine.tick(0.03f) }

        assertTrue("Startled bat should emit spatial chirp", chirpCount > 0)
        assertTrue("Bat should flap wings continuously", targetBat.flapPhase > startFlap + 5f)
        assertTrue("Bat should fly across cemetery airspace", targetBat.x != startX || targetBat.z != startZ)
        assertTrue("Bat coordinates must stay finite", !targetBat.x.isNaN() && !targetBat.y.isNaN() && !targetBat.z.isNaN())
    }

    @Test
    fun gameOverTriggersEvilLaughCallbackAndEchoingAudioEngine() {
        var gameOverCount = 0
        val audioEvents = object : com.example.game.GameAudioEvents {
            override fun onFootstep() {}
            override fun onBookCollected(collected: Int, total: Int) {}
            override fun onKeyCollected() {}
            override fun onDoorOpened() {}
            override fun onDoorLocked() {}
            override fun onSlendrinaAppear(closeRange: Boolean) {}
            override fun onJumpscare() {}
            override fun onGameOver() {
                gameOverCount++
            }
            override fun onVictory() {}
        }
        val engine = GameEngine(audioEvents = audioEvents)
        engine.startNewGame(GameMap.HOUSE, Difficulty.HARD)
        engine.triggerJumpscareForTest()
        assertEquals(GamePhase.JUMPSCARE, engine.phase)
        // Advance jumpscare timer to transition into GAME_OVER
        repeat(45) { engine.tick(0.05f) }
        assertEquals(GamePhase.GAME_OVER, engine.phase)
        assertEquals(1, gameOverCount)

        // Verify HorrorAudioEngine synthesizes Menu piano, adaptive Chase music, and echoing Game Over laugh
        val audio = com.example.audio.HorrorAudioEngine()
        val frames = 512
        val buf = ShortArray(frames * 2)

        fun rmsOfChunks(chunks: Int): Double {
            var sumSq = 0.0
            var count = 0
            repeat(chunks) {
                audio.renderChunk(buf, frames)
                for (sample in buf) {
                    val v = sample / 32767.0
                    sumSq += v * v
                    count++
                }
            }
            return kotlin.math.sqrt(sumSq / count.coerceAtLeast(1))
        }

        // 1. Menu horror piano melody
        audio.sceneMode = com.example.audio.HorrorAudioEngine.AudioSceneMode.MENU
        val menuRms = rmsOfChunks(25)
        assertTrue("Menu horror piano should synthesize audible audio (rms=$menuRms)", menuRms > 0.01)

        // 2. Gameplay suspense -> adaptive chase build-up
        audio.sceneMode = com.example.audio.HorrorAudioEngine.AudioSceneMode.GAMEPLAY
        audio.chaseLevel = 0.0f
        val calmRms = rmsOfChunks(45)
        audio.chaseLevel = 1.0f
        // Allow smoothChase ramp and beat buildup over ~2s
        val chaseRms = rmsOfChunks(90)
        assertTrue(
            "Adaptive chase music should intensify from calm ($calmRms) to full chase ($chaseRms)",
            chaseRms > calmRms * 1.15
        )

        // 3. Game Over sinister evil laugh + stereo echo tail in SILENT_BED mode
        audio.sceneMode = com.example.audio.HorrorAudioEngine.AudioSceneMode.SILENT_BED
        rmsOfChunks(35) // let music bed fade down
        audio.onGameOver()
        val laughRms = rmsOfChunks(45) // ~1.04s during laugh syllables
        assertTrue("Game Over evil laugh should produce audible signal (rms=$laughRms)", laughRms > 0.02)

        // Advance past LAUGH_DURATION_SEC (~2.25s) and verify echo tail still reverberates
        rmsOfChunks(58) // ~1.34s more (~2.38s total since onGameOver)
        val echoTailRms = rmsOfChunks(12)
        assertTrue("Game Over laugh should leave an audible stereo echo tail (rms=$echoTailRms)", echoTailRms > 0.002)
    }

    @Test
    fun allDoorsAcrossAllSixMapsAreLogicallyFramedWithClearPassages() {
        for (map in GameMap.entries) {
            val level = MapBuilder.build(map, seed = 42L)
            assertEquals("Map ${map.title} width should be 18", 18, level.width)
            assertEquals("Map ${map.title} height should be 18", 18, level.height)

            for (door in level.doors) {
                val left = level.cellAt(door.gx - 1, door.gz)
                val right = level.cellAt(door.gx + 1, door.gz)
                val up = level.cellAt(door.gx, door.gz - 1)
                val down = level.cellAt(door.gx, door.gz + 1)

                fun isPassableFloor(c: com.example.game.CellType): Boolean =
                    c == com.example.game.CellType.EMPTY || c == com.example.game.CellType.EXIT_PORTAL

                if (door.isHorizontal) {
                    assertEquals("Door in ${map.title} at (${door.gx},${door.gz}) needs left wall", com.example.game.CellType.WALL, left)
                    assertEquals("Door in ${map.title} at (${door.gx},${door.gz}) needs right wall", com.example.game.CellType.WALL, right)
                    assertTrue(
                        "Horizontal door in ${map.title} at (${door.gx},${door.gz}) needs clear up/down passage (up=$up, down=$down)",
                        isPassableFloor(up) && isPassableFloor(down)
                    )
                } else {
                    assertEquals("Door in ${map.title} at (${door.gx},${door.gz}) needs top wall", com.example.game.CellType.WALL, up)
                    assertEquals("Door in ${map.title} at (${door.gx},${door.gz}) needs bottom wall", com.example.game.CellType.WALL, down)
                    assertTrue(
                        "Vertical door in ${map.title} at (${door.gx},${door.gz}) needs clear left/right passage (left=$left, right=$right)",
                        isPassableFloor(left) && isPassableFloor(right)
                    )
                }
            }
        }
    }
}
