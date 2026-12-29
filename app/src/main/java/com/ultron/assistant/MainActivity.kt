package com.ultron.assistant

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Typeface
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.*
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.Executors

class MainActivity : Activity() {
    private val ex = Executors.newSingleThreadExecutor()
    private val prefs by lazy { getSharedPreferences("friday", MODE_PRIVATE) }
    private var page: LinearLayout? = null
    private var chatBox: LinearLayout? = null
    private var chatInput: EditText? = null
    private var busy = false
    private val themes = listOf(
        "NEON PURPLE" to 0xFF160A28.toInt(),
        "CYBER BLUE" to 0xFF071B2A.toInt(),
        "PINK CANDY" to 0xFF2A1020.toInt(),
        "IRON DARK" to 0xFF11151B.toInt()
    )
    private val accent get() = when (prefs.getString("skin", "NEON PURPLE")) {
        "CYBER BLUE" -> 0xFF43DDF5.toInt()
        "PINK CANDY" -> 0xFFFF70B7.toInt()
        "IRON DARK" -> 0xFFB9C2D0.toInt()
        else -> 0xFFD45CFF.toInt()
    }
    private val bg get() = themes.firstOrNull { it.first == prefs.getString("skin", "NEON PURPLE") }?.second ?: themes[0].second
    private fun provider(): JSONObject = try { JSONObject(prefs.getString("provider", "{}") ?: "{}") } catch (_:Exception) { JSONObject() }
    private fun apiBase() = provider().optString("base", "https://crowllm.com/v1").trimEnd('/')
    private fun apiKey() = provider().optString("key", "")
    private fun model() = prefs.getString("model", "glm-4.7-flash:free") ?: "glm-4.7-flash:free"

    override fun onCreate(savedInstanceState: Bundle?) { super.onCreate(savedInstanceState); showHome() }
    private fun lp() = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = 10 }
    private fun label(s:String, size:Float=14f, color:Int=Color.WHITE) = TextView(this).apply { text=s; textSize=size; setTextColor(color) }
    private fun btn(s:String, action:()->Unit) = Button(this).apply { text=s; setTextColor(Color.WHITE); setBackgroundColor(0xFF39204F.toInt()); setOnClickListener { action() } }
    private fun field(hintText:String, value:String="", multi:Boolean=false) = EditText(this).apply {
        hint=hintText; setText(value); setTextColor(Color.WHITE); setHintTextColor(0xFF9CA3AF.toInt())
        setPadding(14,12,14,12); setBackgroundColor(0xFF242333.toInt())
        if(multi){ minLines=3; gravity=Gravity.TOP } else { setSingleLine(true) }
    }
    private fun root(title:String):LinearLayout {
        val scroll=ScrollView(this)
        val col=LinearLayout(this).apply { orientation=LinearLayout.VERTICAL; setPadding(18,28,18,28); setBackgroundColor(bg) }
        scroll.addView(col); setContentView(scroll); page=col
        col.addView(label("F R I D A Y   ✦   AI",12f,accent))
        col.addView(label(title,27f,Color.WHITE).apply { setTypeface(null,Typeface.BOLD); setPadding(0,8,0,4) })
        return col
    }
    private fun add(c:LinearLayout,v:View){ c.addView(v,lp()) }
    private fun section(c:LinearLayout,s:String){ add(c,label(s,12f,accent).apply { setTypeface(null,Typeface.BOLD); setPadding(0,12,0,2) }) }
    private fun showHome(){
        val c=root("Your AI Assistant")
        add(c,label("CHAT  ·  CREATE  ·  CONTROL  ·  PLAY",12f,0xFFB7A8C8.toInt()))
        add(c,label("\nHey baby… I'm FRIDAY ♡\nYour phone's AI companion.",19f))
        section(c,"AI CORE")
        add(c,btn("💬  CHAT AI",::showChat))
        add(c,btn("🎨  IMAGE STUDIO — AGNES",::showImage))
        add(c,btn("⚙  PROVIDERS & MODEL MANAGER",::showProviders))
        section(c,"PHONE & CREATION")
        add(c,btn("📱  PHONE APPS — VIEW / OPEN",::showApps))
        add(c,btn("🎮  GODOT GAME STUDIO",::showGodot))
        section(c,"PERSONALIZE")
        add(c,btn("✨  SKINS & APPEARANCE",::showSkins))
        add(c,btn("ℹ  ABOUT / PERMISSIONS",::showAbout))
        add(c,label("\nFRIDAY v0.2 • Android assistant shell",11f,0xFF9CA3AF.toInt()))
    }
    private fun addBubble(text:String, user:Boolean){
        val box=chatBox ?: return
        val t=label(text,15f,Color.WHITE).apply { setPadding(13,10,13,10); setBackgroundColor(if(user) 0xFF573078.toInt() else 0xFF242333.toInt()) }
        box.addView(t,LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin=8 })
    }
    private fun showChat(){
        val c=root("Chat AI")
        add(c,label("Provider: "+provider().optString("name","CrowLLM")+"   •   Model: "+model(),12f,accent))
        val scroll=ScrollView(this)
        chatBox=LinearLayout(this).apply { orientation=LinearLayout.VERTICAL; setPadding(4,8,4,8) }
        scroll.addView(chatBox); c.addView(scroll,LinearLayout.LayoutParams(-1,0,1f))
        chatInput=field("Message FRIDAY…","",true); add(c,chatInput!!)
        add(c,btn("SEND MESSAGE",::sendChat))
        add(c,btn("← HOME",::showHome))
        addBubble("Hey! Main FRIDAY hoon. Provider set karke message bhejo. ✨",false)
    }
    private fun sendChat(){
        val input=chatInput ?: return
        val msg=input.text.toString().trim()
        if(msg.isBlank() || busy) return
        if(apiKey().isBlank()){ toast("Pehle Providers mein API key add karo"); showProviders(); return }
        addBubble(msg,true); input.setText(""); busy=true
        ex.execute {
            try {
                val hist=JSONArray().put(JSONObject().put("role","system").put("content","You are FRIDAY, a helpful Android AI assistant. Reply naturally in Roman Hinglish when the user does. Be concise."))
                    .put(JSONObject().put("role","user").put("content",msg))
                val res=request(apiBase()+"/chat/completions",apiKey(),JSONObject().put("model",model()).put("messages",hist).put("temperature",0.8))
                val answer=res.optJSONArray("choices")?.optJSONObject(0)?.optJSONObject("message")?.optString("content") ?: "No response received."
                runOnUiThread { addBubble(answer,false); busy=false }
            } catch(e:Exception){ runOnUiThread { addBubble("Error: "+(e.message ?: "Connection failed"),false); busy=false } }
        }
    }
    private fun showProviders(){
        val c=root("Providers & Models")
        val old=provider()
        val name=field("Provider name",old.optString("name","CrowLLM"))
        val base=field("Base URL",old.optString("base","https://crowllm.com/v1"))
        val key=field("API key",old.optString("key",""))
        val modelField=field("Model ID",model())
        section(c,"OPENAI-COMPATIBLE PROVIDER")
        add(c,label("Custom provider add/edit • API key stays in this device's private storage.",12f,0xFFB7A8C8.toInt()))
        add(c,name); add(c,base); add(c,key); add(c,modelField)
        add(c,btn("SAVE PROVIDER",{
            val p=JSONObject().put("name",name.text.toString().trim()).put("base",base.text.toString().trim()).put("key",key.text.toString().trim())
            prefs.edit().putString("provider",p.toString()).putString("model",modelField.text.toString().trim()).apply()
            toast("Provider saved"); showProviders()
        }))
        add(c,btn("LOAD MODELS",{
            if(key.text.isNullOrBlank()){ toast("API key daalo"); return@btn }
            ex.execute { try {
                val res=request(base.text.toString().trimEnd('/')+"/models",key.text.toString().trim(),null)
                val arr=res.optJSONArray("data") ?: JSONArray()
                val items=(0 until arr.length()).map { arr.optJSONObject(it)?.optString("id").orEmpty() }.filter{it.isNotBlank()}
                runOnUiThread { if(items.isEmpty()) toast("Model list empty") else AlertDialog.Builder(this).setTitle("Select model").setItems(items.toTypedArray()){_,i-> prefs.edit().putString("model",items[i]).apply(); showProviders() }.show() }
            } catch(e:Exception){ runOnUiThread { toast("Model load failed: "+e.message) } } }
        }))
        add(c,btn("TEST CONNECTION",{
            ex.execute { try { request(base.text.toString().trimEnd('/')+"/models",key.text.toString().trim(),null); runOnUiThread{toast("Connected ✓")} }
                catch(e:Exception){runOnUiThread{toast("Connection failed: "+e.message)}} }
        }))
        add(c,btn("← HOME",::showHome))
    }
    private fun showImage(){
        val c=root("Agnes Image Studio")
        val prompt=field("Describe your image…","",true)
        val modelField=field("Image model","agnes-image-2.5-flash")
        val key=field("Agnes API key",prefs.getString("agnes_key","") ?: "")
        add(c,label("Agnes image generation • API key local private storage mein save hoti hai.",12f,0xFFB7A8C8.toInt()))
        add(c,prompt); add(c,modelField); add(c,key)
        add(c,btn("SAVE AGNES KEY",{prefs.edit().putString("agnes_key",key.text.toString()).apply();toast("Agnes key saved")}))
        add(c,btn("GENERATE IMAGE",{
            val p=prompt.text.toString().trim(); val k=key.text.toString().trim()
            if(p.isBlank()||k.isBlank()){toast("Prompt aur Agnes key required");return@btn}
            toast("Generating…")
            ex.execute { try {
                val res=request("https://apihub.agnes-ai.com/v1/images/generations",k,JSONObject().put("model",modelField.text.toString().trim()).put("prompt",p).put("n",1).put("size","1024x1024"))
                val url=res.optJSONArray("data")?.optJSONObject(0)?.optString("url").orEmpty()
                runOnUiThread { if(url.isNotBlank()) { val i=Intent(Intent.ACTION_VIEW,android.net.Uri.parse(url)); startActivity(i) } else toast("No image URL in response") }
            } catch(e:Exception){runOnUiThread{toast("Image error: "+e.message)}} }
        }))
        add(c,btn("← HOME",::showHome))
    }
    private fun showApps(){
        val c=root("Phone Apps")
        add(c,label("Installed launchable apps. Tap to open. Android permission and system limits apply.",12f,0xFFB7A8C8.toInt()))
        val pm=packageManager
        val intent=Intent(Intent.ACTION_MAIN,null).addCategory(Intent.CATEGORY_LAUNCHER)
        val apps=pm.queryIntentActivities(intent,PackageManager.MATCH_ALL).sortedBy{it.loadLabel(pm).toString().lowercase()}
        for(info in apps){
            val b=btn("📲  "+info.loadLabel(pm).toString()){ try { startActivity(pm.getLaunchIntentForPackage(info.activityInfo.packageName)) } catch(_:Exception){toast("Cannot open app")} }
            add(c,b)
        }
        add(c,btn("← HOME",::showHome))
    }
    private fun showGodot(){
        val c=root("Godot Game Studio")
        add(c,label("Prompt se Godot project create/build karne ka module. Is feature ko chalane ke liye Render backend + Godot export templates connect karne honge.",14f))
        val backend=field("Render backend URL",prefs.getString("backend","") ?: "")
        val prompt=field("Game idea…","Create a 3D open-world sci-fi game",true)
        add(c,backend); add(c,prompt)
        add(c,btn("SAVE BACKEND URL",{prefs.edit().putString("backend",backend.text.toString().trim()).apply();toast("Backend URL saved")}))
        add(c,btn("BACKEND STATUS",{
            val u=backend.text.toString().trim()
            if(u.isBlank()){toast("Render URL add karo");return@btn}
            ex.execute { try { val conn=URL(u.trimEnd('/')+"/health").openConnection() as HttpURLConnection; conn.connectTimeout=10000; val ok=conn.responseCode in 200..299; runOnUiThread{toast(if(ok) "Backend online ✓" else "Backend HTTP "+conn.responseCode)} }
                catch(e:Exception){runOnUiThread{toast("Backend unavailable: "+e.message)}} }
        }))
        add(c,btn("← HOME",::showHome))
    }
    private fun showSkins(){
        val c=root("Skins & Appearance")
        for(t in themes) add(c,btn(if(prefs.getString("skin","NEON PURPLE")==t.first) "✓  "+t.first else t.first){prefs.edit().putString("skin",t.first).apply();showSkins()})
        add(c,btn("← HOME",::showHome))
    }
    private fun showAbout(){
        val c=root("About FRIDAY")
        add(c,label("FRIDAY assistant APK. Chat uses your selected OpenAI-compatible provider. Agnes is used for image generation. Phone Apps lists apps that Android allows this app to launch."))
        add(c,label("\nAccessibility / deep phone automation is not active in this build. Godot project generation needs the separate Render build backend."))
        add(c,btn("← HOME",::showHome))
    }
    private fun request(url:String,key:String,body:JSONObject?):JSONObject{
        val conn=(URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod=if(body==null) "GET" else "POST"; connectTimeout=20000; readTimeout=120000
            setRequestProperty("Authorization","Bearer $key"); setRequestProperty("Content-Type","application/json")
            if(body!=null) doOutput=true
        }
        if(body!=null) conn.outputStream.use{it.write(body.toString().toByteArray(Charsets.UTF_8))}
        val code=conn.responseCode; val stream=if(code in 200..299) conn.inputStream else conn.errorStream
        val raw=stream.bufferedReader().use{it.readText()}; conn.disconnect()
        if(code !in 200..299) throw IllegalStateException("HTTP $code: "+raw.take(300))
        return JSONObject(raw)
    }
    private fun toast(s:String)=Toast.makeText(this,s,Toast.LENGTH_LONG).show()
    override fun onDestroy(){ex.shutdownNow();super.onDestroy()}
}
