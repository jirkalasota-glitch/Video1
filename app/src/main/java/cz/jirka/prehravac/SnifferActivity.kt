package cz.jirka.prehravac

import android.annotation.SuppressLint
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.webkit.CookieManager
import android.webkit.JavascriptInterface
import android.webkit.PermissionRequest
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Button
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.webkit.WebSettingsCompat
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import java.io.ByteArrayInputStream

/**
 * Skryty prohlizec s vestavenym ad-defuserem a ochranou proti anti-adblocku:
 * - blokuje reklamni domeny a vraci jim podvrzene 200 OK odpovedi (JS, prazdny VAST XML, pixel),
 * - podvrhava window.open() a anti-adblock promenne jeste pred startem skriptu stranky,
 * - odstranuje neviditelne klikaci vrstvy (clickjacking) a automaticky spousti video,
 * - odchyti stream (.m3u8, .mpd, .mp4) vcetne cookies/hlavicek a preda ho do mpv.
 */
class SnifferActivity : ComponentActivity() {

    private lateinit var web: WebView
    private lateinit var cover: View
    private lateinit var status: TextView
    private lateinit var buttons: LinearLayout
    private lateinit var pageUrl: String
    private var pageHost = ""
    private var firstLoadDone = false
    private var done = false
    private val handler = Handler(Looper.getMainLooper())

    private data class StreamCandidate(
        val url: String,
        val referer: String,
        val origin: String?
    )

    private val found = LinkedHashMap<String, StreamCandidate>()
    private val durations = HashMap<String, Double>()

    // zaznam pro diagnostiku: co stranka stahovala
    private val seen = ArrayDeque<String>()
    private val boring = Regex("\\.(png|jpe?g|gif|webp|svg|ico|css|woff2?|ttf)(\\?|$)", RegexOption.IGNORE_CASE)
    private fun log(line: String) = synchronized(seen) {
        seen.addLast(line)
        while (seen.size > 120) seen.removeFirst()
    }
    private fun logText(): String = synchronized(seen) { seen.joinToString("\n") }

    /** Rychly HashSet reklamnich a sledovacich domen (O(1) vyhledavani po subdomenach). */
    private val adDomains = hashSetOf(
        "doubleclick.net", "googlesyndication.com", "googleadservices.com", "googletagservices.com",
        "imasdk.googleapis.com", "pagead2.googlesyndication.com", "adservice.google.com",
        "adnxs.com", "rubiconproject.com", "pubmatic.com", "openx.net", "criteo.com", "criteo.net",
        "casalemedia.com", "smartadserver.com", "teads.tv", "spotxchange.com", "spotx.tv",
        "springserve.com", "adform.net", "taboola.com", "outbrain.com", "amazon-adsystem.com",
        "adsrvr.org", "yieldmo.com", "3lift.com", "exoclick.com", "exosrv.com", "tsyndicate.com",
        "realsrv.com", "magsrv.com", "popads.net", "popcash.net", "propellerads.com", "monetag.com",
        "adsterra.com", "onclickads.net", "onclkds.com", "juicyads.com", "trafficjunky.net",
        "trafficjunky.com", "trafficstars.com", "hilltopads.net", "a-ads.com", "adcash.com",
        "clickadu.com", "galaksion.com", "evadav.com", "plugrush.com", "ero-advertising.com",
        "acscdn.com", "histats.com", "mc.yandex.ru", "r2b2.cz", "r2b2.io", "caroda.io",
        "ssp.seznam.cz", "sklik.cz", "performax.cz", "etarget.cz", "etargetnet.com",
        "imedia.cz", "adocean.pl", "gemius.pl", "aimatch.com", "cpex.cz", "vidoomy.com",
        "connatix.com", "primis.tech", "aniview.com", "vlitag.com", "jwpltx.com", "mgid.com",
        "revcontent.com", "bidgear.com", "richpush.co"
    )

    private val adUrlPattern = Regex(
        "(^|[./-])(ads?|adserv|adserver|adservice|popunder|popup|preroll|vast|vmap|imasdk|doubleclick|googlesyndication|sklik|r2b2|gemius|adocean)([./-]|\\?|$)",
        RegexOption.IGNORE_CASE
    )
    private val vastRegex = Regex("(vast|vmap|adtag|preroll|midroll|postroll|dfp)", RegexOption.IGNORE_CASE)
    private val pixelExtRegex = Regex("\\.(gif|png|jpe?g|webp|svg|ico)(\\?|$)", RegexOption.IGNORE_CASE)

    private val corsHeaders = mapOf(
        "Access-Control-Allow-Origin" to "*",
        "Access-Control-Allow-Methods" to "GET, POST, OPTIONS",
        "Cache-Control" to "no-store"
    )

    /** Vrati podvrzenou 200 OK odpoved podle typu pozadavku, aby nespadl anti-adblock. */
    private fun buildFakeAdResponse(url: String): WebResourceResponse {
        val lower = url.lowercase()
        val path = try { Uri.parse(url).path.orEmpty().lowercase() } catch (_: Exception) { "" }

        return when {
            vastRegex.containsMatchIn(lower) -> {
                val emptyVast = """<?xml version="1.0" encoding="UTF-8"?><VAST version="3.0"></VAST>"""
                WebResourceResponse(
                    "application/xml", "utf-8", 200, "OK", corsHeaders,
                    ByteArrayInputStream(emptyVast.toByteArray(Charsets.UTF_8))
                )
            }
            path.endsWith(".js") || lower.contains("/js/") || lower.contains("pagead") || lower.contains("imasdk") -> {
                WebResourceResponse(
                    "application/javascript", "utf-8", 200, "OK", corsHeaders,
                    ByteArrayInputStream("/* ok */".toByteArray(Charsets.UTF_8))
                )
            }
            path.endsWith(".css") -> {
                WebResourceResponse(
                    "text/css", "utf-8", 200, "OK", corsHeaders,
                    ByteArrayInputStream("/* ok */".toByteArray(Charsets.UTF_8))
                )
            }
            pixelExtRegex.containsMatchIn(path) || lower.contains("/pixel") || lower.contains("/beacon") -> {
                WebResourceResponse(
                    "image/gif", "binary", 200, "OK", corsHeaders,
                    ByteArrayInputStream(TRANSPARENT_GIF)
                )
            }
            else -> {
                WebResourceResponse(
                    "application/json", "utf-8", 200, "OK", corsHeaders,
                    ByteArrayInputStream("{}".toByteArray(Charsets.UTF_8))
                )
            }
        }
    }

    private fun isAdHost(host: String): Boolean {
        var h = host.lowercase().trimEnd('.')
        while (h.isNotEmpty()) {
            if (adDomains.contains(h)) return true
            val dot = h.indexOf('.')
            if (dot < 0) break
            h = h.substring(dot + 1)
        }
        return false
    }

    private fun isAd(host: String, url: String): Boolean {
        if (isAdHost(host)) return true
        // neblokovat samotny video stream, pokud ma v ceste napr. "ad" v hash tokenu
        if (media.containsMatchIn(url) && !junk.containsMatchIn(url)) return false
        return adUrlPattern.containsMatchIn(url)
    }

    /** Seznam (Novinky, Stream.cz, Seznam Zpravy): video se popisuje JSON playlistem "spl2,..." na *.sdn.szn.cz */
    private val seznamSpl = Regex("sdn\\.(szn\\.)?cz/.*spl2,", RegexOption.IGNORE_CASE)
    private var splResolving = false

    private fun resolveSeznam(splUrl: String, referer: String) {
        if (splResolving || done) return
        splResolving = true
        runOnUiThread { status.text = "Našel jsem video, spouštím…"; cover.visibility = View.VISIBLE }
        Thread {
            val stream = try { Seznam.resolve(splUrl, referer) } catch (_: Throwable) { null }
            runOnUiThread {
                splResolving = false
                if (stream != null && !done) {
                    found[stream] = StreamCandidate(stream, referer, null)
                    play(stream)
                }
            }
        }.start()
    }

    private val media = Regex(
        "\\.(m3u8|mpd|mp4|m4v|webm|mkv|mov|flv)(\\?|#|$)|/manifest(\\.|/|\\?)|mime=video",
        RegexOption.IGNORE_CASE
    )
    private val playlist = Regex("\\.(m3u8|mpd)|/manifest", RegexOption.IGNORE_CASE)
    private val junk = Regex(
        "doubleclick|googlesyndication|googleads|adservice|/ads?/|vast|preroll|\\.m4s|/seg[-_]?\\d|/chunk|init\\.mp4|thumb|preview|sprite|\\.ts(\\?|$)",
        RegexOption.IGNORE_CASE
    )

    /**
     * Bezi od prvni milisekundy v kazdem ramu stranky (hlavni okno i vsechny iframe):
     * 1. Maskuje automatizaci / WebView.
     * 2. Podvrhava window.open(), aby si prehravac myslel, ze vyskakovaci reklama probehla.
     * 3. Nastavuje anti-adblock promenne na "reklamy povoleny".
     * 4. Zneskodnuje pruhledne klikaci vrstvy (clickjacking) a klika na Play.
     */
    private val stealthAndAdDefuseJs = """
        (function(){
          if (window.__vp) return; window.__vp = 1;

          // 1. Stealth: skryti WebView / automatizace
          try {
            Object.defineProperty(navigator, 'webdriver', { get: function(){ return false; } });
            if (!window.chrome) window.chrome = { runtime: {} };
          } catch(e){}

          // 2. Spoofing window.open: prehravac dostane falesne otevrene okno misto null
          try {
            window.open = function(u) {
              return {
                closed: false,
                focus: function(){},
                blur: function(){},
                close: function(){ this.closed = true; },
                postMessage: function(){},
                location: { href: u || 'about:blank', assign: function(){}, replace: function(){} },
                document: { write: function(){}, close: function(){}, body: {} }
              };
            };
          } catch(e){}

          // 3. Anti-Adblock spoofing: hlasime, ze reklamy bezi bez problemu
          var adFlags = {
            canRunAds: true,
            noAdBlock: true,
            adsLoaded: true,
            popns: true,
            isAdBlockActive: false,
            adblock: false,
            adBlockDetected: false,
            hasAdblock: false
          };
          Object.keys(adFlags).forEach(function(k){
            try {
              Object.defineProperty(window, k, {
                get: function(){ return adFlags[k]; },
                set: function(){},
                configurable: true
              });
            } catch(e){}
          });

          var sel = ['.vjs-big-play-button','.jw-icon-display','.jw-display-icon-container','.plyr__control--overlaid',
            '.fp-play','.mejs__overlay-button','.play-button','.playButton','.btn-play','.play-btn','#play',
            '[class*="big-play"]','[class*="play-icon"]','[aria-label*="play" i]','[title*="play" i]','[aria-label*="přehrát" i]'];
          var n = 0;

          function report(){
            document.querySelectorAll('video, video source').forEach(function(v){
              var s = v.currentSrc || v.src;
              if (s && s.indexOf('http') === 0) {
                try { VP.found(s, location.href, (isFinite(v.duration) ? v.duration : 0) || 0); } catch(e){}
              }
            });
          }

          var consent = /^(souhlasím|souhlasím a pokračovat|přijmout vše|přijmout všechny|přijmout|povolit vše|rozumím|accept all|accept|i agree|agree|allow all|ok)$/i;
          var playTxt = /^(přehrát|přehrát video|spustit|spustit video|play|play video|▶)$/i;

          function deep(root, fn){
            try {
              root.querySelectorAll('*').forEach(function(e){
                fn(e);
                if (e.shadowRoot) deep(e.shadowRoot, fn);
              });
            } catch(e){}
          }

          // 4. Zneskodneni pruhlednych clickjacking vrstev pres prehravac
          function defuseOverlays(){
            try {
              var vw = window.innerWidth || 360;
              var vh = window.innerHeight || 640;
              document.querySelectorAll('div, a, span, ins').forEach(function(el){
                if (el.__vpo || el.tagName === 'VIDEO' || el.tagName === 'IFRAME') return;
                if (el.querySelector('video, iframe')) return;
                var st = window.getComputedStyle(el);
                if (!st) return;
                var z = parseInt(st.zIndex, 10);
                if (isNaN(z) || z < 5) return;
                var rect = el.getBoundingClientRect();
                if (rect.width < vw * 0.4 || rect.height < vh * 0.25) return;
                var bg = st.backgroundColor || '';
                var transparent = (st.opacity === '0') || (bg === 'transparent') || (bg === 'rgba(0, 0, 0, 0)');
                var blankLink = (el.tagName === 'A' && (el.innerText || '').trim().length === 0);
                if (transparent || blankLink) {
                  el.__vpo = 1;
                  el.style.pointerEvents = 'none';
                }
              });
            } catch(e){}
          }

          function realClick(el){
            try {
              el.dispatchEvent(new MouseEvent('mousedown', { bubbles: true, cancelable: true, view: window }));
              el.dispatchEvent(new MouseEvent('mouseup', { bubbles: true, cancelable: true, view: window }));
              el.click();
            } catch(e){}
          }

          function clickText(){
            deep(document, function(e){
              if (e.__vpc) return;
              var tag = e.tagName;
              if (tag !== 'BUTTON' && tag !== 'A' && e.getAttribute('role') !== 'button') return;
              var t = (e.innerText || e.textContent || '').trim();
              if (t.length > 40) return;
              if (consent.test(t) || playTxt.test(t)) { e.__vpc = 1; realClick(e); }
            });
          }

          function tick(){
            n++;
            defuseOverlays();
            clickText();
            sel.forEach(function(s){
              try {
                document.querySelectorAll(s).forEach(function(e){
                  if (!e.__vpc && e.offsetParent !== null) { e.__vpc = 1; realClick(e); }
                });
              } catch(e){}
            });
            document.querySelectorAll('video').forEach(function(v){
              try {
                v.muted = true;
                if (v.paused) {
                  if (!v.__vpk && n >= 2) { v.__vpk = 1; realClick(v); }
                  var p = v.play();
                  if (p && p.catch) p.catch(function(){});
                }
              } catch(e){}
            });
            report();
            if (n < 22) setTimeout(tick, 1100);
          }

          if (document.readyState === 'loading') {
            document.addEventListener('DOMContentLoaded', function(){ setTimeout(tick, 600); });
          } else {
            setTimeout(tick, 600);
          }
        })();
    """.trimIndent()

    @SuppressLint("SetJavaScriptEnabled", "JavascriptInterface")
    @Suppress("DEPRECATION")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        pageUrl = intent.dataString ?: run { finish(); return }
        pageHost = Uri.parse(pageUrl).host.orEmpty()
        buildUi()

        CookieManager.getInstance().setAcceptCookie(true)
        CookieManager.getInstance().setAcceptThirdPartyCookies(web, true)
        web.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            mediaPlaybackRequiresUserGesture = false
            userAgentString = PlayerActivity.DEFAULT_UA
            // bezpecnostni omezeni proti malwaru a nechtenym presmerovanim
            setSupportMultipleWindows(false)
            javaScriptCanOpenWindowsAutomatically = false
            allowFileAccess = false
            allowContentAccess = false
        }
        // odstranit hlavicku X-Requested-With, podle ktere ochrany poznaji Android WebView
        if (WebViewFeature.isFeatureSupported(WebViewFeature.REQUESTED_WITH_HEADER_ALLOW_LIST)) {
            WebSettingsCompat.setRequestedWithHeaderOriginAllowList(web.settings, emptySet())
        }
        web.setDownloadListener { _, _, _, _, _ -> /* stahovani souboru zakazano */ }

        web.addJavascriptInterface(object {
            @JavascriptInterface
            fun found(src: String, frame: String, duration: Double) = runOnUiThread {
                if (duration > 0) durations[src] = duration
                add(src, frame, null)
            }
        }, "VP")

        // injektaz do vsech ramu (hlavni okno + cross-origin iframe) jeste pred startem JS stranky
        if (WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)) {
            WebViewCompat.addDocumentStartJavaScript(web, stealthAndAdDefuseJs, setOf("*"))
        }

        web.webChromeClient = object : WebChromeClient() {
            override fun onPermissionRequest(request: PermissionRequest) {
                request.deny()
            }
        }

        web.webViewClient = object : WebViewClient() {
            override fun shouldInterceptRequest(view: WebView, req: WebResourceRequest): WebResourceResponse? {
                val u = req.url.toString()
                val host = req.url.host.orEmpty()
                if (isAd(host, u)) {
                    log("BLOK  " + u.take(150))
                    return buildFakeAdResponse(u)
                }
                if (!boring.containsMatchIn(u)) {
                    log((if (req.isForMainFrame) "STR   " else "      ") + u.take(200))
                }
                if (seznamSpl.containsMatchIn(u)) {
                    resolveSeznam(u, req.requestHeaders["Referer"] ?: pageUrl)
                    return null
                }
                if (u.startsWith("http") && media.containsMatchIn(u) && !junk.containsMatchIn(u)) {
                    val ref = req.requestHeaders["Referer"] ?: pageUrl
                    val orig = req.requestHeaders["Origin"]
                    runOnUiThread { add(u, ref, orig) }
                }
                return null
            }

            override fun shouldOverrideUrlLoading(view: WebView, req: WebResourceRequest): Boolean {
                val u = req.url
                if (!u.scheme.orEmpty().startsWith("http")) return true // blokovat intent://, market://, javascript:
                // po nacteni stranky nepustit hlavni okno na reklamni presmerovani mimo web
                if (firstLoadDone && req.isForMainFrame && !sameSite(u.host.orEmpty())) return true
                return false
            }

            override fun onPageFinished(view: WebView, url: String) {
                firstLoadDone = true
                if (url.startsWith("http")) pageHost = Uri.parse(url).host.orEmpty()
                view.evaluateJavascript(stealthAndAdDefuseJs, null)
            }
        }

        web.loadUrl(pageUrl)
        handler.postDelayed(timeout, 25_000)
    }

    private fun sameSite(host: String): Boolean {
        fun base(h: String) = h.split('.').takeLast(2).joinToString(".")
        return base(host) == base(pageHost) || base(host) == base(Uri.parse(pageUrl).host.orEmpty())
    }

    private fun buildUi() {
        val d = resources.displayMetrics.density
        val root = FrameLayout(this).apply { setBackgroundColor(Color.BLACK) }
        web = WebView(this)
        root.addView(web, FrameLayout.LayoutParams(-1, -1))

        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setBackgroundColor(Color.BLACK)
            isClickable = true
            setPadding((24 * d).toInt(), 0, (24 * d).toInt(), 0)
        }
        box.addView(ProgressBar(this))
        status = TextView(this).apply {
            setTextColor(Color.WHITE)
            textSize = 16f
            gravity = Gravity.CENTER
            text = "Hledám video…"
            setPadding(0, (16 * d).toInt(), 0, (16 * d).toInt())
        }
        box.addView(status)
        buttons = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            visibility = View.GONE
        }
        buttons.addView(Button(this, null, 0, R.style.Btn).apply {
            text = "Ukázat stránku"
            setOnClickListener { showPage() }
        })
        buttons.addView(Button(this, null, 0, R.style.Btn).apply {
            text = "Kopírovat log"
            setOnClickListener {
                val cm = getSystemService(CLIPBOARD_SERVICE) as ClipboardManager
                cm.setPrimaryClip(ClipData.newPlainText("log", "Stránka: $pageUrl\n\n" + logText()))
                Toast.makeText(this@SnifferActivity, "Zkopírováno", Toast.LENGTH_LONG).show()
            }
        })
        buttons.addView(Button(this, null, 0, R.style.Btn).apply {
            text = "Zavřít"
            setOnClickListener { finish() }
        })
        box.addView(buttons)
        cover = box
        root.addView(box, FrameLayout.LayoutParams(-1, -1))
        setContentView(root)
    }

    private val timeout = Runnable {
        if (done) return@Runnable
        status.text = "Video jsem na stránce nenašel.\n\nMůžeš si stránku zobrazit a klepnout na přehrát sám – pak ho hned převezmu."
        buttons.visibility = View.VISIBLE
    }

    private fun showPage() {
        cover.visibility = View.GONE
    }

    private var pickScheduled = false

    private fun add(url: String, referer: String, origin: String?) {
        if (done || isAd(Uri.parse(url).host.orEmpty(), url)) return
        // pokud uz mame kandidata z JS bez Origin a ted prisel sitovy pozadavek s Origin, doplnime ho
        val prev = found[url]
        if (prev != null) {
            if (prev.origin == null && origin != null) found[url] = prev.copy(referer = referer, origin = origin)
            return
        }
        found[url] = StreamCandidate(url, referer, origin)
        log("VIDEO " + url.take(200))
        status.text = "Našel jsem video, spouštím…"
        cover.visibility = View.VISIBLE
        if (playlist.containsMatchIn(url)) {
            pick()
            return
        }
        if (!pickScheduled) {
            pickScheduled = true
            handler.postDelayed({ pick() }, 3000)
        }
    }

    private fun pick() {
        if (done || found.isEmpty() || splResolving) return
        val best = found.keys.firstOrNull { playlist.containsMatchIn(it) }
            ?: found.keys.maxByOrNull { durations[it] ?: -1.0 }?.takeIf { (durations[it] ?: 0.0) > 0 }
            ?: found.keys.last()
        play(best)
    }

    private fun play(stream: String) {
        done = true
        handler.removeCallbacksAndMessages(null)
        val candidate = found[stream]
        val referer = candidate?.referer ?: pageUrl
        val ref = Uri.parse(referer)
        val headers = HashMap<String, String>()
        headers["Referer"] = referer
        headers["Origin"] = candidate?.origin ?: "${ref.scheme}://${ref.host}"

        // sloucit cookies jak pro domenu streamu, tak pro iframe referer
        val cm = CookieManager.getInstance()
        val mergedCookies = listOfNotNull(cm.getCookie(stream), cm.getCookie(referer))
            .flatMap { it.split(";") }
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .distinct()
            .joinToString("; ")
        if (mergedCookies.isNotEmpty()) headers["Cookie"] = mergedCookies
        headers["User-Agent"] = web.settings.userAgentString

        val title = web.title?.takeIf { it.isNotBlank() && !it.startsWith("http") }

        web.onPause()
        web.loadUrl("about:blank")
        startActivity(
            Intent(this, PlayerActivity::class.java)
                .setData(Uri.parse(pageUrl))
                .putExtra(PlayerActivity.EXTRA_STREAM, stream)
                .putExtra(PlayerActivity.EXTRA_HEADERS, headers)
                .putExtra(PlayerActivity.EXTRA_TITLE, title)
                .putExtra(
                    PlayerActivity.EXTRA_LOG,
                    "Vybráno: $stream\nNalezená videa:\n" +
                        found.keys.joinToString("\n") { "  $it (${durations[it]?.toInt() ?: "?"} s)" } +
                        "\n\nStránka stahovala:\n" + logText()
                )
        )
        @Suppress("DEPRECATION")
        overridePendingTransition(0, 0)
        finish()
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        if (cover.visibility == View.GONE && web.canGoBack()) web.goBack() else super.onBackPressed()
    }

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        web.destroy()
        super.onDestroy()
    }

    companion object {
        private val TRANSPARENT_GIF = byteArrayOf(
            0x47, 0x49, 0x46, 0x38, 0x39, 0x61, 1, 0, 1, 0, -128, 0, 0,
            0, 0, 0, -1, -1, -1, 0x21, -7, 4, 1, 0, 0, 0, 0, 0x2C,
            0, 0, 0, 0, 1, 0, 1, 0, 0, 2, 2, 0x44, 1, 0, 0x3B
        )
    }
}
