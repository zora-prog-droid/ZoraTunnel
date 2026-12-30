package com.zora.tunnel
import org.json.JSONObject
import java.net.URL
import android.util.Base64
object Panel {
  data class Server(val name:String, val type:String, val note:String, val enabled:Boolean, val locked:Boolean, val vless:String)
  var announcement=""; var announcementDate=""; var servers=listOf<Server>(); var trialCodes=mapOf<String,Int>()
  fun fetch(url:String): Boolean {
    return try {
      val txt = URL(url).readText()
      val j = JSONObject(txt)
      announcement = j.optString("announcement","")
      announcementDate = j.optString("announcement_date","")
      val arr = j.getJSONArray("servers"); val list = mutableListOf<Server>()
      for(i in 0 until arr.length()){
        val s = arr.getJSONObject(i)
        val enc = s.optString("vless_enc","")
        val vless = try { String(Base64.decode(enc, Base64.DEFAULT)) } catch(e:Exception){ "" }
        list.add(Server(s.optString("name"), s.optString("type"), s.optString("note"), s.optBoolean("enabled",true), s.optBoolean("locked",false), vless))
      }
      servers = list
      val tc = j.optJSONObject("trial_codes"); val m = mutableMapOf<String,Int>()
      if(tc!=null){ val k = tc.keys(); while(k.hasNext()){ val key=k.next(); m[key]=tc.optInt(key,7) } }
      trialCodes = m
      true
    } catch(e:Exception){ false }
  }
}
