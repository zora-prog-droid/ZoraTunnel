package com.zora.tunnel
import android.content.Intent
import android.net.VpnService
import android.os.Bundle
import android.widget.Button
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
class MainActivity : AppCompatActivity() {
  private var connected = false
  private lateinit var status: TextView
  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    setContentView(R.layout.activity_main)
    status = findViewById(R.id.status)
    val btn: Button = findViewById(R.id.btn)
    btn.setOnClickListener {
      if (!connected) {
        val intent = VpnService.prepare(this)
        if (intent != null) startActivityForResult(intent, 100) else startTunnel()
      } else { stopService(Intent(this, TunnelService::class.java)); connected = false; btn.text = "CONNECT"; status.text = "Disconnected" }
    }
  }
  override fun onActivityResult(rc: Int, res: Int, data: Intent?) { super.onActivityResult(rc, res, data); if (rc == 100 && res == RESULT_OK) startTunnel() }
  private fun startTunnel() { startService(Intent(this, TunnelService::class.java)); connected = true; findViewById<Button>(R.id.btn).text = "DISCONNECT"; status.text = "Connected - ZORA TUNNEL Active" }
}
