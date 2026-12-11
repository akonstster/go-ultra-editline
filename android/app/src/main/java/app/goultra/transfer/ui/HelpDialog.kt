package app.goultra.transfer.ui

import android.content.Intent
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties

private const val HELP_BASE_URL = "https://appassets.androidplatform.net/"
private const val RUSSIAN_HELP = "help.html"
private const val ENGLISH_HELP = "help.en.html"
private const val HELP_SITE_HOST = "akonstster.github.io"
private const val HELP_SITE_PATH = "/go-ultra-editline/"

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun HelpDialog(onClose: () -> Unit) {
    val context = LocalContext.current
    val surface = MaterialTheme.colorScheme.surface
    val theme = if (surface.luminance() < 0.5f) "dark" else "light"
    val initialPage = if (AppPrefs.languageTag == "ru") RUSSIAN_HELP else ENGLISH_HELP
    fun openHelp(view: WebView, page: String) {
        val html = context.assets.open(page).bufferedReader(Charsets.UTF_8).use { it.readText() }
            .replace("data-theme=\"system\"", "data-theme=\"$theme\"")
        val url = HELP_BASE_URL + page
        view.loadDataWithBaseURL(url, html, "text/html", "UTF-8", url)
    }
    var webView by remember { mutableStateOf<WebView?>(null) }
    val back = {
        val view = webView
        if (view?.canGoBack() == true) view.goBack() else onClose()
    }
    Dialog(onDismissRequest = back, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxSize()) {
            Column {
                TopAppBar(
                    title = { Text(tr("Справка", "Help")) },
                    navigationIcon = {
                        IconButton(back) { Icon(Icons.AutoMirrored.Filled.ArrowBack, tr("Назад", "Back")) }
                    },
                )
                AndroidView(
                    modifier = Modifier.fillMaxWidth().weight(1f),
                    factory = { ctx ->
                        WebView(ctx).apply {
                            setBackgroundColor(surface.toArgb())
                            settings.apply {
                                allowFileAccess = false
                                allowContentAccess = false
                                blockNetworkLoads = true
                            }
                            webViewClient = object : WebViewClient() {
                                override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                                    if (!request.isForMainFrame) return true
                                    val uri = request.url
                                    val target = uri.toString().substringBefore('#')
                                    if (target == HELP_BASE_URL + RUSSIAN_HELP || target == HELP_BASE_URL + ENGLISH_HELP) {
                                        if (view.url?.substringBefore('#') == target) return false
                                        openHelp(view, target.removePrefix(HELP_BASE_URL))
                                        return true
                                    }
                                    if (uri.scheme == "https" && uri.host == HELP_SITE_HOST && uri.path == HELP_SITE_PATH) {
                                        runCatching { ctx.startActivity(Intent(Intent.ACTION_VIEW, uri)) }
                                    }
                                    return true
                                }
                            }
                            webView = this
                            openHelp(this, initialPage)
                        }
                    },
                    onRelease = { view ->
                        webView = null
                        view.destroy()
                    },
                )
            }
        }
    }
}
