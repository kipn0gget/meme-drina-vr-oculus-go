package com.example.audio

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import com.example.game.GameAudioEvents
import kotlin.concurrent.thread
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.sin
import kotlin.random.Random

/**
 * Binaural Stereo Horror Audio Engine tuned for the Oculus Go spatial ear-pipe speakers.
 * Synthesizes:
 *  - Scary haunted-piano melody in the Start Menu with gothic reverb/echo
 *  - Suspenseful adaptive gameplay horror score that escalates as Meme-drina chases the player
 *  - Sinister cackling evil laugh with stereo ping-pong echo on Game Over
 *  - Spatialized footsteps, chimes, doors, rats, bats, and Meme-drina cues
 */
class HorrorAudioEngine : GameAudioEvents {

    enum class AudioSceneMode {
        MENU,
        GAMEPLAY,
        SILENT_BED
    }

    private val sampleRate = 22050

    @Volatile var enabled: Boolean = true
    @Volatile var playing: Boolean = false
    @Volatile var sceneMode: AudioSceneMode = AudioSceneMode.MENU
    @Volatile var tensionLevel: Float = 0f // 0..1 (scales with collected books)
    @Volatile var chaseLevel: Float = 0f   // 0..1 (scales when Meme-drina stalks/chases)
    @Volatile var stareLevel: Float = 0f   // 0..1
    @Volatile var slendrinaPan: Float = 0f // -1 (left ear) .. +1 (right ear)
    @Volatile var slendrinaDistance: Float = 8f
    @Volatile var sewerAmbience: Boolean = false
    @Volatile var cemeteryAmbience: Boolean = false

    private var audioThread: Thread? = null
    private var audioTrack: AudioTrack? = null

    private val sfxLock = Any()
    private var footstepEnv = 0f
    private var chimeEnv = 0f
    private var chimeFreq = 523.25f
    private var keyEnv = 0f
    private var doorEnv = 0f
    private var lockEnv = 0f
    private var whisperEnv = 0f
    private var jumpscareEnv = 0f
    private var victoryEnv = 0f
    private var laughActive = false
    private var laughTimerSec = 0.0
    private var laughPanDrift = 0f
    private var ratSqueakEnv = 0f
    private var ratSqueakFreq = 3400f
    private var ratSqueakPan = 0f
    private var batChirpEnv = 0f
    private var batChirpFreq = 5200f
    private var batChirpPan = 0f

    // Pre-allocated synthesis state & stereo ping-pong echo delay buffers (zero per-frame allocations)
    private val delaySize = sampleRate // 1.0 second ring buffer
    private val delayBufL = FloatArray(delaySize)
    private val delayBufR = FloatArray(delaySize)
    private var delayWriteIdx = 0

    private val synthRng = Random(42)
    private var totalTimeSec = 0.0
    private var heartbeatTimer = 0.0
    private var heartbeatPulse = 0.0
    private var dripTimer = 0.8
    private var dripEnv = 0.0
    private var dripFreq = 920.0
    private var dripPan = 0.0

    // Musical sequencer state
    private var smoothChase = 0.0
    private var smoothMenuGain = 1.0
    private var smoothGameplayGain = 0.0
    private var menuPianoClock = 0.0
    private var menuStepIdx = 0
    private var pianoVoiceFreq = 293.66
    private var pianoVoiceEnv = 0.0
    private var pianoBassFreq = 73.42
    private var pianoBassEnv = 0.0
    private var pianoPan = 0.0

    private var chaseClock = 0.0
    private var chaseStepIdx = 0
    private var chaseNoteFreq = 73.42
    private var chaseNoteEnv = 0.0
    private var chaseHighFreq = 587.33
    private var chaseHighEnv = 0.0
    private var bassLpState = 0.0

    fun start() {
        if (audioThread != null) return
        playing = true
        audioThread = thread(start = true, isDaemon = true, name = "MemedrinaSpatialAudio") {
            try {
                val minBuf = AudioTrack.getMinBufferSize(
                    sampleRate,
                    AudioFormat.CHANNEL_OUT_STEREO,
                    AudioFormat.ENCODING_PCM_16BIT
                ).coerceAtLeast(4096)

                val track = AudioTrack.Builder()
                    .setAudioAttributes(
                        AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_GAME)
                            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                            .build()
                    )
                    .setAudioFormat(
                        AudioFormat.Builder()
                            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                            .setSampleRate(sampleRate)
                            .setChannelMask(AudioFormat.CHANNEL_OUT_STEREO)
                            .build()
                    )
                    .setBufferSizeInBytes(minBuf)
                    .setTransferMode(AudioTrack.MODE_STREAM)
                    .build()

                audioTrack = track
                track.play()

                val frames = 512
                val chunk = ShortArray(frames * 2)
                while (playing) {
                    renderChunk(chunk, frames)
                    track.write(chunk, 0, chunk.size)
                }
                track.stop()
                track.release()
            } catch (_: Throwable) {
                // Safe no-op on environments without audio hardware (e.g., headless tests)
            } finally {
                audioTrack = null
            }
        }
    }

    internal fun renderChunk(chunk: ShortArray, frames: Int) {
        val dt = 1.0 / sampleRate
        val isEnabled = enabled
        val mode = sceneMode
        val tension = tensionLevel.coerceIn(0f, 1f)
        val targetChase = chaseLevel.coerceIn(0f, 1f)
        val stare = stareLevel.coerceIn(0f, 1f)
        val pan = slendrinaPan.coerceIn(-1f, 1f)
        val distAtten = (1.0f / (1.0f + slendrinaDistance * 0.11f)).coerceIn(0.28f, 1.0f)

        // Constant-power stereo panning for Oculus Go built-in spatial speakers
        val panAngle = (pan * 0.5f + 0.5f) * (PI * 0.5)
        val gainL = cos(panAngle)
        val gainR = sin(panAngle)

        val delayTapSamplesL = (sampleRate * 0.275).toInt() // ~275 ms left echo
        val delayTapSamplesR = (sampleRate * 0.410).toInt() // ~410 ms right echo

        val targetMenuGain = if (mode == AudioSceneMode.MENU) 1.0 else 0.0
        val targetGameplayGain = if (mode == AudioSceneMode.GAMEPLAY) 1.0 else 0.0

        for (f in 0 until frames) {
            if (!isEnabled) {
                chunk[f * 2] = 0
                chunk[f * 2 + 1] = 0
                continue
            }

            totalTimeSec += dt
            val t = totalTimeSec
            smoothChase += (targetChase - smoothChase) * 0.00045
            smoothMenuGain += (targetMenuGain - smoothMenuGain) * 0.0012
            smoothGameplayGain += (targetGameplayGain - smoothGameplayGain) * 0.0012

            val white = (synthRng.nextFloat() * 2f - 1f).toDouble()

            // =========================================================
            // 1. MENU SCARY HORROR PIANO MELODY (D harmonic minor gothic)
            // =========================================================
            var menuPianoL = 0.0
            var menuPianoR = 0.0
            var menuEchoSendL = 0.0
            var menuEchoSendR = 0.0
            if (smoothMenuGain > 0.002) {
                val menuStepPeriod = 0.395 // ~76 BPM eighth-note eerie waltz/ballad pace
                menuPianoClock += dt
                if (menuPianoClock >= menuStepPeriod) {
                    menuPianoClock -= menuStepPeriod
                    val step = menuStepIdx % MENU_PIANO_NOTES_HZ.size
                    pianoVoiceFreq = MENU_PIANO_NOTES_HZ[step]
                    pianoVoiceEnv = if (step % 4 == 0) 0.98 else 0.78
                    pianoPan = -0.35 + (step % 5) * 0.175
                    if (step % 8 == 0) {
                        pianoBassFreq = MENU_BASS_NOTES_HZ[(step / 8) % MENU_BASS_NOTES_HZ.size]
                        pianoBassEnv = 0.92
                    }
                    menuStepIdx = (menuStepIdx + 1) % 32
                }

                // Slightly out-of-tune haunted upright piano harmonics + soft felt hammer transient
                val trebbleTone =
                    sin(2.0 * PI * pianoVoiceFreq * t) * 0.56 +
                    sin(2.0 * PI * pianoVoiceFreq * 1.0032 * t) * 0.24 +
                    sin(2.0 * PI * pianoVoiceFreq * 2.004 * t) * 0.16 * pianoVoiceEnv +
                    sin(2.0 * PI * pianoVoiceFreq * 3.012 * t) * 0.07 * pianoVoiceEnv * pianoVoiceEnv
                val bassTone =
                    sin(2.0 * PI * pianoBassFreq * t) * 0.65 +
                    sin(2.0 * PI * pianoBassFreq * 2.002 * t) * 0.24 +
                    sin(2.0 * PI * pianoBassFreq * 0.5 * t) * 0.18
                val atticBed = sin(2.0 * PI * 44.0 * t) * 0.045 +
                    sin(2.0 * PI * (44.0 * 1.414) * t) * 0.018 * (0.6 + 0.4 * sin(t * 0.45))

                val pianoNote = trebbleTone * pianoVoiceEnv * 0.24 + bassTone * pianoBassEnv * 0.20
                val pAng = (pianoPan.coerceIn(-1.0, 1.0) * 0.5 + 0.5) * (PI * 0.5)
                val pL = cos(pAng)
                val pR = sin(pAng)

                menuPianoL = (pianoNote * pL + atticBed) * smoothMenuGain
                menuPianoR = (pianoNote * pR + atticBed) * smoothMenuGain
                menuEchoSendL = pianoNote * pL * smoothMenuGain * 0.48
                menuEchoSendR = pianoNote * pR * smoothMenuGain * 0.48

                pianoVoiceEnv *= 0.99974
                pianoBassEnv *= 0.99985
            } else {
                pianoVoiceEnv *= 0.998
                pianoBassEnv *= 0.998
            }

            // =========================================================
            // 2. GAMEPLAY SUSPENSEFUL & CHASE-BUILDING HORROR MUSIC
            // =========================================================
            var gameMusicL = 0.0
            var gameMusicR = 0.0
            var gameEchoSendL = 0.0
            var gameEchoSendR = 0.0
            if (smoothGameplayGain > 0.002) {
                val chase = smoothChase.coerceIn(0.0, 1.0)
                // Accelerating tempo: 68 BPM exploration -> 150 BPM frantic chase
                val chaseBpm = 68.0 + chase * 82.0 + tension * 14.0
                val chaseStepPeriod = 30.0 / chaseBpm // eighth-note pulse
                chaseClock += dt
                if (chaseClock >= chaseStepPeriod) {
                    chaseClock -= chaseStepPeriod
                    val idx = chaseStepIdx % CHASE_BASS_PATTERN_HZ.size
                    chaseNoteFreq = CHASE_BASS_PATTERN_HZ[idx]
                    chaseNoteEnv = 0.38 + chase * 0.62
                    if (chase > 0.22 || idx % 4 == 0) {
                        chaseHighFreq = CHASE_STRINGS_PATTERN_HZ[idx]
                        chaseHighEnv = 0.25 + chase * 0.75
                    }
                    chaseStepIdx = (chaseStepIdx + 1) % 32
                }

                // Deep sub-bass drone + creeping tritone dissonance
                val droneL = sin(2.0 * PI * 46.25 * t) * (0.12 + 0.07 * chase) +
                    sin(2.0 * PI * (46.25 * 1.414) * t) * (0.035 + 0.055 * tension + 0.075 * chase) +
                    sin(2.0 * PI * 110.0 * t) * (0.024 * sin(t * 0.7))
                val droneR = sin(2.0 * PI * 46.55 * t) * (0.12 + 0.07 * chase) +
                    sin(2.0 * PI * (46.25 * 1.414 + 0.45) * t) * (0.035 + 0.055 * tension + 0.075 * chase) +
                    sin(2.0 * PI * 110.5 * t) * (0.024 * cos(t * 0.7))

                // Menacing staccato horror string/cello ostinato filtered smoothly
                val rawBass = sin(2.0 * PI * chaseNoteFreq * t) * 0.65 +
                    sin(2.0 * PI * chaseNoteFreq * 2.0 * t) * 0.35 +
                    sin(2.0 * PI * chaseNoteFreq * 3.0 * t) * (0.12 + 0.22 * chase)
                val lpCutoff = 0.06 + chase * 0.18
                bassLpState += (rawBass - bassLpState) * lpCutoff
                val chaseBass = bassLpState * chaseNoteEnv * (0.10 + 0.26 * chase)

                // Agitated high horror violin cluster & eerie chime stabs
                val tremolo = 0.62 + 0.38 * sin(t * (16.0 + chase * 38.0))
                val highSuspense = (
                    sin(2.0 * PI * chaseHighFreq * t) * 0.55 +
                    sin(2.0 * PI * (chaseHighFreq * 1.059) * t) * (0.18 + 0.40 * chase) + // minor 2nd clash
                    sin(2.0 * PI * (chaseHighFreq * 1.414) * t) * 0.25 * chase
                    ) * chaseHighEnv * tremolo * (0.06 + 0.14 * chase)

                // Rising pursuit siren/whoosh pad when actively chased
                val chaseSwell = (
                    sin(2.0 * PI * (185.0 + 35.0 * sin(t * 2.8)) * t) +
                    sin(2.0 * PI * 277.18 * t) * 0.55
                    ) * (chase * chase) * 0.065

                // Heartbeat pulse scaling cleanly with tension, chase, and stare
                val bpm = 58.0 + tension * 38.0 + chase * 56.0 + stare * 55.0
                val beatPeriod = 60.0 / bpm
                heartbeatTimer += dt
                if (heartbeatTimer >= beatPeriod) {
                    heartbeatTimer -= beatPeriod
                    if (tension > 0.12f || stare > 0.05f || chase > 0.20) {
                        heartbeatPulse = 0.55 + 0.45 * maxOf(chase, stare.toDouble())
                    }
                }
                val beat = sin(2.0 * PI * 54.0 * t) * heartbeatPulse * (0.24 + 0.18 * chase)
                heartbeatPulse *= 0.9992

                val staticNoise = white * stare * 0.26

                gameMusicL = (droneL + chaseBass + highSuspense * 0.85 + chaseSwell + beat + staticNoise) * smoothGameplayGain
                gameMusicR = (droneR + chaseBass + highSuspense * 1.15 - chaseSwell * 0.6 + beat + staticNoise) * smoothGameplayGain
                gameEchoSendL = (highSuspense * 0.28) * smoothGameplayGain
                gameEchoSendR = (highSuspense * 0.28) * smoothGameplayGain

                chaseNoteEnv *= if (chase > 0.45) 0.99925 else 0.99955
                chaseHighEnv *= 0.99962
            } else {
                chaseNoteEnv *= 0.998
                chaseHighEnv *= 0.998
                heartbeatPulse *= 0.998
            }

            // =========================================================
            // 3. MAP AMBIENCE (SEWER DRIPS + CEMETERY WIND)
            // =========================================================
            var dripL = 0.0
            var dripR = 0.0
            if (sewerAmbience && mode == AudioSceneMode.GAMEPLAY) {
                dripTimer -= dt
                if (dripTimer <= 0.0) {
                    dripTimer = 0.75 + synthRng.nextDouble() * 1.9
                    dripEnv = 0.85
                    dripFreq = 760.0 + synthRng.nextDouble() * 520.0
                    dripPan = synthRng.nextDouble() * 1.6 - 0.8
                }
                if (dripEnv > 0.004) {
                    val pitchSlide = dripFreq + (1.0 - dripEnv) * 340.0
                    val dripSample = sin(2.0 * PI * pitchSlide * t) * dripEnv * 0.085
                    dripL = dripSample * (0.5 - dripPan * 0.4)
                    dripR = dripSample * (0.5 + dripPan * 0.4)
                    dripEnv *= 0.9965
                }
            } else {
                dripEnv = 0.0
            }

            var windSample = 0.0
            if (cemeteryAmbience && mode == AudioSceneMode.GAMEPLAY) {
                val gust = 0.5 + 0.5 * sin(t * 0.42) * cos(t * 0.19)
                windSample = white * 0.032 * gust + sin(2.0 * PI * 145.0 * t + sin(t * 2.1) * 1.4) * 0.015 * gust
            }

            // =========================================================
            // 4. SFX + SPATIAL CUES + EVIL GAME OVER LAUGH WITH ECHO
            // =========================================================
            var centerSfx = 0.0
            var slendrinaSfx = 0.0
            var ratSfx = 0.0
            var rPan = 0f
            var batSfx = 0.0
            var bPan = 0f
            var laughL = 0.0
            var laughR = 0.0
            var laughEchoSendL = 0.0
            var laughEchoSendR = 0.0

            synchronized(sfxLock) {
                if (footstepEnv > 0.005f) {
                    centerSfx += (white * 0.4f + sin(2.0 * PI * 95.0 * t) * 0.6) * footstepEnv * 0.25
                    footstepEnv *= 0.9965f
                }
                if (chimeEnv > 0.005f) {
                    centerSfx += (sin(2.0 * PI * chimeFreq * t) + 0.5 * sin(2.0 * PI * chimeFreq * 1.5 * t)) * chimeEnv * 0.30
                    chimeEnv *= 0.9994f
                }
                if (keyEnv > 0.005f) {
                    centerSfx += (sin(2.0 * PI * 2100.0 * t) + sin(2.0 * PI * 2780.0 * t)) * keyEnv * 0.20
                    keyEnv *= 0.9985f
                }
                if (doorEnv > 0.005f) {
                    val creakFreq = 160.0 + 90.0 * sin(t * 14.0)
                    centerSfx += sin(2.0 * PI * creakFreq * t) * doorEnv * 0.22
                    doorEnv *= 0.9988f
                }
                if (lockEnv > 0.005f) {
                    centerSfx += white * lockEnv * 0.26 * sin(2.0 * PI * 320.0 * t)
                    lockEnv *= 0.9975f
                }
                if (whisperEnv > 0.005f) {
                    val snarl = sin(2.0 * PI * 72.0 * t) * (0.45 + 0.55 * sin(t * 28.0))
                    slendrinaSfx += (white * 0.48 + snarl * 0.36 + sin(2.0 * PI * 640.0 * t) * 0.18) *
                        whisperEnv * 0.36 * distAtten
                    whisperEnv *= 0.9991f
                }
                if (ratSqueakEnv > 0.005f) {
                    val modFreq = ratSqueakFreq + 650.0 * sin(t * 48.0)
                    val chirp = sin(2.0 * PI * modFreq * t) + 0.4 * sin(2.0 * PI * (modFreq * 1.5) * t)
                    ratSfx += (chirp * 0.72 + white * 0.18) * ratSqueakEnv * 0.22
                    rPan = ratSqueakPan
                    ratSqueakEnv *= 0.9978f
                }
                if (batChirpEnv > 0.005f) {
                    val chirpGate = if ((t * 16.0) % 1.0 < 0.45) 1.0 else 0.22
                    val sweepFreq = batChirpFreq - (1.0 - batChirpEnv) * 1450.0 + 420.0 * sin(t * 72.0)
                    val wingWhoosh = white * (0.5 + 0.5 * sin(t * 58.0)) * 0.45
                    batSfx += (sin(2.0 * PI * sweepFreq * t) * chirpGate * 0.65 + wingWhoosh) * batChirpEnv * 0.19
                    bPan = batChirpPan
                    batChirpEnv *= 0.9980f
                }
                if (jumpscareEnv > 0.005f) {
                    val snarl = sin(2.0 * PI * 86.0 * t) * 0.45
                    val screech = sin(2.0 * PI * (420.0 + 280.0 * sin(t * 45.0)) * t) +
                        sin(2.0 * PI * 890.0 * t) + snarl + white * 0.7
                    centerSfx += screech * jumpscareEnv * 0.45
                    jumpscareEnv *= 0.99955f
                }
                if (victoryEnv > 0.005f) {
                    val chord = sin(2.0 * PI * 392.0 * t) +
                        sin(2.0 * PI * 493.88 * t) +
                        sin(2.0 * PI * 587.33 * t)
                    centerSfx += chord * victoryEnv * 0.16
                    victoryEnv *= 0.9996f
                }
                if (laughActive) {
                    val lt = laughTimerSec
                    laughTimerSec += dt
                    // Six descending wicked cackle syllables ("MWA-ha-ha-ha-haa-haa!")
                    val syllableSample = synthesizeEvilLaughSyllable(lt, t, white)
                    val lPan = (laughPanDrift * sin(lt * 2.4)).coerceIn(-0.7, 0.7)
                    val lAng = (lPan * 0.5 + 0.5) * (PI * 0.5)
                    val lgL = cos(lAng)
                    val lgR = sin(lAng)
                    laughL = syllableSample * lgL
                    laughR = syllableSample * lgR
                    // Feed strongly into cross-coupled stereo echo so each laugh rings around both ears
                    laughEchoSendL = syllableSample * lgL * 0.78
                    laughEchoSendR = syllableSample * lgR * 0.78
                    if (laughTimerSec >= LAUGH_DURATION_SEC) {
                        laughActive = false
                    }
                }
            }

            // =========================================================
            // 5. STEREO PING-PONG ECHO RING BUFFER (Menu Piano + Game Over Laugh)
            // =========================================================
            val readIdxL = (delayWriteIdx - delayTapSamplesL + delaySize) % delaySize
            val readIdxR = (delayWriteIdx - delayTapSamplesR + delaySize) % delaySize
            val echoTapL = delayBufL[readIdxL].toDouble()
            val echoTapR = delayBufR[readIdxR].toDouble()

            val sendL = menuEchoSendL + gameEchoSendL + laughEchoSendL
            val sendR = menuEchoSendR + gameEchoSendR + laughEchoSendR
            // Cross-feed L<->R creates lush ping-pong cathedral echoes
            delayBufL[delayWriteIdx] = (sendL + echoTapR * 0.52).coerceIn(-1.2, 1.2).toFloat()
            delayBufR[delayWriteIdx] = (sendR + echoTapL * 0.50).coerceIn(-1.2, 1.2).toFloat()
            delayWriteIdx = (delayWriteIdx + 1) % delaySize

            val ratAngle = (rPan * 0.5f + 0.5f) * (PI * 0.5)
            val ratGainL = cos(ratAngle)
            val ratGainR = sin(ratAngle)
            val batAngle = (bPan * 0.5f + 0.5f) * (PI * 0.5)
            val batGainL = cos(batAngle)
            val batGainR = sin(batAngle)

            val left = (
                menuPianoL + gameMusicL + dripL + windSample + centerSfx + laughL +
                    echoTapL * 0.62 +
                    slendrinaSfx * gainL * 1.35 + ratSfx * ratGainL * 1.25 + batSfx * batGainL * 1.25
                ).coerceIn(-0.96, 0.96)
            val right = (
                menuPianoR + gameMusicR + dripR + windSample + centerSfx + laughR +
                    echoTapR * 0.62 +
                    slendrinaSfx * gainR * 1.35 + ratSfx * ratGainR * 1.25 + batSfx * batGainR * 1.25
                ).coerceIn(-0.96, 0.96)

            chunk[f * 2] = (left * 32767.0).toInt().toShort()
            chunk[f * 2 + 1] = (right * 32767.0).toInt().toShort()
        }
    }

    private fun synthesizeEvilLaughSyllable(lt: Double, t: Double, whiteNoise: Double): Double {
        for (i in LAUGH_BURST_STARTS.indices) {
            val start = LAUGH_BURST_STARTS[i]
            val dur = LAUGH_BURST_DURS[i]
            if (lt >= start && lt < start + dur) {
                val u = ((lt - start) / dur).coerceIn(0.0, 1.0)
                // Sharp snicker attack + throaty decay
                val env = sin(PI * u) * exp(-u * 1.45) * LAUGH_BURST_AMPS[i]
                // Pitch swoops down per syllable with wicked cackle vibrato
                val basePitch = LAUGH_BURST_PITCHES_HZ[i] * (1.08 - 0.24 * u) +
                    sin(2.0 * PI * 22.0 * lt) * 14.0
                val glottal =
                    sin(2.0 * PI * basePitch * t) * 0.44 +
                    sin(2.0 * PI * (basePitch * 0.5) * t) * 0.30 + // Demon sub-octave growl
                    sin(2.0 * PI * (basePitch * 2.02) * t) * 0.26 + // Nasal cackle formant
                    sin(2.0 * PI * (basePitch * 3.15) * t) * 0.16 +
                    sin(2.0 * PI * (basePitch * 4.4) * t) * 0.08
                // Breath aspiration & raspy throat crackle
                val breathRasp = whiteNoise * (0.18 + 0.12 * sin(2.0 * PI * 32.0 * lt))
                return (glottal + breathRasp) * env * 0.46
            }
        }
        return 0.0
    }

    fun stop() {
        playing = false
        audioThread?.interrupt()
        audioThread = null
    }

    override fun onFootstep() {
        synchronized(sfxLock) { footstepEnv = 1.0f }
    }

    override fun onBookCollected(collected: Int, total: Int) {
        synchronized(sfxLock) {
            chimeFreq = 440f + collected * 55f
            chimeEnv = 1.0f
        }
    }

    override fun onKeyCollected() {
        synchronized(sfxLock) { keyEnv = 1.0f }
    }

    override fun onDoorOpened() {
        synchronized(sfxLock) { doorEnv = 1.0f }
    }

    override fun onDoorLocked() {
        synchronized(sfxLock) { lockEnv = 1.0f }
    }

    override fun onSlendrinaAppear(closeRange: Boolean) {
        synchronized(sfxLock) { whisperEnv = if (closeRange) 1.0f else 0.62f }
    }

    override fun onJumpscare() {
        synchronized(sfxLock) { jumpscareEnv = 1.0f }
    }

    override fun onGameOver() {
        synchronized(sfxLock) {
            laughActive = true
            laughTimerSec = 0.0
            laughPanDrift = if (synthRng.nextBoolean()) 0.62f else -0.62f
        }
    }

    override fun onVictory() {
        synchronized(sfxLock) { victoryEnv = 1.0f }
    }

    override fun onRatSqueak(pan: Float, distance: Float) {
        val atten = (1.0f / (1.0f + distance * 0.22f)).coerceIn(0.18f, 1.0f)
        synchronized(sfxLock) {
            ratSqueakPan = pan.coerceIn(-1f, 1f)
            ratSqueakFreq = 3100f + ((distance * 317f) % 1200f)
            ratSqueakEnv = atten
        }
    }

    override fun onBatChirp(pan: Float, distance: Float) {
        val atten = (1.0f / (1.0f + distance * 0.19f)).coerceIn(0.18f, 1.0f)
        synchronized(sfxLock) {
            batChirpPan = pan.coerceIn(-1f, 1f)
            batChirpFreq = 4600f + ((distance * 431f) % 1400f)
            batChirpEnv = atten
        }
    }

    private companion object {
        // Haunted D harmonic minor gothic piano arpeggio (D4, F4, A4, Bb4, A4, G#4, F4, E4...)
        val MENU_PIANO_NOTES_HZ = doubleArrayOf(
            293.66, 349.23, 440.00, 466.16,
            440.00, 415.30, 349.23, 329.63,
            293.66, 349.23, 554.37, 440.00,
            466.16, 415.30, 329.63, 277.18
        )
        val MENU_BASS_NOTES_HZ = doubleArrayOf(73.42, 69.30, 65.41, 55.00)

        // Adaptive chase ostinato in D Phrygian/Harmonic minor
        val CHASE_BASS_PATTERN_HZ = doubleArrayOf(
            73.42, 73.42, 77.78, 73.42,
            87.31, 77.78, 73.42, 69.30
        )
        val CHASE_STRINGS_PATTERN_HZ = doubleArrayOf(
            587.33, 622.25, 587.33, 554.37,
            698.46, 622.25, 554.37, 466.16
        )

        // Sinister descending cackle bursts ("MWA-ha-ha-ha-haa-haaa!")
        val LAUGH_BURST_STARTS = doubleArrayOf(0.02, 0.36, 0.68, 0.99, 1.32, 1.68)
        val LAUGH_BURST_DURS = doubleArrayOf(0.28, 0.26, 0.25, 0.26, 0.29, 0.46)
        val LAUGH_BURST_PITCHES_HZ = doubleArrayOf(310.0, 278.0, 248.0, 218.0, 188.0, 156.0)
        val LAUGH_BURST_AMPS = doubleArrayOf(1.00, 0.92, 0.88, 0.84, 0.80, 0.74)
        const val LAUGH_DURATION_SEC = 2.25
    }
}
