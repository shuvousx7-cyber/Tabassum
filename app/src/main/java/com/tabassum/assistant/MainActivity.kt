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
                if (vm.lastIdentityPrompt.isNotBlank()) {
                    Text(vm.lastIdentityPrompt, style = MaterialTheme.typography.bodySmall)
                }
            }

            2 -> Column(Modifier.fillMaxSize().padding(pad).padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = nameInput,
                    onValueChange = { nameInput = it },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("নাম") }
                )
                Button(onClick = { vm.updateName(nameInput) }, modifier = Modifier.fillMaxWidth()) {
                    Text("নাম সংরক্ষণ করো")
                }

                Text("উচ্চারণ", fontWeight = FontWeight.Bold)
                Dialect.entries.forEach { dialect ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        RadioButton(selected = vm.dialect == dialect, onClick = { vm.onDialectChanged(dialect) })
                        Text(dialect.label)
                    }
                }
                Text(
                    text = "System prompt:\n${vm.systemPrompt}",
                    style = MaterialTheme.typography.bodySmall
                )
            }
        }
    }
}

@Composable
private fun TabassumFaceAvatar(modifier: Modifier = Modifier) {
    Canvas(modifier = modifier.clip(CircleShape).background(MaterialTheme.colorScheme.primary.copy(alpha = 0.15f))) {
        val center = Offset(size.width / 2f, size.height / 2f)
        val radius = size.minDimension / 2f

        drawCircle(color = androidx.compose.ui.graphics.Color(0xFFFFB5C8), radius = radius * 0.75f)
        drawCircle(color = androidx.compose.ui.graphics.Color(0xFF4A3340), radius = radius * 0.08f, center = center.copy(x = center.x - radius * 0.25f))
        drawCircle(color = androidx.compose.ui.graphics.Color(0xFF4A3340), radius = radius * 0.08f, center = center.copy(x = center.x + radius * 0.25f))
        drawArc(
            color = androidx.compose.ui.graphics.Color(0xFF4A3340),
            startAngle = 20f,
            sweepAngle = 140f,
            useCenter = false,
            topLeft = Offset(center.x - radius * 0.42f, center.y - radius * 0.2f),
            size = Size(radius * 0.84f, radius * 0.75f),
            style = Stroke(width = radius * 0.08f, cap = StrokeCap.Round)
        )
    }
}

