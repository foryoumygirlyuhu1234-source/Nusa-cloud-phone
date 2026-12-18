package id.nusa.cloudphone
import android.annotation.SuppressLint; import android.content.Context; import android.net.ConnectivityManager
import android.os.Bundle; import android.webkit.*; import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent; import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*; import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items; import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*; import androidx.compose.runtime.*; import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier; import androidx.compose.ui.draw.clip; import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight; import androidx.compose.ui.unit.dp; import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView; import kotlinx.coroutines.*

val Blue = Color(0xFF1565FF); val Navy = Color(0xFF0B1F4D); val Sky = Color(0xFFEAF2FF)

class MainActivity : ComponentActivity() {
  override fun onCreate(s: Bundle?) { super.onCreate(s)
    setContent { MaterialTheme(colorScheme = lightColorScheme(primary = Blue)) { Root() } } }
  fun online() = (getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager).activeNetwork != null
}

@Composable fun Root() {
  var loggedIn by remember { mutableStateOf(false) }; var stream by remember { mutableStateOf<String?>(null) }
  when { stream != null -> Player(stream!!) { stream = null }
         loggedIn -> Dashboard { stream = it }
         else -> Login { loggedIn = true } }
}

@Composable fun Login(done: () -> Unit) {
  val scope = rememberCoroutineScope(); var e by remember { mutableStateOf("") }; var p by remember { mutableStateOf("") }
  var err by remember { mutableStateOf("") }
  Column(Modifier.fillMaxSize().background(Sky).padding(28.dp), Arrangement.Center, Alignment.CenterHorizontally) {
    Text("☁ NUSA CLOUD PHONE", fontSize = 24.sp, fontWeight = FontWeight.Bold, color = Navy)
    Spacer(Modifier.height(24.dp))
    OutlinedTextField(e, { e = it }, label = { Text("Email") }, singleLine = true)
    OutlinedTextField(p, { p = it }, label = { Text("Password") }, singleLine = true)
    if (err.isNotEmpty()) Text(err, color = Color.Red)
    Spacer(Modifier.height(12.dp))
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
      for ((label, reg) in listOf("Masuk" to false, "Daftar" to true))
        Button({ scope.launch { try { Api.login(e, p, reg); done() } catch (x: Exception) { err = x.message ?: "Gagal" } } }) { Text(label) } }
  }
}

@Composable fun Dashboard(openStream: (String) -> Unit) {
  val ctx = androidx.compose.ui.platform.LocalContext.current as MainActivity; val scope = rememberCoroutineScope()
  var devices by remember { mutableStateOf<List<Device>>(emptyList()) }; var plan by remember { mutableStateOf("free") }
  var msg by remember { mutableStateOf("") }; var net by remember { mutableStateOf(true) }
  suspend fun refresh() { net = ctx.online(); if (!net) { msg = "Tidak ada koneksi internet. Cloud phone tetap berjalan di server, tetapi tidak dapat diakses."; return }
    try { Api.devices().let { plan = it.first; devices = it.second }; msg = "" } catch (x: Exception) { msg = x.message ?: "Error" } }
  LaunchedEffect(Unit) { while (true) { refresh(); delay(3000) } }
  fun act(id: String, a: String) = scope.launch { try { Api.action(id, a); refresh() } catch (x: Exception) { msg = x.message ?: "" } }

  Column(Modifier.fillMaxSize().background(Sky).padding(16.dp)) {
    Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
      Text("☁ NUSA CLOUD PHONE", fontSize = 20.sp, fontWeight = FontWeight.Bold, color = Navy)
      AssistChip({}, { Text(if (net) "Internet ✓" else "Offline ✕") }) }
    Text("Paket: ${plan.uppercase()}", color = Blue)
    if (msg.isNotEmpty()) Text(msg, color = Color(0xFFB00020))
    Button({ scope.launch { try { Api.create("Nusa-${devices.size + 1}"); refresh() } catch (x: Exception) { msg = x.message ?: "" } } }) { Text("+ Perangkat baru") }
    LazyColumn(verticalArrangement = Arrangement.spacedBy(12.dp)) {
      items(devices) { d ->
        Card(Modifier.fillMaxWidth(), shape = RoundedCornerShape(20.dp), colors = CardDefaults.cardColors(Color.White)) {
          Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(d.name, fontWeight = FontWeight.Bold, fontSize = 18.sp)
            val c = when (d.status) { "online" -> Color(0xFF1B9E4B); "starting" -> Color(0xFFE59800); else -> Color.Gray }
            Text("● ${d.status.replaceFirstChar { it.uppercase() }}", color = c)
            Text("Android ${d.android} • RAM ${d.ramMB / 1024} GB • Storage ${d.storageGB} GB • ${d.resolution}")
            Text("Durasi terpakai: ${d.usedSeconds / 3600} j ${d.usedSeconds % 3600 / 60} m")
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
              if (d.status == "online") Button({ scope.launch { try { openStream(Api.streamUrl(d.id)) } catch (x: Exception) { msg = x.message ?: "" } } }) { Text("BUKA") }
              else Button({ act(d.id, "start") }, enabled = d.status == "offline") { Text("START CLOUD PHONE") }
              OutlinedButton({ act(d.id, "stop") }) { Text("STOP") }
              OutlinedButton({ act(d.id, "restart") }) { Text("RESTART") } } } } } }
  }
}

@SuppressLint("SetJavaScriptEnabled") @Composable fun Player(url: String, close: () -> Unit) {
  Box(Modifier.fillMaxSize().background(Color.Black)) {
    AndroidView(factory = { c -> WebView(c).apply {
      settings.javaScriptEnabled = true; settings.domStorageEnabled = true; settings.mediaPlaybackRequiresUserGesture = false
      webViewClient = WebViewClient(); loadUrl(url) } }, modifier = Modifier.fillMaxSize())
    TextButton(close, Modifier.align(Alignment.TopEnd).clip(RoundedCornerShape(12.dp)).background(Navy.copy(alpha = .6f))) { Text("✕ Tutup", color = Color.White) }
  }
}
