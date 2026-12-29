package com.ultron.assistant

import android.app.Activity
import android.app.AlertDialog
import android.graphics.BitmapFactory
import android.os.Bundle
import android.view.Gravity
import android.view.ViewGroup
import android.widget.*
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.Executors

class MainActivity : Activity() {
    private val executor = Executors.newSingleThreadExecutor()
    private val prefs by lazy { getSharedPreferences("ultron_private", MODE_PRIVATE) }
    private lateinit var prompt: EditText
    private lateinit var status: TextView
    private lateinit var preview: ImageView
    private lateinit var generate: Button
    private lateinit var model: EditText
    private lateinit var size: Spinner

    override fun onCreate(savedInstanceState: Bundle?) { super.onCreate(savedInstanceState); showHome() }

    private fun text(value: String, sp: Float, color: Int = 0xFFFFFFFF.toInt()) =
        TextView(this).apply { text = value; textSize = sp; setTextColor(color) }

    private fun button(label: String, action: () -> Unit) = Button(this).apply {
        text = label
        setOnClickListener { action() }
    }

    private fun match() = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = 10 }

    private fun page(title: String): LinearLayout {
        val scroll = ScrollView(this)
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(22, 30, 22, 28)
            setBackgroundColor(0xFF101820.toInt())
        }
        scroll.addView(root)
        root.addView(text(title, 30f, 0xFF55D6BE.toInt()))
        setContentView(scroll)
        return root
    }

    private fun showHome() {
        val root = page("ULTRON")
        root.addView(text("PERSONAL AI ASSISTANT • ANDROID", 13f))
        root.addView(text("\nCore interface ready. Choose a module.", 16f))
        root.addView(button("🎨  IMAGE STUDIO", ::showImageStudio), match())
        root.addView(button("🔑  API SETUP", ::showApiSetup), match())
        root.addView(text("\nImage generation: Agnes AI • agnes-image-2.5-flash", 13f, 0xFFFFD166.toInt()))
        root.addView(text("\nAutomation remains OFF unless you explicitly enable it in Android Settings.", 13f))
    }

    private fun showImageStudio() {
        val root = page("IMAGE STUDIO")
        root.addView(text("Generate images from a text prompt using Agnes AI.", 14f))
        root.addView(text("\nPROMPT", 12f, 0xFF55D6BE.toInt()))
        prompt = EditText(this).apply {
            hint = "A cinematic futuristic city at sunset..."
            setHintTextColor(0xFF9AA7B2.toInt())
            setTextColor(0xFFFFFFFF.toInt())
            minLines = 4
            gravity = Gravity.TOP
            setPadding(14, 12, 14, 12)
            setBackgroundColor(0xFF22313D.toInt())
        }
        root.addView(prompt, match())
        root.addView(text("\nMODEL", 12f, 0xFF55D6BE.toInt()))
        model = EditText(this).apply {
            setText("agnes-image-2.5-flash")
            setTextColor(0xFFFFFFFF.toInt())
            setSingleLine()
            setBackgroundColor(0xFF22313D.toInt())
        }
        root.addView(model, match())
        root.addView(text("\nIMAGE SIZE", 12f, 0xFF55D6BE.toInt()))
        size = Spinner(this).apply {
            adapter = ArrayAdapter(this@MainActivity, android.R.layout.simple_spinner_dropdown_item, listOf("1024x1024", "1024x768", "768x1024"))
        }
        root.addView(size, match())
        generate = button("✨  GENERATE IMAGE", ::generateImage)
        root.addView(generate, match())
        root.addView(button("🔑  API KEY SETUP", ::showApiSetup), match())
        status = text("\nReady. Add your Agnes API key to start.", 14f, 0xFFFFD166.toInt())
        root.addView(status)
        preview = ImageView(this).apply {
            adjustViewBounds = true
            scaleType = ImageView.ScaleType.FIT_CENTER
            setBackgroundColor(0xFF1B2833.toInt())
        }
        root.addView(preview, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 650))
        root.addView(button("← BACK", ::showHome), match())
    }

    private fun showApiSetup() {
        val field = EditText(this).apply {
            hint = "Agnes API key"
            setText(prefs.getString("agnes_key", ""))
            inputType = 0x00000081
        }
        AlertDialog.Builder(this)
            .setTitle("Agnes AI API Setup")
            .setMessage("API key device ke private app storage mein save hogi. GitHub par upload nahi hogi.")
            .setView(field)
            .setPositiveButton("SAVE") { _, _ ->
                prefs.edit().putString("agnes_key", field.text.toString().trim()).apply()
                Toast.makeText(this, "API key saved on this device.", Toast.LENGTH_SHORT).show()
            }
            .setNegativeButton("CANCEL", null)
            .show()
    }

    private fun generateImage() {
        val key = prefs.getString("agnes_key", "").orEmpty()
        val promptText = prompt.text.toString().trim()
        if (key.isBlank()) { status.text = "Please add your Agnes API key first."; showApiSetup(); return }
        if (promptText.isBlank()) { status.text = "Please enter an image prompt."; return }
        generate.isEnabled = false
        status.text = "Generating image… please wait."
        preview.setImageDrawable(null)
        val selectedModel = model.text.toString().trim().ifBlank { "agnes-image-2.5-flash" }
        val selectedSize = size.selectedItem.toString()
        executor.execute {
            try {
                val conn = (URL("https://apihub.agnes-ai.com/v1/images/generations").openConnection() as HttpURLConnection).apply {
                    requestMethod = "POST"
                    connectTimeout = 30000
                    readTimeout = 180000
                    doOutput = true
                    setRequestProperty("Authorization", "Bearer $key")
                    setRequestProperty("Content-Type", "application/json")
                }
                val body = JSONObject().apply {
                    put("model", selectedModel)
                    put("prompt", promptText)
                    put("n", 1)
                    put("size", selectedSize)
                    put("extra_body", JSONObject().put("response_format", "url"))
                }.toString()
                conn.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
                val code = conn.responseCode
                val stream = if (code in 200..299) conn.inputStream else conn.errorStream
                val response = stream.bufferedReader().use { it.readText() }
                if (code !in 200..299) throw IllegalStateException("Agnes API HTTP $code: ${extractError(response)}")
                val imageUrl = JSONObject(response).optJSONArray("data")?.optJSONObject(0)?.optString("url").orEmpty()
                if (imageUrl.isBlank()) throw IllegalStateException("API response mein image URL nahi mila.")
                val bitmap = URL(imageUrl).openStream().use { BitmapFactory.decodeStream(it) }
                    ?: throw IllegalStateException("Generated image download nahi ho payi.")
                conn.disconnect()
                runOnUiThread {
                    preview.setImageBitmap(bitmap)
                    status.text = "✓ Image generated successfully."
                    generate.isEnabled = true
                }
            } catch (e: Exception) {
                runOnUiThread {
                    status.text = "Generation failed: ${e.message ?: "Unknown error"}"
                    generate.isEnabled = true
                }
            }
        }
    }

    private fun extractError(raw: String): String = try {
        JSONObject(raw).optJSONObject("error")?.optString("message") ?: raw.take(400)
    } catch (_: Exception) { raw.take(400) }

    override fun onDestroy() { executor.shutdownNow(); super.onDestroy() }
}

class UltronAccessibilityService : android.accessibilityservice.AccessibilityService() {
    override fun onAccessibilityEvent(event: android.view.accessibility.AccessibilityEvent?) {
        // Intentionally no screen scraping, clicking, typing, or hidden control.
    }
    override fun onInterrupt() {}
}
