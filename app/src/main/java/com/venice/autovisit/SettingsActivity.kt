package com.venice.autovisit

import android.content.ClipboardManager
import android.content.Context
import android.graphics.Color
import android.os.Bundle
import android.text.InputType
import android.util.Base64
import android.view.Gravity
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import java.net.HttpURLConnection
import java.net.InetSocketAddress
import java.net.Proxy
import java.net.URL

class SettingsActivity : AppCompatActivity() {

    private lateinit var px: EditText
    private lateinit var us: EditText
    private lateinit var log: TextView
    private var lastGood: List<String> = emptyList()
    private var lastBad: List<String> = emptyList()
    private var testing = false

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        val sp = getSharedPreferences("cfg", Context.MODE_PRIVATE)

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(28, 40, 28, 28)
            setBackgroundColor(Color.parseColor("#111111"))
        }
        val scroll = ScrollView(this)
        scroll.addView(root)
        setContentView(scroll)

        root.addView(label("PROXIES — ek line par ek: host:port:user:pass"))
        px = EditText(this).apply {
            setTextColor(Color.WHITE)
            setHintTextColor(Color.GRAY)
            hint = "1.2.3.4:8080:user:pass"
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE
            setText(sp.getString("proxies", "") ?: "")
            minLines = 6
            gravity = Gravity.TOP
        }
        root.addView(px, lp())

        val pRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        pRow.addView(btn("PASTE") {
            val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            val t = cm.primaryClip?.getItemAt(0)?.text?.toString() ?: return@btn
            px.setText((px.text.toString() + "\n" + t).trim())
        }, w())
        pRow.addView(btn("CLEAR") { px.setText("") }, w())
        root.addView(pRow)

        root.addView(label("URLS — 4 alag subdomain, ek line par ek"))
        us = EditText(this).apply {
            setTextColor(Color.WHITE)
            setHintTextColor(Color.GRAY)
            hint = "https://a.domain.com/page"
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE
            setText(sp.getString("urls", "") ?: "")
            minLines = 4
            gravity = Gravity.TOP
        }
        root.addView(us, lp())

        val uRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        uRow.addView(btn("PASTE") {
            val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            val t = cm.primaryClip?.getItemAt(0)?.text?.toString() ?: return@btn
            us.setText((us.text.toString() + "\n" + t).trim())
        }, w())
        uRow.addView(btn("CLEAR") { us.setText("") }, w())
        root.addView(uRow)

        log = TextView(this).apply {
            setTextColor(Color.parseColor("#7CFC98"))
            textSize = 12f
            setPadding(0, 24, 0, 24)
        }
        root.addView(log)

        val aRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        aRow.addView(btn("TEST PROXIES") { startTest() }, w())
        aRow.addView(btn("REMOVE FAILED") { removeFailed() }, w())
        root.addView(aRow)

        val sRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        sRow.addView(btn("SAVE") { save(sp) }, w())
        sRow.addView(btn("SAVE + BACK") { save(sp); finish() }, w())
        root.addView(sRow)
    }

    private fun lp() = LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = 14 }

    private fun w() = LinearLayout.LayoutParams(0, -2, 1f).apply { rightMargin = 10 }

    private fun label(t: String) = TextView(this).apply {
        text = t
        setTextColor(Color.parseColor("#FFD166"))
        textSize = 12f
        setPadding(0, 18, 0, 10)
    }

    private fun btn(t: String, act: () -> Unit) = Button(this).apply {
        text = t
        textSize = 12f
        setOnClickListener { act() }
    }

    private fun lines(): List<String> =
        px.text.toString().split("\n").map { it.trim() }.filter { it.isNotEmpty() }

    private fun startTest() {
        if (testing) return
        val list = lines()
        if (list.isEmpty()) { log.text = "pehle proxy daal"; return }
        testing = true
        log.text = "testing ${list.size} proxies..."
        val good = mutableListOf<String>()
        val bad = mutableListOf<String>()

        Thread {
            for (line in list) {
                val p = line.split(":")
                val ok = if (p.size >= 4) probe(p[0], p[1].toIntOrNull() ?: 0, p[2], p[3]) else false
                if (ok) good.add(line) else bad.add(line)
                runOnUiThread {
                    log.text = "tested ${good.size + bad.size}/${list.size}\nok ${good.size} | fail ${bad.size}"
                }
            }
            lastGood = good
            lastBad = bad
            testing = false
            runOnUiThread {
                log.text = "DONE\nok ${good.size} | fail ${bad.size}\nREMOVE FAILED dabao"
            }
        }.start()
    }

    private fun probe(host: String, port: Int, user: String, pass: String): Boolean {
        var c: HttpURLConnection? = null
        return try {
            val proxy = Proxy(Proxy.Type.HTTP, InetSocketAddress(host, port))
            c = URL("https://api.ipify.org").openConnection(proxy) as HttpURLConnection
            c.connectTimeout = 12000
            c.readTimeout = 12000
            c.requestMethod = "GET"
            val auth = Base64.encodeToString("$user:$pass".toByteArray(), Base64.NO_WRAP)
            c.setRequestProperty("Proxy-Authorization", "Basic $auth")
            c.responseCode == 200
        } catch (e: Exception) {
            false
        } finally {
            try { c?.disconnect() } catch (e: Exception) {}
        }
    }

    private fun removeFailed() {
        if (lastBad.isEmpty()) { log.text = "pehle TEST chalao"; return }
        px.setText(lastGood.joinToString("\n"))
        log.text = "${lastBad.size} fail hataye, ${lastGood.size} bache\n(SAVE dabana mat bhool)"
        lastBad = emptyList()
    }

    private fun save(sp: android.content.SharedPreferences) {
        val p = lines().filter { it.split(":").size >= 4 }.distinct()
        val u = us.text.toString().split("\n").map { it.trim() }
            .filter { it.startsWith("http") }.distinct()
        sp.edit().putString("proxies", p.joinToString("\n"))
            .putString("urls", u.joinToString("\n"))
            .putBoolean("seeded", true).apply()
        log.text = "saved — proxies ${p.size} | urls ${u.size}"
    }
}
