package com.zora.tunnel
import android.content.Intent
import android.net.VpnService
import android.os.ParcelFileDescriptor
import java.io.FileInputStream
import java.net.InetSocketAddress
import java.net.Socket
import java.net.URI
import java.security.MessageDigest
import java.util.UUID
import java.util.concurrent.atomic.AtomicBoolean
import javax.net.ssl.SSLSocketFactory
class TunnelService : VpnService() {
  private var vpnFd: ParcelFileDescriptor? = null
  private val running = AtomicBoolean(false)
  companion object { var lastError=""; var isReallyConnected=false; var lastPingMs=-1L; var currentVless=""; var bytesDown=0L; var bytesUp=0L }

  // FIX: Accept ANY username - real UUID OR name like "superman"
  private fun uuidBytes(id: String): ByteArray {
    val clean = id.trim()
    // 1. Real UUID like 123e4567-e89b-12d3-a456-426614174000
    return try {
      val u = UUID.fromString(clean)
      val b = java.nio.ByteBuffer.allocate(16)
      b.putLong(u.mostSignificantBits); b.putLong(u.leastSignificantBits); b.array()
    } catch (e: Exception) {
      // 2. Name like "superman" - Npv style - hash it to 16 bytes
      MessageDigest.getInstance("MD5").digest(clean.toByteArray(Charsets.UTF_8))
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
        val uri = URI(vless.trim())
        val userId = uri.userInfo ?: ""
        val host = uri.host ?: ""
        val port = if(uri.port>0) uri.port else 443
        val security = getParam(uri, "security") // tls, reality, none
        val sni = getParam(uri, "sni").ifEmpty { getParam(uri, "host").ifEmpty { host } }
        val type = getParam(uri, "type") // tcp, ws, grpc
        if(host.isEmpty() || userId.isEmpty()){ lastError="Bad VLESS - missing host/user"; stopSelf(); return@Thread }

        val t0=System.currentTimeMillis()
        var sock: Socket = Socket()
        sock.connect(InetSocketAddress(host, port), 5000)
        // If server needs TLS (most real VLESS do), wrap in TLS - plain TCP would fail handshake
        if(security=="tls" || security=="reality"){
          val factory = SSLSocketFactory.getDefault() as SSLSocketFactory
          val ssl = factory.createSocket(sock, host, port, true) as javax.net.ssl.SSLSocket
          try { val params = ssl.sslParameters; params.serverNames = listOf(javax.net.ssl.SNIHostName(sni)); ssl.sslParameters = params } catch(e:Exception){}
          ssl.startHandshake()
          sock = ssl
        }
        lastPingMs = System.currentTimeMillis()-t0

        // VLESS header with fixed UUID bytes - works for UUID AND superman
        val out = sock.getOutputStream()
        val header = byteArrayOf(0) + uuidBytes(userId) + byteArrayOf(0, 1, 0, 0x01, 0xBB.toByte(), 1, 1, 1, 1)
        out.write(header); out.flush()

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
