import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

fun writeToneWav(outFile: File, notes: List<Triple<Double, Double, Double>>) {
    val sr = 22050
    val totalSec = notes.maxOf { it.second + it.third } + 0.05
    val totalSamples = (sr * totalSec).toInt()
    val buf = DoubleArray(totalSamples)
    for ((freq, startSec, durSec) in notes) {
        val s0 = (startSec * sr).toInt()
        val count = (durSec * sr).toInt()
        for (i in 0 until count) {
            val idx = s0 + i
            if (idx >= totalSamples) break
            val t = i.toDouble() / sr
            val attack = (t / 0.012).coerceAtMost(1.0)
            val decay = exp(-4.2 * (t / durSec))
            val wave = 0.72 * sin(2.0 * PI * freq * t) + 0.22 * sin(4.0 * PI * freq * t)
            buf[idx] += wave * attack * decay * 0.55
        }
    }
    val pcm = ByteArray(totalSamples * 2)
    val bb = ByteBuffer.wrap(pcm).order(ByteOrder.LITTLE_ENDIAN)
    for (s in buf) bb.putShort((s.coerceIn(-0.98, 0.98) * 32767.0).toInt().toShort())
    val header = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN).apply {
        put("RIFF".toByteArray()); putInt(36 + pcm.size); put("WAVE".toByteArray())
        put("fmt ".toByteArray()); putInt(16); putShort(1); putShort(1); putInt(sr); putInt(sr * 2); putShort(2); putShort(16)
        put("data".toByteArray()); putInt(pcm.size)
    }.array()
    outFile.parentFile.mkdirs()
    outFile.writeBytes(header + pcm)
}

val generateSounds by tasks.registering {
    val rawDir = layout.projectDirectory.dir("src/main/res/raw").asFile
    outputs.dir(rawDir)
    doLast {
        writeToneWav(File(rawDir, "snd_lead.wav"), listOf(Triple(880.0, 0.0, 0.16), Triple(1174.66, 0.18, 0.28)))
        writeToneWav(File(rawDir, "snd_land.wav"), listOf(Triple(523.25, 0.0, 0.22), Triple(659.25, 0.14, 0.22), Triple(783.99, 0.28, 0.48)))
        writeToneWav(File(rawDir, "snd_buy.wav"), listOf(Triple(1046.50, 0.0, 0.14), Triple(1567.98, 0.11, 0.30)))
        writeToneWav(File(rawDir, "snd_sell.wav"), listOf(Triple(587.33, 0.0, 0.16), Triple(880.0, 0.12, 0.16), Triple(1174.66, 0.24, 0.36)))
        writeToneWav(File(rawDir, "snd_alert.wav"), listOf(Triple(659.25, 0.0, 0.20), Triple(440.0, 0.24, 0.34)))
    }
}
tasks.named("preBuild") { dependsOn(generateSounds) }

android {
    namespace = "com.abroadlog.notifier"
    compileSdk = 35
    defaultConfig {
        applicationId = "com.abroadlog.notifier"
        minSdk = 26
        targetSdk = 35
        versionCode = 10
        versionName = "2.6.0"
    }
    signingConfigs {
        if (file("release.p12").exists()) {
            create("release") {
                storeFile = file("release.p12")
                storeType = "PKCS12"
                val pw = System.getenv("KS_PASS")?.ifBlank { null } ?: "abroadlog123"
                storePassword = pw
                keyAlias = "abroadlog"
                keyPassword = pw
            }
        }
    }
    buildTypes {
        getByName("release") {
            if (file("release.p12").exists()) signingConfig = signingConfigs.getByName("release")
            isMinifyEnabled = false
        }
    }
    compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
    kotlinOptions { jvmTarget = "17" }
}
