package com.myra.assistant.security

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import androidx.core.content.ContextCompat
import org.json.JSONArray
import org.json.JSONObject
import org.vosk.Model
import org.vosk.Recognizer
import org.vosk.SpeakerModel
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.util.zip.ZipInputStream
import kotlin.math.sqrt

/**
 * Offline speaker-vector matching. Raw audio remains in RAM and is never persisted.
 * This is speaker matching, not liveness or presentation-attack detection.
 */
class VoiceGuardianEngine(private val context: Context) : AutoCloseable {
    data class EnrollmentResult(val profileJson: String, val threshold: Float)
    data class VerificationResult(val accepted: Boolean, val similarity: Float?, val reason: String)
    private val modelLock = Any()
    @Volatile private var speechModel: Model? = null
    @Volatile private var speakerModel: SpeakerModel? = null
    @Volatile private var closed = false

    fun recordSample(durationMs: Int = SAMPLE_DURATION_MS): ByteArray {
        check(!closed) { "Voice Guardian is closed." }
        check(ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
            "Microphone permission is required."
        }
        val minBuffer = AudioRecord.getMinBufferSize(SAMPLE_RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
        check(minBuffer > 0) { "Android could not allocate the microphone buffer." }
        val recorder = AudioRecord(
            MediaRecorder.AudioSource.VOICE_RECOGNITION, SAMPLE_RATE, AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT, maxOf(minBuffer * 2, SAMPLE_RATE * 2),
        )
        check(recorder.state == AudioRecord.STATE_INITIALIZED) {
            recorder.release()
            "Android microphone could not be initialized."
        }
        val output = java.io.ByteArrayOutputStream(durationMs * 32)
        val buffer = ByteArray(3_200)
        try {
            recorder.startRecording()
            val endAt = android.os.SystemClock.elapsedRealtime() + durationMs
            while (android.os.SystemClock.elapsedRealtime() < endAt) {
                val count = recorder.read(buffer, 0, buffer.size)
                if (count == AudioRecord.ERROR_DEAD_OBJECT || count == AudioRecord.ERROR_INVALID_OPERATION) {
                    error("Microphone capture was interrupted.")
                }
                if (count > 0) output.write(buffer, 0, count)
            }
        } finally {
            runCatching { if (recorder.recordingState == AudioRecord.RECORDSTATE_RECORDING) recorder.stop() }
            runCatching { recorder.release() }
        }
        val audio = output.toByteArray()
        require(audio.size >= SAMPLE_RATE * 2 * 3) { "Voice sample is too short. Please try again." }
        require(normalizedRms(audio) >= MIN_RMS) { "Voice sample is too quiet. Speak clearly and try again." }
        return audio
    }

    fun prepareModels() {
        check(!closed) { "Voice Guardian is closed." }
        synchronized(modelLock) {
            if (speechModel != null && speakerModel != null) return
            val root = File(context.filesDir, MODEL_ROOT).apply { mkdirs() }
            val speechDir = File(root, HINDI_MODEL_NAME)
            val speakerDir = File(root, SPEAKER_MODEL_NAME)
            installModel(
                HINDI_MODEL_URL, HINDI_MODEL_SHA256, "$HINDI_MODEL_NAME.zip", HINDI_MODEL_NAME,
                speechDir, 60L * 1024 * 1024, 120L * 1024 * 1024,
                listOf("am/final.mdl", "conf/mfcc.conf"),
            )
            installModel(
                SPEAKER_MODEL_URL, null, "$SPEAKER_MODEL_NAME.zip", SPEAKER_MODEL_NAME,
                speakerDir, 25L * 1024 * 1024, 60L * 1024 * 1024,
                listOf("mfcc.conf", "final.ext.raw", "mean.vec", "transform.mat"),
            )
            val loadedSpeech = Model(speechDir.absolutePath)
            try {
                val loadedSpeaker = SpeakerModel(speakerDir.absolutePath)
                speechModel = loadedSpeech
                speakerModel = loadedSpeaker
            } catch (error: Exception) {
                loadedSpeech.close()
                throw error
            }
        }
    }

    fun enroll(samples: List<ByteArray>): EnrollmentResult {
        require(samples.size == 3) { "Exactly three voice samples are required." }
        prepareModels()
        val vectors = samples.map { embeddingForAudio(it) }
        val center = VoiceEmbeddingMath.centroid(vectors)
            ?: error("Voice samples did not produce a stable speaker profile. Record all three again.")
        val minimum = VoiceEmbeddingMath.minimumCentroidSimilarity(vectors, center)
            ?: error("Could not validate the voice samples.")
        require(minimum >= MIN_ENROLLMENT_SIMILARITY) {
            "The three samples sound inconsistent. Please enroll again in a quiet place."
        }
        val threshold = (minimum - THRESHOLD_MARGIN).coerceIn(MIN_VERIFICATION_THRESHOLD, MAX_VERIFICATION_THRESHOLD)
        val profile = JSONObject().apply {
            put("version", PROFILE_VERSION)
            put("createdAt", System.currentTimeMillis())
            put("threshold", threshold.toDouble())
            put("embedding", JSONArray().apply { center.forEach { put(it.toDouble()) } })
        }
        return EnrollmentResult(profile.toString(), threshold)
    }

    fun verify(audio: ByteArray, profileJson: String): VerificationResult {
        return try {
            val profile = parseProfile(profileJson)
                ?: return VerificationResult(false, null, "Voice profile is missing or invalid.")
            if (audio.size < MIN_VERIFY_AUDIO_BYTES || audio.size > MAX_VERIFY_AUDIO_BYTES) {
                return VerificationResult(false, null, "Not enough recent microphone audio to verify the speaker.")
            }
            prepareModels()
            val candidate = embeddingForAudio(audio)
            val score = VoiceEmbeddingMath.cosine(candidate, profile.first)
                ?: return VerificationResult(false, null, "Speaker vector could not be compared.")
            val accepted = score >= profile.second
            VerificationResult(accepted, score, if (accepted) "Voice matched." else "Voice did not match the enrolled profile.")
        } catch (error: Exception) {
            VerificationResult(false, null, error.message?.take(200) ?: "Voice verification failed.")
        }
    }

    private fun parseProfile(json: String): Pair<FloatArray, Float>? = runCatching {
        val root = JSONObject(json)
        require(root.optInt("version", -1) == PROFILE_VERSION)
        val threshold = root.optDouble("threshold", Double.NaN).toFloat()
        require(threshold.isFinite() && threshold in MIN_VERIFICATION_THRESHOLD..MAX_VERIFICATION_THRESHOLD)
        val array = root.optJSONArray("embedding") ?: error("Missing embedding")
        require(array.length() in 16..1024)
        val vector = FloatArray(array.length()) { array.getDouble(it).toFloat() }
        (VoiceEmbeddingMath.normalize(vector) ?: error("Invalid embedding")) to threshold
    }.getOrNull()

    private fun embeddingForAudio(audio: ByteArray): FloatArray {
        require(audio.size >= MIN_VERIFY_AUDIO_BYTES && audio.size % 2 == 0) { "Voice audio is incomplete." }
        // Only score the latest contiguous speech segment, never an older speaker
        // retained in the rolling audio buffer.
        val latestSpeech = VoiceAudioSegmenter.latestSpeechSegment(audio)
            ?: error("No clear recent speech segment was available for speaker verification.")
        val acoustic = speechModel ?: error("Hindi voice model is not loaded.")
        val speaker = speakerModel ?: error("Speaker recognition model is not loaded.")
        val recognizer = Recognizer(acoustic, SAMPLE_RATE.toFloat(), speaker)
        val finalSpeakerVector: Pair<Int, FloatArray>?
        try {
            recognizer.setWords(false)
            var offset = 0
            val chunkSize = 16_000
            while (offset < latestSpeech.size) {
                val count = minOf(chunkSize, latestSpeech.size - offset)
                if (count % 2 != 0) break
                val chunk = latestSpeech.copyOfRange(offset, offset + count)
                recognizer.acceptWaveForm(chunk, chunk.size)
                offset += count
            }
            // Trust only the vector flushed for this isolated latest speech segment.
            // Never reuse a previous completed utterance from the same rolling buffer.
            finalSpeakerVector = extractSpeakerVector(recognizer.finalResult)
        } finally {
            recognizer.close()
        }
        val best = finalSpeakerVector
            ?: error("MYRA could not obtain a clear speaker sample. Speak for longer in a quiet place.")
        require(best.first >= MIN_SPEAKER_FRAMES) { "Voice sample is too short for speaker matching." }
        return VoiceEmbeddingMath.normalize(best.second) ?: error("Speaker model returned an invalid vector.")
    }

    private fun extractSpeakerVector(jsonText: String): Pair<Int, FloatArray>? = runCatching {
        val json = JSONObject(jsonText)
        val frames = json.optInt("spk_frames", 0)
        val values = json.optJSONArray("spk") ?: return null
        if (frames < MIN_SPEAKER_FRAMES || values.length() !in 16..1024) return null
        val vector = FloatArray(values.length()) { values.getDouble(it).toFloat() }
        if (vector.any { !it.isFinite() }) return null
        frames to vector
    }.getOrNull()

    private fun installModel(
        url: String, expectedSha256: String?, archiveName: String, modelName: String,
        destination: File, maxArchiveBytes: Long, maxExpandedBytes: Long, requiredFiles: List<String>,
    ) {
        // Never install a remotely downloaded model unless its archive integrity
        // is pinned to a trusted SHA-256 value. HTTPS alone does not pin the artifact.
        val trustedSha256 = requireTrustedModelChecksum(expectedSha256)
        if (requiredFiles.all { File(destination, it).isFile }) return
        val modelsRoot = destination.parentFile ?: error("Invalid model directory.")
        val archive = File(context.cacheDir, archiveName)
        val staging = File(modelsRoot, "$modelName.installing")
        archive.delete()
        staging.deleteRecursively()
        val connection = (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = 20_000
            readTimeout = 120_000
            instanceFollowRedirects = true
            requestMethod = "GET"
            setRequestProperty("User-Agent", "MYRA-Android/1.0")
        }
        try {
            connection.connect()
            check(connection.url.protocol == "https") { "Voice model download must use HTTPS." }
            check(connection.responseCode in 200..299) {
                "Voice model download failed with HTTP status " + connection.responseCode
            }
            val expectedLength = connection.contentLengthLong
            if (expectedLength > 0) check(expectedLength <= maxArchiveBytes) { "Voice model archive is too large." }
            connection.inputStream.use { input ->
                archive.outputStream().use { output ->
                    val buffer = ByteArray(64 * 1024)
                    var total = 0L
                    while (true) {
                        val count = input.read(buffer)
                        if (count < 0) break
                        total += count
                        check(total <= maxArchiveBytes) { "Voice model archive exceeded the size limit." }
                        output.write(buffer, 0, count)
                    }
                    if (expectedLength > 0) check(total == expectedLength) { "Voice model download was incomplete." }
                }
            }
        } finally { connection.disconnect() }
        run {
            val digest = MessageDigest.getInstance("SHA-256")
            val actual = archive.inputStream().use { input ->
                val buffer = ByteArray(64 * 1024)
                while (true) {
                    val count = input.read(buffer)
                    if (count < 0) break
                    digest.update(buffer, 0, count)
                }
                digest.digest().joinToString("") { "%02x".format(it) }
            }
            check(actual.equals(trustedSha256, ignoreCase = true)) { "Voice model checksum verification failed." }
        }
        staging.mkdirs()
        var expanded = 0L
        ZipInputStream(archive.inputStream().buffered()).use { zip ->
            while (true) {
                val entry = zip.nextEntry ?: break
                val entryName = entry.name.replace('\\', '/')
                val prefix = "$modelName/"
                if (!entryName.startsWith(prefix)) { zip.closeEntry(); continue }
                val relative = entryName.removePrefix(prefix)
                if (relative.isBlank()) { zip.closeEntry(); continue }
                val target = File(staging, relative)
                val canonicalRoot = staging.canonicalFile
                val canonicalTarget = target.canonicalFile
                check(canonicalTarget.path.startsWith(canonicalRoot.path + File.separator)) {
                    "Unsafe path in voice model archive."
                }
                if (entry.isDirectory) target.mkdirs() else {
                    target.parentFile?.mkdirs()
                    target.outputStream().use { output ->
                        val buffer = ByteArray(64 * 1024)
                        while (true) {
                            val count = zip.read(buffer)
                            if (count < 0) break
                            expanded += count
                            check(expanded <= maxExpandedBytes) { "Voice model expands beyond the allowed size." }
                            output.write(buffer, 0, count)
                        }
                    }
                }
                zip.closeEntry()
            }
        }
        check(requiredFiles.all { File(staging, it).isFile }) { "Downloaded voice model is missing required files." }
        destination.deleteRecursively()
        check(staging.renameTo(destination)) { "Could not install the voice model." }
        archive.delete()
    }

    private fun normalizedRms(bytes: ByteArray): Float {
        if (bytes.size < 2) return 0f
        var sum = 0.0; var samples = 0; var i = 0
        while (i + 1 < bytes.size) {
            val value = ((bytes[i + 1].toInt() shl 8) or (bytes[i].toInt() and 0xff)).toShort().toInt()
            sum += value.toDouble() * value.toDouble(); samples++; i += 2
        }
        return if (samples == 0) 0f else (sqrt(sum / samples) / 32768.0).toFloat()
    }

    override fun close() {
        synchronized(modelLock) {
            closed = true
            runCatching { speakerModel?.close() }; speakerModel = null
            runCatching { speechModel?.close() }; speechModel = null
        }
    }

    companion object {
        internal fun requireTrustedModelChecksum(value: String?): String {
            require(value != null && value.matches(Regex("[0-9a-fA-F]{64}"))) {
                "Voice model integrity checksum is unavailable or invalid; refusing installation."
            }
            return value.lowercase()
        }

        private const val SAMPLE_RATE = 16_000
        private const val SAMPLE_DURATION_MS = 5_000
        private const val MODEL_ROOT = "voice_guardian_models"
        private const val HINDI_MODEL_NAME = "vosk-model-small-hi-0.22"
        private const val SPEAKER_MODEL_NAME = "vosk-model-spk-0.4"
        private const val HINDI_MODEL_URL = "https://alphacephei.com/vosk/models/vosk-model-small-hi-0.22.zip"
        private const val HINDI_MODEL_SHA256 = "7c50a10866889f0ac21d912c20537a055a597ed09fc1d3e5bcd798f9f0017e48"
        private const val SPEAKER_MODEL_URL = "https://alphacephei.com/vosk/models/vosk-model-spk-0.4.zip"
        private const val PROFILE_VERSION = 1
        private const val MIN_RMS = 0.006f
        private const val MIN_SPEAKER_FRAMES = 10
        private const val MIN_ENROLLMENT_SIMILARITY = 0.72f
        private const val THRESHOLD_MARGIN = 0.04f
        private const val MIN_VERIFICATION_THRESHOLD = 0.68f
        private const val MAX_VERIFICATION_THRESHOLD = 0.86f
        private const val MIN_VERIFY_AUDIO_BYTES = 16_000 * 2 // 1 second of recent mic audio; VAD enforces active speech.
        private const val MAX_VERIFY_AUDIO_BYTES = 16_000 * 2 * 12
    }
}
