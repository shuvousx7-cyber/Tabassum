// ==========================================
// 1. FILE: app/build.gradle.kts
// ==========================================
plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "com.tabassum.assistant"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.tabassum.assistant"
        minSdk = 26
        targetSdk = 35
        versionCode = 1
        versionName = "1.0"

        buildConfigField("String", "APP_NAME", "\"তাবাসসুম\"")
        buildConfigField("String", "CHAT_ENDPOINT", "\"https://api.example.com/v1/chat\"")
        buildConfigField("String", "IMAGE_EDIT_ENDPOINT", "\"https://api.example.com/v1/image-edit\"")
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
    }
}

dependencies {
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.7")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.7")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation(platform("androidx.compose:compose-bom:2024.12.01"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("androidx.navigation:navigation-compose:2.8.5")
    implementation("androidx.datastore:datastore-preferences:1.1.1")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    implementation("org.json:json:20240303")
}

// ==========================================
// 2. FILE: app/src/main/res/values/strings.xml
// ==========================================
<resources>
    <string name="app_name">তাবাসসুম</string>
</resources>

// ==========================================
// 3. FILE: app/src/main/java/com/tabassum/assistant/DialectConfig.kt
// ==========================================
package com.tabassum.assistant

enum class Dialect(
    val label: String,
    val ttsRate: Float,
    val ttsPitch: Float,
    val greeting: String
) {
    DHAKA("ঢাকা", 1.0f, 1.08f, "হ্যালো! আমি তাবাসসুম, বলো কী নিয়ে গল্প করবে?"),
    CHATTI("চট্টগ্রাম", 1.02f, 1.06f, "ও ভাই, আঁই তাবাসসুম! কী গম আছন?"),
    STANDARD("প্রমিত বাংলা", 0.98f, 1.05f, "নমস্কার, আমি তাবাসসুম। কীভাবে সাহায্য করতে পারি?");

    fun systemPrompt(userName: String): String = """
        তুমি 'তাবাসসুম' নামের একটি বন্ধুসুলভ AI অ্যাসিস্ট্যান্ট।
        ব্যবহারকারীর নাম: ${if (userName.isBlank()) "বন্ধু" else userName}।
        ভাষার ধরন: $label।
        কাজ: লাইভ ভয়েস ও টেক্সটে গল্প করা, প্রশ্নোত্তর, ছবিতে কালার এডিটিংয়ের পরামর্শ দেওয়া এবং চেহারা ঠিক রেখে ইমেজ-টু-ইমেজ প্রম্পট সাজানো।
        চেহারা ধরে রাখার নিয়ম: ব্যবহারকারীর ছবিতে থাকা মুখের গঠন, চোখ, ভ্রু, নাক ও ত্বকের আসল পরিচয় অপরিবর্তিত রাখার নির্দেশনা দাও।
    """.trimIndent()
}

// ==========================================
// 4. FILE: app/src/main/java/com/tabassum/assistant/SessionStore.kt
// ==========================================
package com.tabassum.assistant

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.runBlocking

private val Context.tabassumDs by preferencesDataStore("tabassum_session")

class SessionStore(private val context: Context) {
    private val NAME = stringPreferencesKey("user_name")
    private val DIALECT = stringPreferencesKey("dialect")

    suspend fun name(): String = context.tabassumDs.data.first()[NAME] ?: ""
    fun nameBlocking(): String = runBlocking { name() }
    suspend fun setName(name: String) {
        context.tabassumDs.edit { it[NAME] = name }
    }

    suspend fun dialect(): Dialect =
        runCatching { Dialect.valueOf(context.tabassumDs.data.first()[DIALECT] ?: "CHATTI") }
            .getOrDefault(Dialect.CHATTI)

    val dialectFlow: Flow<Dialect> = context.tabassumDs.data.map { prefs ->
        runCatching { Dialect.valueOf(prefs[DIALECT] ?: "CHATTI") }.getOrDefault(Dialect.CHATTI)
    }

    suspend fun setDialect(dialect: Dialect) {
        context.tabassumDs.edit { it[DIALECT] = dialect.name }
    }
}

// ==========================================
// 5. FILE: app/src/main/java/com/tabassum/assistant/PhotoColorEngine.kt
// ==========================================
package com.tabassum.assistant

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Paint

data class PhotoEditRequest(
    val instruction: String,
    val preserveFaceIdentity: Boolean = true,
    val saturation: Float = 1.15f,
    val contrast: Float = 1.08f,
    val warmth: Float = 1.06f
) {
    fun toIdentitySafePrompt(): String {
        val lock = if (preserveFaceIdentity) {
            "Keep exact same face identity, eyes, nose, jawline, skin texture, and expression without altering facial features."
        } else {
            "Stylized variation."
        }
        return "$lock Apply color grading and scene request: $instruction"
    }
}

object PhotoColorEngine {
    fun applyLocalColorGrade(source: Bitmap, req: PhotoEditRequest): Bitmap {
        val out = Bitmap.createBitmap(source.width, source.height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)

        val satMatrix = ColorMatrix().apply { setSaturation(req.saturation) }
        val scale = req.contrast
        val translate = (-0.5f * scale + 0.5f) * 255f
        val contrastMatrix = ColorMatrix(
            floatArrayOf(
                scale, 0f, 0f, 0f, translate,
                0f, scale, 0f, 0f, translate,
                0f, 0f, scale, 0f, translate,
                0f, 0f, 0f, 1f, 0f
            )
        )
        val warmthMatrix = ColorMatrix(
            floatArrayOf(
                req.warmth, 0f, 0f, 0f, 0f,
                0f, 1f, 0f, 0f, 0f,
                0f, 0f, 2f - req.warmth, 0f, 0f,
                0f, 0f, 0f, 1f, 0f
            )
        )

        val combined = ColorMatrix().apply {
            postConcat(satMatrix)
            postConcat(contrastMatrix)
            postConcat(warmthMatrix)
        }

        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            colorFilter = ColorMatrixColorFilter(combined)
        }
        canvas.drawBitmap(source, 0f, 0f, paint)
        return out
    }
}

// ==========================================
// 6. FILE: app/src/main/java/com/tabassum/assistant/TabassumViewModel.kt
// (লাইভ ভয়েস ইনপুট + TTS + চ্যাট + ছবি এডিট)
// ==========================================
package com.tabassum.assistant

import android.app.Application
import android.content.Intent
import android.graphics.Bitmap
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.launch
import java.util.Locale

data class ChatMessage(val sender: String, val text: String)

class TabassumViewModel(app: Application) : AndroidViewModel(app) {
    private val store = SessionStore(app)
    private var tts: TextToSpeech? = null
    private var recognizer: SpeechRecognizer? = null

    var userName by mutableStateOf(store.nameBlocking())
        private set
    var dialect by mutableStateOf(Dialect.CHATTI)
        private set
    var systemPrompt by mutableStateOf(dialect.systemPrompt(userName))
        private set
    var isLiveListening by mutableStateOf(false)
        private set
    var liveVoiceEnabled by mutableStateOf(true)
        private set
    var lastIdentityPrompt by mutableStateOf("")
        private set
    var editedBitmap by mutableStateOf<Bitmap?>(null)
        private set

    val messages = mutableStateListOf<ChatMessage>()

    init {
        tts = TextToSpeech(app) { status ->
            if (status == TextToSpeech.SUCCESS) {
                applyTtsSettings(dialect)
            }
        }
        setupSpeechRecognizer(app)
        viewModelScope.launch {
            dialect = store.dialect()
            systemPrompt = dialect.systemPrompt(userName)
            messages.add(ChatMessage("তাবাসসুম", dialect.greeting))
        }
    }

    private fun setupSpeechRecognizer(app: Application) {
        if (!SpeechRecognizer.isRecognitionAvailable(app)) return
        recognizer = SpeechRecognizer.createSpeechRecognizer(app).apply {
            setRecognitionListener(object : RecognitionListener {
                override fun onReadyForSpeech(params: Bundle?) { isLiveListening = true }
                override fun onBeginningOfSpeech() {}
                override fun onRmsChanged(rmsdB: Float) {}
                override fun onBufferReceived(buffer: ByteArray?) {}
                override fun onEndOfSpeech() { isLiveListening = false }
                override fun onError(error: Int) { isLiveListening = false }
                override fun onResults(results: Bundle?) {
                    isLiveListening = false
                    val spoken = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()
                    if (!spoken.isNullOrBlank()) sendMessage(spoken)
                }
                override fun onPartialResults(partialResults: Bundle?) {}
                override fun onEvent(eventType: Int, params: Bundle?) {}
            })
        }
    }

    fun startLiveVoice() {
        val rec = recognizer ?: return
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, "bn-BD")
        }
        isLiveListening = true
        rec.startListening(intent)
    }

    fun stopLiveVoice() {
        recognizer?.stopListening()
        isLiveListening = false
    }

    fun toggleLiveVoice(enabled: Boolean) {
        liveVoiceEnabled = enabled
        if (!enabled) {
            stopLiveVoice()
            tts?.stop()
        }
    }

    fun updateName(name: String) {
        userName = name.trim()
        systemPrompt = dialect.systemPrompt(userName)
        viewModelScope.launch { store.setName(userName) }
    }

    fun onDialectChanged(d: Dialect) {
        dialect = d
        systemPrompt = dialect.systemPrompt(userName)
        applyTtsSettings(d)
        viewModelScope.launch { store.setDialect(d) }
    }

    private fun applyTtsSettings(d: Dialect) {
        tts?.language = Locale("bn", "BD")
        tts?.setSpeechRate(d.ttsRate)
        tts?.setPitch(d.ttsPitch)
    }

    fun sendMessage(text: String) {
        val clean = text.trim()
        if (clean.isEmpty()) return
        messages.add(ChatMessage(userName.ifBlank { "আপনি" }, clean))

        val reply = "বুঝেছি! '$clean' নিয়ে কথা বলছি—লাইভ ভয়েস আর ছবির কালার এডিট দুটোই রেডি আছে।"
        messages.add(ChatMessage("তাবাসসুম", reply))
        if (liveVoiceEnabled) {
            tts?.speak(reply, TextToSpeech.QUEUE_FLUSH, null, "tabassum_live")
        }
    }

    fun applyPhotoInstruction(source: Bitmap, instruction: String, preserveFace: Boolean = true) {
        val req = PhotoEditRequest(
            instruction = instruction,
            preserveFaceIdentity = preserveFace,
            saturation = if (instruction.contains("ভাইব্রেন্ট") || instruction.contains("কালার")) 1.35f else 1.15f,
            warmth = if (instruction.contains("গোল্ডেন") || instruction.contains("ওয়ার্ম")) 1.18f else 1.04f
        )
        editedBitmap = PhotoColorEngine.applyLocalColorGrade(source, req)
        lastIdentityPrompt = req.toIdentitySafePrompt()
    }

    override fun onCleared() {
        recognizer?.destroy()
        tts?.stop()
        tts?.shutdown()
        super.onCleared()
    }
}

// ==========================================
// 7. FILE: app/src/main/java/com/tabassum/assistant/MainActivity.kt
// ==========================================
package com.tabassum.assistant

import android.Manifest
import android.graphics.Bitmap
import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

class MainActivity : ComponentActivity() {
    private val vm: TabassumViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val micPermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            if (granted) vm.startLiveVoice()
        }

        val pickImage = registerForActivityResult(ActivityResultContracts.GetContent()) { uri ->
            uri ?: return@registerForActivityResult
            val bmp = contentResolver.openInputStream(uri)?.use {
                android.graphics.BitmapFactory.decodeStream(it)
            } ?: return@registerForActivityResult
            vm.applyPhotoInstruction(bmp, "সিনেমাটিক কালার ও গ্লো", preserveFace = true)
        }

        setContent {
            val colors = darkColorScheme(
                primary = androidx.compose.ui.graphics.Color(0xFFFF7AA2),
                secondary = androidx.compose.ui.graphics.Color(0xFF7CE8FF),
                background = androidx.compose.ui.graphics.Color(0xFF100E17),
                surface = androidx.compose.ui.graphics.Color(0xFF1A1625)
            )
            MaterialTheme(colorScheme = colors) {
                TabassumAppScreen(
                    vm = vm,
                    onPickPhoto = { pickImage.launch("image/*") },
                    onLiveMicClick = {
                        if (vm.isLiveListening) vm.stopLiveVoice()
                        else micPermission.launch(Manifest.permission.RECORD_AUDIO)
                    }
                )
            }
        }
    }
}

@Composable
private fun TabassumAppScreen(
    vm: TabassumViewModel,
    onPickPhoto: () -> Unit,
    onLiveMicClick: () -> Unit
) {
    var selectedTab by remember { mutableIntStateOf(0) }
    var inputText by remember { mutableStateOf("") }
    var editPrompt by remember { mutableStateOf("সফট পোর্ট্রেট কালার, চেহারা একদম ঠিক রেখে") }
    var nameInput by remember { mutableStateOf(vm.userName) }

    Scaffold(
        topBar = {
            Surface(color = MaterialTheme.colorScheme.surface) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TabassumFaceAvatar(modifier = Modifier.size(54.dp))
                    Spacer(Modifier.width(12.dp))
                    Column {
                        Text("তাবাসসুম", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                        Text("Live AI • ${vm.dialect.label}", style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        },
        bottomBar = {
            NavigationBar {
                NavigationBarItem(selected = selectedTab == 0, onClick = { selectedTab = 0 }, label = { Text("লাইভ গল্প") }, icon = {})
                NavigationBarItem(selected = selectedTab == 1, onClick = { selectedTab = 1 }, label = { Text("ছবি এডিট") }, icon = {})
                NavigationBarItem(selected = selectedTab == 2, onClick = { selectedTab = 2 }, label = { Text("সেটিংস") }, icon = {})
            }
        }
    ) { pad ->
        when (selectedTab) {
            0 -> Column(Modifier.fillMaxSize().padding(pad).padding(12.dp)) {
                LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(vm.messages) { msg ->
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = if (msg.sender == "তাবাসসুম") MaterialTheme.colorScheme.surface else MaterialTheme.colorScheme.primary.copy(alpha = 0.25f)
                        ) {
                            Column(Modifier.padding(12.dp)) {
                                Text(msg.sender, fontWeight = FontWeight.SemiBold)
                                Text(msg.text)
                            }
                        }
                    }
                }
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(
                        value = inputText,
                        onValueChange = { inputText = it },
                        modifier = Modifier.weight(1f),
                        placeholder = { Text("তাবাসসুমের সাথে গল্প করো...") }
                    )
                    Spacer(Modifier.width(6.dp))
                    Button(onClick = onLiveMicClick) {
                        Text(if (vm.isLiveListening) "থামো" else "লাইভ")
                    }
                    Spacer(Modifier.width(6.dp))
                    Button(onClick = { vm.sendMessage(inputText); inputText = "" }) { Text("পাঠাও") }
                }
            }

            1 -> Column(Modifier.fillMaxSize().padding(pad).padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Button(onClick = onPickPhoto, modifier = Modifier.fillMaxWidth()) { Text("গ্যালারি থেকে ছবি নাও") }
                OutlinedTextField(
                    value = editPrompt,
                    onValueChange = { editPrompt = it },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("কালার ও স্টাইল নির্দেশনা") }
                )
                Button(
                    onClick = {
                        val base = vm.editedBitmap ?: Bitmap.createBitmap(400, 400, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.DKGRAY) }
                        vm.applyPhotoInstruction(base, editPrompt, preserveFace = true)
                    },
                    modifier = Modifier.fillMaxWidth()
                ) { Text("চেহারা ঠিক রেখে কালার এডিট করো") }

                vm.editedBitmap?.let { bmp ->
                    Image(bitmap = bmp.asImageBitmap(), contentDescription = "এডিটেড ছবি", modifier = Modifier.size(220.dp).clip(RoundedCornerShape(16.dp)))
                }
                if (vm.lastIdentityP
