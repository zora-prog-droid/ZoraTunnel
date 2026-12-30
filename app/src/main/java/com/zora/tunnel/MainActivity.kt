package com.zora.tunnel
import android.app.Activity
import android.app.AlertDialog
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.VpnService
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.View
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import kotlin.concurrent.thread
class MainActivity : Activity() {
  private lateinit var prefs: android.content.SharedPreferences
  private var isConnected=false
  private val logText=StringBuilder(); private lateinit var logView:TextView
  private lateinit var statusText:TextView; private lateinit var pingText:TextView
  private lateinit var startBtn:Button; private lateinit var serverText:TextView
  private lateinit var serverNameText:TextView; private lateinit var serverNoteText:TextView
  private lateinit var downText:TextView; private lateinit var upText:TextView
  private lateinit var usageText:TextView; private lateinit var sellerMsg:TextView
  private lateinit var validText:TextView; private lateinit var devicesText:TextView
  private val VPN_REQ=1001; private val handler=Handler(Looper.getMainLooper())
  private var selectedServer: Panel.Server? = null
  private val checker=object:Runnable{ override fun run(){
    if(isConnected && !TunnelService.isReallyConnected){ if(TunnelService.lastError.isNotEmpty()){ addLog("FAILED: "+TunnelService.lastError); Toast.makeText(this@MainActivity,"Failed: "+TunnelService.lastError,Toast.LENGTH_LONG).show() }; setDisconnected() }
    else if(isConnected){ pingText.text="Ping: ${TunnelService.lastPingMs}ms"; downText.text="↓ ${TunnelService.bytesDown/1024} KB"; upText.text="↑ ${TunnelService.bytesUp/1024} KB" }
    handler.postDelayed(this,2000)
  }}
  override fun onCreate(savedInstanceState: Bundle?){
    super.onCreate(savedInstanceState); setContentView(R.layout.activity_main)
    prefs=getSharedPreferences("zora",Context.MODE_PRIVATE)
    val home=findViewById<LinearLayout>(R.id.pageHome); val usage=findViewById<LinearLayout>(R.id.pageUsage); val logs=findViewById<LinearLayout>(R.id.pageLogs); val settings=findViewById<ScrollView>(R.id.pageSettings)
    fun show(p:View){ home.visibility=View.GONE; usage.visibility=View.GONE; logs.visibility=View.GONE; settings.visibility=View.GONE; p.visibility=View.VISIBLE }
    findViewById<Button>(R.id.navHome).setOnClickListener{show(home)}; findViewById<Button>(R.id.navUsage).setOnClickListener{show(usage)}; findViewById<Button>(R.id.navLogs).setOnClickListener{show(logs)}; findViewById<Button>(R.id.navSettings).setOnClickListener{show(settings)}
    statusText=findViewById(R.id.statusText); pingText=findViewById(R.id.pingText); startBtn=findViewById(R.id.startBtn); serverText=findViewById(R.id.serverText); serverNameText=findViewById(R.id.serverName); serverNoteText=findViewById(R.id.serverNote); downText=findViewById(R.id.downText); upText=findViewById(R.id.upText); logView=findViewById(R.id.logView); usageText=findViewById(R.id.usageText); sellerMsg=findViewById(R.id.sellerMsg); validText=findViewById(R.id.validText); devicesText=findViewById(R.id.devicesText)
    findViewById<LinearLayout>(R.id.rowDeviceId).setOnClickListener{ showDeviceId() }
    findViewById<TextView>(R.id.deviceIdShort).text="ID: "+getMyDeviceId().take(12)+"..."
    findViewById<Button>(R.id.pingBtn).setOnClickListener{ testPing() }
    findViewById<Button>(R.id.copyLogs).setOnClickListener{ val cm=getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager; cm.setPrimaryClip(ClipData.newPlainText("logs",logText.toString())); Toast.makeText(this,"Logs copied",Toast.LENGTH_SHORT).show() }
    findViewById<Button>(R.id.clearLogs).setOnClickListener{ logText.clear(); logView.text="No logs yet. Tap Connect on Home to start logging." }
    findViewById<Button>(R.id.trialBtn).setOnClickListener{ showTrialDialog() }
    findViewById<LinearLayout>(R.id.serverCard).setOnClickListener{ showServerPicker() }
    startBtn.setOnClickListener{
      if(!isConnected){
        val s = selectedServer
        if(s==null){ Toast.makeText(this,"No server - check Panel",Toast.LENGTH_LONG).show(); return@setOnClickListener }
        if(s.locked){ Toast.makeText(this,"Locked by admin",Toast.LENGTH_SHORT).show(); return@setOnClickListener }
        if(s.vless.isEmpty()){ Toast.makeText(this,"Server offline - try another",Toast.LENGTH_SHORT).show(); return@setOnClickListener }
        TunnelService.currentVless=s.vless; TunnelService.lastError=""; TunnelService.isReallyConnected=false
        statusText.text="Connecting..."; startBtn.text="STOP"; addLog("Connecting to ${s.name}...")
        val intent=VpnService.prepare(this); if(intent!=null) startActivityForResult(intent,VPN_REQ) else startVpn()
      } else stopVpn()
    }
    addLog("ZORA TUNNEL started"); refreshPanel(); handler.post(checker)
  }
  private fun refreshPanel(){
    val url = "https://raw.githubusercontent.com/zora-prog-droid/ZoraTunnel/main/panel.json"
    thread{ val ok = Panel.fetch(url); runOnUiThread{
      if(!ok){ serverText.text="Panel offline - check connection"; return@runOnUiThread }
      sellerMsg.text=Panel.announcement; findViewById<TextView>(R.id.sellerDate).text=Panel.announcementDate
      val enabled = Panel.servers.filter{it.enabled}
      if(enabled.isNotEmpty() && selectedServer==null){ selectedServer=enabled.first{!it.locked}; updateServerCard() }
      else if(selectedServer!=null) updateServerCard()
      validText.text = prefs.getString("valid_through","No end date") ?: "No end date"
      devicesText.text = "1 allowed  this phone"
      usageText.text = "Today: ${TunnelService.bytesDown/1024/1024} MB\nThis week: ${TunnelService.bytesDown/1024/1024} MB\nTotal: ${TunnelService.bytesDown/1024/1024} MB"
      addLog("Panel synced - ${Panel.servers.size} servers")
    }}
  }
  private fun updateServerCard(){ val s=selectedServer ?: return; serverNameText.text=s.name; serverNoteText.text=s.type+" - "+s.note; serverText.text=s.name }
  private fun showServerPicker(){
    val view = layoutInflater.inflate(R.layout.dialog_servers, null)
    val list = view.findViewById<LinearLayout>(R.id.serverList)
    for(s in Panel.servers){
      val btn = Button(this); btn.text = s.name+" - "+s.type+if(s.locked)" 🔒 Locked by admin" else ""; btn.setOnClickListener{ if(s.locked){ Toast.makeText(this,"Locked by admin",Toast.LENGTH_SHORT).show(); return@setOnClickListener }; selectedServer=s; updateServerCard(); addLog("Server selected: ${s.name}"); dlgRef?.dismiss() }
      list.addView(btn)
    }
    val dlg = AlertDialog.Builder(this).setView(view).create(); dlgRef=dlg; dlg.show()
  }
  private var dlgRef: AlertDialog? = null
  private fun showTrialDialog(){
    val view = layoutInflater.inflate(R.layout.dialog_trial, null)
    val input = view.findViewById<EditText>(R.id.trialInput)
    val dlg = AlertDialog.Builder(this).setView(view).create()
    view.findViewById<Button>(R.id.trialSave).setOnClickListener{
      val code = input.text.toString().trim()
      val days = Panel.trialCodes[code]
      if(days==null){ Toast.makeText(this,"Invalid trial code",Toast.LENGTH_SHORT).show(); return@setOnClickListener }
      prefs.edit().putString("valid_through","Trial - $days days").apply(); validText.text="Trial - $days days"; Toast.makeText(this,"Trial activated - $days days",Toast.LENGTH_LONG).show(); dlg.dismiss(); refreshPanel()
    }
    view.findViewById<Button>(R.id.trialClose).setOnClickListener{ dlg.dismiss() }
    dlg.show()
  }
  private fun getMyDeviceId(): String = Settings.Secure.getString(contentResolver, Settings.Secure.ANDROID_ID) ?: "unknown"
  private fun getInstallCode(): String { val h=getMyDeviceId().hashCode().toString().replace("-","").padEnd(12,'0'); return h.substring(0,4)+" "+h.substring(4,8)+" "+h.substring(8,12) }
  private fun showDeviceId(){
    val id=getMyDeviceId(); val code=getInstallCode(); val view=layoutInflater.inflate(R.layout.dialog_device,null)
    view.findViewById<TextView>(R.id.dId).text=id; view.findViewById<TextView>(R.id.dCode).text=code
    val dlg=AlertDialog.Builder(this).setView(view).create()
    view.findViewById<Button>(R.id.btnCopy).setOnClickListener{ val cm=getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager; cm.setPrimaryClip(ClipData.newPlainText("ZORA ID","Device ID: $id\nInstall code: $code")); Toast.makeText(this,"Copied",Toast.LENGTH_SHORT).show() }
    view.findViewById<Button>(R.id.btnShare).setOnClickListener{ val i=Intent(Intent.ACTION_SEND).apply{type="text/plain"; putExtra(Intent.EXTRA_TEXT,"My ZORA ID:\nDevice ID: $id\nInstall code: $code")}; startActivity(Intent.createChooser(i,"Share ZORA ID")) }
    view.findViewById<Button>(R.id.btnClose).setOnClickListener{ dlg.dismiss() }; dlg.show()
  }
  private fun testPing(){ pingText.text="Ping: ..."; thread{ try{ val s=System.currentTimeMillis(); val ok=java.net.InetAddress.getByName("8.8.8.8").isReachable(2000); val ms=System.currentTimeMillis()-s; runOnUiThread{pingText.text=if(ok)"Ping: ${ms}ms" else "Ping: timeout"} }catch(e:Exception){ runOnUiThread{pingText.text="Ping: --"} } } }
  private fun startVpn(){ startService(Intent(this,TunnelService::class.java)); isConnected=true; addLog("VPN service started - real handshake...") }
  private fun setDisconnected(){ isConnected=false; TunnelService.isReallyConnected=false; startBtn.text="START"; statusText.text="Not connected"; pingText.text="Ping: --"; downText.text="↓ 0 KB"; upText.text="↑ 0 KB" }
  private fun stopVpn(){ stopService(Intent(this,TunnelService::class.java)); addLog("VPN Disconnected"); setDisconnected() }
  override fun onActivityResult(rc:Int, res:Int, d:Intent?){ super.onActivityResult(rc,res,d); if(rc==VPN_REQ && res==Activity.RESULT_OK) startVpn(); else if(rc==VPN_REQ){ Toast.makeText(this,"VPN permission denied",Toast.LENGTH_SHORT).show(); setDisconnected() } }
  private fun addLog(s:String){ logText.append(s).append("\n"); logView.text=logText.toString() }
}
