package com.example.voiceapp

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.media.MediaRecorder
import android.os.Bundle
import android.speech.RecognizerIntent
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.asRequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.io.File
import java.util.Locale

// Assembly API key by temp mail account new api key can be created by loging with temp mail 
const val AAI_API_KEY = "9114cb0fe3e34d898674874a4658031c"

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { MaterialTheme { DualVoiceApp() } }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DualVoiceApp() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val drawerState = rememberDrawerState(DrawerValue.Closed)

    // !!! STATE VARIABLES !!!
    var textState by remember { mutableStateOf("") }
    var useAssemblyAI by remember { mutableStateOf(false) } // Toggle State
    var isRecording by remember { mutableStateOf(false) }
    var recorder by remember { mutableStateOf<MediaRecorder?>(null) }
    val history = remember { mutableStateListOf<String>() }

    // !!! GOOGLE LAUNCHER !!!
    val googleLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            val res = result.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)
            textState = res?.get(0) ?: "No speech detected"
        }
    }

    // !! PERMISSION LAUNCHER
    val permLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { isGranted ->
        if (!isGranted) Toast.makeText(context, "Microphone needed", Toast.LENGTH_SHORT).show()
    }

    ModalNavigationDrawer(
        drawerState = drawerState,
        drawerContent = {
            ModalDrawerSheet {
                Text("History Log", modifier = Modifier.padding(16.dp), style = MaterialTheme.typography.headlineSmall)
                Divider()
                LazyColumn {
                    items(history) { item ->
                        ListItem(headlineContent = { Text(item) })
                        Divider()
                    }
                }
            }
        }
    ) {
        Scaffold(
            topBar = {
                TopAppBar(
                    title = { Text("Voice Master Pro") },
                    navigationIcon = {
                        IconButton(onClick = { scope.launch { drawerState.open() } }) {
                            Icon(Icons.Default.Menu, contentDescription = "Menu")
                        }
                    }
                )
            }
        ) { padding ->
            Column(modifier = Modifier.padding(padding).padding(16.dp).fillMaxSize()) {

                // --- TOGGLE SWITCH ---
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center,
                    modifier = Modifier.fillMaxWidth().padding(bottom = 16.dp)
                ) {
                    Text("Google", style = MaterialTheme.typography.bodyLarge)
                    Spacer(Modifier.width(8.dp))
                    Switch(
                        checked = useAssemblyAI,
                        onCheckedChange = { useAssemblyAI = it }
                    )
                    Spacer(Modifier.width(8.dp))
                    Text("AssemblyAI", style = MaterialTheme.typography.bodyLarge)
                }

                // --- MAIN TEXT AREA ---
                OutlinedTextField(
                    value = textState,
                    onValueChange = { textState = it },
                    label = { Text(if (useAssemblyAI) "AssemblyAI Transcript" else "Google Transcript") },
                    modifier = Modifier.fillMaxWidth().weight(1f),
                    placeholder = { Text("Tap Mic to start...") }
                )

                Spacer(Modifier.height(16.dp))

                // --- ACTION BUTTONS ---
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {

                    // 1. MIC BUTTON (Logic changes based on Toggle) as We have implemented Both Google and Assembly Models
                    Button(
                        onClick = {
                            if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
                                if (useAssemblyAI) {
                                    // ASSEMBLY AI LOGIC
                                    if (!isRecording) {
                                        val file = File(context.cacheDir, "audio.mp4")
                                        recorder = MediaRecorder().apply {
                                            setAudioSource(MediaRecorder.AudioSource.MIC)
                                            setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
                                            setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
                                            setOutputFile(file.absolutePath)
                                            prepare(); start()
                                        }
                                        isRecording = true
                                        textState = "Recording (AssemblyAI)..."
                                    } else {
                                        recorder?.stop(); recorder?.release(); recorder = null
                                        isRecording = false
                                        textState = "Uploading & Processing..."

                                        scope.launch(Dispatchers.IO) {
                                            val file = File(context.cacheDir, "audio.mp4")
                                            val result = transcribeAudio(file) // Call Helper Function
                                            withContext(Dispatchers.Main) {
                                                textState = result
                                            }
                                        }
                                    }
                                } else {
                                    // GOOGLE LOGIC
                                    val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                                        putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                                        putExtra(RecognizerIntent.EXTRA_LANGUAGE, Locale.getDefault())
                                        putExtra(RecognizerIntent.EXTRA_PROMPT, "Speak now...")
                                    }
                                    try { googleLauncher.launch(intent) }
                                    catch (e: Exception) { Toast.makeText(context, "Google Voice not found", Toast.LENGTH_SHORT).show() }
                                }
                            } else {
                                permLauncher.launch(Manifest.permission.RECORD_AUDIO)
                            }
                        },
                        modifier = Modifier.weight(1f)
                    ) {
                        if (useAssemblyAI) {
                            Text(if (isRecording) "Stop" else "Record AI")
                        } else {
                            Text("Google Mic")
                        }
                    }

                    // 2. SAVE BUTTON
                    Button(
                        onClick = {
                            if (textState.isNotBlank()) {
                                history.add(0, textState) // Adds to top of list
                                Toast.makeText(context, "Saved to History", Toast.LENGTH_SHORT).show()
                            }
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.secondary)
                    ) {
                        Text("Save")
                    }

                    // 3. SHARE BUTTON
                    IconButton(onClick = {
                        if (textState.isNotBlank()) {
                            val intent = Intent(Intent.ACTION_SEND).apply {
                                type = "text/plain"
                                putExtra(Intent.EXTRA_TEXT, textState)
                            }
                            context.startActivity(Intent.createChooser(intent, "Share via"))
                        }
                    }) {
                        Icon(Icons.Default.Share, contentDescription = "Share")
                    }
                }
            }
        }
    }
}

// !!! transcribeAudio : ASSEMBLY AI API get Logic by  (Pure OkHttp) ---
fun transcribeAudio(file: File): String {
    val client = OkHttpClient()
    try {
        // 1. Upload
        val uploadReq = Request.Builder()
            .url("https://api.assemblyai.com/v2/upload")
            .header("Authorization", AAI_API_KEY)
            .post(file.asRequestBody("application/octet-stream".toMediaType()))
            .build()
        val uploadRes = client.newCall(uploadReq).execute()
        val audioUrl = JSONObject(uploadRes.body?.string() ?: "{}").optString("upload_url")

        if (audioUrl.isEmpty()) return "Upload Failed"

        // 2. Transcribe
        val json = JSONObject().apply {
            put("audio_url", audioUrl)
            put("speaker_labels", true) // Enable Speaker Diarization
        }
        val transReq = Request.Builder()
            .url("https://api.assemblyai.com/v2/transcript")
            .header("Authorization", AAI_API_KEY)
            .post(json.toString().toRequestBody("application/json".toMediaType()))
            .build()
        val transRes = client.newCall(transReq).execute()
        val id = JSONObject(transRes.body?.string() ?: "{}").optString("id")

        // 3. Poll
        while (true) {
            val pollReq = Request.Builder().url("https://api.assemblyai.com/v2/transcript/$id")
                .header("Authorization", AAI_API_KEY).build()
            val pollRes = client.newCall(pollReq).execute()
            val pollJson = JSONObject(pollRes.body?.string() ?: "{}")

            if (pollJson.optString("status") == "completed") {
                val utterances = pollJson.optJSONArray("utterances")
                return if (utterances != null && utterances.length() > 0) {
                    (0 until utterances.length()).joinToString("\n") { i ->
                        val u = utterances.getJSONObject(i)
                        "Speaker ${u.optString("speaker")}: ${u.optString("text")}"
                    }
                } else {
                    pollJson.optString("text")
                }
            }
            if (pollJson.optString("status") == "error") return "Error: ${pollJson.optString("error")}"
            Thread.sleep(1000)
        }
    } catch (e: Exception) {
        return "Error: ${e.message}"
    }
}
