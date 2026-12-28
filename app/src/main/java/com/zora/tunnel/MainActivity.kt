package com.zora.tunnel

import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.VpnService
import android.os.Bundle
import android.provider.Settings
import android.widget.*
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import java.net.InetAddress
import kotlin.concurrent.thread

class MainActivity : AppCompatActivity() {
  private lateinit var prefs: android.content.SharedPreferences
  private var isConnected = false
  private var logText = StringBuilder()
  private lateinit var logView: TextView
  private lateinit var statusText: TextView
  private lateinit var pingText: TextView
  private lateinit var startBtn: Button
  private lateinit var downText: TextView
  private lateinit var upText: TextView
  private lateinit var serverText: TextView

  private val VPN_REQ = 1001

  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    setContentView(R.layout.activity_main)
    prefs = getSharedPreferences("zora", Context.MODE_PRIVATE)

    val home = findViewById<LinearLayout>(R.id.pageHome)
    val usage = findViewById<LinearLayout>(R.id.pageUsage)
    val logs = findViewById<LinearLayout>(R.id.pageLogs)
    val settings = findViewById<LinearLayout>(R.id.pageSettings)

    fun show(page: LinearLayout) {
      home.visibility = android.view.View.GONE
      usage.visibility = android.view.View.GONE
      logs.visibility = android.view.View.GONE
      settings.visibility = android.view.View.GONE
      page.visibility = android.view.View.VISIBLE
    }

    findViewById<Button>(R.id.navHome).setOnClickListener { show(home) }
    findViewById<Button>(R.id.navUsage).setOnClickListener { show(usage) }
    findViewById<Button>(R.id.navLogs).setOnClickListener { show(logs) }
    findViewById<Button>(R.id.navSettings).setOnClickListener { show(settings) }

    statusText = findViewById(R.id.statusText)
    pingText = findViewById(R.id.pingText)
    startBtn = findViewById(R.id.startBtn)
    downText = findViewById(R.id.downText)
    upText = findViewById(R.id.upText)
    serverText = findViewById(R.id.serverText)
    logView = findViewById(R.id.logView)

    serverText.text = prefs.getString("serverName", "No server - Import config in Settings")
    addLog("ZORA TUNNEL started")

    // Settings - Device ID
    findViewById<LinearLayout>(R.id.rowDeviceId).setOnClickListener { showDeviceId() }
    findViewById<TextView>(R.id.deviceIdShort).text = "ID: " + getMyDeviceId().take(12) + "..."

    // Settings - Owner import VLESS (only on your phone, never shown to friend)
    val cfgInput = findViewById<EditText>(R.id.cfgInput)
    val cfgSave = findViewById<Button>(R.id.cfgSave)
    val cfgStatus = findViewById<TextView>(R.id.cfgStatus)
    if (prefs.contains("vless")) cfgStatus.text = "Config saved - hidden"
    cfgSave.setOnClickListener {
      val v = cfgInput.text.toString().trim()
      if (v.isEmpty()) { Toast.makeText(this, "Paste VLESS first", Toast.LENGTH_SHORT).show(); return@setOnClickListener }
      prefs.edit().putString("vless", v).apply()
      cfgInput.setText("")
      cfgStatus.text = "Config saved - hidden"
      serverText.text = "ZORA Server - Ready"
      addLog("Config imported - hidden from UI")
      Toast.makeText(this, "Saved", Toast.LENGTH_SHORT).show()
    }

    // Settings - toggles (placeholders, saved)
    findViewById<CheckBox>(R.id.swAlwaysOn).setOnCheckedChangeListener { _, b -> prefs.edit().putBoolean("always", b).apply() }
    findViewById<CheckBox>(R.id.swHotspot).setOnCheckedChangeListener { _, b -> prefs.edit().putBoolean("hotspot", b).apply() }

    // START / STOP - YOUR rectangular button
    startBtn.setOnClickListener {
      if (!isConnected) {
        if (!prefs.contains("vless")) {
          Toast.makeText(this, "No config - Import in Settings first", Toast.LENGTH_LONG).show()
          show(settings)
          return@setOnClickListener
        }
        val intent = VpnService.prepare(this)
        if (intent != null) startActivityForResult(intent, VPN_REQ)
        else startVpn()
      } else {
        stopVpn()
      }
    }

    // Ping test
    findViewById<Button>(R.id.pingBtn).setOnClickListener { testPing() }
    testPing()
  }

  private fun getMyDeviceId(): String {
    return Settings.Secure.getString(contentResolver, Settings.Secure.ANDROID_ID) ?: "unknown"
  }

  private fun getInstallCode(): String {
    val id = getMyDeviceId()
    val h = id.hashCode().toString().replace("-", "")
    return h.padEnd(12, '0').take(4) + " " + h.padEnd(12, '0').substring(4, 8) + " " + h.padEnd(12, '0').substring(8, 12)
  }

  private fun showDeviceId() {
    val id = getMyDeviceId()
    val code = getInstallCode()
    val view = layoutInflater.inflate(R.layout.dialog_device, null)
    view.findViewById<TextView>(R.id.dId).text = id
    view.findViewById<TextView>(R.id.dCode).text = code
    val dlg = AlertDialog.Builder(this).setView(view).create()
    view.findViewById<Button>(R.id.btnCopy).setOnClickListener {
      val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
      cm.setPrimaryClip(ClipData.newPlainText("ZORA ID", "Device ID: $id\nInstall code: $code"))
      Toast.makeText(this, "Copied", Toast.LENGTH_SHORT).show()
    }
    view.findViewById<Button>(R.id.btnShare).setOnClickListener {
      val i = Intent(Intent.ACTION_SEND).apply { type = "text/plain"; putExtra(Intent.EXTRA_TEXT, "My ZORA ID:\nDevice ID: $id\nInstall code: $code") }
      startActivity(Intent.createChooser(i, "Share ZORA ID"))
    }
    view.findViewById<Button>(R.id.btnClose).setOnClickListener { dlg.dismiss() }
    dlg.show()
  }

  private fun testPing() {
    pingText.text = "Ping: ..."
    thread {
      try {
        val s = System.currentTimeMillis()
        val ok = InetAddress.getByName("8.8.8.8").isReachable(2000)
        val ms = System.currentTimeMillis() - s
        runOnUiThread { pingText.text = if (ok) "Ping: ${ms}ms" else "Ping: timeout" }
      } catch (e: Exception) {
        runOnUiThread { pingText.text = "Ping: --" }
      }
    }
  }

  private fun startVpn() {
    val intent = Intent(this, TunnelService::class.java)
    startService(intent)
    isConnected = true
    startBtn.text = "STOP"
    statusText.text = "Connected"
    serverText.text = "ZORA Server - Connected"
    downText.text = "Download: Active"
    upText.text = "Upload: Active"
    addLog("VPN Connected - START pressed")
    testPing()
  }

  private fun stopVpn() {
    stopService(Intent(this, TunnelService::class.java))
    isConnected = false
    startBtn.text = "START"
    statusText.text = "Not connected"
    downText.text = "Download: 0 B/s"
    upText.text = "Upload: 0 B/s"
    addLog("VPN Disconnected - STOP pressed")
  }

  override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
    super.onActivityResult(requestCode, resultCode, data)
    if (requestCode == VPN_REQ && resultCode == Activity.RESULT_OK) startVpn()
    else if (requestCode == VPN_REQ) Toast.makeText(this, "VPN permission denied", Toast.LENGTH_SHORT).show()
  }

  private fun addLog(s: String) {
    logText.append(s).append("\n")
    logView.text = logText.toString()
  }
}
