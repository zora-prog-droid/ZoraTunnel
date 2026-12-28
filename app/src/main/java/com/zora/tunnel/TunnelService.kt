package com.zora.tunnel

import android.content.Intent
import android.net.VpnService
import android.os.ParcelFileDescriptor

class TunnelService : VpnService() {
  private var pfd: ParcelFileDescriptor? = null
  private var thread: Thread? = null

  override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
    val builder = Builder()
    builder.setSession("ZORA TUNNEL")
    builder.addAddress("10.0.0.2", 32)
    builder.addRoute("0.0.0.0", 0)
    builder.addDnsServer("8.8.8.8")
    pfd = builder.establish()

    thread = Thread {
      try {
        val input = ParcelFileDescriptor.AutoCloseInputStream(pfd)
        val buf = ByteArray(32767)
        while (true) {
          val n = input.read(buf)
          if (n <= 0) break
        }
      } catch (e: Exception) {
      }
    }
    thread?.start()
    return START_STICKY
  }

  override fun onDestroy() {
    try {
      thread?.interrupt()
      pfd?.close()
    } catch (e: Exception) {
    }
    super.onDestroy()
  }
}
