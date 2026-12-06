package com.example.ui

import android.app.Application
import android.content.Context
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.audio.HorrorAudioEngine
import com.example.data.Difficulty
import com.example.data.GameMap
import com.example.data.GamePreferencesRepository
import com.example.data.GameRecords
import com.example.data.PlayerSettings
import com.example.data.VrRefreshRate
import com.example.game.GameEngine
import com.example.game.GamePhase
import com.example.game.HudSnapshot
import com.example.gl.OculusGoDisplayProfile
import com.example.input.BluetoothGamepadHandler
import com.example.input.HeadTracker
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

data class HeadPose(
    val yawRad: Float = 0f,
    val pitchRad: Float = 0f,
    val rollRad: Float = 0f
)

class MainViewModel(application: Application) : AndroidViewModel(application) {
    private val repository = GamePreferencesRepository(application)
    val audioEngine = HorrorAudioEngine()
    val headTracker = HeadTracker(application)
    val engine = GameEngine(audioEvents = audioEngine)

    val gamepadHandler = BluetoothGamepadHandler(
        context = application,
        engine = engine,
        onRecenter = { recenterHeadTracking() },
        onTogglePause = { togglePause() }
    )

    val gamepadStatus = gamepadHandler.status
    val menuActions = gamepadHandler.menuActions

    val settings: StateFlow<PlayerSettings> = repository.settingsFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), PlayerSettings())

    val records: StateFlow<GameRecords> = repository.recordsFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), GameRecords())

    private val _hud = MutableStateFlow(HudSnapshot())
    val hud: StateFlow<HudSnapshot> = _hud.asStateFlow()

    private val _headPose = MutableStateFlow(HeadPose())
    val headPose: StateFlow<HeadPose> = _headPose.asStateFlow()

    private val vibrator: Vibrator? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        (application.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager)?.defaultVibrator
    } else {
        @Suppress("DEPRECATION")
        application.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
    }

    private var lastHudSyncMs = 0L
    private var recordedVictoryForRun = false
    private var lastPhase = GamePhase.MENU
    private var lastBooksCollected = 0

    init {
        viewModelScope.launch {
            settings.collect { s ->
                audioEngine.enabled = s.audioEnabled
                headTracker.enabled = s.headTrackingEnabled
                headTracker.sensitivity = s.lookSensitivity
                headTracker.predictionLeadSec = OculusGoDisplayProfile.predictionSecFor(s.refreshRate)
                if (engine.phase == GamePhase.MENU) {
                    engine.previewMapInMenu(s.selectedMap)
                }
            }
        }
    }

    fun onStartSession() {
        headTracker.start()
        gamepadHandler.startListening()
        audioEngine.sceneMode = sceneModeFor(engine.phase)
        audioEngine.start()
    }

    fun onStopSession() {
        headTracker.stop()
        gamepadHandler.stopListening()
        audioEngine.stop()
    }

    fun selectMap(map: GameMap) {
        engine.previewMapInMenu(map)
        viewModelScope.launch { repository.setSelectedMap(map) }
    }

    fun selectDifficulty(difficulty: Difficulty) {
        viewModelScope.launch { repository.setSelectedDifficulty(difficulty) }
    }

    fun toggleRefreshRate() {
        val next = if (settings.value.refreshRate == VrRefreshRate.HZ_72) VrRefreshRate.HZ_60 else VrRefreshRate.HZ_72
        viewModelScope.launch { repository.setRefreshRate(next) }
    }

    fun toggleHeadTracking() {
        val next = !settings.value.headTrackingEnabled
        viewModelScope.launch { repository.setHeadTrackingEnabled(next) }
    }

    fun toggleAudio() {
        val next = !settings.value.audioEnabled
        viewModelScope.launch { repository.setAudioEnabled(next) }
    }

    fun startSelectedGame() {
        val s = settings.value
        recordedVictoryForRun = false
        lastBooksCollected = 0
        headTracker.recenter()
        audioEngine.sceneMode = HorrorAudioEngine.AudioSceneMode.GAMEPLAY
        audioEngine.chaseLevel = 0f
        audioEngine.start()
        engine.startNewGame(s.selectedMap, s.selectedDifficulty)
        _hud.value = engine.snapshot()
    }

    fun restartCurrentGame() {
        val snap = engine.snapshot()
        recordedVictoryForRun = false
        lastBooksCollected = 0
        headTracker.recenter()
        audioEngine.sceneMode = HorrorAudioEngine.AudioSceneMode.GAMEPLAY
        audioEngine.chaseLevel = 0f
        audioEngine.start()
        engine.startNewGame(snap.map, snap.difficulty)
        _hud.value = engine.snapshot()
    }

    fun togglePause() {
        when (engine.phase) {
            GamePhase.PLAYING -> engine.pauseGame()
            GamePhase.PAUSED -> engine.resumeGame()
            else -> Unit
        }
        audioEngine.sceneMode = sceneModeFor(engine.phase)
        _hud.value = engine.snapshot()
    }

    fun resumeGame() {
        engine.resumeGame()
        audioEngine.sceneMode = sceneModeFor(engine.phase)
        _hud.value = engine.snapshot()
    }

    fun returnToMenu() {
        engine.returnToMenu()
        engine.previewMapInMenu(settings.value.selectedMap)
        audioEngine.sceneMode = HorrorAudioEngine.AudioSceneMode.MENU
        audioEngine.tensionLevel = 0f
        audioEngine.chaseLevel = 0f
        audioEngine.stareLevel = 0f
        audioEngine.slendrinaPan = 0f
        audioEngine.sewerAmbience = false
        audioEngine.cemeteryAmbience = false
        audioEngine.start()
        _hud.value = engine.snapshot()
    }

    private fun sceneModeFor(phase: GamePhase): HorrorAudioEngine.AudioSceneMode = when (phase) {
        GamePhase.MENU -> HorrorAudioEngine.AudioSceneMode.MENU
        GamePhase.PLAYING -> HorrorAudioEngine.AudioSceneMode.GAMEPLAY
        GamePhase.PAUSED, GamePhase.JUMPSCARE, GamePhase.GAME_OVER, GamePhase.VICTORY ->
            HorrorAudioEngine.AudioSceneMode.SILENT_BED
    }

    fun recenterHeadTracking() {
        headTracker.recenter()
        _headPose.value = HeadPose()
        pulseVibration(40L)
        gamepadHandler.rumble(35L)
    }

    fun updateDisplayRotation(rotation: Int?) {
        headTracker.updateDisplayRotation(rotation)
    }

    /**
     * Called on every GL render frame to sync 3DoF headset & controller sensors, audio tension, and throttled HUD updates.
     */
    fun onGlFrame() {
        if (settings.value.headTrackingEnabled) {
            engine.headYawOffsetRad = headTracker.yawOffsetRad
            engine.headPitchOffsetRad = headTracker.pitchOffsetRad
            engine.headRollRad = headTracker.rollRad
            _headPose.value = HeadPose(
                yawRad = headTracker.yawOffsetRad,
                pitchRad = headTracker.pitchOffsetRad,
                rollRad = headTracker.rollRad
            )
        } else {
            engine.headYawOffsetRad = 0f
            engine.headPitchOffsetRad = 0f
            engine.headRollRad = 0f
            _headPose.value = HeadPose()
        }

        val currentPhase = engine.phase
        audioEngine.sceneMode = sceneModeFor(currentPhase)

        if (currentPhase == GamePhase.PLAYING) {
            audioEngine.sewerAmbience = engine.level.map == GameMap.SEWER
            audioEngine.cemeteryAmbience = engine.level.map == GameMap.CEMETERY
            val bookTension = (engine.booksCollected / 6f).coerceIn(0f, 1f)
            audioEngine.tensionLevel = bookTension
            audioEngine.stareLevel = engine.stareIntensity

            // Spatialize Meme-drina audio & drive dynamic chase build-up
            if (engine.slendrinaActive) {
                val dx = engine.slendrinaX - engine.playerX
                val dz = engine.slendrinaZ - engine.playerZ
                val dist = hypot(dx, dz).coerceAtLeast(0.5f)
                val yaw = engine.totalYawRad
                val rightX = -sin(yaw)
                val rightZ = cos(yaw)
                val pan = ((dx * rightX + dz * rightZ) / dist).coerceIn(-1f, 1f)
                audioEngine.slendrinaPan = pan
                audioEngine.slendrinaDistance = dist

                val proximityChase = ((11.5f - dist) / 8.5f).coerceIn(0.18f, 1f)
                val sanityStress = ((100f - engine.sanity) / 100f).coerceIn(0f, 1f)
                audioEngine.chaseLevel = (
                    0.22f +
                        proximityChase * 0.42f +
                        engine.stareIntensity * 0.36f +
                        sanityStress * 0.20f
                    ).coerceIn(0f, 1f)
            } else {
                audioEngine.slendrinaPan = 0f
                audioEngine.slendrinaDistance = 10f
                audioEngine.chaseLevel = (bookTension * 0.22f).coerceIn(0f, 0.25f)
            }

            if (engine.booksCollected > lastBooksCollected) {
                lastBooksCollected = engine.booksCollected
                gamepadHandler.rumble(65L)
            }
        } else {
            audioEngine.sewerAmbience = false
            audioEngine.cemeteryAmbience = false
            audioEngine.tensionLevel = 0f
            audioEngine.chaseLevel = 0f
            audioEngine.stareLevel = if (currentPhase == GamePhase.JUMPSCARE) 1f else 0f
            audioEngine.slendrinaPan = 0f
        }

        if (currentPhase == GamePhase.JUMPSCARE && lastPhase != GamePhase.JUMPSCARE) {
            pulseVibration(320L)
            gamepadHandler.rumble(320L)
        }
        if (currentPhase == GamePhase.VICTORY && !recordedVictoryForRun) {
            recordedVictoryForRun = true
            gamepadHandler.rumble(140L)
            val clearTime = engine.elapsedTime.toInt().coerceAtLeast(1)
            val map = engine.level.map
            viewModelScope.launch { repository.recordEscape(map, clearTime) }
        }
        lastPhase = currentPhase

        val nowMs = System.currentTimeMillis()
        if (nowMs - lastHudSyncMs >= 65L) {
            lastHudSyncMs = nowMs
            _hud.value = engine.snapshot()
        }
    }

    private fun pulseVibration(durationMs: Long) {
        try {
            val v = vibrator ?: return
            if (!v.hasVibrator()) return
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                v.vibrate(VibrationEffect.createOneShot(durationMs, VibrationEffect.DEFAULT_AMPLITUDE))
            } else {
                @Suppress("DEPRECATION")
                v.vibrate(durationMs)
            }
        } catch (_: Throwable) {
        }
    }

    override fun onCleared() {
        super.onCleared()
        onStopSession()
    }
}
