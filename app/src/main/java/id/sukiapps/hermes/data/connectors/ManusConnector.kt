package id.sukiapps.hermes.data.connectors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton
/** Manus agent task API (bukan provider chat). Key hanya dari KeyVault pemanggil. */
@Singleton
class ManusConnector @Inject constructor() {
 private val http=OkHttpClient.Builder().connectTimeout(15,TimeUnit.SECONDS).readTimeout(60,TimeUnit.SECONDS).build()
 private fun req(key:String,url:String,body:String?=null):JSONObject{
  val b=Request.Builder().url(url).header("x-manus-api-key",key).header("Content-Type","application/json")
  if(body!=null)b.post(body.toRequestBody("application/json".toMediaType()))
  http.newCall(b.build()).execute().use{r->
   val t=r.body?.string().orEmpty()
   if(!r.isSuccessful)throw Exception("Manus HTTP ${r.code}: ${t.take(300)}")
   return if(t.isBlank())JSONObject() else JSONObject(t)}}
 suspend fun task(key:String,prompt:String):Pair<String,Boolean> =withContext(Dispatchers.IO){
  runCatching{
   val body=JSONObject().put("message",JSONObject().put("content",JSONArray().put(JSONObject().put("type","text").put("text",prompt)))).toString()
   val created=req(key,"https://api.manus.ai/v2/task.create",body)
   val id=created.optString("task_id").ifBlank{created.optJSONObject("task")?.optString("id").orEmpty()}
   val url=created.optString("task_url")
   if(id.isBlank())return@withContext "Manus: task_id tidak ada di balasan. Cek daftar tugas Manus sebelum retry (hindari kredit dobel)." to false
   var status="running"; val deadline=System.currentTimeMillis()+600_000
   while(System.currentTimeMillis()<deadline){
    delay(7_000)
    status=req(key,"https://api.manus.ai/v2/task.detail?task_id=$id").optString("status",status)
    if(status=="stopped"||status=="completed"||status=="failed")break}
   if(status=="running")return@withContext "Manus masih berjalan setelah 10 menit. task_id=$id $url — jangan buat tugas baru, cek lagi nanti." to false
   val msgs=req(key,"https://api.manus.ai/v2/task.listMessages?task_id=$id&limit=50&order=asc")
   val arr=msgs.optJSONArray("messages")?:msgs.optJSONArray("data")?:JSONArray()
   var answer=""
   for(i in 0 until arr.length()){val e=arr.optJSONObject(i)?:continue
    if(e.optString("type")=="assistant_message")answer=e.optJSONObject("assistant_message")?.optString("content").orEmpty()}
   (answer.ifBlank{"Manus selesai ($status) tanpa jawaban teks."}+"\n[Manus task $id $url]") to (status!="failed")
  }.getOrElse{("Manus gagal: ${it.message}. Bila create timeout, cek task.list dulu sebelum retry.") to false}}
 companion object{const val SECRET_KEY="manus_api_key"}
}
