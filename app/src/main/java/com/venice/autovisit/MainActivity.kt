package com.venice.autovisit

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.Message
import android.webkit.CookieManager
import android.webkit.HttpAuthHandler
import android.webkit.ProxyConfig
import android.webkit.ProxyController
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Button
import android.widget.FrameLayout
import android.widget.GridLayout
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import java.net.InetSocketAddress
import java.net.Proxy
import kotlin.random.Random

class MainActivity : AppCompatActivity() {

    private data class Dev(val ua: String, val ch: String, val lang: String)

    private val devs = listOf(
        Dev("Mozilla/5.0 (Linux; Android 13; SM-S918B) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0.0.0 Mobile Safari/537.36",
            "\"Chromium\";v=\"124\", \"Google Chrome\";v=\"124\", \"Not-A.Brand\";v=\"99\"", "en-US"),
        Dev("Mozilla/5.0 (Linux; Android 14; Pixel 8 Pro) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Mobile Safari/537.36",
            "\"Chromium\";v=\"126\", \"Google Chrome\";v=\"126\", \"Not-A.Brand\";v=\"99\"", "en-US"),
        Dev("Mozilla/5.0 (Linux; Android 12; Redmi Note 11) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/122.0.0.0 Mobile Safari/537.36",
            "\"Chromium\";v=\"122\", \"Google Chrome\";v=\"122\", \"Not-A.Brand\";v=\"99\"", "en-US"),
        Dev("Mozilla/5.0 (Linux; Android 13; OnePlus 11) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/125.0.0.0 Mobile Safari/537.36",
            "\"Chromium\";v=\"125\", \"Google Chrome\";v=\"125\", \"Not-A.Brand\";v=\"99\"", "en-US"),
        Dev("Mozilla/5.0 (Linux; Android 14; moto g84 5G) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/123.0.0.0 Mobile Safari/537.36",
            "\"Chromium\";v=\"123\", \"Google Chrome\";v=\"123\", \"Not-A.Brand\";v=\"99\"", "en-US"),
        Dev("Mozilla/5.0 (Linux; Android 13; SM-A546B) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/121.0.0.0 Mobile Safari/537.36",
            "\"Chromium\";v=\"121\", \"Google Chrome\";v=\"121\", \"Not-A.Brand\";v=\"99\"", "en-GB")
    )

    private val zones = listOf(
        Triple("America/New_York", 300, "America/New_York"),
        Triple("America/Chicago", 360, "America/Chicago"),
        Triple("America/Los_Angeles", 480, "America/Los_Angeles")
    )

    private inner class Slot(val i: Int) {
        val h = Handler(Looper.getMainLooper())
        lateinit var cell: FrameLayout
        var web: WebView? = null
        var proxy: Array<String>? = null
    }

    private val slots = mutableListOf<Slot>()
    private val pool = mutableListOf<Array<String>>()
    private val urls = mutableListOf<String>()
    private val main = Handler(Looper.getMainLooper())
    private lateinit var grid: GridLayout
    private lateinit var status: TextView
    private var running = false
    private var visits = 0
    private var round = 0
    private var pending = 0
    private var pIdx = 0

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val bar = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        status = TextView(this).apply {
            textSize = 11f; setPadding(18, 18, 18, 18); setTextColor(Color.WHITE)
        }
        val cfgBtn = Button(this).apply { text = "SETUP"; textSize = 11f }
        val btn = Button(this).apply { text = "START"; textSize = 11f }
        bar.addView(status, LinearLayout.LayoutParams(0, -2, 1f))
        bar.addView(cfgBtn)
        bar.addView(btn)
        grid = GridLayout(this).apply { rowCount = 2; columnCount = 2 }
        root.addView(bar)
        root.addView(grid, LinearLayout.LayoutParams(-1, 0, 1f))
        root.setBackgroundColor(Color.BLACK)
        setContentView(root)

        for (i in 0 until 4) {
            val s = Slot(i)
            s.cell = FrameLayout(this)
            val lp = GridLayout.LayoutParams(GridLayout.spec(i / 2, 1f), GridLayout.spec(i % 2, 1f))
            lp.width = 0; lp.height = 0
            grid.addView(s.cell, lp)
            slots.add(s)
        }

        cfgBtn.setOnClickListener {
            if (running) return@setOnClickListener
            startActivity(Intent(this, SettingsActivity::class.java))
        }

        btn.setOnClickListener {
            if (!running) {
                loadConfig()
                if (pool.isEmpty() || urls.isEmpty()) {
                    status.text = "SETUP kholke proxy + url daal"
                    startActivity(Intent(this, SettingsActivity::class.java))
                    return@setOnClickListener
                }
                running = true; btn.text = "STOP"; startRound()
            } else {
                running = false; btn.text = "START"; stopAll()
            }
        }
    }

    override fun onResume() {
        super.onResume()
        if (!running) loadConfig()
    }

    private fun loadConfig() {
        val sp = getSharedPreferences("cfg", Context.MODE_PRIVATE)
        if (!sp.getBoolean("seeded", false)) {
            val pa = runCatching {
                assets.open("proxies.txt").bufferedReader().readLines()
                    .map { it.trim() }.filter { it.isNotEmpty() }
            }.getOrDefault(emptyList())
            val ua = runCatching {
                assets.open("urls.txt").bufferedReader().readLines()
                    .map { it.trim() }.filter { it.startsWith("http") }
            }.getOrDefault(emptyList())
            sp.edit().putString("proxies", pa.joinToString("\n"))
                .putString("urls", ua.joinToString("\n"))
                .putBoolean("seeded", true).apply()
        }
        pool.clear()
        sp.getString("proxies", "")?.split("\n")?.map { it.trim() }
            ?.filter { it.split(":").size >= 4 }
            ?.forEach { pool.add(it.split(":").toTypedArray()) }
        urls.clear()
        sp.getString("urls", "")?.split("\n")?.map { it.trim() }
            ?.filter { it.startsWith("http") }
            ?.forEach { urls.add(it) }
        status.text = "proxies ${pool.size} | urls ${urls.size} | visits $visits"
    }

    private fun stopAll() {
        main.removeCallbacksAndMessages(null)
        for (s in slots) {
            s.h.removeCallbacksAndMessages(null)
            s.web?.let { s.cell.removeAllViews(); it.destroy() }
            s.web = null
        }
        pending = 0
        status.text = "stopped | total $visits"
    }

    private fun startRound() {
        if (!running || pool.isEmpty() || urls.isEmpty()) return
        round++
        val px = pool[pIdx % pool.size]; pIdx++
        pending = slots.size
        status.text = "round $round | visit $visits | ${px[0]}"
        setProxy(px[0], px[1].toInt()) {
            CookieManager.getInstance().removeAllCookies(null)
            CookieManager.getInstance().flush()
            for (s in slots) {
                s.h.postDelayed({ launch(s, px) }, Random.nextLong(2000, 7000) * (s.i + 1))
            }
        }
    }

    private fun setProxy(host: String, port: Int, then: () -> Unit) {
        val cfg = ProxyConfig.Builder()
            .addProxy(Proxy(Proxy.Type.HTTP, InetSocketAddress(host, port)))
            .build()
        ProxyController.getInstance().setProxyOverride(listOf(cfg), { it.run() }) {
            main.postDelayed(then, 500)
        }
    }

    private fun done(s: Slot) {
        s.web?.let { s.cell.removeAllViews(); it.destroy() }
        s.web = null
        pending--
        if (pending <= 0 && running) {
            main.postDelayed({ if (running) startRound() }, Random.nextLong(12000, 35000))
        }
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun launch(s: Slot, px: Array<String>) {
        if (!running) return
        s.proxy = px
        val d = devs.random()
        val z = zones.random()
        val url = urls[s.i % urls.size]

        val w = WebView(this)
        s.web = w
        s.cell.addView(w, FrameLayout.LayoutParams(-1, -1))

        w.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            databaseEnabled = true
            userAgentString = d.ua
            setSupportMultipleWindows(true)
            javaScriptCanOpenWindowsAutomatically = true
            loadWithOverviewMode = true
            useWideViewPort = true
            cacheMode = WebSettings.LOAD_DEFAULT
        }

        w.webViewClient = object : WebViewClient() {
            override fun onReceivedHttpAuthRequest(v: WebView, hd: HttpAuthHandler, host: String?, realm: String?) {
                val p = s.proxy
                if (p != null && host == p[0]) hd.proceed(p[2], p[3]) else hd.cancel()
            }
            override fun onPageStarted(v: WebView, u: String?, fav: android.graphics.Bitmap?) {
                v.evaluateJavascript(humanJs(d, z), null)
            }
            override fun onReceivedError(v: WebView, r: WebResourceRequest, e: WebResourceError) {
                status.text = "err: ${e.description} @${px[0]}"
            }
        }

        w.webChromeClient = object : WebChromeClient() {
            override fun onCreateWindow(v: WebView, dlg: Boolean, user: Boolean, res: Message): Boolean {
                val pop = WebView(this@MainActivity)
                pop.settings.javaScriptEnabled = true
                pop.webViewClient = WebViewClient()
                v.addView(pop)
                (res.obj as WebView.WebViewTransport).webView = pop
                res.sendToTarget()
                s.h.postDelayed({ pop.destroy() }, 8000)
                return true
            }
        }

        visits++
        w.loadUrl(url, mapOf(
            "Accept-Language" to "${d.lang},en;q=0.9",
            "Sec-CH-UA" to d.ch,
            "Sec-CH-UA-Mobile" to "?1",
            "Sec-CH-UA-Platform" to "\"Android\""
        ))

        s.h.postDelayed({ if (running) done(s) }, Random.nextLong(45000, 95000))
    }

    private fun humanJs(d: Dev, z: Triple<String, Int, String>): String {
        val cores = listOf(4, 6, 8).random()
        val mem = listOf(4, 6, 8).random()
        return """
(function(){
 try{
  var tz='${z.first}', off=${z.second};
  var ro=Intl.DateTimeFormat.prototype.resolvedOptions;
  Intl.DateTimeFormat.prototype.resolvedOptions=function(){var r=ro.call(this);try{r.timeZone=tz;}catch(e){}return r;};
  Date.prototype.getTimezoneOffset=function(){return off;};
  Object.defineProperty(navigator,'webdriver',{get:function(){return false;}});
  Object.defineProperty(navigator,'hardwareConcurrency',{get:function(){return $cores;}});
  Object.defineProperty(navigator,'deviceMemory',{get:function(){return $mem;}});
  Object.defineProperty(navigator,'languages',{get:function(){return ['${d.lang}','en'];}});
  Object.defineProperty(navigator,'language',{get:function(){return '${d.lang}';}});
 }catch(e){}
 function rnd(a,b){return a+Math.random()*(b-a);}
 function tap(){
  try{
   var x=rnd(15,innerWidth-15), y=rnd(50,innerHeight-50);
   var el=document.elementFromPoint(x,y); if(!el) return;
   ['mousedown','mouseup','click'].forEach(function(t){
     el.dispatchEvent(new MouseEvent(t,{bubbles:true,cancelable:true,view:window,clientX:x,clientY:y}));
   });
  }catch(e){}
 }
 var dir=1;
 function step(){
  try{
   if(Math.random()<0.2) dir=-dir;
   var maxY=Math.max(0,(document.body?document.body.scrollHeight:3000)-innerHeight);
   var from=window.scrollY||0;
   var to=Math.max(0,Math.min(maxY, from + rnd(50,260)*dir));
   var t0=performance.now(), dur=rnd(240,950);
   function anim(t){
    var p=Math.min(1,(t-t0)/dur);
    var e=p<0.5?2*p*p:-1+(4-2*p)*p;
    window.scrollTo(0, from+(to-from)*e);
    if(p<1){ requestAnimationFrame(anim); }
    else { if(Math.random()<0.5) tap(); setTimeout(step, rnd(800,4200)); }
   }
   requestAnimationFrame(anim);
  }catch(e){ setTimeout(step, 1500); }
 }
 setTimeout(function(){ if(Math.random()<0.7) tap(); step(); }, rnd(1000,3200));
})();
""".trimIndent()
    }
}
