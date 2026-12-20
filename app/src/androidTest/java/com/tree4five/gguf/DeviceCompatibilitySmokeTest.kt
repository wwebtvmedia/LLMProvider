package com.tree4five.gguf

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.IBinder
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.rule.ServiceTestRule
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/**
 * Device-side smoke tests that need no downloaded model. They exercise the
 * native library, the AIDL surface and the local file-import path on every ABI
 * we ship: arm64-v8a phones and x86_64 emulators.
 */
@RunWith(AndroidJUnit4::class)
class DeviceCompatibilitySmokeTest {

    @get:Rule
    val serviceRule = ServiceTestRule()

    private val context: Context
        get() = InstrumentationRegistry.getInstrumentation().targetContext

    @Test
    fun nativeLibraryLoadsOnThisAbi() {
        val abi = Build.SUPPORTED_ABIS.firstOrNull() ?: "unknown"
        assertTrue("libggufllm.so is missing for $abi", LlmNative.ensureLoaded())
    }

    @Test
    fun aidlServiceBindsAndReportsVersion() {
        val binder: IBinder = serviceRule.bindService(Intent(context, LLMInferenceService::class.java))
        val service = ILLMService.Stub.asInterface(binder)
        assertNotNull(service)

        val packageInfo = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            context.packageManager.getPackageInfo(
                context.packageName,
                PackageManager.PackageInfoFlags.of(0)
            )
        } else {
            @Suppress("DEPRECATION")
            context.packageManager.getPackageInfo(context.packageName, 0)
        }
        assertEquals(packageInfo.versionName, service.version)

        // -1 means no model is active; any loaded model reports positive values.
        assertTrue("embeddingDim=${service.embeddingDim}", service.embeddingDim == -1 || service.embeddingDim > 0)
        assertTrue("contextLength=${service.contextLength}", service.contextLength == -1 || service.contextLength > 0)
        // Must be safe to call with no model loaded.
        service.stopGeneration()
        service.clearKvCache()
    }

    @Test
    fun generationAlwaysCompletesCallback() {
        val binder: IBinder = serviceRule.bindService(Intent(context, LLMInferenceService::class.java))
        val service = ILLMService.Stub.asInterface(binder)

        val latch = CountDownLatch(1)
        var result = ""
        var sawToken = false
        service.generateTextStreamWithParams(
            "ping", 4, 0f, 40, 0.95f, 1.1f, false,
            object : ILLMCallback.Stub() {
                override fun onTokenReceived(token: String) {
                    sawToken = true
                }
                override fun onGenerationComplete(fullText: String) {
                    result = fullText
                    latch.countDown()
                }
            }
        )

        assertTrue("generation callback timed out", latch.await(30, TimeUnit.SECONDS))
        assertTrue("completion text was empty and no token arrived", result.isNotEmpty() || sawToken)
    }

    @Test
    fun localImportRejectsNonGgufFile() {
        val source = File(context.filesDir, "smoke-not-gguf.bin")
        source.writeBytes("this is not a gguf file".toByteArray())
        val destination = File(context.filesDir, "smoke-rejected.gguf")
        try {
            val ok = runBlocking {
                ModelDownloader.downloadOrCopyModel("file://${source.absolutePath}", destination, context) {}
            }
            assertFalse("invalid GGUF header was accepted", ok)
            assertFalse("no output file should be produced", destination.exists())
        } finally {
            source.delete()
            destination.delete()
            File(destination.parentFile, "${destination.name}.part").delete()
        }
    }

    @Test
    fun localImportAcceptsGgufMagicAndCopiesBytes() {
        val source = File(context.filesDir, "smoke-gguf-source.bin")
        val payload = ByteArray(64) { (it and 0xFF).toByte() }
        payload[0] = 'G'.code.toByte()
        payload[1] = 'G'.code.toByte()
        payload[2] = 'U'.code.toByte()
        payload[3] = 'F'.code.toByte()
        source.writeBytes(payload)

        val destination = File(context.filesDir, "smoke-imported.gguf")
        try {
            val ok = runBlocking {
                ModelDownloader.downloadOrCopyModel("file://${source.absolutePath}", destination, context) {}
            }
            assertTrue("valid GGUF header was rejected", ok)
            assertTrue("imported file is missing", destination.exists())
            assertArrayEquals(payload, destination.readBytes())
        } finally {
            source.delete()
            destination.delete()
            File(destination.parentFile, "${destination.name}.part").delete()
        }
    }
}
