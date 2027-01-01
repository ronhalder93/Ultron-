package com.ultron.assistant

import android.app.Activity
import android.app.AlertDialog
import android.app.DownloadManager
import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.os.Environment
import android.speech.RecognizerIntent
import android.speech.tts.TextToSpeech
import android.speech.tts.Voice
import java.util.Locale
import android.webkit.JavascriptInterface
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.webkit.WebViewClient
import org.json.JSONArray
import org.json.JSONObject

class MainActivity : Activity() {
    companion object {
        private const val FILE_CHOOSER_REQUEST = 41
        private const val SPEECH_REQUEST = 42
    }

    private lateinit var web: WebView
    private var fileChooserCallback: ValueCallback<Array<Uri>>? = null
    private var popupDialog: AlertDialog? = null
    private var tts: TextToSpeech? = null
    private var ttsReady = false
    private var pendingTtsText: String? = null
    private var pendingTtsLanguage = "hi-IN"

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        tts = TextToSpeech(this) { status ->
            ttsReady = status == TextToSpeech.SUCCESS
            if (ttsReady) {
                configureTtsVoice(pendingTtsLanguage)
                pendingTtsText?.let { speakNow(it, pendingTtsLanguage) }
                pendingTtsText = null
            }
        }
        web = WebView(this)
        configureWebView(web, true)
        web.addJavascriptInterface(AppBridge(), "AndroidBridge")
        setContentView(web)
        web.loadUrl("file:///android_asset/index.html")
    }

    private fun configureWebView(view: WebView, allowPopups: Boolean) {
        view.settings.javaScriptEnabled = true
        view.settings.domStorageEnabled = true
        view.settings.allowFileAccess = true
        view.settings.allowContentAccess = true
        view.settings.javaScriptCanOpenWindowsAutomatically = allowPopups
        view.settings.setSupportMultipleWindows(allowPopups)
        view.settings.mediaPlaybackRequiresUserGesture = true
        view.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(
                view: WebView,
                request: android.webkit.WebResourceRequest
            ): Boolean = handleNavigation(request.url)

            @Suppress("DEPRECATION")
            override fun shouldOverrideUrlLoading(view: WebView, url: String): Boolean =
                handleNavigation(Uri.parse(url))
        }
        view.webChromeClient = AppChromeClient()
        view.setBackgroundColor(android.graphics.Color.rgb(247, 249, 253))
    }

    private fun configureTtsVoice(languageTag: String) {
        val locale = Locale.forLanguageTag(languageTag)
        val engine = tts ?: return
        val allVoices = engine.voices.orEmpty()
        val exactLocale = allVoices.filter { it.locale.toLanguageTag().equals(languageTag, ignoreCase = true) }
        val sameLanguage = allVoices.filter { it.locale.language == locale.language }
        val available = (exactLocale + sameLanguage).distinctBy { it.name }
        val femaleHints = listOf("female", "woman", "zira", "samantha", "susan", "karen", "siri")
        val preferred = available.sortedWith(
            compareByDescending<Voice> { voice -> femaleHints.any { voice.name.contains(it, ignoreCase = true) } }
                .thenByDescending { it.quality }
                .thenBy { it.isNetworkConnectionRequired }
        ).firstOrNull()
        if (preferred != null) engine.voice = preferred else engine.language = locale
        engine.setSpeechRate(0.94f)
        engine.setPitch(1.08f)
    }

    private fun speakNow(text: String, languageTag: String) {
        val clean = text.trim().take(8000)
        if (clean.isEmpty()) return
        configureTtsVoice(languageTag)
        tts?.speak(clean, TextToSpeech.QUEUE_FLUSH, null, "friday-${System.currentTimeMillis()}")
    }

    private fun handleNavigation(uri: Uri): Boolean {
        val scheme = uri.scheme?.lowercase()
        if (scheme == "file" && uri.toString().startsWith("file:///android_asset/")) {
            return false
        }
        if (scheme == "about" && uri.toString() == "about:blank") return false
        if (scheme == "https") {
            try {
                startActivity(Intent(Intent.ACTION_VIEW, uri))
            } catch (_: ActivityNotFoundException) {
                // No browser is installed to open this link.
            }
        }
        return true
    }

    private inner class AppChromeClient : WebChromeClient() {
        override fun onShowFileChooser(
            view: WebView,
            callback: ValueCallback<Array<Uri>>,
            params: FileChooserParams
        ): Boolean {
            fileChooserCallback?.onReceiveValue(null)
            fileChooserCallback = callback
            return try {
                val intent = params.createIntent()
                intent.addCategory(Intent.CATEGORY_OPENABLE)
                startActivityForResult(intent, FILE_CHOOSER_REQUEST)
                true
            } catch (_: ActivityNotFoundException) {
                fileChooserCallback = null
                callback.onReceiveValue(null)
                false
            }
        }

        override fun onCreateWindow(
            view: WebView,
            isDialog: Boolean,
            isUserGesture: Boolean,
            resultMsg: android.os.Message
        ): Boolean {
            if (view !== web || !isUserGesture) return false
            val popup = WebView(this@MainActivity)
            configureWebView(popup, false)
            popupDialog = AlertDialog.Builder(this@MainActivity)
                .setView(popup)
                .setPositiveButton("Close", null)
                .create()
                .also { dialog ->
                    dialog.setOnDismissListener {
                        popup.destroy()
                        popupDialog = null
                    }
                    dialog.show()
                    dialog.window?.setLayout(
                        android.view.ViewGroup.LayoutParams.MATCH_PARENT,
                        android.view.ViewGroup.LayoutParams.MATCH_PARENT
                    )
                }
            val transport = resultMsg.obj as WebView.WebViewTransport
            transport.webView = popup
            resultMsg.sendToTarget()
            return true
        }
    }

    inner class AppBridge {
        @JavascriptInterface
        fun speakText(text: String, languageTag: String) {
            runOnUiThread {
                val lang = languageTag.takeIf { it.matches(Regex("[a-zA-Z]{2,3}(-[a-zA-Z0-9]{2,8})*")) } ?: "hi-IN"
                if (!ttsReady) {
                    pendingTtsText = text
                    pendingTtsLanguage = lang
                } else speakNow(text, lang)
            }
        }

        @JavascriptInterface
        fun speakTextQueued(text: String, languageTag: String) {
            runOnUiThread {
                val lang = languageTag.takeIf { it.matches(Regex("[a-zA-Z]{2,3}(-[a-zA-Z0-9]{2,8})*")) } ?: "hi-IN"
                if (!ttsReady) {
                    pendingTtsText = text
                    pendingTtsLanguage = lang
                } else {
                    configureTtsVoice(lang)
                    val clean = text.trim().take(4000)
                    if (clean.isNotEmpty()) tts?.speak(clean, TextToSpeech.QUEUE_ADD, null, "friday-queue-${System.currentTimeMillis()}")
                }
            }
        }

        @JavascriptInterface
        fun stopSpeaking() {
            runOnUiThread { tts?.stop() }
        }

        @JavascriptInterface
        fun startVoiceRecognition(languageTag: String) {
            runOnUiThread {
                val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                    .putExtra(
                        RecognizerIntent.EXTRA_LANGUAGE_MODEL,
                        RecognizerIntent.LANGUAGE_MODEL_FREE_FORM
                    )
                    .putExtra(RecognizerIntent.EXTRA_LANGUAGE, languageTag.takeIf { it.matches(Regex("[a-zA-Z]{2,3}(-[a-zA-Z0-9]{2,8})*")) } ?: "hi-IN")
                    .putExtra(RecognizerIntent.EXTRA_PROMPT, "Agnes ke liye boliye")
                try {
                    startActivityForResult(intent, SPEECH_REQUEST)
                } catch (_: ActivityNotFoundException) {
                    web.evaluateJavascript(
                        "window.onNativeSpeechError && window.onNativeSpeechError('Voice recognition is unavailable')",
                        null
                    )
                }
            }
        }

        @JavascriptInterface
        fun getApps(): String {
            val result = JSONArray()
            val intent = Intent(Intent.ACTION_MAIN, null).addCategory(Intent.CATEGORY_LAUNCHER)
            val entries = if (android.os.Build.VERSION.SDK_INT >= 33) {
                packageManager.queryIntentActivities(intent, PackageManager.ResolveInfoFlags.of(PackageManager.MATCH_ALL.toLong()))
            } else {
                @Suppress("DEPRECATION")
                packageManager.queryIntentActivities(intent, PackageManager.MATCH_ALL)
            }
            for (entry in entries.distinctBy { it.activityInfo.packageName }
                .sortedBy { it.loadLabel(packageManager).toString().lowercase() }) {
                val pkg = entry.activityInfo.packageName
                if (pkg == packageName) continue
                result.put(JSONObject().put("name", entry.loadLabel(packageManager).toString()).put("package", pkg))
            }
            return result.toString()
        }

        @JavascriptInterface
        fun launchApp(packageName: String): Boolean {
            return try {
                val launch = packageManager.getLaunchIntentForPackage(packageName) ?: return false
                launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                startActivity(launch)
                true
            } catch (_: Exception) { false }
        }

        @JavascriptInterface
        fun downloadFile(url: String, fileName: String): String {
            val uri = Uri.parse(url)
            require(uri.scheme == "https" || uri.scheme == "http") { "Only web URLs can be downloaded" }
            val safeName = fileName.substringAfterLast('/').substringAfterLast('\\')
                .replace(Regex("[^A-Za-z0-9._-]"), "_")
                .take(120)
                .ifBlank { "friday-download" }
            val request = DownloadManager.Request(uri)
                .setTitle(safeName)
                .setDescription("Saving to Downloads")
                .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
                .setAllowedOverMetered(true)
                .setAllowedOverRoaming(false)
                .setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, safeName)
            val manager = getSystemService(DOWNLOAD_SERVICE) as DownloadManager
            return manager.enqueue(request).toString()
        }
    }

    @Deprecated("Deprecated in Android")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == FILE_CHOOSER_REQUEST) {
            val results = if (resultCode == RESULT_OK && data != null) {
                val clip = data.clipData
                when {
                    clip != null -> Array(clip.itemCount) { index -> clip.getItemAt(index).uri }
                    data.data != null -> arrayOf(data.data!!)
                    else -> null
                }
            } else null
            fileChooserCallback?.onReceiveValue(results)
            fileChooserCallback = null
        } else if (requestCode == SPEECH_REQUEST && resultCode == RESULT_OK) {
            val spokenText =
                data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()
            if (!spokenText.isNullOrBlank()) {
                val quoted = JSONObject.quote(spokenText)
                web.evaluateJavascript("window.onNativeSpeechResult($quoted)", null)
            }
        }
    }

    @Deprecated("Deprecated in Android")
    override fun onBackPressed() {
        if (popupDialog?.isShowing == true) popupDialog?.dismiss()
        else if (::web.isInitialized) web.evaluateJavascript("go('home')", null)
        else super.onBackPressed()
    }

    override fun onDestroy() {
        fileChooserCallback?.onReceiveValue(null)
        if (::web.isInitialized) web.destroy()
        tts?.stop()
        tts?.shutdown()
        tts = null
        super.onDestroy()
    }
}