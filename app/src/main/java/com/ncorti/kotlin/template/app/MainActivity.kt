package com.ncorti.kotlin.template.app
package com.ncorti.kotlin.template.app

import android.annotation.SuppressLint
import android.content.ClipData
import android.content.ClipboardManager
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.provider.MediaStore
import android.webkit.CookieManager
import android.webkit.WebResourceRequest
import android.webkit.WebStorage
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Button
import android.widget.TextView
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.widget.SwitchCompat
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class MainActivity : AppCompatActivity() {

    private lateinit var webView: WebView
    private lateinit var tvCount: TextView
    private val fbUrl = "https://facebook.com"
    private var isDesktopMode = false
    private var isAutoSaveEnabled = true
    private var lastSavedUid = ""

    private val mobileUserAgent = "Mozilla/5.0 (Linux; Android 13; Mobile) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Mobile Safari/537.36"
    private val desktopUserAgent = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Safari/537.36"

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        webView = findViewById(R.id.webView)
        tvCount = findViewById(R.id.tvCount)
        val switchAutoSave = findViewById<SwitchCompat>(R.id.switchAutoSave)
        val btnCopyUid = findViewById<Button>(R.id.btnCopyUid)
        val btnCopyCookie = findViewById<Button>(R.id.btnCopyCookie)
        val btnClearData = findViewById<Button>(R.id.btnClearData)
        val btnDesktopMode = findViewById<Button>(R.id.btnDesktopMode)
        val btnDownloadSheet = findViewById<Button>(R.id.btnDownloadSheet)

        val prefs = getSharedPreferences("AutoSheetPrefs", Context.MODE_PRIVATE)
        isAutoSaveEnabled = prefs.getBoolean("auto_save", true)
        switchAutoSave.isChecked = isAutoSaveEnabled
        switchAutoSave.text = if (isAutoSaveEnabled) "Auto-Save: ON" else "Auto-Save: OFF"

        updateSavedCount()

        switchAutoSave.setOnCheckedChangeListener { _, isChecked ->
            isAutoSaveEnabled = isChecked
            prefs.edit().putBoolean("auto_save", isChecked).apply()
            switchAutoSave.text = if (isChecked) "Auto-Save: ON" else "Auto-Save: OFF"
            val msg = if (isChecked) "অটো সেভ চালু হয়েছে!" else "অটো সেভ বন্ধ করা হয়েছে!"
            Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()
        }

        webView.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            databaseEnabled = true
            useWideViewPort = true
            loadWithOverviewMode = true
            userAgentString = mobileUserAgent
        }

        val cookieManager = CookieManager.getInstance()
        cookieManager.setAcceptCookie(true)
        cookieManager.setAcceptThirdPartyCookies(webView, true)

        webView.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
                return false
            }

            override fun onPageFinished(view: WebView?, url: String?) {
                super.onPageFinished(view, url)
                autoSaveLoginData(cookieManager)
            }
        }

        webView.loadUrl(fbUrl)

        btnCopyUid.setOnClickListener {
            val cookies = cookieManager.getCookie(fbUrl) ?: ""
            val uid = extractUidFromCookie(cookies)
            if (uid != null) {
                copyToClipboard("FB UID", uid)
                Toast.makeText(this, "UID কপি হয়েছে: $uid", Toast.LENGTH_SHORT).show()
            } else {
                Toast.makeText(this, "লগইন করা নেই!", Toast.LENGTH_SHORT).show()
            }
        }

        btnCopyCookie.setOnClickListener {
            val cookies = cookieManager.getCookie(fbUrl)
            if (!cookies.isNullOrEmpty() && cookies.contains("c_user")) {
                copyToClipboard("FB Cookies", cookies)
                Toast.makeText(this, "Cookies কপি হয়েছে!", Toast.LENGTH_SHORT).show()
            } else {
                Toast.makeText(this, "লগইন করা নেই!", Toast.LENGTH_SHORT).show()
            }
        }

        btnClearData.setOnClickListener {
            cookieManager.removeAllCookies(null)
            cookieManager.flush()
            WebStorage.getInstance().deleteAllData()
            webView.clearCache(true)
            webView.clearHistory()
            lastSavedUid = ""
            webView.loadUrl(fbUrl)
            Toast.makeText(this, "ক্লিয়ার হয়েছে! নতুন আইডি লগইন করুন", Toast.LENGTH_SHORT).show()
        }

        btnDesktopMode.setOnClickListener {
            isDesktopMode = !isDesktopMode
            if (isDesktopMode) {
                webView.settings.userAgentString = desktopUserAgent
                btnDesktopMode.text = "Desktop: ON"
            } else {
                webView.settings.userAgentString = mobileUserAgent
                btnDesktopMode.text = "Desktop: OFF"
            }
            webView.reload()
        }

        btnDownloadSheet.setOnClickListener {
            exportTodayToCsvAndOpen()
        }

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (webView.canGoBack()) webView.goBack() else finish()
            }
        })
    }

    private fun getTodayDateString(): String {
        return SimpleDateFormat("dd-MM-yyyy", Locale.getDefault()).format(Date())
    }

    private fun autoSaveLoginData(cookieManager: CookieManager) {
        if (!isAutoSaveEnabled) return

        val cookies = cookieManager.getCookie(fbUrl) ?: ""
        val uid = extractUidFromCookie(cookies)

        if (uid != null && uid != lastSavedUid) {
            lastSavedUid = uid
            val today = getTodayDateString()
            val timeNow = SimpleDateFormat("hh:mm:ss a", Locale.getDefault()).format(Date())

            val prefs = getSharedPreferences("DailyRecords_$today", Context.MODE_PRIVATE)
            if (!prefs.contains(uid)) {
                val serial = prefs.all.size + 1
                val safeCookies = cookies.replace("\"", "\"\"")
                val rowData = "$serial,\"$timeNow\",\"$uid\",\"$safeCookies\""
                prefs.edit().putString(uid, rowData).apply()

                updateSavedCount()
                Toast.makeText(this, "✔ অটো জমা হয়েছে (#$serial - UID: $uid)", Toast.LENGTH_SHORT).show()
            }
        }
    }

    private fun updateSavedCount() {
        val today = getTodayDateString()
        val prefs = getSharedPreferences("DailyRecords_$today", Context.MODE_PRIVATE)
        tvCount.text = "Saved: ${prefs.all.size}"
    }

    private fun exportTodayToCsvAndOpen() {
        val today = getTodayDateString()
        val prefs = getSharedPreferences("DailyRecords_$today", Context.MODE_PRIVATE)
        val allRecords = prefs.all

        if (allRecords.isEmpty()) {
            Toast.makeText(this, "আজকের তারিখে ($today) কোনো আইডি জমা নেই!", Toast.LENGTH_LONG).show()
            return
        }

        val csvBuilder = StringBuilder()
        csvBuilder.append("Serial,Time,UID,Cookies\n")

        val sortedRows = allRecords.values.map { it.toString() }.sortedBy {
            it.substringBefore(",").toIntOrNull() ?: 0
        }
        for (row in sortedRows) {
            csvBuilder.append(row).append("\n")
        }

        val fileName = "$today.csv"
        val csvContent = csvBuilder.toString()

        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val values = ContentValues().apply {
                    put(MediaStore.MediaColumns.DISPLAY_NAME, fileName)
                    put(MediaStore.MediaColumns.MIME_TYPE, "text/csv")
                    put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS)
                }
                val uri = contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                uri?.let {
                    contentResolver.openOutputStream(it)?.use { out ->
                        out.write(csvContent.toByteArray())
                    }
                    Toast.makeText(this, "✔ ডাউনলোড হয়েছে: Downloads/$fileName", Toast.LENGTH_LONG).show()
                    
                    val openIntent = Intent(Intent.ACTION_VIEW).apply {
                        setDataAndType(it, "text/csv")
                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    }
                    try {
                        startActivity(Intent.createChooser(openIntent, "Google Sheets দিয়ে ওপেন করুন"))
                    } catch (e: Exception) { }
                }
            } else {
                val downloadsDir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
                val file = File(downloadsDir, fileName)
                FileOutputStream(file).use { out ->
                    out.write(csvContent.toByteArray())
                }
                Toast.makeText(this, "✔ ডাউনলোড হয়েছে: Downloads/$fileName", Toast.LENGTH_LONG).show()
            }
        } catch (e: Exception) {
            Toast.makeText(this, "ত্রুটি: ${e.message}", Toast.LENGTH_LONG).show()
        }
    }

    private fun extractUidFromCookie(cookies: String): String? {
        val parts = cookies.split(";")
        for (part in parts) {
