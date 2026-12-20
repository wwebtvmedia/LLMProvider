package com.tree4five.gguf

import android.Manifest
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.provider.OpenableColumns
import android.util.Log
import android.util.TypedValue
import android.view.View
import android.widget.ArrayAdapter
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import com.tree4five.gguf.databinding.ActivityMainBinding
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.io.File

class MainActivity : AppCompatActivity() {

    private var llmService: ILLMService? = null
    private var isBound = false
    private lateinit var binding: ActivityMainBinding
    private var outputTextSizeSp: Float = 14f

    private val connection = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName?, service: IBinder?) {
            llmService = ILLMService.Stub.asInterface(service)
            isBound = true
            Toast.makeText(this@MainActivity, "Connected to LLM AIDL service", Toast.LENGTH_SHORT).show()
        }

        override fun onServiceDisconnected(name: ComponentName?) {
            llmService = null
            isBound = false
        }
    }

    private val selectFileLauncher = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        uri?.let {
            binding.etModelUrl.setText(it.toString())
            Toast.makeText(this, "File selected! Tap Fetch URL to import it.", Toast.LENGTH_SHORT).show()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

        checkPermissions()
        updateModelList()

        val prefs = getSharedPreferences("app_prefs", Context.MODE_PRIVATE)

        // Text size adjustment for returned LLM output
        outputTextSizeSp = prefs.getFloat("output_text_size_sp", 14f)
        binding.tvOutput.setTextSize(TypedValue.COMPLEX_UNIT_SP, outputTextSizeSp)

        binding.btnIncreaseTextSize.setOnClickListener {
            if (outputTextSizeSp < 36f) {
                outputTextSizeSp += 2f
                binding.tvOutput.setTextSize(TypedValue.COMPLEX_UNIT_SP, outputTextSizeSp)
                prefs.edit().putFloat("output_text_size_sp", outputTextSizeSp).apply()
                Toast.makeText(this, "Text size: ${outputTextSizeSp.toInt()}sp", Toast.LENGTH_SHORT).show()
            }
        }

        binding.btnDecreaseTextSize.setOnClickListener {
            if (outputTextSizeSp > 10f) {
                outputTextSizeSp -= 2f
                binding.tvOutput.setTextSize(TypedValue.COMPLEX_UNIT_SP, outputTextSizeSp)
                prefs.edit().putFloat("output_text_size_sp", outputTextSizeSp).apply()
                Toast.makeText(this, "Text size: ${outputTextSizeSp.toInt()}sp", Toast.LENGTH_SHORT).show()
            }
        }

        val protocols = listOf("Ollama", "OpenAI", "ChatML", "Raw")
        val protocolAdapter = ArrayAdapter(this, android.R.layout.simple_dropdown_item_1line, protocols)
        binding.spinnerProtocol.setAdapter(protocolAdapter)
        val savedProtocol = prefs.getString("api_protocol", "Ollama") ?: "Ollama"
        binding.spinnerProtocol.setText(savedProtocol, false)

        // Download presets
        val presets = mapOf(
            binding.chipPreset05b.id to
                "https://huggingface.co/Qwen/Qwen2.5-0.5B-Instruct-GGUF/resolve/main/qwen2.5-0.5b-instruct-q4_k_m.gguf",
            binding.chipPreset15b.id to
                "https://huggingface.co/Qwen/Qwen2.5-1.5B-Instruct-GGUF/resolve/main/qwen2.5-1.5b-instruct-q4_k_m.gguf",
            binding.chipPresetNomic.id to
                "https://huggingface.co/nomic-ai/nomic-embed-text-v1.5-GGUF/resolve/main/nomic-embed-text-v1.5.Q8_0.gguf"
        )
        presets.forEach { (chipId, url) ->
            findViewById<com.google.android.material.chip.Chip>(chipId).setOnClickListener {
                binding.etModelUrl.setText(url)
            }
        }

        binding.btnDownload.setOnClickListener {
            val url = binding.etModelUrl.text.toString().trim()
            if (url.isEmpty()) {
                Toast.makeText(this, "Please enter a URL or select a file", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }

            var fileName = url.substringAfterLast("/")
            if (url.startsWith("content://")) {
                fileName = getFileNameFromUri(Uri.parse(url)) ?: "model_${System.currentTimeMillis()}.gguf"
            }
            if (!fileName.endsWith(".gguf", ignoreCase = true)) {
                fileName = "model_${System.currentTimeMillis()}.gguf"
            }
            val modelFile = File(filesDir, fileName)

            if (modelFile.exists()) {
                if (url.startsWith("content://")) {
                    modelFile.delete()
                    Toast.makeText(this, "Re-copying selected file over existing model...", Toast.LENGTH_SHORT).show()
                } else {
                    Toast.makeText(this, "Model already exists! Selected it in the list.", Toast.LENGTH_SHORT).show()
                    updateModelList()
                    binding.spinnerModels.setText(fileName, false)
                    return@setOnClickListener
                }
            }

            binding.progressBar.visibility = View.VISIBLE
            binding.tvProgress.visibility = View.VISIBLE
            binding.btnDownload.isEnabled = false
            binding.btnSelectFile.isEnabled = false

            CoroutineScope(Dispatchers.Main).launch {
                val success = ModelDownloader.downloadOrCopyModel(url, modelFile, this@MainActivity) { progress ->
                    binding.progressBar.progress = progress
                    binding.tvProgress.text = "${progress}%"
                }
                if (success) {
                    Toast.makeText(this@MainActivity, "Model setup complete", Toast.LENGTH_SHORT).show()
                    updateModelList()
                    binding.spinnerModels.setText(fileName, false)
                } else {
                    Toast.makeText(this@MainActivity, "Failed to fetch/copy model", Toast.LENGTH_SHORT).show()
                }
                binding.btnDownload.isEnabled = true
                binding.btnSelectFile.isEnabled = true
                binding.progressBar.visibility = View.GONE
                binding.tvProgress.visibility = View.GONE
            }
        }

        binding.btnSelectFile.setOnClickListener {
            selectFileLauncher.launch(arrayOf("*/*"))
        }

        binding.btnStartService.setOnClickListener {
            val selectedModel = binding.spinnerModels.text.toString()
            if (selectedModel.isEmpty()) {
                Toast.makeText(this, "Please download or select a model first", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }

            prefs.edit()
                .putString("active_model", File(filesDir, selectedModel).absolutePath)
                .putString("api_protocol", binding.spinnerProtocol.text.toString())
                .apply()

            val intent = Intent(this, LLMInferenceService::class.java).apply {
                action = LLMInferenceService.ACTION_RELOAD_MODEL
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                startForegroundService(intent)
            } else {
                startService(intent)
            }
            if (!isBound) {
                bindService(intent, connection, Context.BIND_AUTO_CREATE)
            }
        }

        binding.btnTest.setOnClickListener {
            val prompt = binding.etPrompt.text.toString()
            if (prompt.isNotEmpty()) {
                binding.tvOutput.text = ""
                generateText(prompt)
            } else {
                Toast.makeText(this, "Please enter a prompt", Toast.LENGTH_SHORT).show()
            }
        }

        binding.btnStop.setOnClickListener {
            if (isBound && llmService != null) {
                try {
                    llmService?.stopGeneration()
                } catch (e: Exception) {
                    Log.e("MainActivity", "Error stopping generation", e)
                }
            }
        }

        // Auto-bind/start if a model was already selected so the engine is actually ready.
        val activeModelPath = prefs.getString("active_model", null)
        if (activeModelPath != null && File(activeModelPath).exists()) {
            val intent = Intent(this, LLMInferenceService::class.java)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                startForegroundService(intent)
            } else {
                startService(intent)
            }
            bindService(intent, connection, Context.BIND_AUTO_CREATE)
        }
    }

    private fun updateModelList() {
        val models = filesDir.listFiles { _, name -> name.endsWith(".gguf", ignoreCase = true) }
            ?.map { it.name } ?: emptyList()
        val adapter = ArrayAdapter(this, android.R.layout.simple_dropdown_item_1line, models)
        binding.spinnerModels.setAdapter(adapter)

        val prefs = getSharedPreferences("app_prefs", Context.MODE_PRIVATE)
        val activeModelPath = prefs.getString("active_model", null)
        val activeModelName = activeModelPath?.substringAfterLast("/")

        if (activeModelName != null && models.contains(activeModelName)) {
            binding.spinnerModels.setText(activeModelName, false)
        } else if (models.isNotEmpty()) {
            binding.spinnerModels.setText(models[0], false)
            prefs.edit().putString("active_model", File(filesDir, models[0]).absolutePath).apply()
        }
    }

    private fun getFileNameFromUri(uri: Uri): String? {
        var result: String? = null
        if (uri.scheme == "content") {
            contentResolver.query(uri, null, null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val index = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (index != -1) {
                        result = cursor.getString(index)
                    }
                }
            }
        }
        if (result == null) {
            result = uri.path?.substringAfterLast('/')
        }
        return result
    }

    private fun checkPermissions() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
                ActivityCompat.requestPermissions(this, arrayOf(Manifest.permission.POST_NOTIFICATIONS), 101)
            }
        }
    }

    private fun generateText(prompt: String) {
        if (!isBound || llmService == null) {
            Toast.makeText(this, "Service not bound! Tap 'Start Service' first.", Toast.LENGTH_SHORT).show()
            return
        }

        // Coalesce token arrivals into one UI append per frame (~16ms) to avoid
        // invalidating the TextView on every Binder callback.
        val outputHandler = Handler(Looper.getMainLooper())
        val pendingOutput = StringBuilder()
        var outputFlushPosted = false
        val flushOutput = Runnable {
            val chunk: String
            synchronized(pendingOutput) {
                chunk = pendingOutput.toString()
                pendingOutput.setLength(0)
                outputFlushPosted = false
            }
            if (chunk.isNotEmpty()) binding.tvOutput.append(chunk)
        }

        val callback = object : ILLMCallback.Stub() {
            override fun onTokenReceived(token: String) {
                synchronized(pendingOutput) {
                    pendingOutput.append(token)
                    if (!outputFlushPosted) {
                        outputFlushPosted = true
                        outputHandler.post(flushOutput)
                    }
                }
            }

            override fun onGenerationComplete(fullText: String) {
                outputHandler.post {
                    outputHandler.removeCallbacks(flushOutput)
                    flushOutput.run()
                    binding.tvOutput.append("\n\n[Complete]")
                }
            }
        }

        try {
            llmService?.generateTextStream(prompt, callback)
        } catch (e: Exception) {
            Log.e("MainActivity", "Error calling AIDL", e)
            binding.tvOutput.append("\n[Error: ${e.message}]")
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        if (isBound) {
            unbindService(connection)
            isBound = false
        }
    }
}
