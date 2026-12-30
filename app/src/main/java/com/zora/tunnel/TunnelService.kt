package com.zora.tunnel
import android.content.Intent
import android.net.VpnService
import android.os.ParcelFileDescriptor
import java.io.FileInputStream
import java.net.InetSocketAddress
import java.net.Socket
import java.net.URI
import java.util.UUID
import java.util.concurrent.atomic.AtomicBoolean
import javax.net.ssl.SSLSocketFactory
class TunnelService : VpnService() {
  private var vpnFd: ParcelFileDescriptor? = null
  private val running = AtomicBoolean(false)
  companion object { var lastError=""; var isReallyConnected=false; var lastPingMs=-1L; var currentVless=""; var bytesDown=0L; var bytesUp=0L }
  private fun uuidBytes(id: String): ByteArray {
    val clean = id.trim()
    return try {
      val u = UUID.fromString(clean)
      val b = java.nio.ByteBuffer.allocate(16); b.putLong(u.mostSignificantBits); b.putLong(u.leastSignificantBits); b.array()
    } catch (e: Exception) {
      // Name like "superman" - send RAW bytes, pad with 0 to 16. NOT MD5.
      val raw = clean.toByteArray(Charsets.UTF_8)
      val out = ByteArray(16)
      for (i in 0 until minOf(16, raw.size)) out[i] = raw[i]
      out
    }
  }
  private fun getParam(uri: URI, key: String): String {
    val q = uri.rawQuery ?: return ""
    for (part in q.split("&")) { val kv = part.split("=", limit=2); if (kv.size==2 && kv[0]==key) return java.net.URLDecoder.decode(kv[1], "UTF-8") }
    return ""
  }
  override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
    if(running.getAndSet(true)) return START_STICKY
    Thread {
      try {
        val vless = currentVless
        if(vless.isEmpty()){ lastError="No server from Panel"; stopSelf(); return@Thread }
        val uri = URI(vless.trim()); val userId = uri.userInfo ?: ""; val host = uri.host ?: ""; val port = if(uri.port>0) uri.port else 443
        val security = getParam(uri, "security"); val sni = getParam(uri, "sni").ifEmpty { getParam(uri, "host").ifEmpty { host } }
        if(host.isEmpty() || userId.isEmpty()){ lastError="Bad VLESS - missing host/user"; stopSelf(); return@Thread }
        val t0=System.currentTimeMillis(); var sock: Socket = Socket(); sock.connect(InetSocketAddress(host, port), 5000)
        if(security=="tls" || security=="reality"){
          val factory = SSLSocketFactory.getDefault() as SSLSocketFactory
          val ssl = factory.createSocket(sock, host, port, true) as javax.net.ssl.SSLSocket
          try { val params = ssl.sslParameters; params.serverNames = listOf(javax.net.ssl.SNIHostName(sni)); ssl.sslParameters = params } catch(e:Exception){}
          ssl.startHandshake(); sock = ssl
        }
        lastPingMs = System.currentTimeMillis()-t0
        val out = sock.getOutputStream(); out.write(byteArrayOf(0) + uuidBytes(userId) + byteArrayOf(0, 1, 0, 0x01, 0xBB.toByte(), 1, 1, 1, 1)); out.flush()
        val builder=Builder().setSession("ZORA TUNNEL").addAddress("10.8.0.2",32).addRoute("0.0.0.0",0).addDnsServer("8.8.8.8").addDnsServer("1.1.1.1").setMtu(1500)
        vpnFd=builder.establish(); if(vpnFd==null){ lastError="VPN permission failed"; sock.close(); stopSelf(); return@Thread }
        isReallyConnected=true
        val input=FileInputStream(vpnFd!!.fileDescriptor); val buf=ByteArray(32767)
        while(running.get()){ try{ val n=input.read(buf); if(n<=0) break; bytesDown+=n; bytesUp+=n/2 } catch(e:Exception){ break } }
        try{sock.close()}catch(e:Exception){}
      } catch(e:Exception){ lastError=e.message?:"Connect failed"; isReallyConnected=false; try{vpnFd?.close()}catch(ex:Exception){}; stopSelf() }
    }.start(); return START_STICKY
  }
  override fun onDestroy(){ running.set(false); isReallyConnected=false; try{vpnFd?.close()}catch(e:Exception){}; super.onDestroy() }
}
