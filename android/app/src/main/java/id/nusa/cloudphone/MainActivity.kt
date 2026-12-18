package id.nusa.cloudphone

import android.annotation.SuppressLint
import android.content.Context
import android.net.ConnectivityManager
import android.os.Bundle
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import kotlinx.coroutines.*

val Blue = Color(0xFF1565FF)
val Navy = Color(0xFF0B1F4D)
val Sky = Color(0xFFEAF2FF)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme(
                colorScheme = lightColorScheme(primary = Blue)
            ) {
                Root()
            }
        }
    }

    fun online(): Boolean {
        val cm = getSystemService(Context.CONNECTIVITY_SERVICE)
            as ConnectivityManager
        return cm.activeNetwork != null
    }
}

@Composable
fun Root() {
    var stream by remember { mutableStateOf<String?>(null) }

    if (stream != null) {
        Player(stream!!) { stream = null }
    } else {
        Dashboard { stream = it }
    }
}

@Composable
fun Dashboard(openStream: (String) -> Unit) {
    val ctx = androidx.compose.ui.platform.LocalContext.current
        as MainActivity
    val scope = rememberCoroutineScope()

    var devices by remember {
        mutableStateOf<List<Device>>(emptyList())
    }
    var plan by remember { mutableStateOf("free") }
    var msg by remember { mutableStateOf("") }
    var net by remember { mutableStateOf(true) }
    var loading by remember { mutableStateOf(false) }

    suspend fun refresh() {
        net = ctx.online()

        if (!net) {
            msg = "Tidak ada koneksi internet."
            return
        }

        try {
            Api.devices().let {
                plan = it.first
                devices = it.second
            }
            msg = ""
        } catch (x: Exception) {
            msg = x.message ?: "Gagal memuat perangkat"
        }
    }

    LaunchedEffect(Unit) {
        while (true) {
            refresh()
            delay(5000)
        }
    }

    fun act(id: String, action: String) {
        scope.launch {
            try {
                Api.action(id, action)
                refresh()
            } catch (x: Exception) {
                msg = x.message ?: "Gagal menjalankan perintah"
            }
        }
    }

    Column(
        Modifier
            .fillMaxSize()
            .background(Sky)
            .padding(16.dp)
    ) {
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                "☁ NUSA CLOUD PHONE",
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold,
                color = Navy
            )

            AssistChip(
                onClick = {},
                label = {
                    Text(if (net) "Internet ✓" else "Offline ✕")
                }
            )
        }

        Spacer(Modifier.height(12.dp))

        Text("Paket: ${plan.uppercase()}", color = Blue)

        if (msg.isNotEmpty()) {
            Spacer(Modifier.height(8.dp))
            Text(msg, color = Color(0xFFB00020))
        }

        Spacer(Modifier.height(12.dp))

        Button(
            onClick = {
                scope.launch {
                    loading = true
                    try {
                        Api.create("Nusa-${devices.size + 1}")
                        refresh()
                    } catch (x: Exception) {
                        msg = x.message ?: "Gagal membuat perangkat"
                    }
                    loading = false
                }
            },
            enabled = !loading && net
        ) {
            Text(if (loading) "MEMBUAT..." else "+ PERANGKAT BARU")
        }

        Spacer(Modifier.height(12.dp))

        LazyColumn(
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            items(devices) { d ->
                Card(
                    Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(20.dp),
                    colors = CardDefaults.cardColors(
                        containerColor = Color.White
                    )
                ) {
                    Column(
                        Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            d.name,
                            fontWeight = FontWeight.Bold,
                            fontSize = 18.sp
                        )

                        val statusColor = when (d.status) {
                            "online" -> Color(0xFF1B9E4B)
                            "starting" -> Color(0xFFE59800)
                            else -> Color.Gray
                        }

                        Text(
                            "● ${d.status.replaceFirstChar { it.uppercase() }}",
                            color = statusColor
                        )

                        Text(
                            "Android ${d.android} • RAM ${d.ramMB / 1024} GB • Storage ${d.storageGB} GB • ${d.resolution}"
                        )

                        Text(
                            "Durasi: ${d.usedSeconds / 3600} jam ${d.usedSeconds % 3600 / 60} menit"
                        )

                        Row(
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            if (d.status == "online") {
                                Button(
                                    onClick = {
                                        scope.launch {
                                            try {
                                                val url = Api.streamUrl(d.id)
                                                openStream(url)
                                            } catch (x: Exception) {
                                                msg = x.message
                                                    ?: "Gagal membuka perangkat"
                                            }
                                        }
                                    }
                                ) {
                                    Text("BUKA")
                                }
                            } else {
                                Button(
                                    onClick = {
                                        act(d.id, "start")
                                    },
                                    enabled = d.status == "offline"
                                ) {
                                    Text("START")
                                }
                            }

                            OutlinedButton(
                                onClick = { act(d.id, "stop") }
                            ) {
                                Text("STOP")
                            }

                            OutlinedButton(
                                onClick = { act(d.id, "restart") }
                            ) {
                                Text("RESTART")
                            }
                        }
                    }
                }
            }
        }
    }
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
fun Player(url: String, close: () -> Unit) {
    Box(
        Modifier
            .fillMaxSize()
            .background(Color.Black)
    ) {
        AndroidView(
            factory = { context ->
                WebView(context).apply {
                    settings.javaScriptEnabled = true
                    settings.domStorageEnabled = true
                    settings.mediaPlaybackRequiresUserGesture = false
                    webViewClient = WebViewClient()
                    loadUrl(url)
                }
            },
            modifier = Modifier.fillMaxSize()
        )

        TextButton(
            onClick = close,
            modifier = Modifier
                .align(Alignment.TopEnd)
                .clip(RoundedCornerShape(12.dp))
                .background(Navy.copy(alpha = 0.6f))
        ) {
            Text("✕ Tutup", color = Color.White)
        }
    }
}
