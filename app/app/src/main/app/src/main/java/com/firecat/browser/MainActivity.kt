package com.firecat.browser

import android.app.Activity
import android.app.AlertDialog
import android.net.Uri
import android.os.Bundle
import android.view.inputmethod.EditorInfo
import android.widget.*
import org.mozilla.geckoview.*
import org.mozilla.geckoview.GeckoSession.PermissionDelegate.ContentPermission

class Tab(val session: GeckoSession) {
    var url = ""
    var title = "Nova aba"
    var back = false
    var forward = false
}

class MainActivity : Activity() {
    companion object { private var runtime: GeckoRuntime? = null }
    private val home = "https://duckduckgo.com/"
    private val tabs = mutableListOf<Tab>()
    private lateinit var current: Tab
    private lateinit var view: GeckoView
    private lateinit var address: EditText
    private lateinit var progress: ProgressBar
    private lateinit var tabsButton: Button

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        if (runtime == null) {
            val blocking = ContentBlocking.Settings.Builder()
                .antiTracking(ContentBlocking.AntiTracking.DEFAULT).build()
            runtime = GeckoRuntime.create(applicationContext,
                GeckoRuntimeSettings.Builder().contentBlocking(blocking).build())
        }
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            fitsSystemWindows = true
        }
        address = EditText(this).apply {
            hint = "Pesquisar ou digitar endereço"
            setSingleLine()
            setSelectAllOnFocus(true)
            imeOptions = EditorInfo.IME_ACTION_GO
            inputType = android.text.InputType.TYPE_TEXT_VARIATION_URI
            setOnEditorActionListener { _, _, _ -> go(text.toString()); true }
        }
        progress = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal)
        view = GeckoView(this)
        val bar = LinearLayout(this)
        fun button(label: String, action: () -> Unit) = Button(this).apply {
            text = label
            setOnClickListener { action() }
            bar.addView(this, LinearLayout.LayoutParams(0, -2, 1f))
        }
        button("◀") { current.session.goBack() }
        button("▶") { current.session.goForward() }
        button("⟳") { current.session.reload() }
        button("+") { newTab(home) }
        tabsButton = button("1") { showTabs() }
        root.addView(address, -1, -2)
        root.addView(progress, -1, 8)
        root.addView(view, LinearLayout.LayoutParams(-1, 0, 1f))
        root.addView(bar, -1, -2)
        setContentView(root)
        newTab(home)
    }

    private fun go(input: String) {
        val t = input.trim()
        if (t.isEmpty()) return
        val url = when {
            t.startsWith("http://") || t.startsWith("https://") -> t
            "." in t && " " !in t -> "https://$t"
            else -> "https://duckduckgo.com/?q=" + Uri.encode(t)
        }
        address.clearFocus()
        getSystemService(android.view.inputmethod.InputMethodManager::class.java)
            .hideSoftInputFromWindow(address.windowToken, 0)
        current.session.loadUri(url)
    }

    private fun createTab(): Tab {
        val s = GeckoSession(GeckoSessionSettings.Builder().useTrackingProtection(true).build())
        val tab = Tab(s)
        s.navigationDelegate = object : GeckoSession.NavigationDelegate {
            override fun onLocationChange(session: GeckoSession, url: String?,
                    perms: MutableList<ContentPermission>, hasUserGesture: Boolean) {
                tab.url = url ?: ""
                if (tab === current && !address.hasFocus()) address.setText(tab.url)
            }
            override fun onCanGoBack(session: GeckoSession, canGoBack: Boolean) { tab.back = canGoBack }
            override fun onCanGoForward(session: GeckoSession, canGoForward: Boolean) { tab.forward = canGoForward }
            override fun onNewSession(session: GeckoSession, uri: String): GeckoResult<GeckoSession> {
                val popup = createTab()
                view.post { select(popup) }
                return GeckoResult.fromValue(popup.session)
            }
        }
        s.contentDelegate = object : GeckoSession.ContentDelegate {
            override fun onTitleChange(session: GeckoSession, title: String?) { tab.title = title ?: tab.url }
        }
        s.progressDelegate = object : GeckoSession.ProgressDelegate {
            override fun onProgressChange(session: GeckoSession, value: Int) {
                if (tab === current) progress.progress = if (value == 100) 0 else value
            }
        }
        tabs.add(tab)
        return tab
    }

    private fun newTab(url: String) {
        val tab = createTab()
        tab.session.open(runtime!!)
        select(tab)
        tab.session.loadUri(url)
    }

    private fun select(tab: Tab) {
        view.releaseSession()
        current = tab
        view.setSession(tab.session)
        address.clearFocus()
        address.setText(tab.url)
        progress.progress = 0
        tabsButton.text = tabs.size.toString()
    }

    private fun showTabs() {
        AlertDialog.Builder(this).setTitle("Abas")
            .setItems(tabs.map { it.title }.toTypedArray()) { _, i -> select(tabs[i]) }
            .setNegativeButton("Fechar aba atual") { _, _ -> closeTab() }
            .show()
    }

    private fun closeTab() {
        val old = current
        val i = tabs.indexOf(old)
        view.releaseSession()
        tabs.remove(old)
        old.session.close()
        if (tabs.isEmpty()) newTab(home) else select(tabs[maxOf(0, i - 1)])
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        if (current.back) current.session.goBack() else super.onBackPressed()
    }

    override fun onDestroy() {
        view.releaseSession()
        tabs.forEach { it.session.close() }
        super.onDestroy()
    }
}
