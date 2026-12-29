package com.jarvis.offline

import android.Manifest
import android.app.Activity
import android.content.pm.PackageManager
import android.os.Bundle
import android.graphics.Color
import android.view.Gravity
import android.view.View
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.BitmapFactory
import android.view.ViewGroup
import android.widget.*
import android.content.Intent
import android.provider.Settings
import org.json.JSONObject
import org.json.JSONArray
import org.vosk.Model
import org.vosk.Recognizer
import org.vosk.android.RecognitionListener
import org.vosk.android.SpeechService
import org.vosk.android.StorageService
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.os.Handler
import android.os.Looper
import java.io.File
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.util.zip.ZipInputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executors
import android.net.Uri
import android.util.Base64
import android.app.DownloadManager
import android.os.Environment
import android.webkit.CookieManager
import android.webkit.DownloadListener
import android.webkit.WebChromeClient
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.app.AlertDialog
import android.content.Context
import android.webkit.URLUtil

class MainActivity : Activity(), TextToSpeech.OnInitListener, RecognitionListener {
    private var tts: TextToSpeech? = null
    private var speechService: SpeechService? = null
    private var model: Model? = null
    private var recognizer: Recognizer? = null
    private val executor = Executors.newSingleThreadExecutor()
    private lateinit var status: TextView
    private lateinit var homeStatus: TextView
    private lateinit var transcript: TextView
    private var chatMessagesContainer: LinearLayout? = null
    private lateinit var homeChatMessages: LinearLayout
    private var chatScrollView: ScrollView? = null
    private lateinit var homeChatScroll: ScrollView
    private lateinit var input: EditText
    private lateinit var homeRoot: LinearLayout
    private var inConversationScreen = false
    private lateinit var language: Spinner
    private lateinit var modeButton: Button
    private lateinit var aiEngine: Spinner
    private var selectedAttachmentUri: Uri? = null
    private var selectedAttachmentName: String = ""
    private var selectedAttachmentMime: String = ""
    private var torchOn = false
    private lateinit var apiKeyInput: EditText
    private var onlineMode = true
    private val chatHistory = mutableListOf<Pair<String, String>>()
    private val longMemory = mutableListOf<String>()
    private var selected = "fa"
    private var lightTheme = false
    private var modelReady = false
    @Volatile private var voiceConversation = false
    private val mainHandler = Handler(Looper.getMainLooper())

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        lightTheme = getSharedPreferences("jarvis", MODE_PRIVATE).getBoolean("light_theme", false)
        val pageBg = if (lightTheme) Color.rgb(246, 246, 248) else Color.rgb(12, 12, 16)
        window.statusBarColor = if (lightTheme) Color.rgb(232, 232, 236) else Color.rgb(12, 12, 16)
        window.navigationBarColor = pageBg
        tts = TextToSpeech(this, this)
        loadLongMemory()

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(20, 20, 20, 16)
            gravity = Gravity.CENTER_HORIZONTAL
            setBackgroundColor(pageBg)
        }
        val title = TextView(this).apply {
            text = "J.A.R.V.I.S"
            textSize = 30f
            gravity = Gravity.CENTER
            setTextColor(Color.rgb(255, 145, 0))
            setPadding(0, 8, 0, 8)
        }
        status = TextView(this).apply {
            text = "مدل گفتار را انتخاب و آماده کنید"
            textSize = 15f
            gravity = Gravity.CENTER
            setTextColor(Color.LTGRAY)
            setPadding(0, 8, 0, 8)
        }
        language = Spinner(this).apply {
            adapter = ArrayAdapter(this@MainActivity, android.R.layout.simple_spinner_dropdown_item,
                listOf("فارسی", "English"))
            onItemSelectedListener = object : android.widget.AdapterView.OnItemSelectedListener {
                override fun onNothingSelected(parent: android.widget.AdapterView<*>?) {}
                override fun onItemSelected(parent: android.widget.AdapterView<*>?, view: android.view.View?, position: Int, id: Long) {
                    selected = if (position == 0) "fa" else "en"
                    modelReady = false
                    status.text = if (selected == "fa") "زبان فارسی انتخاب شد؛ مدل را آماده کنید" else "English selected; prepare model"
                }
            }
        }
        val prepare = Button(this).apply {
            text = "آماده‌سازی مدل انتخاب‌شده / Prepare model"
            setOnClickListener { prepareModel() }
        }
        val listen = Button(this).apply {
            text = "شروع شنود آفلاین / Start offline listening"
            setOnClickListener { startOfflineListening() }
        }
        val stop = Button(this).apply {
            text = "توقف شنود / Stop"
            setOnClickListener { stopListening() }
        }
        val voiceChat = Button(this).apply {
            text = "🎙 مکالمه با جارویس / Talk with JARVIS"
            setOnClickListener { showConversationScreen() }
        }
        transcript = TextView(this).apply {
            text = "سلام! من جارویس هستم.\nHello! I am JARVIS."
            textSize = 16f
            gravity = Gravity.CENTER
            setTextColor(Color.WHITE)
            setPadding(8, 14, 8, 14)
        }
        val homeMessages = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(8, 8, 8, 8) }
        chatMessagesContainer = homeMessages
        homeChatMessages = homeMessages
        val scroll = ScrollView(this).apply { addView(homeMessages); chatScrollView = this }
        homeChatScroll = scroll
        input = EditText(this).apply {
            hint = "پیام فارسی یا English message"
            setTextColor(Color.WHITE)
            setHintTextColor(Color.GRAY)
            minLines = 2
            setPadding(12, 8, 12, 8)
            setBackgroundColor(Color.rgb(38, 38, 44))
        }
        val send = Button(this).apply {
            text = "ارسال / Send"
            setOnClickListener {
                val text = input.text.toString().trim()
                if (text.isNotEmpty()) {
                    input.setText("")
                    val attachment = selectedAttachmentUri
                    handleText(text, attachment)
                    selectedAttachmentUri = null
                    selectedAttachmentName = ""
                    selectedAttachmentMime = ""
                }
            }
        }
        val header = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        val menu = Button(this).apply { text = "⋮"; textSize = 26f; isAllCaps = false; setOnClickListener { showSettingsScreen() } }
        header.addView(title, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        header.addView(menu, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        root.addView(header)
        root.addView(status)
        val modeStrip = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setPadding(0, 4, 0, 8) }
        fun modeTab(label: String, action: () -> Unit) {
            val tab = Button(this).apply { text = label; textSize = 11f; isAllCaps = false; setTextColor(Color.rgb(255, 170, 55)); setBackgroundColor(Color.rgb(34, 28, 22)); setOnClickListener { action() } }
            modeStrip.addView(tab, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { marginEnd = 5 })
        }
        modeTab("آفلاین / آنلاین") { if (::modeButton.isInitialized) modeButton.performClick() }
        modeTab("وب") { openJarvisBrowser() }
        modeTab("بازی مار") { showSnakeGame() }
        modeTab("دایناسور JARVIS") { showDinoGame() }
        modeTab("دانلودر") { showDirectDownloadDialog() }
        val modeScroll = HorizontalScrollView(this).apply { isHorizontalScrollBarEnabled = false; addView(modeStrip) }
        root.addView(modeScroll, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        onlineMode = getSharedPreferences("jarvis", MODE_PRIVATE).getBoolean("online_mode", true)
        modeButton = Button(this).apply {
            setOnClickListener {
                onlineMode = !onlineMode
                getSharedPreferences("jarvis", MODE_PRIVATE).edit().putBoolean("online_mode", onlineMode).apply()
                updateModeButton()
                status.text = if (onlineMode) "حالت آنلاین فعال شد؛ در صورت نبود اینترنت، فرمان‌های آفلاین کار می‌کنند." else "حالت آفلاین فعال شد؛ درخواست اینترنتی ارسال نمی‌شود."
            }
        }
        updateModeButton()
        aiEngine = Spinner(this).apply {
            adapter = ArrayAdapter(this@MainActivity, android.R.layout.simple_spinner_dropdown_item,
                listOf("خودکار و رایگان (مدل آزاد)", "GPT / OpenAI (احتمالاً پولی)", "Claude / Anthropic (پولی)", "DeepSeek (احتمالاً پولی)"))
            val savedEngine = getSharedPreferences("jarvis", MODE_PRIVATE).getInt("ai_engine", 0)
            setSelection(savedEngine.coerceIn(0, 3))
            onItemSelectedListener = object : android.widget.AdapterView.OnItemSelectedListener {
                override fun onNothingSelected(parent: android.widget.AdapterView<*>?) {}
                override fun onItemSelected(parent: android.widget.AdapterView<*>?, view: android.view.View?, position: Int, id: Long) {
                    getSharedPreferences("jarvis", MODE_PRIVATE).edit().putInt("ai_engine", position).apply()
                }
            }
        }
        apiKeyInput = EditText(this).apply {
            hint = "کلید OpenRouter (اختیاری)"
            setTextColor(Color.WHITE)
            setHintTextColor(Color.GRAY)
            inputType = android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD
            setSingleLine(true)
            setPadding(12, 8, 12, 8)
            setBackgroundColor(Color.rgb(38, 38, 44))
            setText(getSharedPreferences("jarvis", MODE_PRIVATE).getString("openrouter_key", ""))
        }
        val saveKey = Button(this).apply {
            text = "ذخیره کلید"
            setOnClickListener {
                val key = apiKeyInput.text.toString().trim()
                getSharedPreferences("jarvis", MODE_PRIVATE).edit().putString("openrouter_key", key).apply()
                status.text = if (key.isBlank()) "کلید پاک شد؛ جارویس در حالت آفلاین پاسخ می‌دهد." else "کلید روی همین گوشی ذخیره شد."
            }
        }
        root.addView(modeButton)
        root.addView(voiceChat)
        root.addView(scroll, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        val attach = Button(this).apply {
            text = "📎 افزودن عکس یا فایل"
            setOnClickListener { openAttachmentPicker() }
        }
        root.addView(attach)
        val browser = Button(this).apply {
            text = "🌐 مرورگر داخلی جارویس"
            setOnClickListener { openJarvisBrowser() }
        }
        root.addView(browser)
        val download = Button(this).apply {
            text = "⬇ دانلود با لینک مستقیم"
            setOnClickListener { showDirectDownloadDialog() }
        }
        root.addView(download)
        val downloads = Button(this).apply {
            text = "📂 مشاهده دانلودها"
            setOnClickListener {
                try { startActivity(Intent(DownloadManager.ACTION_VIEW_DOWNLOADS)) }
                catch (_: Exception) { status.text = "مدیر دانلود اندروید در دسترس نیست." }
            }
        }
        root.addView(downloads)
        root.addView(input, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        root.addView(send)
        homeRoot = root
        homeStatus = status
        setContentView(root)
        refreshTranscript(false)

        val needed = mutableListOf<String>()
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) needed.add(Manifest.permission.RECORD_AUDIO)
        if (checkSelfPermission(Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) needed.add(Manifest.permission.CAMERA)
        if (android.os.Build.VERSION.SDK_INT < 29 && checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED) needed.add(Manifest.permission.WRITE_EXTERNAL_STORAGE)
        if (needed.isNotEmpty()) requestPermissions(needed.toTypedArray(), 100)
        status.text = "برای تنظیمات بیشتر، منوی سه‌نقطه را باز کن. برای مکالمه، دکمه گفت‌وگو را بزن."
    }

    private fun showSettingsScreen() {
        val prefs = getSharedPreferences("jarvis", MODE_PRIVATE)
        val page = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(16, 12, 16, 12); setBackgroundColor(if (lightTheme) Color.rgb(246,246,248) else Color.rgb(12,12,16)) }
        val top = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        val heading = TextView(this).apply { text = "JARVIS  •  نسخه 2.2"; textSize = 22f; setTextColor(Color.rgb(255,145,0)) }
        val back = Button(this).apply { text = "بازگشت"; setOnClickListener { setContentView(homeRoot) } }
        top.addView(heading, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)); top.addView(back); page.addView(top)
        val body = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(4,10,4,10) }
        fun section(name:String) { body.addView(TextView(this).apply { text=name; textSize=16f; setTextColor(Color.rgb(255,145,0)); setPadding(0,12,0,4) }) }
        fun button(name:String, action:()->Unit) { body.addView(Button(this).apply { text=name; isAllCaps=false; setOnClickListener { action() } }) }
        fun info(name:String) { body.addView(TextView(this).apply { text=name; textSize=13f; setTextColor(if(lightTheme) Color.DKGRAY else Color.LTGRAY); setPadding(4,4,4,4) }) }
        section("ظاهر")
        val theme = Spinner(this).apply {
            adapter = ArrayAdapter(this@MainActivity, android.R.layout.simple_spinner_dropdown_item, listOf("تاریک • نارنجی و مشکی", "روشن • سفید و نارنجی"))
            setSelection(if(lightTheme) 1 else 0)
            onItemSelectedListener = object: android.widget.AdapterView.OnItemSelectedListener {
                override fun onNothingSelected(parent:android.widget.AdapterView<*>?) {}
                override fun onItemSelected(parent:android.widget.AdapterView<*>?, view:View?, position:Int, id:Long) {
                    val chosen = position == 1
                    if(chosen != lightTheme) { lightTheme=chosen; prefs.edit().putBoolean("light_theme",lightTheme).apply(); window.statusBarColor=if(lightTheme) Color.rgb(232,232,236) else Color.rgb(12,12,16); window.navigationBarColor=if(lightTheme) Color.rgb(246,246,248) else Color.rgb(12,12,16); showSettingsScreen() }
                }
            }
        }; body.addView(theme)
        section("زبان")
        val lang = Spinner(this).apply {
            adapter = ArrayAdapter(this@MainActivity, android.R.layout.simple_spinner_dropdown_item, listOf("فارسی", "English", "تشخیص خودکار (آزمایشی)"))
            setSelection(prefs.getInt("language_pref",0).coerceIn(0,2))
            onItemSelectedListener = object: android.widget.AdapterView.OnItemSelectedListener {
                override fun onNothingSelected(parent:android.widget.AdapterView<*>?) {}
                override fun onItemSelected(parent:android.widget.AdapterView<*>?, view:View?, position:Int, id:Long) { prefs.edit().putInt("language_pref",position).apply(); selected=if(position==1) "en" else "fa"; if(::language.isInitialized) language.setSelection(if(selected=="fa") 0 else 1) }
            }
        }; body.addView(lang)
        section("صدا")
        button("نصب یا انتخاب صدای گفتار گوشی") { try { startActivity(Intent(TextToSpeech.Engine.ACTION_INSTALL_TTS_DATA)) } catch (_:Exception) { startActivity(Intent("com.android.settings.TTS_SETTINGS")) } }
        info("صدای گفتار نصب‌شده")
        val availableVoices = (tts?.voices ?: emptySet()).toList().sortedBy { it.name }
        val voiceSpinner = Spinner(this).apply {
            adapter = ArrayAdapter(this@MainActivity, android.R.layout.simple_spinner_dropdown_item, listOf("صدای پیش‌فرض گوشی") + availableVoices.map { it.name })
            val currentVoice = tts?.voice?.name
            setSelection((availableVoices.indexOfFirst { it.name == currentVoice } + 1).coerceAtLeast(0))
            onItemSelectedListener = object: android.widget.AdapterView.OnItemSelectedListener {
                override fun onNothingSelected(parent:android.widget.AdapterView<*>?) {}
                override fun onItemSelected(parent:android.widget.AdapterView<*>?, view:View?, position:Int, id:Long) { if(position>0 && position-1<availableVoices.size) try { tts?.voice=availableVoices[position-1] } catch (_:Exception) {} }
            }
        }; body.addView(voiceSpinner)
        info("سرعت گفتار")
        val speed=SeekBar(this).apply { max=15; progress=prefs.getInt("tts_speed",7); setOnSeekBarChangeListener(object:SeekBar.OnSeekBarChangeListener { override fun onProgressChanged(sb:SeekBar?,v:Int,user:Boolean){if(user){prefs.edit().putInt("tts_speed",v).apply(); tts?.setSpeechRate(0.5f+v/10f)}}; override fun onStartTrackingTouch(sb:SeekBar?){}; override fun onStopTrackingTouch(sb:SeekBar?){} }) }; body.addView(speed)
        info("بلندی صدا")
        val volume=SeekBar(this).apply { max=100; progress=prefs.getInt("tts_volume",100); setOnSeekBarChangeListener(object:SeekBar.OnSeekBarChangeListener { override fun onProgressChanged(sb:SeekBar?,v:Int,user:Boolean){if(user)prefs.edit().putInt("tts_volume",v).apply()}; override fun onStartTrackingTouch(sb:SeekBar?){}; override fun onStopTrackingTouch(sb:SeekBar?){} }) }; body.addView(volume)
        section("حالت اتصال")
        button(if (onlineMode) "🌐 آنلاین روشن است — تغییر به آفلاین" else "📴 آفلاین روشن است — تغییر به آنلاین") {
            onlineMode = !onlineMode
            prefs.edit().putBoolean("online_mode", onlineMode).apply()
            updateModeButton()
            showSettingsScreen()
        }
        section("موتور هوش مصنوعی")
        val settingsEngine = Spinner(this).apply {
            adapter = ArrayAdapter(this@MainActivity, android.R.layout.simple_spinner_dropdown_item,
                listOf("خودکار و رایگان (مدل آزاد)", "GPT / OpenAI (احتمالاً پولی)", "Claude / Anthropic (پولی)", "DeepSeek (احتمالاً پولی)"))
            setSelection(prefs.getInt("ai_engine", 0).coerceIn(0, 3))
            onItemSelectedListener = object: android.widget.AdapterView.OnItemSelectedListener {
                override fun onNothingSelected(parent:android.widget.AdapterView<*>?) {}
                override fun onItemSelected(parent:android.widget.AdapterView<*>?, view:View?, position:Int, id:Long) {
                    prefs.edit().putInt("ai_engine", position).apply()
                    if (::aiEngine.isInitialized) aiEngine.setSelection(position)
                }
            }
        }
        body.addView(settingsEngine)
        button("⇄ تغییر موتور هوش مصنوعی") { settingsEngine.setSelection((settingsEngine.selectedItemPosition + 1) % 4) }
        button("آماده‌سازی مدل گفتار آفلاین") { prepareModel() }
        button("شروع شنود آفلاین") { startOfflineListening() }
        button("توقف شنود") { stopListening() }
        button("نمایش حافظه جارویس") { showMemory() }
        button("تنظیمات VPN گوشی") {
            try { startActivity(Intent(Settings.ACTION_VPN_SETTINGS)) }
            catch (_: Exception) { Toast.makeText(this, "تنظیمات VPN در این گوشی در دسترس نیست.", Toast.LENGTH_LONG).show() }
        }
        section("هوش مصنوعی و اتصال")
        info("کلید API فقط روی همین گوشی ذخیره می‌شود؛ آن را برای دیگران ارسال نکن.")
        val settingsKey = EditText(this).apply { hint="OpenRouter API Key"; inputType=android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD; setSingleLine(true); setText(prefs.getString("openrouter_key", "")); setTextColor(if(lightTheme) Color.BLACK else Color.WHITE); setHintTextColor(Color.GRAY) }; body.addView(settingsKey)
        button("ذخیره کلید API") { prefs.edit().putString("openrouter_key",settingsKey.text.toString().trim()).apply(); if(::apiKeyInput.isInitialized) apiKeyInput.setText(settingsKey.text.toString().trim()); Toast.makeText(this,"کلید API ذخیره شد.",Toast.LENGTH_SHORT).show() }
        button("تست واقعی اتصال به سرویس") {
            val key=settingsKey.text.toString().trim()
            if(key.isBlank()) Toast.makeText(this,"ابتدا کلید API را وارد و ذخیره کن.",Toast.LENGTH_LONG).show()
            else {
                val engineId=when(if(::aiEngine.isInitialized) aiEngine.selectedItemPosition else prefs.getInt("ai_engine",0)){1->"openai/gpt-4o-mini";2->"anthropic/claude-haiku-5.5";3->"deepseek/deepseek-chat";else->"openrouter/free"}
                Toast.makeText(this,"در حال آزمایش اتصال…",Toast.LENGTH_SHORT).show()
                executor.execute { try { askOpenRouter(key,"Reply with OK only.",engineId,null,""); runOnUiThread { Toast.makeText(this,"اتصال موفق بود.",Toast.LENGTH_LONG).show() } } catch(e:Exception) { runOnUiThread { Toast.makeText(this,"اتصال ناموفق: ${e.message}",Toast.LENGTH_LONG).show() } } }
            }
        }
        section("حریم خصوصی")
        button("پاک‌کردن تاریخچه مکالمه") { chatHistory.clear(); longMemory.clear(); saveLongMemory(); saveChatHistory(); refreshTranscript(false); Toast.makeText(this,"تاریخچه مکالمه پاک شد.",Toast.LENGTH_SHORT).show() }
        button("پاک‌کردن کلید API ذخیره‌شده") { prefs.edit().remove("openrouter_key").apply(); if(::apiKeyInput.isInitialized) apiKeyInput.setText(""); Toast.makeText(this,"کلید API پاک شد.",Toast.LENGTH_SHORT).show() }
        section("دسترسی‌ها و عملکرد")
        button("مدیریت مجوزهای برنامه") { startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName"))) }
        val low=CheckBox(this).apply { text="حالت کم‌مصرف برای گوشی ضعیف"; setTextColor(if(lightTheme) Color.DKGRAY else Color.LTGRAY); isChecked=prefs.getBoolean("low_power",true); setOnCheckedChangeListener { _,checked -> prefs.edit().putBoolean("low_power",checked).apply() } }; body.addView(low)
        section("درباره")
        info("JARVIS 2.2")
        body.addView(TextView(this).apply {
            text = "YASIN MK"
            gravity = Gravity.CENTER
            textSize = 15f
            setTextColor(Color.rgb(255,145,0))
            setPadding(0, 34, 0, 30)
        })
        page.addView(ScrollView(this).apply { isFillViewport = true; addView(body) }, LinearLayout.LayoutParams(-1,0,1f))
        setContentView(page)
    }

    private fun showConversationScreen() {
        inConversationScreen = true
        voiceConversation = false
        speechService?.stop()
        val page = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(16, 12, 16, 16)
            setBackgroundColor(Color.rgb(5, 6, 9))
        }
        val top = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val back = Button(this).apply {
            text = "‹ بازگشت"
            setOnClickListener {
                voiceConversation = false
                speechService?.stop()
                inConversationScreen = false
                status = homeStatus
                chatScrollView = homeChatScroll
                chatMessagesContainer = homeChatMessages
                setContentView(homeRoot)
            }
        }
        val heading = TextView(this).apply {
            text = "J.A.R.V.I.S  •  مکالمه زنده"
            textSize = 19f
            gravity = Gravity.CENTER
            setTextColor(Color.rgb(255, 145, 0))
        }
        top.addView(back, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        top.addView(heading, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        val hero = ImageView(this).apply {
            setImageResource(R.drawable.jarvis_orb)
            scaleType = ImageView.ScaleType.FIT_CENTER
            contentDescription = "هسته نورانی جارویس"
        }
        val heroParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 2f)
        heroParams.topMargin = 8
        heroParams.bottomMargin = 8
        val conversationStatus = TextView(this).apply {
            text = if (modelReady) "برای صحبت، دکمه میکروفون را بزن؛ یا پیام تایپ کن." else "ابتدا از صفحه اصلی مدل گفتار را آماده کن؛ فعلاً می‌توانی تایپ کنی."
            textSize = 14f
            gravity = Gravity.CENTER
            setTextColor(Color.LTGRAY)
            setPadding(8, 8, 8, 8)
        }
        status = conversationStatus
        transcript = TextView(this).apply { text = ""; visibility = View.GONE }
        val messageList = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(8, 8, 8, 8) }
        chatMessagesContainer = messageList
        val chatScroll = ScrollView(this).apply {
            addView(messageList)
            setBackgroundColor(Color.rgb(20, 20, 25))
            isFillViewport = true
            chatScrollView = this
        }
        val chatParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 5f)
        chatParams.topMargin = 6
        chatParams.bottomMargin = 8
        input = EditText(this).apply {
            hint = "پیامت را بنویس… / Type a message"
            setTextColor(Color.WHITE)
            setHintTextColor(Color.GRAY)
            minLines = 1
            maxLines = 4
            setPadding(12, 10, 12, 10)
            setBackgroundColor(Color.rgb(38, 38, 44))
        }
        val controls = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val mic = Button(this).apply {
            text = "🎙 صحبت"
            setOnClickListener {
                if (voiceConversation) {
                    voiceConversation = false
                    stopListening()
                    text = "🎙 صحبت"
                    status.text = "میکروفون متوقف شد؛ می‌توانی تایپ کنی."
                } else if (!modelReady || model == null) {
                    status.text = "مدل گفتار آماده نیست؛ از صفحه اصلی آن را آماده کن یا پیام تایپ کن."
                } else {
                    voiceConversation = true
                    text = "⏹ توقف"
                    status.text = "جارویس گوش می‌دهد…"
                    startOfflineListening()
                }
            }
        }
        val send = Button(this).apply {
            text = "ارسال ➤"
            setOnClickListener {
                val message = input.text.toString().trim()
                if (message.isNotEmpty()) {
                    input.setText("")
                    handleText(message, selectedAttachmentUri)
                    selectedAttachmentUri = null
                }
            }
        }
        val attach = Button(this).apply { text = "📎"; contentDescription = "افزودن عکس یا فایل"; setOnClickListener { openAttachmentPicker() } }
        controls.addView(attach, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 0.7f))
        controls.addView(mic, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        controls.addView(send, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        page.addView(top)
        page.addView(hero, heroParams)
        page.addView(conversationStatus)
        page.addView(chatScroll, chatParams)
        page.addView(input, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        page.addView(controls)
        setContentView(page)
        refreshTranscript(false)
    }

    @Deprecated("Deprecated in Android API")
    override fun onBackPressed() {
        if (inConversationScreen) {
            voiceConversation = false
            speechService?.stop()
            inConversationScreen = false
            status = homeStatus
            chatScrollView = homeChatScroll
            chatMessagesContainer = homeChatMessages
            setContentView(homeRoot)
        } else {
            super.onBackPressed()
        }
    }

    private fun showSnakeGame() {
        val prefs=getSharedPreferences("jarvis", MODE_PRIVATE); val game=SnakeGameView(this)
        val layout=LinearLayout(this).apply { orientation=LinearLayout.VERTICAL; setPadding(10,10,10,10); setBackgroundColor(Color.rgb(8,10,12)) }
        val heading=TextView(this).apply { text="JARVIS • بازی مار | رکورد: ${prefs.getInt("snake_best",0)}"; gravity=Gravity.CENTER; textSize=18f; setTextColor(Color.rgb(255,150,20)); setPadding(4,8,4,8) }
        val difficulty=Spinner(this).apply { adapter=ArrayAdapter(this@MainActivity,android.R.layout.simple_spinner_dropdown_item,listOf("آسان","متوسط","سخت")); setSelection(prefs.getInt("snake_difficulty",1).coerceIn(0,2)); onItemSelectedListener=object:android.widget.AdapterView.OnItemSelectedListener { override fun onNothingSelected(parent:android.widget.AdapterView<*>?){}; override fun onItemSelected(parent:android.widget.AdapterView<*>?,view:View?,position:Int,id:Long){prefs.edit().putInt("snake_difficulty",position).apply();game.setDifficulty(position)} } }
        val hint=TextView(this).apply { text="سختی را انتخاب کن و START بزن؛ برای چرخش، روی صفحه بکش."; gravity=Gravity.CENTER; setTextColor(Color.LTGRAY) }
        val start=Button(this).apply { text="▶ START"; setOnClickListener { game.restart() } }
        layout.addView(heading); layout.addView(difficulty); layout.addView(hint); layout.addView(game,LinearLayout.LayoutParams(-1,0,1f)); layout.addView(start)
        val dialog=AlertDialog.Builder(this).setView(layout).setNegativeButton("بستن",null).create()
        game.onScore={score->val best=maxOf(score,prefs.getInt("snake_best",0));prefs.edit().putInt("snake_best",best).apply();heading.text="امتیاز: $score  •  رکورد: $best"}
        dialog.setOnDismissListener{game.stop()};dialog.show();dialog.window?.setLayout((resources.displayMetrics.widthPixels*.96f).toInt(),(resources.displayMetrics.heightPixels*.82f).toInt())
    }

    private fun showDinoGame() {
        val prefs=getSharedPreferences("jarvis", MODE_PRIVATE); val game=DinoGameView(this)
        val layout=LinearLayout(this).apply { orientation=LinearLayout.VERTICAL; setPadding(10,10,10,10); setBackgroundColor(Color.rgb(8,10,12)) }
        val heading=TextView(this).apply { text="JARVIS RUN • رکورد: ${prefs.getInt("dino_best",0)}"; gravity=Gravity.CENTER; textSize=18f; setTextColor(Color.rgb(255,150,20)); setPadding(4,8,4,8) }
        val hint=TextView(this).apply { text="مثل بازی دایناسور کروم؛ برای پرش روی صفحه یا دکمه پرش بزن."; gravity=Gravity.CENTER; setTextColor(Color.LTGRAY) }
        val start=Button(this).apply { text="▶ START"; setOnClickListener { game.startGame() } }; val jump=Button(this).apply { text="پرش"; setOnClickListener { game.jump() } }
        layout.addView(heading);layout.addView(hint);layout.addView(game,LinearLayout.LayoutParams(-1,0,1f));layout.addView(start);layout.addView(jump)
        val dialog=AlertDialog.Builder(this).setView(layout).setNegativeButton("بستن",null).create()
        game.onScore={score->val best=maxOf(score,prefs.getInt("dino_best",0));prefs.edit().putInt("dino_best",best).apply();heading.text="امتیاز: $score  •  رکورد: $best"}
        dialog.setOnDismissListener{game.stop()};dialog.show();dialog.window?.setLayout((resources.displayMetrics.widthPixels*.96f).toInt(),(resources.displayMetrics.heightPixels*.82f).toInt())
    }

    private fun normalizeWebUrl(raw: String): String {
        val value = raw.trim()
        if (value.isBlank()) return "https://www.google.com"
        if (value.startsWith("http://", true) || value.startsWith("https://", true)) return value
        if (value.contains(" ")) return "https://www.google.com/search?q=" + Uri.encode(value)
        return "https://$value"
    }

    private fun openJarvisBrowser(initialUrl: String = "https://www.google.com") {
        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(12, 8, 12, 8)
            setBackgroundColor(Color.rgb(18, 18, 22))
        }
        val address = EditText(this).apply {
            setSingleLine(true)
            hint = "آدرس سایت یا عبارت جست‌وجو"
            setTextColor(Color.WHITE)
            setHintTextColor(Color.GRAY)
            setText(initialUrl)
            setBackgroundColor(Color.rgb(38, 38, 44))
        }
        val controls = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        val go = Button(this).apply { text = "برو" }
        val back = Button(this).apply { text = "بازگشت" }
        val reload = Button(this).apply { text = "بارگذاری" }
        controls.addView(go, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        controls.addView(back, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        controls.addView(reload, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        val web = WebView(this)
        web.setBackgroundColor(Color.WHITE)
        web.settings.javaScriptEnabled = true
        web.settings.domStorageEnabled = true
        web.settings.loadsImagesAutomatically = true
        web.settings.javaScriptCanOpenWindowsAutomatically = false
        web.settings.mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
        web.webViewClient = object : WebViewClient() {
            override fun onPageFinished(view: WebView?, url: String?) {
                if (!url.isNullOrBlank()) address.setText(url)
            }
        }
        web.webChromeClient = WebChromeClient()
        web.setDownloadListener(DownloadListener { url, userAgent, contentDisposition, mimeType, _ ->
            enqueueDownload(url, userAgent, contentDisposition, mimeType)
        })
        go.setOnClickListener { web.loadUrl(normalizeWebUrl(address.text.toString())) }
        address.setOnEditorActionListener { _, _, _ -> web.loadUrl(normalizeWebUrl(address.text.toString())); true }
        back.setOnClickListener { if (web.canGoBack()) web.goBack() }
        reload.setOnClickListener { web.reload() }
        container.addView(address, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        container.addView(controls)
        container.addView(web, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        val dialog = AlertDialog.Builder(this).setTitle("JARVIS Browser")
            .setView(container).setNegativeButton("بستن", null).create()
        dialog.setOnDismissListener { web.stopLoading(); web.destroy() }
        dialog.show()
        dialog.window?.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, (resources.displayMetrics.heightPixels * 0.88f).toInt())
        web.loadUrl(normalizeWebUrl(initialUrl))
    }

    private fun showDirectDownloadDialog() {
        val field = EditText(this).apply {
            hint = "https://example.com/file.zip"
            setTextColor(Color.WHITE)
            setHintTextColor(Color.GRAY)
            setSingleLine(true)
        }
        AlertDialog.Builder(this).setTitle("دانلود با لینک مستقیم")
            .setMessage("لینک مستقیم فایل را وارد کن. برای ویدئوهای محافظت‌شده یا لینک‌های نیازمند ورود ممکن است دانلود ممکن نباشد.")
            .setView(field)
            .setPositiveButton("شروع دانلود") { _, _ ->
                val link = field.text.toString().trim()
                if (link.startsWith("http://", true) || link.startsWith("https://", true)) {
                    enqueueDownload(link, "JARVIS Android", null, null)
                } else status.text = "لطفاً یک لینک معتبر http یا https وارد کن."
            }
            .setNeutralButton("بازکردن در مرورگر") { _, _ -> openJarvisBrowser(normalizeWebUrl(field.text.toString())) }
            .setNegativeButton("انصراف", null).show()
    }

    private fun enqueueDownload(url: String, userAgent: String?, contentDisposition: String?, mimeType: String?) {
        try {
            if (!url.startsWith("http://", true) && !url.startsWith("https://", true)) {
                status.text = "این نوع لینک برای دانلود مستقیم پشتیبانی نمی‌شود."
                return
            }
            val fileName = URLUtil.guessFileName(url, contentDisposition, mimeType)
                .replace(Regex("[\\\\/:*?\\\"<>|]"), "_").take(120)
            val request = DownloadManager.Request(Uri.parse(url)).apply {
                setTitle(fileName)
                setDescription("دانلود توسط JARVIS")
                setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
                setAllowedOverMetered(true)
                setAllowedOverRoaming(false)
                setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, fileName)
                if (!userAgent.isNullOrBlank()) addRequestHeader("User-Agent", userAgent)
                val cookie = CookieManager.getInstance().getCookie(url)
                if (!cookie.isNullOrBlank()) addRequestHeader("Cookie", cookie)
                addRequestHeader("Accept", "*/*")
            }
            val manager = getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
            manager.enqueue(request)
            status.text = "دانلود شروع شد: $fileName — وضعیت را از اعلان‌ها یا بخش دانلودها ببین."
            Toast.makeText(this, "دانلود به مدیر دانلود اندروید سپرده شد", Toast.LENGTH_LONG).show()
        } catch (e: Exception) {
            status.text = "شروع دانلود ناموفق بود: ${e.message ?: "خطای نامشخص"}"
        }
    }

    private fun openAttachmentPicker() {
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "*/*"
            putExtra(Intent.EXTRA_MIME_TYPES, arrayOf("image/*", "application/pdf", "text/plain", "text/markdown", "text/csv"))
        }
        startActivityForResult(intent, 202)
    }

    @Deprecated("Legacy callback kept for compatibility with the current Activity")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == 202 && resultCode == RESULT_OK) {
            val uri = data?.data ?: return
            selectedAttachmentUri = uri
            selectedAttachmentMime = contentResolver.getType(uri) ?: "application/octet-stream"
            selectedAttachmentName = queryDisplayName(uri) ?: "attachment"
            status.text = "پیوست انتخاب شد: $selectedAttachmentName — حالا پیام را بنویس و ارسال کن."
        }
    }

    private fun queryDisplayName(uri: Uri): String? {
        return contentResolver.query(uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) c.getString(0) else null
        }
    }

    private fun prepareModel() {
        val isPersian = selected == "fa"
        val folderName = if (isPersian) "vosk-model-small-fa-0.42" else "vosk-model-small-en-us-0.15"
        val modelUrl = if (isPersian)
            "https://alphacephei.com/vosk/models/vosk-model-small-fa-0.42.zip"
        else
            "https://alphacephei.com/vosk/models/vosk-model-small-en-us-0.15.zip"
        val modelsDir = File(filesDir, "models")
        val modelDir = File(modelsDir, folderName)
        status.text = if (isPersian) "در حال بررسی مدل فارسی..." else "Checking English model..."
        executor.execute {
            try {
                modelsDir.mkdirs()
                if (!isValidModel(modelDir)) {
                    runOnUiThread {
                        status.text = if (isPersian) "مدل فارسی در حال دانلود است؛ اینترنت را روشن نگه دار..." else "Downloading English model; keep internet on..."
                    }
                    downloadAndExtractModel(modelUrl, folderName, modelDir)
                }
                runOnUiThread { status.text = if (isPersian) "مدل دانلود شد؛ در حال بارگذاری..." else "Model downloaded; loading..." }
                val loaded = Model(modelDir.absolutePath)
                val newRecognizer = Recognizer(loaded, 16000.0f)
                runOnUiThread {
                    speechService?.stop()
                    recognizer?.close()
                    model?.close()
                    model = loaded
                    recognizer = newRecognizer
                    modelReady = true
                    status.text = if (isPersian) "مدل فارسی آماده است؛ از این به بعد آفلاین کار می‌کند." else "English model ready; it will work offline from now on."
                }
            } catch (e: Exception) {
                runOnUiThread {
                    modelReady = false
                    status.text = "خطا: ${e.message ?: "دانلود یا بارگذاری ناموفق بود"}؛ اینترنت و فضای خالی را بررسی کن."
                }
            }
        }
    }

    private fun isValidModel(dir: File): Boolean {
        return File(dir, "am/final.mdl").isFile && File(dir, "conf/model.conf").isFile
    }

    private fun downloadAndExtractModel(modelUrl: String, folderName: String, destination: File) {
        val zipFile = File(cacheDir, "$folderName.zip")
        val tempDir = File(cacheDir, "${folderName}_extract")
        zipFile.delete()
        deleteRecursively(tempDir)
        tempDir.mkdirs()

        val connection = (URL(modelUrl).openConnection() as HttpURLConnection).apply {
            connectTimeout = 20000
            readTimeout = 30000
            instanceFollowRedirects = true
            requestMethod = "GET"
            setRequestProperty("User-Agent", "JARVIS-Android/1.3")
        }
        try {
            connection.connect()
            if (connection.responseCode !in 200..299) throw Exception("HTTP ${connection.responseCode}")
            BufferedInputStream(connection.inputStream).use { input ->
                FileOutputStream(zipFile).use { output -> input.copyTo(output, 64 * 1024) }
            }
        } finally {
            connection.disconnect()
        }

        ZipInputStream(BufferedInputStream(zipFile.inputStream())).use { zis ->
            var entry = zis.nextEntry
            val rootCanonical = tempDir.canonicalPath + File.separator
            while (entry != null) {
                val outFile = File(tempDir, entry.name)
                if (!outFile.canonicalPath.startsWith(rootCanonical)) throw Exception("Invalid ZIP entry")
                if (entry.isDirectory) {
                    outFile.mkdirs()
                } else {
                    outFile.parentFile?.mkdirs()
                    BufferedOutputStream(FileOutputStream(outFile)).use { output -> zis.copyTo(output, 64 * 1024) }
                }
                zis.closeEntry()
                entry = zis.nextEntry
            }
        }
        val modelRoot = findModelRoot(tempDir) ?: throw Exception("ساختار مدل معتبر نیست")
        deleteRecursively(destination)
        if (!modelRoot.renameTo(destination)) {
            copyDirectory(modelRoot, destination)
        }
        if (!isValidModel(destination)) throw Exception("فایل‌های مدل ناقص هستند")
        zipFile.delete()
        deleteRecursively(tempDir)
    }

    private fun findModelRoot(root: File): File? {
        if (isValidModel(root)) return root
        val children = root.listFiles() ?: return null
        for (child in children) {
            if (child.isDirectory) {
                val found = findModelRoot(child)
                if (found != null) return found
            }
        }
        return null
    }

    private fun copyDirectory(source: File, destination: File) {
        if (source.isDirectory) {
            destination.mkdirs()
            source.listFiles()?.forEach { copyDirectory(it, File(destination, it.name)) }
        } else {
            source.copyTo(destination, overwrite = true)
        }
    }

    private fun deleteRecursively(file: File) {
        if (file.isDirectory) file.listFiles()?.forEach { deleteRecursively(it) }
        file.delete()
    }

    private fun startOfflineListening() {
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), 100)
            return
        }
        if (!modelReady || model == null) {
            status.text = "اول مدل زبان انتخاب‌شده را آماده کن."
            return
        }
        try {
            speechService?.stop()
            speechService?.shutdown()
            speechService = SpeechService(recognizer, 16000.0f)
            speechService?.startListening(this)
            status.text = "در حال شنیدن آفلاین... / Listening offline..."
        } catch (e: Exception) {
            status.text = "خطای میکروفون: ${e.message}"
        }
    }

    private fun stopListening() {
        voiceConversation = false
        speechService?.stop()
        status.text = "شنود متوقف شد / Stopped"
    }

    override fun onPartialResult(hypothesis: String?) {
        if (!hypothesis.isNullOrBlank()) {
            val text = try { JSONObject(hypothesis).optString("partial") } catch (_: Exception) { "" }
            if (text.isNotBlank()) runOnUiThread { status.text = "در حال تشخیص: $text" }
        }
    }

    override fun onResult(hypothesis: String?) {
        val text = try { JSONObject(hypothesis ?: "{}").optString("text") } catch (_: Exception) { "" }
        if (text.isNotBlank()) runOnUiThread {
            if (voiceConversation) speechService?.stop()
            handleText(text)
        }
    }

    override fun onFinalResult(hypothesis: String?) { onResult(hypothesis) }
    override fun onError(exception: Exception?) {
        runOnUiThread { status.text = "خطای تشخیص گفتار: ${exception?.message ?: "نامشخص"}" }
    }
    override fun onTimeout() {
        runOnUiThread {
            if (voiceConversation && modelReady) {
                status.text = "هنوز گوش می‌دهم..."
                mainHandler.postDelayed({ if (voiceConversation) startOfflineListening() }, 350)
            } else status.text = "پایان شنود؛ برای ادامه دوباره شروع کن."
        }
    }

    private fun updateModeButton() {
        modeButton.text = if (onlineMode) "🌐 حالت آنلاین روشن است — برای آفلاین بزن" else "📴 حالت آفلاین روشن است — برای آنلاین بزن"
    }

    private fun addChatMessage(role: String, content: String) {
        synchronized(chatHistory) {
            chatHistory.add(role to content)
        }
        saveChatHistory()
        refreshTranscript(true)
    }

    private fun refreshTranscript(scrollToBottom: Boolean = true) {
        val container = chatMessagesContainer ?: return
        val snapshot = synchronized(chatHistory) { chatHistory.toList() }
        container.removeAllViews()
        if (snapshot.isEmpty()) {
            val welcome = TextView(this).apply {
                text = "سلام! من جارویس هستم.\nچه کمکی از دستم برمی‌آید؟"
                textSize = 15f; setTextColor(Color.LTGRAY); gravity = Gravity.CENTER
                setPadding(18, 22, 18, 22)
            }
            container.addView(welcome, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        } else {
            snapshot.forEach { (role, content) ->
                val user = role == "user"
                val bubble = TextView(this).apply {
                    text = content
                    textSize = 15f
                    setTextColor(Color.WHITE)
                    setPadding(14, 10, 14, 10)
                    setBackgroundColor(if (user) Color.rgb(112, 62, 18) else Color.rgb(39, 41, 48))
                }
                val row = LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = if (user) Gravity.END else Gravity.START
                    setPadding(2, 5, 2, 5)
                    addView(bubble, LinearLayout.LayoutParams((resources.displayMetrics.widthPixels * 0.78f).toInt(), ViewGroup.LayoutParams.WRAP_CONTENT))
                }
                container.addView(row, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
            }
        }
        if (scrollToBottom) chatScrollView?.post { chatScrollView?.fullScroll(View.FOCUS_DOWN) }
    }

    private fun handleText(raw: String, attachmentUri: Uri? = null) {
        addChatMessage("user", if (attachmentUri != null) "📎 $selectedAttachmentName\n$raw" else raw)
        val local = offlineReply(raw)
        if (local != null) {
            addChatMessage("assistant", local)
            speak(local, raw.any { it in 'a'..'z' })
            status.text = "فرمان آفلاین اجرا شد."
            return
        }
        val key = getSharedPreferences("jarvis", MODE_PRIVATE).getString("openrouter_key", "") ?: ""
        if (onlineMode && key.isNotBlank()) {
            addChatMessage("assistant", "در حال فکر کردن... / Thinking...")
            status.text = "در حال اتصال به مدل انتخاب‌شده..."
            val engineId = when (if (::aiEngine.isInitialized) aiEngine.selectedItemPosition else getSharedPreferences("jarvis", MODE_PRIVATE).getInt("ai_engine", 0)) {
                1 -> "openai/gpt-4o-mini"
                2 -> "anthropic/claude-haiku-5.5"
                3 -> "deepseek/deepseek-chat"
                else -> "openrouter/free"
            }
            val attachmentName = selectedAttachmentName
            executor.execute {
                try {
                    val answer = askOpenRouter(key, raw, engineId, attachmentUri, attachmentName)
                    synchronized(chatHistory) {
                        val last = chatHistory.indexOfLast { it.first == "assistant" }
                        if (last >= 0 && chatHistory[last].second.startsWith("در حال فکر کردن")) chatHistory[last] = "assistant" to answer
                        else chatHistory.add("assistant" to answer)
                    }
                    saveChatHistory()
                    runOnUiThread {
                        refreshTranscript(true)
                        speak(answer, raw.any { it in 'a'..'z' })
                        status.text = "پاسخ آنلاین دریافت شد."
                    }
                } catch (e: Exception) {
                    val fallback = offlineReply(raw) ?: "الان به اینترنت وصل نمی‌شوم. می‌توانم ساعت، تاریخ، باتری، تنظیمات و حافظه‌ام را به‌صورت آفلاین مدیریت کنم."
                    synchronized(chatHistory) {
                        val last = chatHistory.indexOfLast { it.first == "assistant" }
                        if (last >= 0 && chatHistory[last].second.startsWith("در حال فکر کردن")) chatHistory[last] = "assistant" to "$fallback\n(پاسخ آفلاین)"
                        else chatHistory.add("assistant" to "$fallback\n(پاسخ آفلاین)")
                    }
                    saveChatHistory()
                    runOnUiThread {
                        refreshTranscript(true)
                        speak(fallback, raw.any { it in 'a'..'z' })
                        status.text = "اتصال ناموفق؛ حالت آفلاین فعال شد."
                    }
                }
            }
        } else {
            val reply = if (attachmentUri != null) "برای بررسی عکس یا فایل، حالت آنلاین و کلید OpenRouter لازم است. اتصال را فعال کن و کلیدت را ذخیره کن." else "برای این سؤال به اتصال هوشمند آنلاین نیاز دارم. فرمان‌های آفلاین را می‌توانم انجام بدهم."
            addChatMessage("assistant", reply)
            speak(reply, raw.any { it in 'a'..'z' })
            status.text = "حالت آفلاین"
        }
    }

    private fun loadLongMemory() {
        val prefs = getSharedPreferences("jarvis", MODE_PRIVATE)
        val saved = prefs.getString("long_memory", "[]") ?: "[]"
        try {
            val array = JSONArray(saved)
            for (i in 0 until array.length()) longMemory.add(array.getString(i))
        } catch (_: Exception) { longMemory.clear() }
        val history = prefs.getString("chat_history", "[]") ?: "[]"
        try {
            val array = JSONArray(history)
            for (i in 0 until array.length()) {
                val item = array.getJSONObject(i)
                chatHistory.add(item.getString("role") to item.getString("content"))
            }
        } catch (_: Exception) { chatHistory.clear() }
    }

    private fun saveLongMemory() {
        val array = JSONArray()
        longMemory.forEach { array.put(it) }
        getSharedPreferences("jarvis", MODE_PRIVATE).edit().putString("long_memory", array.toString()).apply()
    }

    private fun saveChatHistory() {
        val array = JSONArray()
        synchronized(chatHistory) {
            chatHistory.forEach { (role, content) ->
                array.put(JSONObject().put("role", role).put("content", content))
            }
        }
        getSharedPreferences("jarvis", MODE_PRIVATE).edit().putString("chat_history", array.toString()).apply()
    }

    private fun showMemory() {
        val message = if (longMemory.isEmpty()) "حافظه بلندمدت هنوز خالی است." else longMemory.joinToString("\n• ", "• ")
        android.app.AlertDialog.Builder(this).setTitle("حافظه جارویس").setMessage(message)
            .setPositiveButton("باشه", null)
            .setNegativeButton("پاک کردن همه") { _, _ ->
                longMemory.clear(); saveLongMemory(); status.text = "حافظه بلندمدت پاک شد."
            }.show()
    }

    private fun offlineReply(raw: String): String? {
        val prefs = getSharedPreferences("jarvis", MODE_PRIVATE)
        val q = raw.trim().lowercase(Locale.ROOT)
        val english = q.any { it in 'a'..'z' }
        // English words must match whole words, so "hi" does not match "this"
        fun containsAny(vararg words: String) = words.any { w ->
            if (w.all { it.code < 128 }) Regex("(?<![a-z])" + Regex.escape(w) + "(?![a-z])").containsMatchIn(q) else q.contains(w)
        }
        if (q == "فرمان" || q == "فرمان ها" || q == "فرمان‌ها" || q == "چی بلدی" || q == "چه بلدی" ||
            q == "دستورها" || q == "دستور ها" || q == "commands" || q == "list commands" || q == "what can you do") {
            return if (english) "Offline commands I can handle: greetings, time, date and weekday, battery level, Wi-Fi and Bluetooth settings, flashlight, camera, media volume up/down/mute, simple calculator, alarms, display, sound, location, airplane-mode and app settings, memory, coin toss, random number and a short joke. Say 'help' for this list." else
                "این کارها را آفلاین انجام می‌دهم:\n۱. سلام و خداحافظی\n۲. اعلام ساعت، تاریخ و روز هفته\n۳. اعلام درصد باتری\n۴. بازکردن تنظیمات وای‌فای و بلوتوث\n۵. روشن و خاموش‌کردن چراغ‌قوه\n۶. بازکردن دوربین\n۷. زیاد و کم یا بی‌صداکردن صدای رسانه\n۸. ماشین‌حساب ساده\n۹. بازکردن آلارم و تنظیمات گوشی\n۱۰. ذخیره، فراموش‌کردن و نمایش حافظه\n۱۱. پرتاب سکه و شیر یا خط\n۱۲. ساخت عدد تصادفی بین ۱ تا ۱۰۰\n۱۳. گفتن لطیفه کوتاه\n۱۴. بازکردن تنظیمات نمایشگر، صدا، مکان، حالت پرواز و اطلاعات برنامه\n۱۵. بازی مار رکوردی از نوار بالای برنامه\nبرای دیدن این فهرست کافی است بگویی «فرمان»."
        }
        if (containsAny("یادت بمونه", "یاد بگیر", "به خاطر بسپار", "remember that", "remember this")) {
            val value = raw.substringAfter("یادت بمونه", raw.substringAfter("یاد بگیر", raw.substringAfter("به خاطر بسپار", raw.substringAfter("remember that", raw.substringAfter("remember this", ""))))).trim(' ', ':', '،', '.')
            if (value.isBlank()) return if (english) "Tell me what you want me to remember." else "بعد از عبارت «یادت بمونه» چیزی که می‌خواهی ذخیره کنم را بنویس."
            if (longMemory.none { it.equals(value, true) }) longMemory.add(value)
            while (longMemory.size > 100) longMemory.removeAt(0)
            saveLongMemory()
            return if (english) "Saved to my long-term memory." else "ذخیره‌اش کردم؛ در حافظه بلندمدتم می‌ماند."
        }
        if (containsAny("فراموش کن", "حذف از حافظه", "forget this", "forget that")) {
            val value = raw.substringAfter("فراموش کن", raw.substringAfter("حذف از حافظه", raw.substringAfter("forget this", raw.substringAfter("forget that", "")))).trim(' ', ':', '،', '.')
            if (value.isBlank()) return if (english) "Say: forget this, followed by the item." else "بگو «فراموش کن» و بعد موردی را که باید حذف شود بنویس. برای پاک‌کردن همه، از دکمه نمایش حافظه استفاده کن."
            val removed = longMemory.removeAll { it.contains(value, true) }
            saveLongMemory()
            return if (removed) "حذفش کردم." else "چیزی با این عبارت در حافظه پیدا نکردم."
        }
        if (containsAny("حافظه من", "چی یادت", "چی به خاطر", "show memory", "what do you remember")) {
            return if (longMemory.isEmpty()) "هنوز چیزی در حافظه بلندمدتم ذخیره نشده." else "این‌ها را به خاطر دارم:\n" + longMemory.joinToString("\n• ", "• ")
        }
        if (containsAny("شیر یا خط", "پرتاب سکه", "coin toss", "flip a coin")) return if (kotlin.random.Random.nextBoolean()) { if (english) "Heads!" else "شیر آمد!" } else { if (english) "Tails!" else "خط آمد!" }
        if (containsAny("عدد تصادفی", "عدد شانسی", "random number", "pick a number")) return if (english) "Your random number is ${kotlin.random.Random.nextInt(1, 101)}." else "عدد شانسی تو: ${kotlin.random.Random.nextInt(1, 101)}"
        if (containsAny("لطیفه", "جوک", "joke", "tell me a joke")) return if (english) listOf("Why did the computer get cold? It left its Windows open.", "I told my phone a joke. It vibrated.").random() else listOf("به کامپیوتر گفتم یه چیزی بگو؛ گفت: اول منو روشن کن!", "چرا برنامه‌نویس از طبیعت خوشش میاد؟ چون پر از باگ‌های زنده‌ست!").random()
        if (containsAny("سلام", "درود", "hello", "hi", "hey jarvis")) return if (english) "Hello. At your service." else "سلام. در خدمتم."
        if (containsAny("ساعت", "time is it", "what time")) return if (english) "The time is " + SimpleDateFormat("HH:mm", Locale.US).format(Date()) else "ساعت " + SimpleDateFormat("HH:mm", Locale("fa", "IR")).format(Date()) + " است."
        if (containsAny("چند شنبه", "چه روزی", "weekday", "what day")) return if (english) "Today is " + SimpleDateFormat("EEEE", Locale.US).format(Date()) else "امروز " + SimpleDateFormat("EEEE", Locale("fa", "IR")).format(Date()) + " است."
        if (containsAny("تاریخ", "date", "today's date")) return if (english) "Today is " + SimpleDateFormat("EEEE, MMMM d, yyyy", Locale.US).format(Date()) else "امروز " + SimpleDateFormat("yyyy/MM/dd", Locale("fa", "IR")).format(Date()) + " است."
        if (containsAny("باتری", "شارژ", "battery", "battery level")) {
            val battery = registerReceiver(null, android.content.IntentFilter(Intent.ACTION_BATTERY_CHANGED))
            val level = battery?.getIntExtra(android.os.BatteryManager.EXTRA_LEVEL, -1) ?: -1
            val scale = battery?.getIntExtra(android.os.BatteryManager.EXTRA_SCALE, 100) ?: 100
            val percent = if (level >= 0 && scale > 0) level * 100 / scale else -1
            return if (percent >= 0) if (english) "Battery level is $percent percent." else "شارژ باتری $percent درصد است." else "درصد باتری قابل خواندن نیست."
        }
        if (containsAny("تنظیمات وای فای", "تنظیمات وای‌فای", "wifi settings", "wi-fi settings")) {
            startActivity(Intent(Settings.ACTION_WIFI_SETTINGS)); return if (english) "Opening Wi-Fi settings." else "تنظیمات وای‌فای را باز کردم."
        }
        if (containsAny("بلوتوث", "bluetooth")) {
            startActivity(Intent(Settings.ACTION_BLUETOOTH_SETTINGS)); return if (english) "Opening Bluetooth settings." else "تنظیمات بلوتوث را باز کردم."
        }
        if (containsAny("چراغ قوه", "چراغ‌قوه", "flashlight", "torch")) {
            if (checkSelfPermission(Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) {
                requestPermissions(arrayOf(Manifest.permission.CAMERA), 101)
                return if (english) "Please allow camera permission, then repeat the command." else "اجازه دوربین را بده و فرمان را دوباره بگو."
            }
            return try {
                val cameraManager = getSystemService(android.content.Context.CAMERA_SERVICE) as android.hardware.camera2.CameraManager
                val cameraId = cameraManager.cameraIdList.firstOrNull { id ->
                    cameraManager.getCameraCharacteristics(id).get(android.hardware.camera2.CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
                } ?: throw Exception("No flash")
                torchOn = !torchOn
                cameraManager.setTorchMode(cameraId, torchOn)
                if (english) if (torchOn) "Flashlight turned on." else "Flashlight turned off." else if (torchOn) "چراغ‌قوه روشن شد." else "چراغ‌قوه خاموش شد."
            } catch (_: Exception) { if (english) "Could not control the flashlight." else "نتوانستم چراغ‌قوه را کنترل کنم." }
        }
        if (containsAny("صدای گوشی رو زیاد", "صدا رو زیاد", "volume up", "increase volume")) {
            val audio = getSystemService(android.content.Context.AUDIO_SERVICE) as android.media.AudioManager
            audio.adjustStreamVolume(android.media.AudioManager.STREAM_MUSIC, android.media.AudioManager.ADJUST_RAISE, android.media.AudioManager.FLAG_SHOW_UI)
            return if (english) "Media volume increased." else "صدای رسانه بیشتر شد."
        }
        if (containsAny("صدای گوشی رو کم", "صدا رو کم", "volume down", "decrease volume")) {
            val audio = getSystemService(android.content.Context.AUDIO_SERVICE) as android.media.AudioManager
            audio.adjustStreamVolume(android.media.AudioManager.STREAM_MUSIC, android.media.AudioManager.ADJUST_LOWER, android.media.AudioManager.FLAG_SHOW_UI)
            return if (english) "Media volume decreased." else "صدای رسانه کمتر شد."
        }
        if (containsAny("بی صدا", "بی‌صدا", "mute", "silent")) {
            val audio = getSystemService(android.content.Context.AUDIO_SERVICE) as android.media.AudioManager
            audio.adjustStreamVolume(android.media.AudioManager.STREAM_MUSIC, android.media.AudioManager.ADJUST_MUTE, android.media.AudioManager.FLAG_SHOW_UI)
            return if (english) "Media muted." else "صدای رسانه بی‌صدا شد."
        }
        if (containsAny("دوربین", "camera", "open camera")) {
            return try { startActivity(Intent(android.provider.MediaStore.ACTION_IMAGE_CAPTURE)); if (english) "Opening camera." else "دوربین را باز کردم." }
            catch (_: Exception) { if (english) "Camera app not found." else "برنامه دوربین پیدا نشد." }
        }
        if (containsAny("ماشین حساب", "حساب کن", "calculator", "calculate", "sin", "cos", "tan", "sqrt", "رادیکال")) {
            val expression = raw
                .replace(Regex("(?i)(ماشین حساب|حساب کن|calculator|calculate)"), "")
                .trim()
            return try {
                val answer = JarvisMath.evaluate(expression)
                val shown = if (answer == answer.toLong().toDouble()) answer.toLong().toString()
                            else String.format(Locale.US, "%.10g", answer)
                if (english) "The answer is $shown" else "جواب می‌شود: $shown"
            } catch (e: IllegalArgumentException) {
                if (english) "Math error: ${e.message ?: "invalid expression"}"
                else "خطای ریاضی: ${e.message ?: "عبارت نامعتبر"}"
            }
        }
        if (containsAny("آلارم", "ساعت زنگ دار", "alarm", "set alarm")) {
            return try { startActivity(Intent( android.provider.AlarmClock.ACTION_SHOW_ALARMS)); if (english) "Opening alarms." else "بخش زنگ هشدار را باز کردم." }
            catch (_: Exception) { if (english) "Alarm app unavailable." else "برنامه ساعت در دسترس نیست." }
        }
        if (containsAny("تنظیمات صفحه", "تنظیمات نمایشگر", "display settings", "screen settings")) { startActivity(Intent(Settings.ACTION_DISPLAY_SETTINGS)); return if (english) "Opening display settings." else "تنظیمات نمایشگر را باز کردم." }
        if (containsAny("تنظیمات صدا", "sound settings", "audio settings")) { startActivity(Intent(Settings.ACTION_SOUND_SETTINGS)); return if (english) "Opening sound settings." else "تنظیمات صدا را باز کردم." }
        if (containsAny("تنظیمات مکان", "موقعیت مکانی", "location settings")) { startActivity(Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS)); return if (english) "Opening location settings." else "تنظیمات مکان را باز کردم." }
        if (containsAny("حالت پرواز", "airplane mode", "flight mode")) { startActivity(Intent(Settings.ACTION_AIRPLANE_MODE_SETTINGS)); return if (english) "Opening airplane mode settings. Android requires you to switch it there." else "تنظیمات حالت پرواز را باز کردم؛ برای تغییر وضعیت، خودت کلیدش را بزن." }
        if (containsAny("اطلاعات برنامه", "تنظیمات جارویس", "app info", "app settings")) { startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName"))); return if (english) "Opening JARVIS app settings." else "تنظیمات برنامه جارویس را باز کردم." }
        if (containsAny("تنظیمات امنیت", "security settings")) { startActivity(Intent(Settings.ACTION_SECURITY_SETTINGS)); return if (english) "Opening security settings." else "تنظیمات امنیتی را باز کردم." }
        if (containsAny("تنظیمات", "settings")) { startActivity(Intent(Settings.ACTION_SETTINGS)); return if (english) "Opening Settings." else "تنظیمات را باز کردم." }
        if (containsAny("کمک", "چه کارهایی", "راهنما", "فرمان", "چی بلدی", "help", "what can you do")) return "فرمان‌های آفلاین: ساعت، تاریخ، روز هفته، باتری، چراغ‌قوه، دوربین، افزایش/کاهش/قطع صدای رسانه، ماشین‌حساب مهندسی (چهار عمل اصلی، پرانتز، توان، رادیکال، لگاریتم و توابع مثلثاتی)، آلارم، تنظیمات عمومی، نمایشگر، صدا، مکان، حالت پرواز، اطلاعات برنامه، وای‌فای، بلوتوث و حافظه."
        if (containsAny("خداحافظ", "goodbye", "bye")) return if (english) "Goodbye. I will be here." else "به امید دیدار. من اینجا هستم."

        // Expanded offline command pack (Android-safe actions only).
        if (containsAny("فضای خالی", "حافظه گوشی", "فضای ذخیره", "storage space", "free space")) {
            return try {
                val stat = android.os.StatFs(filesDir.absolutePath)
                val freeMb = stat.availableBytes / (1024 * 1024)
                val totalMb = stat.totalBytes / (1024 * 1024)
                if (english) "Available storage: ${freeMb} MB of ${totalMb} MB." else "فضای خالی: ${freeMb} مگابایت از ${totalMb} مگابایت."
            } catch (_: Exception) { if (english) "Storage information is unavailable." else "اطلاعات حافظه در دسترس نیست." }
        }
        if (containsAny("یادداشت جدید", "یادداشت کن", "یادداشت بنویس", "save note", "new note", "remember note")) {
            val note = raw.substringAfter("یادداشت جدید", raw.substringAfter("یادداشت کن", raw.substringAfter("یادداشت بنویس", raw.substringAfter("save note", raw.substringAfter("new note", ""))))).trim(' ', ':', '،', '.')
            if (note.isBlank()) return if (english) "Say: new note followed by your text." else "بعد از «یادداشت جدید» متن یادداشتت را بگو."
            val old = prefs.getString("offline_notes", "") ?: ""
            val updated = (old + if (old.isBlank()) "" else "\n" + "• " + note)
            prefs.edit().putString("offline_notes", updated).apply()
            return if (english) "Note saved on this phone." else "یادداشت به‌صورت آفلاین روی گوشی ذخیره شد."
        }
        if (containsAny("یادداشت ها", "یادداشت‌ها", "یادداشتام", "show notes", "my notes", "list notes")) {
            val notes = prefs.getString("offline_notes", "") ?: ""
            return if (notes.isBlank()) { if (english) "You have no saved notes." else "هنوز یادداشتی ذخیره نکرده‌ای." } else notes
        }
        if (containsAny("پاک کردن یادداشت", "حذف یادداشت ها", "حذف یادداشت‌ها", "clear notes", "delete notes")) {
            prefs.edit().remove("offline_notes").apply()
            return if (english) "Saved notes cleared." else "یادداشت‌های ذخیره‌شده پاک شدند."
        }
        if (containsAny("تایمر", "timer", "countdown")) {
            val mins = Regex("(\\d+)").find(q)?.groupValues?.get(1)?.toIntOrNull()
            if (mins == null || mins <= 0) return if (english) "Say for example: set a timer for 5 minutes." else "مثلاً بگو: تایمر ۵ دقیقه تنظیم کن."
            return try {
                val intent = Intent(android.provider.AlarmClock.ACTION_SET_TIMER).putExtra(android.provider.AlarmClock.EXTRA_LENGTH, mins * 60).putExtra(android.provider.AlarmClock.EXTRA_MESSAGE, "JARVIS Timer").putExtra(android.provider.AlarmClock.EXTRA_SKIP_UI, false)
                startActivity(intent); if (english) "Opening a ${mins}-minute timer." else "تایمر ${mins} دقیقه‌ای را باز کردم؛ تأییدش کن."
            } catch (_: Exception) { if (english) "Timer app is unavailable." else "برنامه تایمر در دسترس نیست." }
        }
        if (containsAny("مخاطبین", "شماره تلفن", "contacts", "phone contacts")) { startActivity(Intent(Intent.ACTION_VIEW, android.provider.ContactsContract.Contacts.CONTENT_URI)); return if (english) "Opening contacts." else "مخاطبین را باز کردم." }
        if (containsAny("گالری", "عکس های من", "عکس‌های من", "gallery", "my photos")) { startActivity(Intent(Intent.ACTION_VIEW, android.provider.MediaStore.Images.Media.EXTERNAL_CONTENT_URI)); return if (english) "Opening gallery." else "گالری را باز کردم." }
        if (containsAny("ماشین حساب رو باز", "ماشین‌حساب رو باز", "open calculator")) {
            return try { startActivity(packageManager.getLaunchIntentForPackage("com.sec.android.app.popupcalculator") ?: Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_APP_CALCULATOR)); if (english) "Opening calculator." else "ماشین‌حساب را باز کردم." } catch (_: Exception) { if (english) "Calculator app was not found." else "ماشین‌حساب پیدا نشد." }
        }
        if (containsAny("تنظیمات باتری", "battery settings")) { startActivity(Intent(Settings.ACTION_BATTERY_SAVER_SETTINGS)); return if (english) "Opening battery settings." else "تنظیمات باتری را باز کردم." }
        if (containsAny("تنظیمات برنامه ها", "تنظیمات برنامه‌ها", "installed apps", "app list")) { startActivity(Intent(Settings.ACTION_APPLICATION_SETTINGS)); return if (english) "Opening installed apps." else "فهرست برنامه‌های نصب‌شده را باز کردم." }
        if (containsAny("تنظیمات زبان", "language settings")) { startActivity(Intent(Settings.ACTION_LOCALE_SETTINGS)); return if (english) "Opening language settings." else "تنظیمات زبان را باز کردم." }
        if (containsAny("تنظیمات اینترنت", "تنظیمات شبکه", "network settings", "internet settings")) { startActivity(Intent(Settings.ACTION_WIRELESS_SETTINGS)); return if (english) "Opening network settings." else "تنظیمات شبکه را باز کردم." }
        if (containsAny("تنظیمات vpn", "vpn settings")) { startActivity(Intent(Settings.ACTION_VPN_SETTINGS)); return if (english) "Opening VPN settings." else "تنظیمات VPN را باز کردم." }
        if (containsAny("تنظیمات برنامه جارویس", "اطلاعات جارویس", "jarvis info")) { startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName"))); return if (english) "Opening JARVIS app information." else "اطلاعات برنامه جارویس را باز کردم." }
        if (containsAny("رمز تصادفی", "گذرواژه تصادفی", "random password", "generate password")) {
            val chars = "ABCDEFGHJKLMNPQRSTUVWXYZabcdefghijkmnopqrstuvwxyz23456789!@#$%"
            val password = (1..14).map { chars[kotlin.random.Random.nextInt(chars.length)] }.joinToString("")
            return if (english) "Random password: $password" else "رمز تصادفی: $password"
        }
        if (containsAny("شمارش معکوس", "کرنومتر", "stopwatch", "timer app")) {
            return try { startActivity(Intent(android.provider.AlarmClock.ACTION_SHOW_TIMERS)); if (english) "Opening timers." else "بخش تایمرها را باز کردم." } catch (_: Exception) { if (english) "Timer app unavailable." else "برنامه تایمر در دسترس نیست." }
        }
        if (containsAny("بازی مار", "snake game")) { return if (english) "Use the Snake tab in the top navigation to play." else "برای بازی، زبانه «بازی مار» را از نوار بالای برنامه انتخاب کن." }
        if (containsAny("بازی دایناسور", "dinosaur game")) { return if (english) "Use the JARVIS Dinosaur tab in the top navigation." else "زبانه «دایناسور JARVIS» را از نوار بالای برنامه انتخاب کن." }
        if (containsAny("مرورگر", "browser")) { return if (english) "Use the Web tab to open the built-in browser." else "برای مرور وب، زبانه «وب» را انتخاب کن." }
        if (containsAny("دانلودها", "مدیریت دانلود", "downloads", "download manager")) { startActivity(Intent(DownloadManager.ACTION_VIEW_DOWNLOADS)); return if (english) "Opening downloads." else "فهرست دانلودها را باز کردم." }
        if (containsAny("قفل صفحه", "lock screen")) { return if (english) "Android does not allow an ordinary app to lock the screen directly on every device. Use the power button or device settings." else "اندروید به برنامه معمولی اجازه قفل‌کردن مستقیم صفحه را در همه گوشی‌ها نمی‌دهد؛ از دکمه پاور یا تنظیمات گوشی استفاده کن." }
        if (containsAny("خاموش کن", "گوشی رو خاموش", "restart phone", "reboot phone", "گوشی رو ریستارت", "راه اندازی مجدد گوشی")) { return if (english) "For safety, Android requires system-level privileges to power off or reboot. Use the phone's power menu." else "خاموش‌کردن یا راه‌اندازی مجدد به دسترسی سیستمی ویژه نیاز دارد؛ از منوی پاور گوشی استفاده کن." }
        if (containsAny("gps", "مکان من کجاست", "موقعیت من")) { startActivity(Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS)); return if (english) "Opening location settings. Location access must be enabled there." else "تنظیمات مکان را باز کردم؛ دسترسی مکان را آنجا فعال کن." }
        return null
    }

    private fun askOpenRouter(key: String, userText: String, engineId: String, attachmentUri: Uri?, attachmentName: String): String {
        val url = URL("https://openrouter.ai/api/v1/chat/completions")
        val connection = (url.openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = 20000
            readTimeout = 90000
            doOutput = true
            setRequestProperty("Authorization", "Bearer $key")
            setRequestProperty("Content-Type", "application/json; charset=utf-8")
            setRequestProperty("X-Title", "JARVIS Android")
        }
        try {
            val messages = JSONArray()
            val memoryText = synchronized(longMemory) { longMemory.joinToString("\n") }
            messages.put(JSONObject().put("role", "system").put("content",
                "You are JARVIS, a helpful concise personal assistant. Reply in the same language as the user's latest message (Persian or English). Use the saved long-term memories when relevant, but do not claim to remember anything not listed.\nSaved memories:\n$memoryText"))
            synchronized(chatHistory) {
                // The latest user message is appended below with its optional image/file payload.
                chatHistory.dropLast(1).takeLast(20).forEach { (role, content) ->
                    messages.put(JSONObject().put("role", role).put("content", content))
                }
            }

            var messageContent: Any = userText
            var usePdfParser = false
            if (attachmentUri != null) {
                val mime = contentResolver.getType(attachmentUri) ?: selectedAttachmentMime
                val bytes = contentResolver.openInputStream(attachmentUri)?.use { it.readBytes() }
                    ?: throw Exception("خواندن فایل انتخاب‌شده ممکن نشد")
                when {
                    mime.startsWith("image/") -> {
                        val encoded = Base64.encodeToString(bytes, Base64.NO_WRAP)
                        val parts = JSONArray()
                        parts.put(JSONObject().put("type", "text").put("text", userText.ifBlank { "این تصویر را بررسی و توضیح بده." }))
                        parts.put(JSONObject().put("type", "image_url").put("image_url", JSONObject().put("url", "data:$mime;base64,$encoded")))
                        messageContent = parts
                    }
                    mime == "application/pdf" || attachmentName.lowercase(Locale.ROOT).endsWith(".pdf") -> {
                        val encoded = Base64.encodeToString(bytes, Base64.NO_WRAP)
                        val parts = JSONArray()
                        parts.put(JSONObject().put("type", "text").put("text", userText.ifBlank { "این PDF را خلاصه و بررسی کن." }))
                        parts.put(JSONObject().put("type", "file").put("file", JSONObject()
                            .put("filename", attachmentName.ifBlank { "document.pdf" })
                            .put("file_data", "data:application/pdf;base64,$encoded")))
                        messageContent = parts
                        usePdfParser = true
                    }
                    mime.startsWith("text/") || attachmentName.endsWith(".md", true) || attachmentName.endsWith(".csv", true) -> {
                        val fileText = bytes.toString(Charsets.UTF_8).take(100000)
                        messageContent = "$userText\n\nمحتوای فایل ${attachmentName}:\n$fileText"
                    }
                    else -> throw Exception("این نوع فایل پشتیبانی نمی‌شود؛ عکس، PDF، TXT، MD یا CSV انتخاب کن.")
                }
            }
            messages.put(JSONObject().put("role", "user").put("content", messageContent))
            val bodyJson = JSONObject().put("model", engineId).put("messages", messages)
            if (usePdfParser) {
                val plugins = JSONArray().put(JSONObject().put("id", "file-parser")
                    .put("pdf", JSONObject().put("engine", "cloudflare-ai")))
                bodyJson.put("plugins", plugins)
            }
            connection.outputStream.use { it.write(bodyJson.toString().toByteArray(Charsets.UTF_8)) }
            val code = connection.responseCode
            val stream = if (code in 200..299) connection.inputStream else connection.errorStream
            val response = stream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            if (code !in 200..299) throw Exception("HTTP $code: ${response.take(300)}")
            val json = JSONObject(response)
            val answer = json.getJSONArray("choices").getJSONObject(0)
                .getJSONObject("message").optString("content").trim()
            if (answer.isBlank()) throw Exception("پاسخ خالی از سرویس")
            return answer
        } finally {
            connection.disconnect()
        }
    }

    private fun speak(text: String, english: Boolean) {
        val engine = tts ?: return
        val locale = if (english) Locale.US else Locale("fa", "IR")
        var result = engine.setLanguage(locale)
        if (!english && (result == TextToSpeech.LANG_MISSING_DATA || result == TextToSpeech.LANG_NOT_SUPPORTED)) {
            result = engine.setLanguage(Locale("fa"))
        }
        if (result == TextToSpeech.LANG_MISSING_DATA || result == TextToSpeech.LANG_NOT_SUPPORTED) {
            status.text = if (english) "صدای انگلیسی نصب نیست؛ از دکمه تنظیم صدای گفتار استفاده کن." else "صدای فارسی روی گوشی نصب یا پشتیبانی نشده؛ دکمه «نصب یا تنظیم صدای فارسی» را بزن و موتور فارسی را نصب کن."
            if (voiceConversation) {
                mainHandler.postDelayed({ if (voiceConversation) startOfflineListening() }, 700)
            }
            return
        }
        val prefs = getSharedPreferences("jarvis", MODE_PRIVATE)
        engine.setSpeechRate(0.5f + prefs.getInt("tts_speed", 7) / 10f)
        engine.setPitch(1.0f)
        val params = android.os.Bundle().apply { putFloat(TextToSpeech.Engine.KEY_PARAM_VOLUME, prefs.getInt("tts_volume", 100) / 100f) }
        engine.speak(text, TextToSpeech.QUEUE_FLUSH, params, "jarvis_reply")
    }

    override fun onInit(statusCode: Int) {
        if (statusCode == TextToSpeech.SUCCESS) {
            tts?.setLanguage(Locale("fa", "IR"))
            val prefs = getSharedPreferences("jarvis", MODE_PRIVATE)
            tts?.setSpeechRate(0.5f + prefs.getInt("tts_speed", 7) / 10f)
            tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                override fun onStart(utteranceId: String?) { }
                override fun onError(utteranceId: String?) {
                    if (utteranceId == "jarvis_reply" && voiceConversation) mainHandler.post { startOfflineListening() }
                }
                override fun onDone(utteranceId: String?) {
                    if (utteranceId == "jarvis_reply" && voiceConversation) {
                        mainHandler.postDelayed({ if (voiceConversation) startOfflineListening() }, 450)
                    }
                }
            })
        }
    }

    private inner class SnakeGameView(context: Context) : View(context) {
        private val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
        private val handler = Handler(Looper.getMainLooper())
        private val cells = 20
        private val snake = mutableListOf<Pair<Int, Int>>()
        private var food = Pair(12, 10)
        private var direction = Pair(1, 0)
        private var nextDirection = Pair(1, 0)
        private var score = 0
        private var dead = true
        private var hasStarted = false
        private var tickMs = 145L
        private var downX = 0f; private var downY = 0f
        var onScore: ((Int) -> Unit)? = null
        private val ticker = object : Runnable { override fun run() { if (!dead) { step(); invalidate(); handler.postDelayed(this, tickMs) } } }
        init { snake.add(Pair(8,10)); snake.add(Pair(7,10)); snake.add(Pair(6,10)); placeFood() }
        fun setDifficulty(level:Int) { val base=when(level) { 0 -> 190L; 2 -> 85L; else -> 135L }; tickMs=base+(if(context.getSharedPreferences("jarvis",MODE_PRIVATE).getBoolean("low_power",true)) 20L else 0L) }
        fun restart() { handler.removeCallbacks(ticker); snake.clear(); snake.add(Pair(8,10)); snake.add(Pair(7,10)); snake.add(Pair(6,10)); direction=Pair(1,0); nextDirection=direction; score=0; dead=false; hasStarted=true; placeFood(); onScore?.invoke(score); invalidate(); handler.postDelayed(ticker,350L) }
        fun stop() { handler.removeCallbacks(ticker) }
        private fun placeFood() { do { food=Pair(kotlin.random.Random.nextInt(cells),kotlin.random.Random.nextInt(cells)) } while (snake.contains(food)) }
        private fun step() { direction=nextDirection; val h=snake.first(); val n=Pair(h.first+direction.first,h.second+direction.second); if(n.first !in 0 until cells || n.second !in 0 until cells || snake.contains(n)){dead=true;onScore?.invoke(score);return};snake.add(0,n);if(n==food){score+=10;placeFood();onScore?.invoke(score)}else snake.removeAt(snake.lastIndex) }
        override fun onDraw(canvas: android.graphics.Canvas) { super.onDraw(canvas); canvas.drawColor(Color.rgb(8,12,13)); val side=minOf(width,height).toFloat();val left=(width-side)/2f;val top=(height-side)/2f;val cell=side/cells;paint.color=Color.rgb(28,34,32);paint.style=android.graphics.Paint.Style.STROKE;paint.strokeWidth=1f;for(i in 0..cells){canvas.drawLine(left+i*cell,top,left+i*cell,top+side,paint);canvas.drawLine(left,top+i*cell,left+side,top+i*cell,paint)};paint.style=android.graphics.Paint.Style.FILL;paint.color=Color.rgb(255,105,20);canvas.drawRoundRect(left+food.first*cell+2,top+food.second*cell+2,left+(food.first+1)*cell-2,top+(food.second+1)*cell-2,7f,7f,paint);snake.forEachIndexed{idx,pt->paint.color=if(idx==0)Color.rgb(255,190,65)else Color.rgb(255,130,20);canvas.drawRoundRect(left+pt.first*cell+2,top+pt.second*cell+2,left+(pt.first+1)*cell-2,top+(pt.second+1)*cell-2,6f,6f,paint)};paint.color=Color.WHITE;paint.textSize=28f;paint.textAlign=android.graphics.Paint.Align.CENTER;canvas.drawText("امتیاز: $score",width/2f,top+side+34f,paint);if(dead){paint.textSize=23f;paint.color=Color.rgb(255,160,45);canvas.drawText(if(hasStarted) "بازی تمام شد • دوباره START بزن" else "برای شروع، START را بزن",width/2f,height/2f,paint)} }
        override fun onTouchEvent(event: android.view.MotionEvent): Boolean { when(event.action){android.view.MotionEvent.ACTION_DOWN->{downX=event.x;downY=event.y;return true};android.view.MotionEvent.ACTION_UP->{val dx=event.x-downX;val dy=event.y-downY;if(kotlin.math.abs(dx)>kotlin.math.abs(dy)){if(dx>0&&direction.first!=-1)nextDirection=Pair(1,0) else if(dx<0&&direction.first!=1)nextDirection=Pair(-1,0)}else{if(dy>0&&direction.second!=-1)nextDirection=Pair(0,1) else if(dy<0&&direction.second!=1)nextDirection=Pair(0,-1)};return true}};return true }
    }

    private inner class DinoGameView(context: Context) : View(context) {
        private val brush=Paint(Paint.ANTI_ALIAS_FLAG); private val handler=Handler(Looper.getMainLooper())
        private val jarvisBitmap=BitmapFactory.decodeResource(resources, R.drawable.jarvis_orb)
        private var running=false; private var ended=false; private var jumpY=0f; private var velocity=0f; private var obstacleX=0f; private var score=0; private var last=0L
        var onScore:((Int)->Unit)?=null
        private val loop=object:Runnable{override fun run(){if(running){tick();invalidate();val delay=if(getSharedPreferences("jarvis",MODE_PRIVATE).getBoolean("low_power",true)) 32L else 16L;handler.postDelayed(this,delay)}}}
        fun startGame(){handler.removeCallbacks(loop);running=true;ended=false;jumpY=0f;velocity=0f;score=0;obstacleX=width+60f;last=System.currentTimeMillis();onScore?.invoke(score);handler.post(loop);invalidate()}
        fun stop(){running=false;handler.removeCallbacks(loop)}
        fun jump(){if(!running){startGame()};if(jumpY>=-1f)velocity=-15f}
        private fun tick(){val now=System.currentTimeMillis();val dt=((now-last).coerceAtMost(40L))/16f;last=now;velocity+=.85f*dt;jumpY+=velocity*dt;if(jumpY>0){jumpY=0f;velocity=0f};obstacleX-=(7f+score/100f)*dt;if(obstacleX< -40f){obstacleX=width+40f;score++;onScore?.invoke(score)};val ground=height*.78f;val px=width*.18f;if(obstacleX<px+35&&obstacleX+28>px&&jumpY> -34f){running=false;ended=true}}
        override fun onDraw(canvas:Canvas){super.onDraw(canvas);canvas.drawColor(Color.rgb(10,13,18));val ground=height*.78f;brush.color=Color.rgb(255,145,0);brush.strokeWidth=3f;canvas.drawLine(0f,ground,width.toFloat(),ground,brush);val x=width*.18f;val y=ground-52f+jumpY;brush.style=Paint.Style.FILL; if(jarvisBitmap!=null) canvas.drawBitmap(jarvisBitmap,null,android.graphics.RectF(x-31f,y-31f,x+31f,y+31f),brush) else { brush.color=Color.rgb(255,125,0); canvas.drawCircle(x,y,21f,brush) }; brush.style=Paint.Style.STROKE;brush.strokeWidth=3f;brush.color=Color.rgb(255,205,90);canvas.drawCircle(x,y,34f,brush);canvas.drawArc(x-39f,y-39f,x+39f,y+39f,-25f,205f,false,brush);brush.style=Paint.Style.FILL;brush.color=Color.rgb(255,75,20);canvas.drawRoundRect(obstacleX,ground-36f,obstacleX+28f,ground,5f,5f,brush);brush.color=Color.WHITE;brush.textSize=24f;brush.textAlign=Paint.Align.CENTER;canvas.drawText("امتیاز: $score",width/2f,36f,brush);if(!running){brush.color=Color.rgb(255,165,55);brush.textSize=18f;canvas.drawText(if(ended)"برخورد کردی! START برای تلاش دوباره" else "START را بزن و بپر!",width/2f,height*.45f,brush)}}
        override fun onTouchEvent(event:android.view.MotionEvent):Boolean{if(event.action==android.view.MotionEvent.ACTION_DOWN){jump();return true};return true}
    }

    override fun onDestroy() {
        speechService?.stop()
        recognizer?.close()
        model?.close()
        tts?.stop()
        tts?.shutdown()
        executor.shutdown()
        super.onDestroy()
    }
}
