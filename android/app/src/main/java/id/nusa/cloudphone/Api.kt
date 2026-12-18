package id.nusa.cloudphone
import okhttp3.*; import okhttp3.MediaType.Companion.toMediaType; import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject; import kotlinx.coroutines.*

data class Device(val id: String, val name: String, val status: String, val android: String,
                  val ramMB: Int, val storageGB: Int, val resolution: String, val usedSeconds: Long)

object Api {
  private val http = OkHttpClient(); var token = ""
  private suspend fun call(method: String, path: String, body: JSONObject? = null): JSONObject = withContext(Dispatchers.IO) {
    val rb = (body?.toString() ?: "{}").toRequestBody("application/json".toMediaType())
    val req = Request.Builder().url(BuildConfig.API_BASE + path).header("Authorization", "Bearer $token")
      .method(method, if (method == "GET") null else rb).build()
    http.newCall(req).execute().use { r ->
      val j = JSONObject(r.body?.string().orEmpty().ifBlank { "{}" })
      if (!r.isSuccessful) throw Exception(j.optString("error", "HTTP ${r.code}")); j }
  }
  suspend fun login(email: String, pw: String, register: Boolean) {
    token = call("POST", if (register) "/auth/register" else "/auth/login",
      JSONObject().put("email", email).put("password", pw)).getString("token") }
  suspend fun devices(): Pair<String, List<Device>> {
    val j = call("GET", "/devices"); val a = j.getJSONArray("devices")
    return j.getString("plan") to (0 until a.length()).map { a.getJSONObject(it).let { d -> Device(d.getString("id"), d.getString("name"),
      d.getString("status"), d.getString("android"), d.getInt("ramMB"), d.getInt("storageGB"), d.getString("resolution"), d.optLong("usedSeconds")) } } }
  suspend fun create(name: String) = call("POST", "/devices", JSONObject().put("name", name))
  suspend fun action(id: String, act: String) = call("POST", "/devices/$id/$act")
  suspend fun streamUrl(id: String) = call("GET", "/devices/$id/stream").getString("url")
}
