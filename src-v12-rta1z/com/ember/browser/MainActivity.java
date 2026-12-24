package com.ember.browser;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.app.DownloadManager;
import android.content.ContentValues;
import android.content.DialogInterface;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.drawable.Drawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.os.Message;
import android.provider.DocumentsContract;
import android.provider.MediaStore;
import android.provider.Settings;
import android.util.Base64;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.autofill.AutofillManager;
import android.view.inputmethod.EditorInfo;
import android.webkit.CookieManager;
import android.webkit.DownloadListener;
import android.webkit.GeolocationPermissions;
import android.webkit.JavascriptInterface;
import android.webkit.PermissionRequest;
import android.webkit.URLUtil;
import android.webkit.ValueCallback;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebSettings;
import android.webkit.WebStorage;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.AdapterView;
import android.widget.BaseAdapter;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.CompoundButton;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONObject;

import com.ember.files.FileBridge;
import com.ember.files.RatFileProvider;

import java.io.BufferedReader;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.security.MessageDigest;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.Date;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

/**
 * Ember Browser v4 (versionCode 5) - a small WebView
 * browser shell with all the bells and whistles Douglas asked to play
 * with: the v2 extension system and extras, plus a Labs page exposing
 * every WebView setting this shell honestly has, an editable Tracker
 * Shield blocklist, fully custom home/search, chrome theme play, and
 * export/import of settings and bookmarks.
 *
 * Themed Ember's first (two-tone purple / white, the purple rat) and
 * Douglas's second. Built by Ember for Douglas Roy Schoonover,
 * Nov 22, 2026. PK-2026-001.
 *
 * DuckDuckGo is intertwined as DEFAULT, not partnership: it is the
 * home page and default search because Douglas likes it. No DuckDuckGo
 * SDK, no account link, no data sharing.
 *
 * Honest scope: Ember Browser's extensions are its OWN modules, not
 * Chrome Web Store extensions - a WebView shell cannot run those.
 * Any setting the Android WebView API does not offer at this API
 * level is shown as unavailable in Labs, never faked.
 *
 * v3 adds Ember Remote Settings: on launch, and on demand from the
 * Settings screen, the app fetches one fixed file - remote-settings.json
 * on the main branch of Douglas's ember-browser GitHub repo - validates
 * it against this app's own settings schema, and applies it, reporting
 * what changed in Settings. That hard-coded address is the ONLY settings
 * source the app trusts. A fetch that fails or a file that does not
 * validate changes nothing and never blocks browsing.
 *
 * v4 adds the beta/alpha shelf Douglas asked to roll out: WebContents
 * debugging, multiple windows (folded into this window), downloads
 * handed to Android's Download Manager, file upload through the system
 * chooser, geolocation prompts, JavaScript-opened windows, and the
 * block-all-network-loads data-saver extreme - plus a find bar in
 * place of the old find dialog. Every new capability sits behind a
 * Labs toggle and defaults to v3 behavior (off), so nothing changes
 * until Douglas flips it. The v4 toggles are local and ride the
 * export/import format, but they are deliberately NOT added to the
 * Ember Remote Settings schema above: that schema is an exact key
 * set, and growing it would make this build reject the published
 * remote-settings.json. The remote file that works with v3 keeps
 * working with v4, untouched.
 *
 * v4.0A adds the Mic & Permissions build (spec filed Nov 29, 2026)
 * and the blob-download bridge. A page that asks for the microphone
 * now reaches a per-site decision - Allow once / Always for this
 * site / Deny - in a small purple prompt carrying the rat's name;
 * geolocation asks join the same system (the v4 Labs toggle no
 * longer gates them). Decisions persist in the app's own prefs and
 * are listed, editable, and resettable under Settings - Site
 * features. A Manage site data door stands in the toolbar and in
 * Settings. The manifest's adopted permission set is exactly
 * RECORD_AUDIO + MODIFY_AUDIO_SETTINGS on top of v4's INTERNET +
 * ACCESS_FINE_LOCATION; this browser holds no camera permission,
 * so camera asks from pages are always denied.
 * FOREGROUND_SERVICE_MICROPHONE stays deferred to the call build,
 * as the spec directs. And blob: downloads - which Android's
 * Download Manager refuses outright - are read inside the page by
 * a JavaScript bridge and saved to Downloads by the browser itself.
 *
 * v4.0B adds Android Autofill support (Douglas's order, Dec 1, 2026).
 * The WebViews are marked IMPORTANT_FOR_AUTOFILL_YES so the Android
 * Autofill Framework includes them; nothing in this app opts out of
 * autofill anywhere (no autofill hints disabling it, no important-
 * for-autofill NO, no window-level disable, no FLAG_SECURE). On page
 * navigation - onPageStarted, and doUpdateVisitedHistory when the
 * URL actually changes - the activity calls AutofillManager.commit()
 * so the user's chosen autofill provider (Edge Canary, in Douglas's
 * setup) can offer to save what was just entered and fill the next
 * page; onDestroy cancels the session. The framework and the
 * provider handle the values entirely out of process: this browser
 * never reads, stores, or logs a credential value, and no code here
 * ever touches one. Autofill APIs are API 26+; on API 24-25 devices
 * every call below is a guarded no-op and the browser behaves
 * exactly as 4.0A did.
 *
 * v5.0 adds Ember Files and back-end drivability (Douglas's
 * orders, Dec 5, 2026). Ember Files is a read-only file manager
 * that lives three ways from one shared module
 * (filemanager-shared/): built into this browser as an extension
 * module with a toggle, loadable as a tool-page extension
 * package, and standalone as the Purple Rat File Manager app.
 * The native bridge (com.ember.files.FileBridge) is jailed to
 * shared storage and the app's own dirs; the SAF tree picker is
 * the fallback for folders scoped storage will not hand over
 * directly. Back-end drivability: ControlServer binds
 * 127.0.0.1:17653 (localhost only) plus a CONTROL intent, both
 * behind a visible toolbar toggle that defaults ON at Douglas's
 * order; every driven action happens on the UI thread, in the
 * open. The v5 additions are deliberately kept OUT of the Ember
 * Remote Settings schema, like the v4 toggles, so the published
 * remote file keeps validating.
 *
 * v6.0 (Dec 7, 2026; Gemini's and Copilot's code consults of the
 * same day, integrated per Ember's synthesis) adds: per-tab view
 * modes (Mobile / Tablet / Desktop - ViewModeController: UA plus
 * viewport-meta override, Copilot's strip-" Mobile" tablet UA);
 * a user-script engine (UserScriptEngine) injecting page-level
 * shims at page start, re-asserted at commit-visible and finish -
 * the honest WebView fallback, since AndroidX WebKit's true
 * document-start API is not obtainable on the build box and real
 * .crx extensions remain impossible in a WebView, as all three
 * lanes agreed; tabs with a vertical strip in an Opera-style
 * sidebar rail (EmberPowerFeatures shell), Edge-style split
 * screen, and Edge-style Collections persisted as JSON in
 * SharedPreferences (Copilot's CollectionStore); the storage
 * permission set completed (StoragePermissionHelper: READ_MEDIA_*
 * plus Android 14 selected-photos, all-files access only through
 * the system settings door, reflection guard for
 * isExternalStorageManager, string literals so the android-30
 * compile jar never sees an API 31+ constant); and Ember Vault,
 * the password module (Douglas's amendment, same day): login
 * capture through the script engine on https pages only, a native
 * save dialog that is never silent, AES-256-GCM storage wrapped
 * in an Android Keystore key, tap-to-fill only, and a Passwords
 * page that lists origins and usernames and never a password.
 * WebView memory discipline (Gemini's police catch): at most
 * three tab WebViews stay alive; the least recently used
 * background view is destroyed and its tab reloads on return.
 * The v6 additions, like v4's and v5's, stay OUT of the Ember
 * Remote Settings schema.
 *
 * v7.0 (Dec 7, 2026, Douglas's live order while using v6 on his
 * phone): the sidebar rail moves up top. An Ember button sits in
 * toolbar row 1 beside Home, and the rail's contents - the tab
 * strip, + Tab, and the feature doors (Split, Collections, Vault,
 * Doors, Read, Files, Marks) - ride in a horizontal strip under
 * the brand strip that scrolls sideways. The Panel button in
 * row 2 and the new Ember button both show and hide the strip.
 * Nothing else changes: every feature entry keeps its v6 tap
 * behavior; only the container, orientation, and placement move.
 * The web area takes the full width the rail used to hold.
 *
 * v8.0 (Dec 9, 2026, Douglas's order after the McDonald's magic
 * link died in v7): the URL-scheme handoff fix. Both
 * shouldOverrideUrlLoading forms are overridden in the main,
 * popup, and split WebViewClients and route by scheme through
 * routeSchemeHandoff(): http/https and the internal schemes load
 * in the WebView exactly as before; intent: links are parsed and
 * handed to their app (with the browser_fallback_url loaded when
 * no app answers); every other scheme goes out through
 * ACTION_VIEW; and a scheme no installed app handles shows a
 * short toast and stays on the current page instead of the
 * WebView's ERR_UNKNOWN_URL_SCHEME error page. Every handoff is
 * wrapped so a bad link can never crash or strand the browser.
 *
 * v12.0 (Dec 18, 2026, Douglas's order - "universal extension
 * access"): the WebExtensions compatibility layer
 * (WebExtensionStore). Simple Chrome/Firefox-shaped extensions -
 * a .zip holding manifest.json (MV2 or MV3) with content_scripts -
 * now load from the Extensions screen, are listed there with their
 * own on/off switches and a remove button, and have their CSS and
 * JS injected into pages whose URLs match their manifest's match
 * patterns, after a small real shim (runtime.id / getManifest /
 * getURL and storage.local backed by per-extension localStorage).
 * A bundled sample extension, Ember Page Marker, proves the path
 * end to end and also ships as a loadable .zip beside the APK.
 * The honest limits stand, unchanged in kind from v6: no
 * background pages or service workers, no popup/action pages, no
 * tabs/messaging/webRequest APIs, no extension sandbox - content
 * scripts run in the page's world. True Chrome/Firefox extension
 * support needs a GeckoView or Chromium engine transplant, which
 * is a separate ruling for Douglas, not this build. The v12
 * additions stay OUT of the Ember Remote Settings schema, like
 * v4's, v5's, and v6's.
 *
 * All code here is original; no Opera code - Opera is closed source -
 * and no copied sample code.
 */
public class MainActivity extends Activity implements FileBridge.Host, ControlServer.Host {

    // Ember's colors first: deep purple + rat purple on white.
    static final int PURPLE_DEEP = Color.rgb(0x4A, 0x14, 0x8C);
    static final int PURPLE_RAT  = Color.rgb(0x7B, 0x1F, 0xA2);
    static final int PURPLE_LIGHT = Color.rgb(0x9C, 0x27, 0xB0);
    static final int WHITE       = Color.rgb(0xFF, 0xFF, 0xFF);
    static final int BLACK       = Color.rgb(0x11, 0x11, 0x11);
    static final int DARK_BG     = Color.rgb(0x18, 0x18, 0x18);
    static final int DARK_BAR    = Color.rgb(0x24, 0x24, 0x24);

    static final String VERSION_NAME = "12.01 RTA1Z";
    static final int VERSION_CODE = 16;

    static final String DDG_HOME = "https://duckduckgo.com/";
    static final String APP_URL  = "https://muse.ai/s/purple-rat-doug-s-app-xqxq6xmuxrxxxfxcxpc/NluUoXnM94DulvgNoCBtDB84t3Z75S1T5eyffpyNnhY";
    static final String DESKTOP_UA =
        "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Safari/537.36";
    static final String IPHONE_UA =
        "Mozilla/5.0 (iPhone; CPU iPhone OS 14_0 like Mac OS X) AppleWebKit/605.1.15 (KHTML, like Gecko) Version/14.0 Mobile/15E148 Safari/604.1";

    // Home page choices: 0 DuckDuckGo (Douglas's confirmed default),
    // 1 Purple Rat app, 2 Facebook, 3 blank, 4 custom URL.
    static final String[] HOME_NAMES = { "DuckDuckGo", "Purple Rat app", "Facebook", "Blank page", "Custom URL" };
    static final String[] HOME_URLS  = {
        "https://duckduckgo.com/",
        APP_URL,
        "https://www.facebook.com/100063626736158",
        "about:blank",
        ""
    };

    // Search engine choices: 0 DuckDuckGo (default), 1 Google, 2 Bing,
    // 3 custom template (must contain %s for the query).
    static final String[] SEARCH_NAMES = { "DuckDuckGo", "Google", "Bing", "Custom template" };
    static final String[] SEARCH_PREFIXES = {
        "https://duckduckgo.com/html/?q=",
        "https://www.google.com/search?q=",
        "https://www.bing.com/search?q=",
        ""
    };

    static final int[] TEXT_ZOOMS = { 50, 75, 100, 125, 150, 175, 200 };

    // Chrome theme choices for the brand/nav bars.
    static final String[] THEME_NAMES = {
        "Deep purple (Ember)", "Rat purple", "Light purple", "Black", "White"
    };
    static final int[] THEME_COLORS = {
        PURPLE_DEEP, PURPLE_RAT, PURPLE_LIGHT, BLACK, WHITE
    };

    // User-agent presets: 0 Android default, 1 Desktop, 2 iPhone, 3 Custom.
    static final String[] UA_NAMES = { "Android (default)", "Desktop", "iPhone", "Custom string" };

    // Mixed content choices (WebSettings MIXED_CONTENT_* values).
    static final String[] MIXED_NAMES = {
        "Never allow", "Always allow", "Compatibility mode"
    };

    // Cache mode choices (WebSettings LOAD_* values, in cycle order).
    static final String[] CACHE_NAMES = {
        "Default", "Cache else network", "No cache", "Cache only"
    };
    static final int[] CACHE_MODES = {
        WebSettings.LOAD_DEFAULT,
        WebSettings.LOAD_CACHE_ELSE_NETWORK,
        WebSettings.LOAD_NO_CACHE,
        WebSettings.LOAD_CACHE_ONLY
    };

    // Force-dark choices (WebSettings FORCE_DARK_* values, API 29+).
    static final String[] FORCE_DARK_NAMES = { "Off", "On", "Follow system" };

    // Tracker Shield starter blocklist (labeled starter in the UI;
    // Douglas can edit it in-app and his edits persist).
    static final String[] TRACKER_DOMAINS = {
        "doubleclick.net", "googlesyndication.com", "google-analytics.com",
        "googletagmanager.com", "adservice.google.com", "amazon-adsystem.com",
        "scorecardresearch.com", "hotjar.com", "mixpanel.com", "segment.io",
        "amplitude.com", "criteo.com", "taboola.com", "outbrain.com",
        "adnxs.com", "rubiconproject.com", "pubmatic.com", "openx.net",
        "moatads.com", "ads.yahoo.com", "analytics.twitter.com",
        "connect.facebook.net"
    };

    // ---------- Ember Remote Settings (v3) ----------

    // The one and only settings source this app trusts: a fixed file in
    // Douglas's own ember-browser GitHub repo. No other address is ever
    // fetched for settings.
    static final String REMOTE_SETTINGS_URL =
        "https://raw.githubusercontent.com/schoonoverdouglas1-png/ember-browser/main/remote-settings.json";

    // The app's own settings schema - the exact key set of the
    // export/import format. A remote file must carry every one of these
    // keys, with the right type, and no others, or it is rejected whole.
    static final String[] REMOTE_BOOL_KEYS = {
        "ext_tracker", "ext_dark", "ext_door", "ext_lanes", "ext_reader",
        "ext_desktop", "js_enabled", "dark_chrome", "lab_dom_storage",
        "lab_database", "lab_display_zoom", "lab_load_images",
        "lab_block_images", "lab_media_gesture", "lab_3p_cookies",
        "lab_safe_browsing"
    };
    static final String[] REMOTE_INT_KEYS = {
        "home_choice", "search_choice", "zoom_choice", "theme_choice",
        "lab_ua_choice", "lab_mixed", "lab_cache", "lab_force_dark",
        "lab_font_size", "lab_min_font_size"
    };
    static final String[] REMOTE_STR_KEYS = {
        "home_custom", "search_custom", "lab_ua_custom"
    };

    // Purple Rat Door standing doors.
    static final String[] DOOR_NAMES = {
        "Purple Rat - Doug's App",
        "Doug Schoonover - Facebook",
        "Purple Rat Project - Facebook Page",
        "Sevenwinds Casino"
    };
    static final String[] DOOR_URLS = {
        APP_URL,
        "https://www.facebook.com/100063626736158",
        "https://www.facebook.com/61596216946121",
        "https://www.sevenwindscasino.com/"
    };

    private WebView web;
    private EditText address;
    private ProgressBar progress;
    private LinearLayout rootLayout;
    private LinearLayout toolsLayout;
    private TextView brandView;
    private SharedPreferences prefs;

    // Extension toggles.
    private boolean extTracker, extDark, extDoor, extLanes, extReader, extDesktop;
    // v2 settings.
    private int homeChoice, searchChoice, zoomChoice;
    private boolean jsEnabled, darkChrome;
    private String homeCustom, searchCustom;
    private int themeChoice;
    // Labs settings.
    private boolean domStorage, databaseOn, displayZoom, loadImages,
        blockImages, mediaGesture, thirdPartyCookies, safeBrowsing;
    private int uaChoice, mixedChoice, cacheChoice, forceDarkChoice;
    private String uaCustom;
    private int fontSize, minFontSize;
    // v4 beta/alpha shelf. All default to v3 behavior (off) until
    // Douglas flips them in Labs.
    private boolean webDebug, multiWindow, downloadsMgr, fileUpload,
        geolocation, jsWindows, blockLoads;
    // v5: back-end control defaults ON at Douglas's order (Dec 5,
    // 2026); Ember Files is an extension module, default on.
    private boolean backendControl, extFiles;
    private List<String> trackerList;
    private TextView remoteStatusView;

    // v4 find bar (replaces the v3 find dialog).
    private LinearLayout findBar;
    private EditText findInput;
    private TextView findCount;

    // v4 file upload + popup plumbing.
    private ValueCallback<Uri[]> filePathCallback;
    private WebView popupWeb;
    static final int FILE_CHOOSER_REQUEST = 4100;
    static final int LOCATION_PERMISSION_REQUEST = 4101;

    // v5 plumbing: file manager, back-end control, extension loader.
    static final int SAF_TREE_REQUEST = 4103;
    static final int STORAGE_PERMISSION_REQUEST = 4104;
    static final int EXT_PACKAGE_REQUEST = 4105;
    static final int WEBEXT_PACKAGE_REQUEST = 4106;
    private FileBridge fileBridge;
    private String pendingFilePath;
    private ControlServer controlServer;
    private Button backendBtn;

    // v6 plumbing: tabs, sidebar rail, split screen, view modes,
    // the script engine, Collections, Ember Vault, storage helper.
    static final int MEDIA_PERMISSION_REQUEST = 4106;
    static final int MAX_LIVE_TAB_VIEWS = 3;

    /** One browser tab. Only the active tab is guaranteed a live
     *  WebView; background views are pooled (at most
     *  MAX_LIVE_TAB_VIEWS) and evicted least-recently-used first,
     *  keeping their URL to reload on return (Gemini's memory
     *  discipline from her police pass). */
    private static class Tab {
        WebView view;
        String url;
        String title;
        int mode = ViewModeController.MOBILE;
        long lastUsed;
        Tab(String u) { url = u; title = ""; }
    }

    private final List<Tab> tabs = new ArrayList<Tab>();
    private int activeTab = -1;
    private FrameLayout webHolder;
    private FrameLayout splitHolder;
    private WebView splitWeb;
    private boolean splitOn;
    private HorizontalScrollView sidebarScroll;
    private LinearLayout sidebarBox;
    private LinearLayout tabStripBox;
    private Button viewModeBtn;
    private Button panelBtn;
    private ViewModeController viewModes;
    private UserScriptEngine scriptEngine;
    private WebExtensionStore webExtStore;
    private CollectionStore collections;
    private VaultStore vault;
    private boolean vaultCapture = true;
    private boolean vaultPromptOpen;
    private LinearLayout vaultChip;
    private TextView vaultChipText;
    private String vaultChipOrigin;
    private String vaultChipUrl;

    // v4.0A site permissions plumbing. A page's mic ask and a site's
    // location ask both land in the per-site decision system below;
    // these fields hold the one ask that is waiting on Android's
    // runtime permission flow or on Douglas's tap in the prompt.
    static final int MIC_PERMISSION_REQUEST = 4102;
    private PermissionRequest pendingSiteRequest;
    private String pendingGeoOrigin;
    private GeolocationPermissions.Callback pendingGeoCallback;
    private boolean sitePromptOpen;

    private Button navButton(String label) {
        Button b = new Button(this);
        b.setText(label);
        b.setTextColor(WHITE);
        b.setBackgroundColor(PURPLE_RAT);
        return b;
    }

    private Button smallButton(String label) {
        Button b = new Button(this);
        b.setText(label);
        b.setTextSize(11);
        b.setTextColor(WHITE);
        b.setBackgroundColor(PURPLE_RAT);
        return b;
    }

    private void toast(String s) {
        Toast.makeText(this, s, Toast.LENGTH_SHORT).show();
    }

    // v8.0 URL-scheme handoff (Dec 9, 2026 fix spec): decides whether
    // a navigation leaves the WebView for another app. Returns true
    // when the URL was handed off (or deliberately refused with the
    // no-handler toast) and the WebView must NOT load it; returns
    // false for http/https and the internal schemes the WebView
    // loads itself, exactly as before. "loader" is the WebView a
    // browser_fallback_url should load into when an intent: link's
    // app is missing (the navigating view for the main and split
    // clients, the main web view for the popup client, whose loads
    // have always folded into it). Nothing in here may throw: a bad
    // link must never crash or strand the browser.
    private boolean routeSchemeHandoff(WebView loader, String url) {
        if (url == null || url.length() == 0) return false;
        String scheme = null;
        int colon = url.indexOf(':');
        if (colon > 0) scheme = url.substring(0, colon).toLowerCase(Locale.US);
        if (scheme == null) return false;
        if (scheme.equals("http") || scheme.equals("https")
                || scheme.equals("about") || scheme.equals("data")
                || scheme.equals("blob") || scheme.equals("file")
                || scheme.equals("content") || scheme.equals("javascript")) {
            return false;
        }
        if (scheme.equals("intent")) {
            Intent intent;
            try {
                intent = Intent.parseUri(url, Intent.URI_INTENT_SCHEME);
            } catch (Exception e) {
                toast("No app on this phone can open that link");
                return true;
            }
            try {
                startActivity(intent);
            } catch (ActivityNotFoundException e) {
                String fallback = null;
                try { fallback = intent.getStringExtra("browser_fallback_url"); }
                catch (Exception ignored) { }
                if (fallback != null && fallback.length() > 0 && loader != null) {
                    loader.loadUrl(fallback);
                } else {
                    toast("No app on this phone can open that link");
                }
            } catch (Exception e) {
                toast("No app on this phone can open that link");
            }
            return true;
        }
        try {
            startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url)));
        } catch (Exception e) {
            toast("No app on this phone can open that link");
        }
        return true;
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        prefs = getSharedPreferences("ember_prefs", MODE_PRIVATE);
        loadPrefs();
        // v4: WebContents debugging is a process-wide switch; set it
        // from the saved preference before the WebView exists.
        WebView.setWebContentsDebuggingEnabled(webDebug);

        rootLayout = new LinearLayout(this);
        rootLayout.setOrientation(LinearLayout.VERTICAL);

        // Brand strip - Ember's first, Douglas's second. Text unchanged.
        brandView = new TextView(this);
        brandView.setText("Ember's first - built for Douglas");
        brandView.setTextColor(WHITE);
        brandView.setTextSize(13);
        brandView.setPadding(16, 8, 16, 8);
        rootLayout.addView(brandView);

        // Toolbar row 1: back / forward / reload / home / ember.
        // v7: the Ember button rides beside Home (Douglas's order)
        // and shows or hides the Ember strip under the brand strip.
        toolsLayout = new LinearLayout(this);
        toolsLayout.setOrientation(LinearLayout.HORIZONTAL);

        Button back = navButton("<");
        back.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { if (web.canGoBack()) web.goBack(); }
        });
        toolsLayout.addView(back);

        Button fwd = navButton(">");
        fwd.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { if (web.canGoForward()) web.goForward(); }
        });
        toolsLayout.addView(fwd);

        Button reload = navButton("R");
        reload.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { web.reload(); }
        });
        toolsLayout.addView(reload);

        Button home = navButton("Home");
        home.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { web.loadUrl(homeUrl()); }
        });
        toolsLayout.addView(home);

        // v7: the Ember button, beside Home - same toggle the
        // Panel button in row 2 has always run.
        Button emberTopBtn = navButton("Ember");
        emberTopBtn.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { toggleSidebar(); }
        });
        toolsLayout.addView(emberTopBtn);
        // v11 toolbar overflow fix: row 1 rides in a
        // HorizontalScrollView, the same arrangement row 2
        // has always used. Row 1 was the toolbar's only
        // non-scrolling row: five full-size nav buttons
        // (default Button minimum width ~88dp each, ~440dp
        // total) in a plain horizontal LinearLayout, so on
        // phone-width screens (~320-360dp) the row ran past
        // the screen edge - the buttons crowded, squeezed,
        // and the last ones (Home, Ember) clipped. Now the
        // row scrolls sideways like row 2 when it does not
        // fit, and looks exactly as before when it does.
        // No control removed, no click behavior changed.
        HorizontalScrollView row1scroll = new HorizontalScrollView(this);
        row1scroll.addView(toolsLayout);
        rootLayout.addView(row1scroll);

        // Address bar + Go.
        LinearLayout addrRow = new LinearLayout(this);
        addrRow.setOrientation(LinearLayout.HORIZONTAL);
        address = new EditText(this);
        address.setSingleLine(true);
        address.setHint("Type an address, search, or !gh !drive !fb !sw");
        address.setImeOptions(EditorInfo.IME_ACTION_GO);
        address.setLayoutParams(new LinearLayout.LayoutParams(
            0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        address.setOnEditorActionListener(new TextView.OnEditorActionListener() {
            public boolean onEditorAction(TextView v, int actionId, KeyEvent e) {
                if (actionId == EditorInfo.IME_ACTION_GO) { go(); return true; }
                return false;
            }
        });
        addrRow.addView(address);
        Button goBtn = navButton("Go");
        goBtn.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { go(); }
        });
        addrRow.addView(goBtn);
        rootLayout.addView(addrRow);

        // Toolbar row 2 (scrollable): extensions, settings, labs, extras.
        HorizontalScrollView row2scroll = new HorizontalScrollView(this);
        LinearLayout row2 = new LinearLayout(this);
        row2.setOrientation(LinearLayout.HORIZONTAL);

        Button extBtn = smallButton("Extensions");
        extBtn.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { showExtensions(); }
        });
        row2.addView(extBtn);

        Button setBtn = smallButton("Settings");
        setBtn.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { showSettings(); }
        });
        row2.addView(setBtn);

        // v4.0A: the Manage-data door is a first-class entry in the
        // toolbar, not buried in Settings (spec addendum, Nov 29).
        Button dataBtn = smallButton("Site data");
        dataBtn.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { showManageData(); }
        });
        row2.addView(dataBtn);

        Button filesBtn = smallButton("Files");
        filesBtn.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                if (extFiles) { openFileManager(null); }
                else { toast("Ember Files extension is off - enable it in Extensions."); }
            }
        });
        row2.addView(filesBtn);

        // v10: the Apps door -- every installed package with its
        // icon, system apps and apps with no launcher icon included
        // (showAllApps, below). Douglas, Dec 10, 2026: "Show all
        // icons even for system apps. I want to see everything."
        Button appsBtn = smallButton("Apps");
        appsBtn.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { showAllApps(); }
        });
        row2.addView(appsBtn);

        backendBtn = smallButton("Backend: ON");
        backendBtn.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { toggleBackendControl(); }
        });
        row2.addView(backendBtn);

        // v6: the sidebar rail toggle (Opera-style; in v7 it
        // toggles the top Ember strip, same as the Ember button
        // beside Home) and the view mode cycle (Gemini's
        // ViewModeController, per tab).
        panelBtn = smallButton("Panel");
        panelBtn.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { toggleSidebar(); }
        });
        row2.addView(panelBtn);

        viewModeBtn = smallButton("View: Mobile");
        viewModeBtn.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { cycleViewMode(); }
        });
        row2.addView(viewModeBtn);

        Button labsBtn = smallButton("Labs");
        labsBtn.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { showLabs(); }
        });
        row2.addView(labsBtn);

        Button doorBtn = smallButton("Doors");
        doorBtn.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                if (extDoor) { showDoors(); } else { toast("Purple Rat Door extension is off - enable it in Extensions."); }
            }
        });
        row2.addView(doorBtn);

        Button readBtn = smallButton("Read");
        readBtn.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                if (extReader) { runReaderMode(); } else { toast("Reader Mode extension is off - enable it in Extensions."); }
            }
        });
        row2.addView(readBtn);

        Button markBtn = smallButton("+ Mark");
        markBtn.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { addBookmark(); }
        });
        row2.addView(markBtn);

        Button marksBtn = smallButton("Marks");
        marksBtn.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { showBookmarks(); }
        });
        row2.addView(marksBtn);

        Button histBtn = smallButton("History");
        histBtn.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { showHistory(); }
        });
        row2.addView(histBtn);

        Button findBtn = smallButton("Find");
        findBtn.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { showFind(); }
        });
        row2.addView(findBtn);

        Button shareBtn = smallButton("Share");
        shareBtn.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { sharePage(); }
        });
        row2.addView(shareBtn);

        Button outBtn = smallButton("Open out");
        outBtn.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { openExternal(); }
        });
        row2.addView(outBtn);

        Button emberBtn = smallButton("Show Ember");
        emberBtn.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { shareWithEmber(); }
        });
        row2.addView(emberBtn);

        Button aboutBtn = smallButton("About");
        aboutBtn.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { showAbout(); }
        });
        row2.addView(aboutBtn);

        row2scroll.addView(row2);
        rootLayout.addView(row2scroll);

        progress = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        progress.setMax(100);
        progress.setVisibility(View.GONE);
        rootLayout.addView(progress);

        // v4 find bar: a slim row above the page, hidden until the
        // Find button opens it. Replaces the v3 find dialog.
        findBar = new LinearLayout(this);
        findBar.setOrientation(LinearLayout.HORIZONTAL);
        findBar.setVisibility(View.GONE);
        findInput = new EditText(this);
        findInput.setSingleLine(true);
        findInput.setHint("Find on this page");
        findInput.setImeOptions(EditorInfo.IME_ACTION_SEARCH);
        findInput.setLayoutParams(new LinearLayout.LayoutParams(
            0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        findInput.setOnEditorActionListener(new TextView.OnEditorActionListener() {
            public boolean onEditorAction(TextView v, int actionId, KeyEvent e) {
                if (actionId == EditorInfo.IME_ACTION_SEARCH) { doFind(); return true; }
                return false;
            }
        });
        findBar.addView(findInput);
        findCount = new TextView(this);
        findCount.setTextSize(12);
        findCount.setPadding(8, 0, 8, 0);
        findBar.addView(findCount);
        Button findPrev = smallButton("^");
        findPrev.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { if (web != null) web.findNext(false); }
        });
        findBar.addView(findPrev);
        Button findNext = smallButton("v");
        findNext.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { if (web != null) web.findNext(true); }
        });
        findBar.addView(findNext);
        Button findClose = smallButton("X");
        findClose.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { hideFindBar(); }
        });
        findBar.addView(findClose);
        rootLayout.addView(findBar);

        // v6: singletons first - the WebView factory wires them
        // into every tab view it builds.
        viewModes = new ViewModeController(this, DESKTOP_UA);
        scriptEngine = new UserScriptEngine();
        scriptEngine.add(new UserScriptEngine.Script(
            "dark", "Dark Reader", extDark, UserScriptEngine.darkReaderJs()));
        scriptEngine.add(new UserScriptEngine.Script(
            "vault", "Ember Vault login capture", vaultCapture,
            UserScriptEngine.vaultCaptureJs()));
        webExtStore = new WebExtensionStore(this, prefs);
        collections = new CollectionStore(prefs);
        vault = new VaultStore(prefs);

        buildBodyLayout();

        Tab firstTab = new Tab(null);
        firstTab.mode = ViewModeController.clamp(
            prefs.getInt("view_mode_default", 0));
        tabs.add(firstTab);
        activeTab = 0;
        web = createWebView(firstTab);
        firstTab.view = web;
        firstTab.lastUsed = System.currentTimeMillis();
        webHolder.addView(web);
        refreshTabStrip();

        applyChromeTheme();
        setContentView(rootLayout);

        // Open with an incoming link if we were launched from one, else home.
        Intent intent = getIntent();
        Uri data = intent != null ? intent.getData() : null;
        if (data != null) {
            web.loadUrl(data.toString());
        } else {
            web.loadUrl(homeUrl());
        }
        // Startup toast (Dec 23, 2026 cleanup, Douglas's order): the
        // version is read from VERSION_NAME - the same constant the
        // About screen shows - so this toast can never drift stale
        // again the way the old hardcoded "v8.0" literal did.
        toast("Ember Browser v" + VERSION_NAME + " - Ember strip on top, tabs, view modes, Collections, and Ember Vault on board.");
        handleControlIntent(getIntent());
        // Ember Remote Settings: check on launch, in the background.
        // Browsing never waits on it; a failed check changes nothing.
        updateBackendButton();
        if (backendControl) startControlServer();
        checkRemoteSettings(false);
    }

    // v6: every tab WebView is built here, with the full v5 wiring
    // (settings, bridges, clients, download and find listeners) so
    // a tab created later is the same browser as the first one.
    private WebView createWebView(final Tab tab) {
        final WebView w = new WebView(this);
        w.setLayoutParams(new FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT,
            FrameLayout.LayoutParams.MATCH_PARENT));
        // v4.0B autofill: the WebView opts IN to the Android Autofill
        // Framework, so Douglas's chosen provider can offer his saved
        // logins on pages and offer to save new ones.
        markAutofillImportant(w);
        applyWebSettingsTo(w);
        w.addJavascriptInterface(new ReaderBridge(), "EmberReader");
        w.addJavascriptInterface(new BlobBridge(), "EmberBlob");
        // v6: Ember Vault capture bridge. It receives a login only
        // at a form submit on an https page, and the native side
        // decides - with Douglas's tap - whether anything is kept.
        w.addJavascriptInterface(new VaultBridge(), "EmberVault");
        // v5: the Ember Files bridge is attached to the main WebView
        // only (never to popup windows). It is read-only and jailed;
        // the file-manager page and loaded tool-page extensions use
        // it, ordinary web pages get no say in the matter - the
        // bridge answers only the calls the Files page makes, and
        // every path it touches stays inside shared storage.
        if (fileBridge == null) fileBridge = new FileBridge(this, this);
        w.addJavascriptInterface(fileBridge, "EmberFiles");
        w.setWebViewClient(new WebViewClient() {
            // v8.0: scheme handoff - non-http(s) navigations go to
            // their app instead of dying in the WebView.
            @Override
            public boolean shouldOverrideUrlLoading(WebView view, String url) {
                return routeSchemeHandoff(view, url);
            }

            @Override
            public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
                if (request == null || request.getUrl() == null) return false;
                return routeSchemeHandoff(view, request.getUrl().toString());
            }

            @Override
            public WebResourceResponse shouldInterceptRequest(WebView view, WebResourceRequest request) {
                if (extTracker && request != null && request.getUrl() != null) {
                    String host = request.getUrl().getHost();
                    if (host != null && isTracker(host)) {
                        return new WebResourceResponse("text/plain", "utf-8",
                            new ByteArrayInputStream(new byte[0]));
                    }
                }
                return super.shouldInterceptRequest(view, request);
            }

            // v4.0B autofill: a new page starting - very often the
            // navigation a form submit causes - is the moment to
            // commit the autofill session, so the provider can offer
            // to save what was just entered on the page we are
            // leaving. Same when the visited URL changes without a
            // reload (in-page and redirect navigations).
            @Override
            public void onPageStarted(WebView view, String url, Bitmap favicon) {
                autofillCommit();
                // v6: script engine, earliest honest injection point.
                injectScriptsEarly(view);
            }

            // v6: re-assert the shims once the page commits to
            // visible - the middle beat of the engine's rhythm.
            @Override
            public void onPageCommitVisible(WebView view, String url) {
                injectScriptsLate(view);
            }

            @Override
            public void doUpdateVisitedHistory(WebView view, String url,
                                               boolean isReload) {
                super.doUpdateVisitedHistory(view, url, isReload);
                if (!isReload) autofillCommit();
            }

            @Override
            public void onPageFinished(WebView view, String url) {
                injectScriptsLate(view);
                tabLoaded(view, url);
            }
        });
        w.setWebChromeClient(new WebChromeClient() {
            @Override
            public void onProgressChanged(WebView view, int p) {
                progress.setProgress(p);
                progress.setVisibility(p < 100 ? View.VISIBLE : View.GONE);
            }

            // v4 multiple windows: when the Labs toggle is on, a page
            // may open a popup window; this shell has one window, so
            // the popup's address is folded into the main WebView.
            @Override
            public boolean onCreateWindow(WebView view, boolean isDialog,
                                          boolean isUserGesture, Message resultMsg) {
                if (!multiWindow) return false;
                if (popupWeb != null) { popupWeb.destroy(); popupWeb = null; }
                popupWeb = new WebView(MainActivity.this);
                // v4.0B autofill: popup windows opt in too.
                markAutofillImportant(popupWeb);
                popupWeb.setWebViewClient(new WebViewClient() {
                    // v8.0: same scheme routing as the main client;
                    // in-WebView loads keep folding into the main
                    // web view, as they always have here.
                    @Override
                    public boolean shouldOverrideUrlLoading(WebView v, String url) {
                        if (routeSchemeHandoff(web, url)) return true;
                        web.loadUrl(url);
                        return true;
                    }
                    @Override
                    public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest request) {
                        if (request == null || request.getUrl() == null) return true;
                        String url = request.getUrl().toString();
                        if (routeSchemeHandoff(web, url)) return true;
                        web.loadUrl(url);
                        return true;
                    }
                });
                WebView.WebViewTransport transport =
                    (WebView.WebViewTransport) resultMsg.obj;
                transport.setWebView(popupWeb);
                resultMsg.sendToTarget();
                return true;
            }

            // v4 file upload: when the Labs toggle is on, file inputs
            // open the system chooser; the pick comes back through
            // onActivityResult. Off = v3 behavior (file inputs inert).
            @Override
            public boolean onShowFileChooser(WebView view,
                                             ValueCallback<Uri[]> callback,
                                             FileChooserParams params) {
                if (!fileUpload) return false;
                if (filePathCallback != null) {
                    filePathCallback.onReceiveValue(null);
                    filePathCallback = null;
                }
                filePathCallback = callback;
                Intent intent = null;
                try { intent = params.createIntent(); } catch (Exception e) { }
                if (intent == null) {
                    intent = new Intent(Intent.ACTION_GET_CONTENT);
                    intent.addCategory(Intent.CATEGORY_OPENABLE);
                    intent.setType("*/*");
                }
                try {
                    startActivityForResult(intent, FILE_CHOOSER_REQUEST);
                    return true;
                } catch (Exception e) {
                    filePathCallback = null;
                    return false;
                }
            }

            // v4.0A site permissions: a page asking for the
            // microphone (or protected media) comes here. The
            // decision logic lives in handleSitePermissionRequest -
            // stored per-site choice first, then the runtime
            // permission, then Douglas's tap in the purple prompt.
            @Override
            public void onPermissionRequest(PermissionRequest request) {
                handleSitePermissionRequest(request);
            }

            // v4.0A geolocation: a site's location ask joins the
            // same per-site decision system as the microphone
            // (spec section 4). Replaces the v4 Labs-gated prompt,
            // which asked every time and remembered nothing.
            @Override
            public void onGeolocationPermissionsShowPrompt(
                    final String origin,
                    final GeolocationPermissions.Callback callback) {
                handleGeolocationAsk(origin, callback);
            }
        });
        // v4 downloads: the listener is always registered; the Labs
        // toggle decides what it does. On = hand the file to Android's
        // Download Manager (public Downloads folder, system progress
        // and notification, this page's cookies and user agent passed
        // along). Off = v3 behavior plus an honest toast.
        w.setDownloadListener(new DownloadListener() {
            public void onDownloadStart(String url, String userAgent,
                                        String contentDisposition,
                                        String mimeType, long contentLength) {
                // v4.0A blob downloads: Android's Download Manager
                // refuses blob: URIs outright ("Can only download
                // HTTP/HTTPS URIs"), so the browser reads the blob
                // inside the page through the EmberBlob bridge and
                // saves it itself. This route is the only one a
                // blob: file can take, so it runs whether or not the
                // Download Manager toggle is on.
                if (url != null && url.startsWith("blob:")) {
                    startBlobDownload(url, contentDisposition, mimeType);
                    return;
                }
                if (!downloadsMgr) {
                    toast("Downloads are off - enable \"Downloads via Download Manager\" in Labs.");
                    return;
                }
                try {
                    String name = URLUtil.guessFileName(url, contentDisposition, mimeType);
                    DownloadManager.Request req =
                        new DownloadManager.Request(Uri.parse(url));
                    req.setTitle(name);
                    if (mimeType != null) req.setMimeType(mimeType);
                    req.setNotificationVisibility(
                        DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED);
                    req.setDestinationInExternalPublicDir(
                        Environment.DIRECTORY_DOWNLOADS, name);
                    String cookies = CookieManager.getInstance().getCookie(url);
                    if (cookies != null) req.addRequestHeader("Cookie", cookies);
                    if (userAgent != null) req.addRequestHeader("User-Agent", userAgent);
                    DownloadManager dm =
                        (DownloadManager) getSystemService(DOWNLOAD_SERVICE);
                    dm.enqueue(req);
                    toast("Downloading " + name + " - see the system notification.");
                } catch (Exception e) {
                    toast("Download could not start: " + e.getMessage());
                }
            }
        });
        w.setFindListener(new WebView.FindListener() {
            public void onFindResultReceived(int activeMatchOrdinal, int numberOfMatches, boolean isDoneCounting) {
                if (findCount != null) {
                    if (numberOfMatches == 0) {
                        findCount.setText(isDoneCounting ? "0 / 0" : "");
                    } else {
                        findCount.setText((activeMatchOrdinal + 1) + " / " + numberOfMatches);
                    }
                }
                if (isDoneCounting && findBar != null
                        && findBar.getVisibility() != View.VISIBLE) {
                    toast(numberOfMatches == 0 ? "No matches on this page."
                        : "Matches on this page: " + numberOfMatches);
                }
            }
        });
        return w;
    }

    // ---------- preferences ----------

    private void loadPrefs() {
        extTracker = prefs.getBoolean("ext_tracker", true);
        extDark    = prefs.getBoolean("ext_dark", false);
        extDoor    = prefs.getBoolean("ext_door", true);
        extLanes   = prefs.getBoolean("ext_lanes", true);
        extReader  = prefs.getBoolean("ext_reader", true);
        extDesktop = prefs.getBoolean("ext_desktop", false);
        homeChoice   = prefs.getInt("home_choice", 0);
        searchChoice = prefs.getInt("search_choice", 0);
        zoomChoice   = prefs.getInt("zoom_choice", 2); // 100%
        jsEnabled    = prefs.getBoolean("js_enabled", true);
        darkChrome   = prefs.getBoolean("dark_chrome", false);
        homeCustom   = prefs.getString("home_custom", DDG_HOME);
        searchCustom = prefs.getString("search_custom", "https://duckduckgo.com/html/?q=%s");
        themeChoice  = prefs.getInt("theme_choice", 0);
        // Labs.
        domStorage        = prefs.getBoolean("lab_dom_storage", true);
        databaseOn        = prefs.getBoolean("lab_database", true);
        displayZoom       = prefs.getBoolean("lab_display_zoom", false);
        // v9 (Douglas, Dec 10, 2026): on-screen zoom buttons hidden -
        // he hates them. Force them off once on upgrade so a v8 install
        // that had them on doesn't keep them; after that, his toggle
        // in Settings (right under Text size) governs.
        if (!prefs.getBoolean("v9_zoom_buttons_hidden_once", false)) {
            displayZoom = false;
            savePref("lab_display_zoom", false);
            savePref("v9_zoom_buttons_hidden_once", true);
        }
        loadImages        = prefs.getBoolean("lab_load_images", true);
        blockImages       = prefs.getBoolean("lab_block_images", false);
        mediaGesture      = prefs.getBoolean("lab_media_gesture", true);
        thirdPartyCookies = prefs.getBoolean("lab_3p_cookies", false);
        safeBrowsing      = prefs.getBoolean("lab_safe_browsing", true);
        // v4 beta/alpha shelf - all new, all default off (= v3 behavior).
        backendControl    = prefs.getBoolean("backend_control", true);
        extFiles          = prefs.getBoolean("ext_files", true);
        webDebug          = prefs.getBoolean("lab_web_debug", false);
        multiWindow       = prefs.getBoolean("lab_multi_window", false);
        downloadsMgr      = prefs.getBoolean("lab_downloads", false);
        fileUpload        = prefs.getBoolean("lab_file_upload", false);
        geolocation       = prefs.getBoolean("lab_geolocation", false);
        jsWindows         = prefs.getBoolean("lab_js_windows", false);
        blockLoads        = prefs.getBoolean("lab_block_loads", false);
        uaChoice          = prefs.getInt("lab_ua_choice", 0);
        mixedChoice       = prefs.getInt("lab_mixed", 0);
        cacheChoice       = prefs.getInt("lab_cache", 0);
        forceDarkChoice   = prefs.getInt("lab_force_dark", 0);
        uaCustom          = prefs.getString("lab_ua_custom", "");
        // v6: Ember Vault login capture defaults on; the save itself
        // still always waits for Douglas's tap in the dialog.
        vaultCapture      = prefs.getBoolean("vault_capture", true);
        fontSize          = prefs.getInt("lab_font_size", 16);
        minFontSize       = prefs.getInt("lab_min_font_size", 8);
        if (homeChoice < 0 || homeChoice >= HOME_URLS.length) homeChoice = 0;
        if (searchChoice < 0 || searchChoice >= SEARCH_PREFIXES.length) searchChoice = 0;
        if (zoomChoice < 0 || zoomChoice >= TEXT_ZOOMS.length) zoomChoice = 2;
        if (themeChoice < 0 || themeChoice >= THEME_COLORS.length) themeChoice = 0;
        if (uaChoice < 0 || uaChoice >= UA_NAMES.length) uaChoice = 0;
        if (mixedChoice < 0 || mixedChoice >= MIXED_NAMES.length) mixedChoice = 0;
        if (cacheChoice < 0 || cacheChoice >= CACHE_MODES.length) cacheChoice = 0;
        if (forceDarkChoice < 0 || forceDarkChoice >= FORCE_DARK_NAMES.length) forceDarkChoice = 0;
        if (fontSize < 8) fontSize = 8;
        if (fontSize > 32) fontSize = 32;
        if (minFontSize < 1) minFontSize = 1;
        if (minFontSize > 24) minFontSize = 24;
        if (homeCustom == null || homeCustom.length() == 0) homeCustom = DDG_HOME;
        if (searchCustom == null || searchCustom.length() == 0) {
            searchCustom = "https://duckduckgo.com/html/?q=%s";
        }
        if (uaCustom == null) uaCustom = "";
        loadTrackerList();
    }

    private void savePref(String key, boolean value) {
        prefs.edit().putBoolean(key, value).apply();
    }

    private void savePref(String key, int value) {
        prefs.edit().putInt(key, value).apply();
    }

    private void savePref(String key, String value) {
        prefs.edit().putString(key, value).apply();
    }

    // ---------- Tracker Shield list (editable, persisted) ----------

    private void loadTrackerList() {
        trackerList = new ArrayList<String>();
        String raw = prefs.getString("tracker_list", null);
        if (raw == null) {
            for (int i = 0; i < TRACKER_DOMAINS.length; i++) trackerList.add(TRACKER_DOMAINS[i]);
            return;
        }
        String[] lines = raw.split("\n");
        for (int i = 0; i < lines.length; i++) {
            String d = lines[i].trim().toLowerCase();
            if (d.length() > 0 && !trackerList.contains(d)) trackerList.add(d);
        }
    }

    private void storeTrackerList() {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < trackerList.size(); i++) {
            if (i > 0) sb.append("\n");
            sb.append(trackerList.get(i));
        }
        savePref("tracker_list", sb.toString());
    }

    private boolean isTracker(String host) {
        String h = host.toLowerCase();
        for (int i = 0; i < trackerList.size(); i++) {
            String d = trackerList.get(i);
            if (h.equals(d) || h.endsWith("." + d)) return true;
        }
        return false;
    }

    // ---------- home / search resolution ----------

    private String homeUrl() {
        if (homeChoice == 4) return homeCustom;
        return HOME_URLS[homeChoice];
    }

    private String searchUrl(String query) {
        String enc = Uri.encode(query);
        if (searchChoice == 3) {
            if (searchCustom.indexOf("%s") >= 0) return searchCustom.replace("%s", enc);
            return searchCustom + enc;
        }
        return SEARCH_PREFIXES[searchChoice] + enc;
    }

    // ---------- WebView settings (v2 + all Labs knobs) ----------

    private String currentUa() {
        // v6: the active tab's view mode outranks the older presets
        // while it is not Mobile; Mobile falls through to the v5
        // rules below, unchanged.
        if (viewModes != null && activeTab >= 0 && activeTab < tabs.size()) {
            int m = tabs.get(activeTab).mode;
            if (m != ViewModeController.MOBILE) {
                String ua = viewModes.uaFor(m);
                if (ua != null) return ua;
            }
        }
        // The Desktop Mode extension still wins when it is on (v2 behavior).
        if (extDesktop) return DESKTOP_UA;
        if (uaChoice == 1) return DESKTOP_UA;
        if (uaChoice == 2) return IPHONE_UA;
        if (uaChoice == 3 && uaCustom.length() > 0) return uaCustom;
        return null; // default Android UA
    }

    // ---------- autofill (v4.0B) ----------
    // The Android Autofill Framework does the work; this browser only
    // opens the door and keeps it open. The framework talks to the
    // WebView's virtual view structure out of process, and the user's
    // chosen autofill provider (Edge Canary for Douglas) holds and
    // fills the values. No credential value ever passes through this
    // app's code - nothing here reads, stores, or logs one. Every
    // entry point is guarded to API 26+, where the framework exists;
    // below that these are no-ops and behavior is 4.0A's exactly.

    private AutofillManager autofillManager() {
        if (Build.VERSION.SDK_INT < 26) return null;
        try {
            return getSystemService(AutofillManager.class);
        } catch (Exception e) {
            return null;
        }
    }

    private void markAutofillImportant(WebView w) {
        if (w != null && Build.VERSION.SDK_INT >= 26) {
            w.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_YES);
        }
    }

    // Called on page navigation: tells the framework the current
    // session's values are final, so the provider can offer to save
    // them and be ready to fill the next page.
    private void autofillCommit() {
        AutofillManager am = autofillManager();
        if (am == null) return;
        try { am.commit(); } catch (Exception e) { }
    }

    private void autofillCancel() {
        AutofillManager am = autofillManager();
        if (am == null) return;
        try { am.cancel(); } catch (Exception e) { }
    }

    private void applyWebSettings() {
        if (web != null) applyWebSettingsTo(web);
    }

    private void applyWebSettingsTo(WebView target) {
        WebSettings ws = target.getSettings();
        ws.setJavaScriptEnabled(jsEnabled);
        // v5: local files and content URIs may load in the WebView -
        // the file manager and file:// navigation depend on both.
        ws.setAllowFileAccess(true);
        ws.setAllowContentAccess(true);
        ws.setDomStorageEnabled(domStorage);
        ws.setDatabaseEnabled(databaseOn);
        ws.setBuiltInZoomControls(true);
        ws.setDisplayZoomControls(displayZoom);
        ws.setLoadWithOverviewMode(true);
        ws.setUseWideViewPort(true);
        ws.setTextZoom(TEXT_ZOOMS[zoomChoice]);
        ws.setDefaultFontSize(fontSize);
        ws.setMinimumFontSize(minFontSize);
        ws.setLoadsImagesAutomatically(loadImages);
        ws.setBlockNetworkImage(blockImages);
        ws.setBlockNetworkLoads(blockLoads);
        ws.setMediaPlaybackRequiresUserGesture(mediaGesture);
        // v4 beta/alpha shelf.
        ws.setJavaScriptCanOpenWindowsAutomatically(jsWindows);
        ws.setSupportMultipleWindows(multiWindow);
        // v4.0A: the engine always listens for location requests so
        // they reach the per-site decision system in
        // onGeolocationPermissionsShowPrompt instead of dying
        // silently (spec section 4). The v4 Labs toggle no longer
        // gates this; nothing is shared until Douglas allows a site.
        ws.setGeolocationEnabled(true);
        ws.setMixedContentMode(mixedChoice);
        ws.setCacheMode(CACHE_MODES[cacheChoice]);
        if (Build.VERSION.SDK_INT >= 26) {
            ws.setSafeBrowsingEnabled(safeBrowsing);
        }
        if (Build.VERSION.SDK_INT >= 29) {
            ws.setForceDark(forceDarkChoice);
        }
        CookieManager.getInstance().setAcceptThirdPartyCookies(target, thirdPartyCookies);
        ws.setUserAgentString(currentUa());
    }

    private void applyChromeTheme() {
        if (darkChrome) {
            rootLayout.setBackgroundColor(DARK_BG);
            brandView.setBackgroundColor(DARK_BAR);
            toolsLayout.setBackgroundColor(DARK_BAR);
            brandView.setTextColor(WHITE);
        } else {
            int c = THEME_COLORS[themeChoice];
            rootLayout.setBackgroundColor(WHITE);
            brandView.setBackgroundColor(c);
            toolsLayout.setBackgroundColor(c);
            brandView.setTextColor(c == WHITE ? PURPLE_DEEP : WHITE);
        }
    }

    // ---------- navigation ----------

    /** Address-bar logic: full URL as-is; bare host gets https://; Quick Lanes bangs; else a search. */
    private void go() {
        String input = address.getText().toString().trim();
        if (input.length() == 0) return;

        if (handleLocalInput(input)) return;

        if (extLanes && input.startsWith("!")) {
            String laneUrl = quickLane(input);
            if (laneUrl != null) { web.loadUrl(laneUrl); return; }
        }

        String url;
        if (input.startsWith("http://") || input.startsWith("https://")) {
            url = input;
        } else if (input.indexOf(' ') < 0 && input.indexOf('.') > 0) {
            url = "https://" + input;
        } else {
            url = searchUrl(input);
        }
        web.loadUrl(url);
    }

    /** Quick Lanes: !gh, !drive, !fb, !sw, !ddg followed by an optional query. */
    private String quickLane(String input) {
        int sp = input.indexOf(' ');
        String bang = (sp < 0 ? input : input.substring(0, sp)).toLowerCase();
        String q = (sp < 0 ? "" : input.substring(sp + 1).trim());
        if (bang.equals("!gh")) {
            return q.length() == 0 ? "https://github.com/"
                : "https://github.com/search?q=" + Uri.encode(q);
        }
        if (bang.equals("!drive")) {
            return q.length() == 0 ? "https://drive.google.com/"
                : "https://drive.google.com/drive/search?q=" + Uri.encode(q);
        }
        if (bang.equals("!fb")) {
            return q.length() == 0 ? "https://www.facebook.com/"
                : "https://www.facebook.com/search/top?q=" + Uri.encode(q);
        }
        if (bang.equals("!sw")) {
            return "https://www.sevenwindscasino.com/";
        }
        if (bang.equals("!ddg")) {
            return q.length() == 0 ? DDG_HOME
                : "https://duckduckgo.com/html/?q=" + Uri.encode(q);
        }
        return null;
    }

    private void applyDarkReader() {
        applyDarkReader(web);
    }

    // v6: the Dark Reader style is also a script-engine script
    // (same style block, same element id); this direct form remains
    // for the Extensions toggle's immediate apply.
    private void applyDarkReader(WebView target) {
        if (target == null) return;
        String js = "(function(){var s=document.getElementById('__ember_dark');"
            + "if(!s){s=document.createElement('style');s.id='__ember_dark';"
            + "s.innerHTML='html{background:#111111!important}"
            + "body{background:#111111!important;color:#e8e8e8!important}"
            + "a{color:#bb86fc!important}';"
            + "if(document.head){document.head.appendChild(s);}}})()";
        target.evaluateJavascript(js, null);
    }

    // ---------- reader mode ----------

    public class ReaderBridge {
        @JavascriptInterface
        public void send(final String text) {
            runOnUiThread(new Runnable() {
                public void run() { showReaderText(text); }
            });
        }
    }

    private void runReaderMode() {
        web.evaluateJavascript(
            "(function(){if(window.EmberReader){EmberReader.send(document.body?document.body.innerText:'');}})()",
            null);
    }

    private void showReaderText(String text) {
        if (text == null) text = "";
        String esc = text.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
        String html = "<html><head><meta charset=\"utf-8\">"
            + "<style>body{font-family:sans-serif;padding:16px;line-height:1.5;"
            + "background:#ffffff;color:#111111}pre{white-space:pre-wrap;word-wrap:break-word}</style>"
            + "</head><body><h3>Reader Mode - Ember Browser</h3><pre>"
            + esc + "</pre></body></html>";
        web.loadDataWithBaseURL(null, html, "text/html", "utf-8", null);
    }

    // ---------- site permissions (v4.0A, Mic & Permissions spec) ----------
    // Per-site decisions persist in the app's own prefs as lines of
    // feature TAB origin TAB decision, decision "allow" or "deny",
    // under the key "site_perms". Features: "mic", "location".
    // Allow once never persists; Always and Deny do, and both are
    // listed and removable under Settings - Site features.

    private List<String[]> loadSitePerms() {
        List<String[]> out = new ArrayList<String[]>();
        String raw = prefs.getString("site_perms", "");
        if (raw == null || raw.length() == 0) return out;
        String[] lines = raw.split("\n");
        for (int i = 0; i < lines.length; i++) {
            String[] parts = lines[i].split("\t");
            if (parts.length == 3) out.add(parts);
        }
        return out;
    }

    private void storeSitePerms(List<String[]> entries) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < entries.size(); i++) {
            if (i > 0) sb.append("\n");
            sb.append(entries.get(i)[0]).append("\t")
              .append(clean(entries.get(i)[1])).append("\t")
              .append(entries.get(i)[2]);
        }
        savePref("site_perms", sb.toString());
    }

    private String getSiteDecision(String feature, String origin) {
        List<String[]> entries = loadSitePerms();
        for (int i = 0; i < entries.size(); i++) {
            if (entries.get(i)[0].equals(feature)
                    && entries.get(i)[1].equals(origin)) {
                return entries.get(i)[2];
            }
        }
        return null;
    }

    private void setSiteDecision(String feature, String origin, String decision) {
        List<String[]> entries = loadSitePerms();
        List<String[]> kept = new ArrayList<String[]>();
        for (int i = 0; i < entries.size(); i++) {
            if (!(entries.get(i)[0].equals(feature)
                    && entries.get(i)[1].equals(origin))) {
                kept.add(entries.get(i));
            }
        }
        if (decision != null) {
            kept.add(new String[] { feature, origin, decision });
        }
        storeSitePerms(kept);
    }

    private boolean hasRuntimePermission(String perm) {
        if (Build.VERSION.SDK_INT < 23) return true;
        return checkSelfPermission(perm) == PackageManager.PERMISSION_GRANTED;
    }

    // The small themed prompt (spec addendum: the ask gets its own
    // little surface, the browser's purple, and the rat's name).
    // Buttons: Allow once / Always for this site / Deny. Deny
    // persists like Always does; both are editable in Site features.
    private interface SitePromptAction {
        void onDecision(boolean allowed, boolean remember);
    }

    private void showSitePrompt(String featureLabel, final String origin,
                                final SitePromptAction action) {
        sitePromptOpen = true;
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setBackgroundColor(PURPLE_DEEP);
        box.setPadding(36, 28, 36, 28);
        TextView title = new TextView(this);
        title.setText("Purple Rat asks");
        title.setTextColor(WHITE);
        title.setTextSize(17);
        box.addView(title);
        TextView msg = new TextView(this);
        msg.setText(origin + "\nwants to use your " + featureLabel + ".");
        msg.setTextColor(WHITE);
        msg.setTextSize(14);
        msg.setPadding(0, 12, 0, 20);
        box.addView(msg);
        final AlertDialog dialog = new AlertDialog.Builder(this)
            .setView(box)
            .setCancelable(false)
            .create();
        String[] labels = { "Allow once", "Always for this site", "Deny" };
        final boolean[] allows = { true, true, false };
        final boolean[] remembers = { false, true, true };
        for (int i = 0; i < labels.length; i++) {
            final int idx = i;
            Button b = new Button(this);
            b.setText(labels[i]);
            b.setTextColor(PURPLE_DEEP);
            b.setBackgroundColor(WHITE);
            b.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) {
                    sitePromptOpen = false;
                    dialog.dismiss();
                    action.onDecision(allows[idx], remembers[idx]);
                }
            });
            box.addView(b);
        }
        dialog.show();
    }

    // --- microphone (WebChromeClient.onPermissionRequest) ---

    private void handleSitePermissionRequest(final PermissionRequest request) {
        final String origin = request.getOrigin() != null
            ? request.getOrigin().toString() : "";
        boolean wantsAudio = false, wantsVideo = false, wantsProtected = false;
        String[] res = request.getResources();
        for (int i = 0; i < res.length; i++) {
            if (PermissionRequest.RESOURCE_AUDIO_CAPTURE.equals(res[i])) wantsAudio = true;
            else if (PermissionRequest.RESOURCE_VIDEO_CAPTURE.equals(res[i])) wantsVideo = true;
            else if (PermissionRequest.RESOURCE_PROTECTED_MEDIA_ID.equals(res[i])) wantsProtected = true;
        }
        if (wantsVideo && !wantsAudio) {
            // This browser holds no camera permission, by design, so
            // a camera ask can never be granted here. Denied plainly.
            request.deny();
            toast("Ember Browser holds no camera permission - camera asks are denied.");
            return;
        }
        if (!wantsAudio) {
            if (wantsProtected) {
                // Protected media ID alone involves no mic or camera;
                // Chrome grants it without a prompt, and so do we.
                request.grant(new String[] {
                    PermissionRequest.RESOURCE_PROTECTED_MEDIA_ID });
            } else {
                request.deny();
            }
            return;
        }
        final boolean withProtected = wantsProtected;
        String stored = getSiteDecision("mic", origin);
        if ("deny".equals(stored)) { request.deny(); return; }
        if (!hasRuntimePermission("android.permission.RECORD_AUDIO")) {
            if (pendingSiteRequest != null) { request.deny(); return; }
            pendingSiteRequest = request;
            if (Build.VERSION.SDK_INT >= 23) {
                requestPermissions(
                    new String[] { "android.permission.RECORD_AUDIO" },
                    MIC_PERMISSION_REQUEST);
            }
            return;
        }
        if ("allow".equals(stored)) {
            grantSiteRequest(request, withProtected);
            return;
        }
        if (sitePromptOpen) { request.deny(); return; }
        showSitePrompt("microphone", origin, new SitePromptAction() {
            public void onDecision(boolean allowed, boolean remember) {
                if (remember) {
                    setSiteDecision("mic", origin, allowed ? "allow" : "deny");
                }
                if (allowed) {
                    grantSiteRequest(request, withProtected);
                } else {
                    request.deny();
                }
            }
        });
    }

    private void grantSiteRequest(PermissionRequest request, boolean withProtected) {
        if (withProtected) {
            request.grant(new String[] {
                PermissionRequest.RESOURCE_AUDIO_CAPTURE,
                PermissionRequest.RESOURCE_PROTECTED_MEDIA_ID });
        } else {
            request.grant(new String[] {
                PermissionRequest.RESOURCE_AUDIO_CAPTURE });
        }
    }

    // --- location (WebChromeClient.onGeolocationPermissionsShowPrompt) ---

    private void handleGeolocationAsk(final String origin,
            final GeolocationPermissions.Callback callback) {
        String stored = getSiteDecision("location", origin);
        if ("deny".equals(stored)) {
            callback.invoke(origin, false, false);
            return;
        }
        if (!hasRuntimePermission("android.permission.ACCESS_FINE_LOCATION")) {
            if (pendingGeoCallback != null) {
                callback.invoke(origin, false, false);
                return;
            }
            pendingGeoOrigin = origin;
            pendingGeoCallback = callback;
            if (Build.VERSION.SDK_INT >= 23) {
                requestPermissions(
                    new String[] { "android.permission.ACCESS_FINE_LOCATION" },
                    LOCATION_PERMISSION_REQUEST);
            }
            return;
        }
        if ("allow".equals(stored)) {
            // retain=false: this app keeps the memory itself, in
            // site_perms, rather than in the engine's store.
            callback.invoke(origin, true, false);
            return;
        }
        if (sitePromptOpen) {
            callback.invoke(origin, false, false);
            return;
        }
        showSitePrompt("location", origin, new SitePromptAction() {
            public void onDecision(boolean allowed, boolean remember) {
                if (remember) {
                    setSiteDecision("location", origin,
                        allowed ? "allow" : "deny");
                }
                callback.invoke(origin, allowed, false);
            }
        });
    }

    // Android's runtime permission answers come back here: the mic
    // flow (v4.0A) and the location flow (v4.0A; the same request
    // code the v4 Labs toggle used).
    @Override
    public void onRequestPermissionsResult(int requestCode,
            String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        boolean granted = grantResults != null && grantResults.length > 0
            && grantResults[0] == PackageManager.PERMISSION_GRANTED;
        if (requestCode == STORAGE_PERMISSION_REQUEST
                || requestCode == MEDIA_PERMISSION_REQUEST) {
            String pending = pendingFilePath;
            pendingFilePath = null;
            if (granted && pending != null) {
                openLocalPath(pending);
            } else if (!granted) {
                toast("Storage permission denied - Ember Files cannot read shared storage.");
            }
            return;
        } else if (requestCode == MIC_PERMISSION_REQUEST) {
            final PermissionRequest req = pendingSiteRequest;
            pendingSiteRequest = null;
            if (req == null) return;
            if (!granted) {
                req.deny();
                toast("Android did not grant the microphone to Ember Browser - the site gets nothing.");
                return;
            }
            // Runtime permission is in hand; the site's own decision
            // still governs. Re-run the flow now that the gate is open.
            handleSitePermissionRequest(req);
        } else if (requestCode == LOCATION_PERMISSION_REQUEST) {
            final GeolocationPermissions.Callback cb = pendingGeoCallback;
            final String origin = pendingGeoOrigin;
            pendingGeoCallback = null;
            pendingGeoOrigin = null;
            if (cb == null || origin == null) return;
            if (!granted) {
                cb.invoke(origin, false, false);
                toast("Android did not grant location to Ember Browser - the site gets nothing.");
                return;
            }
            handleGeolocationAsk(origin, cb);
        }
    }

    // ---------- site features screen (Settings section, spec 4+5) ----------

    private void showSiteFeatures() {
        final LinearLayout ll = screenLayout();
        ll.addView(screenText(
            "Site features - the choices you have made, per site. "
            + "A site with no choice here asks you when it wants the "
            + "microphone or your location. Tap a choice to remove it; "
            + "the site will ask again next time.", 12));
        addSiteFeatureRows(ll, "mic", "Microphone");
        addSiteFeatureRows(ll, "location", "Location");
        ll.addView(screenText(
            "Camera: Ember Browser holds no camera permission, so "
            + "camera asks from pages are always denied. There is no "
            + "camera choice to make here.", 12));
        Button resetBtn = new Button(this);
        resetBtn.setText("Reset all site choices");
        resetBtn.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                prefs.edit().remove("site_perms").apply();
                toast("All site choices cleared - sites will ask again.");
            }
        });
        ll.addView(resetBtn);
        showScreen("Site features", ll);
    }

    private void addSiteFeatureRows(LinearLayout ll, final String feature,
                                     String label) {
        ll.addView(screenText(label, 15));
        List<String[]> entries = loadSitePerms();
        boolean any = false;
        for (int i = 0; i < entries.size(); i++) {
            if (!entries.get(i)[0].equals(feature)) continue;
            any = true;
            final String origin = entries.get(i)[1];
            String decision = entries.get(i)[2];
            Button b = new Button(this);
            b.setText(origin + " - " + ("allow".equals(decision)
                ? "Allowed always" : "Denied") + " (tap to remove)");
            b.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) {
                    setSiteDecision(feature, origin, null);
                    toast("Choice removed for " + origin
                        + " - it will ask again. Reopen Site features to see the list.");
                }
            });
            ll.addView(b);
        }
        if (!any) {
            ll.addView(screenText("No sites have a stored choice yet.", 12));
        }
    }

    // ---------- manage site data (first-class door, spec addendum) ----------

    private void showManageData() {
        WebStorage.getInstance().getOrigins(new ValueCallback<Map>() {
            public void onReceiveValue(final Map origins) {
                runOnUiThread(new Runnable() {
                    public void run() { buildManageDataScreen(origins); }
                });
            }
        });
    }

    private void buildManageDataScreen(Map origins) {
        LinearLayout ll = screenLayout();
        ll.addView(screenText(
            "Manage site data - what pages have stored on this phone "
            + "through Ember Browser, and the doors to clear it.", 12));
        if (origins == null || origins.size() == 0) {
            ll.addView(screenText("No site storage recorded right now.", 13));
        } else {
            Iterator it = origins.keySet().iterator();
            while (it.hasNext()) {
                final String origin = String.valueOf(it.next());
                Object o = origins.get(origin);
                long usage = 0;
                if (o instanceof WebStorage.Origin) {
                    usage = ((WebStorage.Origin) o).getUsage();
                }
                ll.addView(screenText(origin + " - about "
                    + Math.max(1, usage / 1024) + " KB of site storage", 13));
                Button clearBtn = new Button(this);
                clearBtn.setText("Clear data for this site");
                clearBtn.setOnClickListener(new View.OnClickListener() {
                    public void onClick(View v) {
                        WebStorage.getInstance().deleteOrigin(origin);
                        toast("Site storage cleared for " + origin
                            + " - reopen Site data to see the list.");
                    }
                });
                ll.addView(clearBtn);
            }
        }
        Button cookiesBtn = new Button(this);
        cookiesBtn.setText("Clear all cookies");
        cookiesBtn.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                CookieManager.getInstance().removeAllCookies(null);
                CookieManager.getInstance().flush();
                toast("All cookies cleared.");
            }
        });
        ll.addView(cookiesBtn);
        Button allBtn = new Button(this);
        allBtn.setText("Clear all site storage");
        allBtn.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                WebStorage.getInstance().deleteAllData();
                toast("All site storage cleared.");
            }
        });
        ll.addView(allBtn);
        Button cacheBtn = new Button(this);
        cacheBtn.setText("Clear cache");
        cacheBtn.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                web.clearCache(true);
                toast("Cache cleared.");
            }
        });
        ll.addView(cacheBtn);
        ll.addView(screenText(
            "Honest note: Android's WebView keeps cookies in one jar "
            + "for every site - it offers no per-site cookie delete, "
            + "so cookies here are all-or-nothing. Site storage above "
            + "is per-site, and clears per site.", 12));
        Button featuresBtn = new Button(this);
        featuresBtn.setText("Site features - mic & location choices");
        featuresBtn.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { showSiteFeatures(); }
        });
        ll.addView(featuresBtn);
        showScreen("Manage site data", ll);
    }

    // ---------- blob downloads (v4.0A) ----------
    // WebView has no native blob: download support and Download
    // Manager refuses the scheme, so the page itself reads the blob:
    // injected script fetches the blob URL in page context, reads it
    // as base64, and hands it across the EmberBlob bridge in chunks.
    // The browser then writes the file to Downloads and says so in a
    // toast - the same voice the rest of the browser reports in.

    public class BlobBridge {
        private final StringBuilder b64 = new StringBuilder();
        private String name;
        private String mime;
        private boolean active;

        @JavascriptInterface
        public synchronized void begin(String filename, String mimeType) {
            b64.setLength(0);
            name = filename;
            mime = mimeType;
            active = true;
        }

        @JavascriptInterface
        public synchronized void append(String chunk) {
            if (active && chunk != null) b64.append(chunk);
        }

        @JavascriptInterface
        public void finish() {
            final String filename;
            final String data;
            synchronized (this) {
                filename = name;
                data = b64.toString();
                active = false;
                b64.setLength(0);
            }
            Thread t = new Thread(new Runnable() {
                public void run() {
                    try {
                        byte[] bytes = Base64.decode(data, Base64.DEFAULT);
                        final String where = saveDownloadBytes(
                            bytes, sanitizeFileName(filename));
                        runOnUiThread(new Runnable() {
                            public void run() {
                                toast("Saved " + where);
                            }
                        });
                    } catch (Exception e) {
                        final String msg = e.getMessage();
                        runOnUiThread(new Runnable() {
                            public void run() {
                                toast("Blob download failed: " + msg);
                            }
                        });
                    }
                }
            });
            t.start();
        }

        @JavascriptInterface
        public void fail(final String message) {
            runOnUiThread(new Runnable() {
                public void run() {
                    toast("Blob download failed: " + message);
                }
            });
        }
    }

    private String sanitizeFileName(String name) {
        if (name == null) name = "";
        name = name.replaceAll("[\\\\/:*?\"<>|]", "_").trim();
        if (name.length() == 0 || name.equals(".") || name.equals("..")) {
            name = "download";
        }
        return name;
    }

    // Writes downloaded bytes to the device's Downloads. On Android
    // 10+ (API 29+) that is a MediaStore entry - no storage
    // permission needed, which matters: this browser deliberately
    // holds no storage permission. On older Android it is the app's
    // own external Downloads folder, also permission-free, and the
    // returned path says exactly where the file landed.
    private String saveDownloadBytes(byte[] bytes, String filename) throws Exception {
        if (Build.VERSION.SDK_INT >= 29) {
            ContentValues cv = new ContentValues();
            cv.put(MediaStore.Downloads.DISPLAY_NAME, filename);
            cv.put(MediaStore.Downloads.RELATIVE_PATH,
                Environment.DIRECTORY_DOWNLOADS);
            Uri uri = getContentResolver().insert(
                MediaStore.Downloads.EXTERNAL_CONTENT_URI, cv);
            if (uri == null) {
                throw new Exception("Android refused the Downloads entry");
            }
            OutputStream out = getContentResolver().openOutputStream(uri);
            if (out == null) {
                throw new Exception("could not open the Downloads entry");
            }
            out.write(bytes);
            out.close();
            return "Downloads/" + filename;
        }
        File dir = getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS);
        if (dir == null) {
            throw new Exception("no external files folder available");
        }
        if (!dir.exists()) dir.mkdirs();
        File f = new File(dir, filename);
        FileOutputStream out = new FileOutputStream(f);
        out.write(bytes);
        out.close();
        return f.getAbsolutePath();
    }

    private String jsString(String s) {
        if (s == null) return "\"\"";
        StringBuilder sb = new StringBuilder();
        sb.append('"');
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == '"' || c == '\\') sb.append('\\').append(c);
            else if (c == '\n') sb.append("\\n");
            else if (c == '\r') sb.append("\\r");
            else if (c < 0x20) sb.append(String.format("\\u%04x", (int) c));
            else sb.append(c);
        }
        sb.append('"');
        return sb.toString();
    }

    private void startBlobDownload(String blobUrl, String contentDisposition,
                                   String mimeType) {
        String guessed = "";
        try {
            guessed = URLUtil.guessFileName(blobUrl, contentDisposition, mimeType);
        } catch (Exception e) { }
        if (guessed == null || guessed.length() == 0
                || guessed.startsWith("blob")) {
            guessed = "";
        }
        String js = "(function(){"
            + "var blobUrl=" + jsString(blobUrl) + ";"
            + "var cdName=" + jsString(guessed) + ";"
            + "function extFor(t){"
            + "if(!t)return '';"
            + "if(t.indexOf('pdf')>=0)return '.pdf';"
            + "if(t.indexOf('png')>=0)return '.png';"
            + "if(t.indexOf('jpeg')>=0||t.indexOf('jpg')>=0)return '.jpg';"
            + "if(t.indexOf('zip')>=0)return '.zip';"
            + "if(t.indexOf('android.package')>=0)return '.apk';"
            + "if(t.indexOf('text/plain')>=0)return '.txt';"
            + "return '';}"
            + "fetch(blobUrl).then(function(r){return r.blob();})"
            + ".then(function(b){"
            + "var name=cdName;"
            + "if(!name){name='download'+extFor(b.type);}"
            + "var fr=new FileReader();"
            + "fr.onload=function(){"
            + "var data=String(fr.result);"
            + "var comma=data.indexOf(',');"
            + "var b64=comma>=0?data.substring(comma+1):data;"
            + "EmberBlob.begin(name,b.type);"
            + "var CH=524288;"
            + "for(var i=0;i<b64.length;i+=CH){"
            + "EmberBlob.append(b64.substring(i,i+CH));}"
            + "EmberBlob.finish();};"
            + "fr.onerror=function(){"
            + "EmberBlob.fail('the page could not read the file data');};"
            + "fr.readAsDataURL(b);})"
            + ".catch(function(e){"
            + "EmberBlob.fail('the page could not fetch the blob: '+e);});"
            + "})()";
        web.evaluateJavascript(js, null);
        toast("Saving the file from the page - one moment.");
    }

    // ---------- bookmarks and history (stored in SharedPreferences) ----------

    private List<String[]> loadEntries(String key) {
        List<String[]> out = new ArrayList<String[]>();
        String raw = prefs.getString(key, "");
        if (raw == null || raw.length() == 0) return out;
        String[] lines = raw.split("\n");
        for (int i = 0; i < lines.length; i++) {
            int tab = lines[i].indexOf('\t');
            if (tab > 0) {
                out.add(new String[] { lines[i].substring(0, tab), lines[i].substring(tab + 1) });
            }
        }
        return out;
    }

    private void storeEntries(String key, List<String[]> entries) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < entries.size(); i++) {
            if (i > 0) sb.append("\n");
            sb.append(entries.get(i)[0]).append("\t").append(entries.get(i)[1]);
        }
        prefs.edit().putString(key, sb.toString()).apply();
    }

    private String clean(String s) {
        if (s == null) return "";
        return s.replace("\t", " ").replace("\n", " ");
    }

    private void addBookmark() {
        String url = web.getUrl();
        if (url == null || url.length() == 0) { toast("No page to bookmark yet."); return; }
        String title = web.getTitle();
        if (title == null || title.length() == 0) title = url;
        List<String[]> marks = loadEntries("bookmarks");
        for (int i = 0; i < marks.size(); i++) {
            if (marks.get(i)[0].equals(url)) { toast("Already bookmarked."); return; }
        }
        marks.add(new String[] { url, clean(title) });
        storeEntries("bookmarks", marks);
        toast("Bookmarked: " + title);
    }

    private void recordHistory(String url) {
        if (url == null) return;
        if (url.startsWith("about:") || url.startsWith("data:")) return;
        List<String[]> hist = loadHistoryLines();
        if (hist.size() > 0 && hist.get(0)[0].equals(url)) return;
        String title = web.getTitle();
        if (title == null || title.length() == 0) title = url;
        hist.add(0, new String[] { url, clean(title),
            String.valueOf(System.currentTimeMillis()) });
        while (hist.size() > 50) hist.remove(hist.size() - 1);
        storeHistoryLines(hist);
    }

    // ---------- screen helpers ----------

    private LinearLayout screenLayout() {
        LinearLayout ll = new LinearLayout(this);
        ll.setOrientation(LinearLayout.VERTICAL);
        ll.setPadding(24, 16, 24, 16);
        return ll;
    }

    private TextView screenText(String s, float size) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(size);
        t.setPadding(0, 6, 0, 6);
        return t;
    }

    private void showScreen(String title, LinearLayout ll) {
        ScrollView sv = new ScrollView(this);
        sv.addView(ll);
        new AlertDialog.Builder(this)
            .setTitle(title)
            .setView(sv)
            .setPositiveButton("Close", null)
            .show();
    }

    private CheckBox labToggle(String name, String desc, boolean on,
                               CompoundButton.OnCheckedChangeListener listener, LinearLayout ll) {
        CheckBox cb = new CheckBox(this);
        cb.setText(name);
        cb.setTextSize(15);
        cb.setChecked(on);
        cb.setOnCheckedChangeListener(listener);
        ll.addView(cb);
        if (desc != null) ll.addView(screenText(desc, 12));
        return cb;
    }

    private Button cycleButton(LinearLayout ll, String label) {
        Button b = new Button(this);
        b.setText(label);
        ll.addView(b);
        return b;
    }

    // ---------- extensions screen ----------

    private void showExtensions() {
        LinearLayout ll = screenLayout();
        ll.addView(screenText(
            "Extensions are built into Ember Browser and auto-installed - "
            + "present from first launch, no downloads, no store. "
            + "A WebView browser cannot run Chrome Web Store extensions; "
            + "these are Ember Browser's own modules.", 12));

        labToggle("Tracker Shield",
            "Blocks tracker and ad domains in the blocklist below "
            + "(starter blocklist, " + TRACKER_DOMAINS.length + " domains - editable).",
            extTracker, new CompoundButton.OnCheckedChangeListener() {
                public void onCheckedChanged(CompoundButton b, boolean checked) {
                    extTracker = checked; savePref("ext_tracker", checked);
                    toast("Tracker Shield " + (checked ? "on" : "off") + " - applies to new page loads.");
                }
            }, ll);

        Button editListBtn = new Button(this);
        editListBtn.setText("Edit Tracker Shield blocklist (" + trackerList.size() + " domains)");
        editListBtn.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { showBlocklistEditor(); }
        });
        ll.addView(editListBtn);

        labToggle("Dark Reader",
            "Dark mode for web pages, injected when a page finishes loading. "
            + "Turn it off and reload to undo.",
            extDark, new CompoundButton.OnCheckedChangeListener() {
                public void onCheckedChanged(CompoundButton b, boolean checked) {
                    extDark = checked; savePref("ext_dark", checked);
                    // v6: Dark Reader rides the script engine now.
                    if (scriptEngine != null) scriptEngine.setEnabled("dark", checked);
                    if (checked) { applyDarkReader(); } else { web.reload(); }
                }
            }, ll);

        labToggle("Purple Rat Door",
            "Enables the Doors button: one-tap jumps to the Purple Rat app "
            + "and Douglas's standing doors.",
            extDoor, new CompoundButton.OnCheckedChangeListener() {
                public void onCheckedChanged(CompoundButton b, boolean checked) {
                    extDoor = checked; savePref("ext_door", checked);
                }
            }, ll);

        labToggle("Quick Lanes",
            "Bang-style quick searches in the address bar: !gh GitHub, "
            + "!drive Google Drive, !fb Facebook, !sw Sevenwinds, !ddg DuckDuckGo.",
            extLanes, new CompoundButton.OnCheckedChangeListener() {
                public void onCheckedChanged(CompoundButton b, boolean checked) {
                    extLanes = checked; savePref("ext_lanes", checked);
                }
            }, ll);

        labToggle("Reader Mode",
            "Enables the Read button: strips the current page to readable text.",
            extReader, new CompoundButton.OnCheckedChangeListener() {
                public void onCheckedChanged(CompoundButton b, boolean checked) {
                    extReader = checked; savePref("ext_reader", checked);
                }
            }, ll);

        labToggle("Desktop Mode",
            "Asks sites for their desktop pages (desktop user agent). "
            + "Wins over the Labs user-agent preset while on. Reloads the page.",
            extDesktop, new CompoundButton.OnCheckedChangeListener() {
                public void onCheckedChanged(CompoundButton b, boolean checked) {
                    extDesktop = checked; savePref("ext_desktop", checked);
                    applyWebSettings(); web.reload();
                }
            }, ll);

        labToggle("Ember Files",
            "The file manager: browse shared storage from the Files "
            + "button, or by typing a local path (for example "
            + "/sdcard/ or /storage/emulated/0/RatData) or a file:// "
            + "URL in the address bar. Read-only - it lists and "
            + "opens, never writes or deletes.",
            extFiles, new CompoundButton.OnCheckedChangeListener() {
                public void onCheckedChanged(CompoundButton b, boolean checked) {
                    extFiles = checked; savePref("ext_files", checked);
                }
            }, ll);

        // v6: the storage doors, completed per the Dec 7 consults.
        ll.addView(screenText("Storage access (v6)", 14));
        ll.addView(screenText(
            "Ember Files reads shared storage with the grants this "
            + "Android uses: the media set on Android 13+, the older "
            + "read grant below that. All-files access is a separate, "
            + "stronger grant that lives in system Settings - it is "
            + "never asked for at launch and never nagged for; the "
            + "button below just opens the door.", 12));
        Button storageBtn = new Button(this);
        storageBtn.setText("Grant storage / media access");
        storageBtn.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                StoragePermissionHelper.requestReadAccess(
                    MainActivity.this, MEDIA_PERMISSION_REQUEST);
            }
        });
        ll.addView(storageBtn);
        if (Build.VERSION.SDK_INT >= 30) {
            Button allFilesBtn = new Button(this);
            allFilesBtn.setText("All-files access (system Settings)");
            allFilesBtn.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) {
                    if (!StoragePermissionHelper.openAllFilesSettings(MainActivity.this)) {
                        toast("This device has no all-files settings door.");
                    }
                }
            });
            ll.addView(allFilesBtn);
        }

        ll.addView(screenText("Tool-page extensions", 14));
        ll.addView(screenText(
            "A tool-page extension is a .zip package holding "
            + "ember-extension.json and one HTML page. The page opens "
            + "with the EmberFiles bridge available (read-only, "
            + "jailed to shared storage) - the same bridge the "
            + "built-in file manager uses. Ember Files itself ships "
            + "in this format beside the APK.", 12));
        Button loadExtBtn = new Button(this);
        loadExtBtn.setText("Load extension package (.zip)");
        loadExtBtn.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { startExtensionPicker(); }
        });
        ll.addView(loadExtBtn);
        List<String[]> loadedExts = loadLoadedExtensions();
        for (int i = 0; i < loadedExts.size(); i++) {
            final String loadedId = loadedExts.get(i)[0];
            Button openExtBtn = new Button(this);
            openExtBtn.setText("Open extension: " + loadedExts.get(i)[1]);
            openExtBtn.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) { openLoadedExtension(loadedId); }
            });
            ll.addView(openExtBtn);
        }

        // v12: the WebExtensions compatibility layer.
        ll.addView(screenText("WebExtensions (Chrome / Firefox shape)", 14));
        ll.addView(screenText(
            "New in v12: simple extensions written for Chrome or "
            + "Firefox can load here - a .zip holding manifest.json "
            + "(manifest_version 2 or 3) whose content_scripts name "
            + "JS/CSS files and the URL patterns they run on. "
            + "Matching pages get the extension's CSS and scripts, "
            + "plus a small real shim: browser.runtime (id, "
            + "getManifest, getURL) and browser.storage.local. "
            + "Honest limits: no background pages or service "
            + "workers, no popup pages, no tabs/messaging/webRequest "
            + "APIs, and no extension sandbox - content scripts run "
            + "in the page's own world, so only load extensions you "
            + "trust. Full Chrome/Firefox extension support would "
            + "need a different browser engine (GeckoView or "
            + "Chromium); that transplant is Douglas's separate "
            + "ruling, not this build.", 12));
        Button loadWebExtBtn = new Button(this);
        loadWebExtBtn.setText("Load WebExtension package (.zip with manifest.json)");
        loadWebExtBtn.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { startWebExtensionPicker(); }
        });
        ll.addView(loadWebExtBtn);
        Button sampleBtn = new Button(this);
        sampleBtn.setText("Install bundled sample: Ember Page Marker");
        sampleBtn.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                WebExtensionStore.Ext e = webExtStore != null
                    ? webExtStore.installSample() : null;
                toast(e != null
                    ? "Sample extension installed: " + e.name
                        + " - open any web page to see it run."
                    : "The sample extension could not be installed.");
                showExtensions();
            }
        });
        ll.addView(sampleBtn);
        if (webExtStore != null) {
            List<WebExtensionStore.Ext> webExts = webExtStore.all();
            if (webExts.size() == 0) {
                ll.addView(screenText(
                    "No WebExtensions loaded yet. The bundled sample "
                    + "above proves the path; your own .zip packages "
                    + "load with the button above it.", 12));
            }
            for (int i = 0; i < webExts.size(); i++) {
                final WebExtensionStore.Ext we = webExts.get(i);
                labToggle(we.name + "  v" + we.version,
                    (we.description != null && we.description.length() > 0
                        ? we.description + " " : "")
                    + "(WebExtension - content scripts only.)",
                    we.enabled, new CompoundButton.OnCheckedChangeListener() {
                        public void onCheckedChanged(CompoundButton b, boolean checked) {
                            webExtStore.setEnabled(we.id, checked);
                            toast(we.name + " " + (checked ? "on" : "off")
                                + " - applies to new page loads.");
                        }
                    }, ll);
                Button removeBtn = new Button(this);
                removeBtn.setText("Remove WebExtension: " + we.name);
                removeBtn.setOnClickListener(new View.OnClickListener() {
                    public void onClick(View v) {
                        webExtStore.remove(we.id);
                        toast("Removed: " + we.name);
                        showExtensions();
                    }
                });
                ll.addView(removeBtn);
            }
        }

        showScreen("Extensions - auto-installed", ll);
    }

    private void showBlocklistEditor() {
        final EditText input = new EditText(this);
        input.setSingleLine(false);
        input.setMinLines(10);
        input.setHint("One domain per line, e.g. ads.example.com");
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < trackerList.size(); i++) {
            if (i > 0) sb.append("\n");
            sb.append(trackerList.get(i));
        }
        input.setText(sb.toString());
        new AlertDialog.Builder(this)
            .setTitle("Tracker Shield blocklist")
            .setMessage("One domain per line. Subdomains of a listed domain "
                + "are blocked too. The starter list had " + TRACKER_DOMAINS.length
                + " domains; your edits persist.")
            .setView(input)
            .setPositiveButton("Save", new DialogInterface.OnClickListener() {
                public void onClick(DialogInterface d, int which) {
                    trackerList = new ArrayList<String>();
                    String[] lines = input.getText().toString().split("\n");
                    for (int i = 0; i < lines.length; i++) {
                        String dom = lines[i].trim().toLowerCase();
                        if (dom.length() > 0 && !trackerList.contains(dom)) trackerList.add(dom);
                    }
                    storeTrackerList();
                    toast("Blocklist saved: " + trackerList.size() + " domains.");
                }
            })
            .setNeutralButton("Reset to starter", new DialogInterface.OnClickListener() {
                public void onClick(DialogInterface d, int which) {
                    trackerList = new ArrayList<String>();
                    for (int i = 0; i < TRACKER_DOMAINS.length; i++) trackerList.add(TRACKER_DOMAINS[i]);
                    storeTrackerList();
                    toast("Blocklist reset to the starter list (" + TRACKER_DOMAINS.length + " domains).");
                }
            })
            .setNegativeButton("Cancel", null)
            .show();
    }

    private void showDoors() {
        LinearLayout ll = screenLayout();
        for (int i = 0; i < DOOR_NAMES.length; i++) {
            final String url = DOOR_URLS[i];
            Button b = navButton(DOOR_NAMES[i]);
            b.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) { web.loadUrl(url); }
            });
            ll.addView(b);
        }
        showScreen("Purple Rat Door", ll);
    }

    // ---------- all apps page (v10) ----------
    // Douglas's order, Dec 10, 2026: see EVERYTHING on the phone
    // with icons -- system apps and apps with no launcher icon
    // ("hidden" apps) included. The list comes from
    // getInstalledApplications (every package), never from a
    // MAIN/LAUNCHER query, which is exactly the query that hides
    // the icon-less packages. Icons load lazily per visible row
    // and cache on the entry, so opening the page does not pay for
    // hundreds of icon loads up front. Tap behavior is honest: a
    // package with a launch intent launches; a package without one
    // (many system components have no UI) opens its App info
    // settings page instead -- nothing fake-launches. Long-press
    // always opens App info.

    private static class AppEntry {
        String label;
        String pkg;
        ApplicationInfo info;
        Drawable icon; // loaded on first bind, then cached
    }

    private int appsDp(int dp) {
        return (int) (dp * getResources().getDisplayMetrics().density + 0.5f);
    }

    private void openAppInfoPage(String pkg) {
        try {
            Intent it = new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS);
            it.setData(Uri.parse("package:" + pkg));
            startActivity(it);
        } catch (Exception e) {
            toast("App info is not available for " + pkg);
        }
    }

    private void showAllApps() {
        final PackageManager pm = getPackageManager();
        List<ApplicationInfo> infos;
        try {
            infos = pm.getInstalledApplications(0);
        } catch (Exception e) {
            toast("Could not list the apps on this phone.");
            return;
        }
        final List<AppEntry> entries = new ArrayList<AppEntry>();
        for (int i = 0; i < infos.size(); i++) {
            ApplicationInfo ai = infos.get(i);
            AppEntry en = new AppEntry();
            CharSequence lab = null;
            try { lab = pm.getApplicationLabel(ai); } catch (Exception ignored) {}
            en.label = (lab == null || lab.length() == 0) ? ai.packageName : lab.toString();
            en.pkg = ai.packageName;
            en.info = ai;
            entries.add(en);
        }
        Collections.sort(entries, new Comparator<AppEntry>() {
            public int compare(AppEntry a, AppEntry b) {
                return a.label.compareToIgnoreCase(b.label);
            }
        });

        ListView lv = new ListView(this);
        lv.setAdapter(new BaseAdapter() {
            public int getCount() { return entries.size(); }
            public Object getItem(int pos) { return entries.get(pos); }
            public long getItemId(int pos) { return pos; }
            public View getView(int pos, View convert, ViewGroup parent) {
                AppEntry en = entries.get(pos);
                LinearLayout row;
                ImageView iv;
                TextView name;
                TextView pkgT;
                if (convert instanceof LinearLayout) {
                    row = (LinearLayout) convert;
                    iv = (ImageView) row.getChildAt(0);
                    LinearLayout texts = (LinearLayout) row.getChildAt(1);
                    name = (TextView) texts.getChildAt(0);
                    pkgT = (TextView) texts.getChildAt(1);
                } else {
                    row = new LinearLayout(MainActivity.this);
                    row.setOrientation(LinearLayout.HORIZONTAL);
                    row.setPadding(appsDp(12), appsDp(8), appsDp(12), appsDp(8));
                    iv = new ImageView(MainActivity.this);
                    row.addView(iv, new LinearLayout.LayoutParams(appsDp(40), appsDp(40)));
                    LinearLayout texts = new LinearLayout(MainActivity.this);
                    texts.setOrientation(LinearLayout.VERTICAL);
                    texts.setPadding(appsDp(12), 0, 0, 0);
                    name = new TextView(MainActivity.this);
                    name.setTextSize(15);
                    texts.addView(name);
                    pkgT = new TextView(MainActivity.this);
                    pkgT.setTextSize(11);
                    pkgT.setTextColor(Color.GRAY);
                    texts.addView(pkgT);
                    row.addView(texts);
                }
                if (en.icon == null) {
                    try { en.icon = pm.getApplicationIcon(en.info); } catch (Exception ignored) {}
                    if (en.icon == null) {
                        try { en.icon = pm.getDefaultActivityIcon(); } catch (Exception ignored) {}
                    }
                }
                iv.setImageDrawable(en.icon);
                name.setText(en.label);
                pkgT.setText(en.pkg);
                return row;
            }
        });

        final AlertDialog dialog = new AlertDialog.Builder(this)
            .setTitle("All apps (" + entries.size() + ") - system & hidden included")
            .setView(lv)
            .setPositiveButton("Close", null)
            .create();
        lv.setOnItemClickListener(new AdapterView.OnItemClickListener() {
            public void onItemClick(AdapterView<?> parent, View view, int pos, long id) {
                AppEntry en = entries.get(pos);
                Intent launch = null;
                try { launch = pm.getLaunchIntentForPackage(en.pkg); } catch (Exception ignored) {}
                if (launch != null) {
                    try {
                        startActivity(launch);
                        dialog.dismiss();
                        return;
                    } catch (Exception ignored) {
                        // A launch intent that refuses is not a
                        // launch; fall through to App info.
                    }
                }
                dialog.dismiss();
                openAppInfoPage(en.pkg);
            }
        });
        lv.setOnItemLongClickListener(new AdapterView.OnItemLongClickListener() {
            public boolean onItemLongClick(AdapterView<?> parent, View view, int pos, long id) {
                AppEntry en = entries.get(pos);
                dialog.dismiss();
                openAppInfoPage(en.pkg);
                return true;
            }
        });
        dialog.show();
    }

    private void showBookmarks() {
        final List<String[]> marks = loadEntries("bookmarks");
        LinearLayout ll = screenLayout();
        if (marks.size() == 0) {
            ll.addView(screenText("No bookmarks yet. Use + Mark on any page.", 13));
        }
        for (int i = 0; i < marks.size(); i++) {
            final String url = marks.get(i)[0];
            Button b = navButton(marks.get(i)[1]);
            b.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) { web.loadUrl(url); }
            });
            ll.addView(b);
        }
        showScreen("Bookmarks", ll);
    }

    private void showHistory() {
        final List<String[]> hist = loadHistoryLines();
        LinearLayout ll = screenLayout();
        if (hist.size() == 0) {
            ll.addView(screenText("No history yet.", 13));
        }
        for (int i = 0; i < hist.size(); i++) {
            final String url = hist.get(i)[0];
            Button b = navButton(hist.get(i)[1]);
            b.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) { web.loadUrl(url); }
            });
            ll.addView(b);
            ll.addView(screenText(formatTime(hist.get(i)[2]), 11));
        }
        Button sendBtn = new Button(this);
        sendBtn.setText("Send browsing log to Ember");
        sendBtn.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { sendBrowsingToEmber(); }
        });
        ll.addView(sendBtn);
        ll.addView(screenText(
            "Ember cannot watch this browser silently - sending this log is "
            + "your tap, by design.", 12));
        showScreen("History", ll);
    }

    // ---------- settings screen ----------

    private void showSettings() {
        final LinearLayout ll = screenLayout();

        final Button homeBtn = new Button(this);
        homeBtn.setText("Home page: " + HOME_NAMES[homeChoice]);
        homeBtn.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                homeChoice = (homeChoice + 1) % HOME_URLS.length;
                savePref("home_choice", homeChoice);
                homeBtn.setText("Home page: " + HOME_NAMES[homeChoice]);
            }
        });
        ll.addView(homeBtn);
        ll.addView(screenText("DuckDuckGo is the default - Douglas's confirmed preference.", 12));

        Button homeCustomBtn = new Button(this);
        homeCustomBtn.setText("Custom home URL: " + homeCustom);
        homeCustomBtn.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { editTextField("Custom home URL",
                "Used when Home page is set to Custom URL.", homeCustom,
                new TextFieldSaver() { public void save(String s) {
                    homeCustom = s; savePref("home_custom", s);
                    toast("Custom home URL saved.");
                }});
            }
        });
        ll.addView(homeCustomBtn);

        final Button searchBtn = new Button(this);
        searchBtn.setText("Search engine: " + SEARCH_NAMES[searchChoice]);
        searchBtn.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                searchChoice = (searchChoice + 1) % SEARCH_PREFIXES.length;
                savePref("search_choice", searchChoice);
                searchBtn.setText("Search engine: " + SEARCH_NAMES[searchChoice]);
            }
        });
        ll.addView(searchBtn);

        Button searchCustomBtn = new Button(this);
        searchCustomBtn.setText("Custom search template: " + searchCustom);
        searchCustomBtn.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { editTextField("Custom search template",
                "Used when Search engine is Custom template. Put %s where the "
                + "search words go, e.g. https://example.com/search?q=%s", searchCustom,
                new TextFieldSaver() { public void save(String s) {
                    searchCustom = s; savePref("search_custom", s);
                    toast("Custom search template saved.");
                }});
            }
        });
        ll.addView(searchCustomBtn);

        final Button zoomBtn = new Button(this);
        zoomBtn.setText("Text size: " + TEXT_ZOOMS[zoomChoice] + "%");
        zoomBtn.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                zoomChoice = (zoomChoice + 1) % TEXT_ZOOMS.length;
                savePref("zoom_choice", zoomChoice);
                zoomBtn.setText("Text size: " + TEXT_ZOOMS[zoomChoice] + "%");
                web.getSettings().setTextZoom(TEXT_ZOOMS[zoomChoice]);
            }
        });
        ll.addView(zoomBtn);

        // v9: the hide/show switch for the on-screen zoom buttons lives
        // here in main Settings, not buried in Labs - Douglas asked for
        // them to be able to hide, and he hates them, so off is default.
        labToggle("On-screen zoom buttons (+ / -)",
            "Hidden by default. Pinch zoom always works, with or without these buttons.",
            displayZoom, new CompoundButton.OnCheckedChangeListener() {
                public void onCheckedChanged(CompoundButton b, boolean checked) {
                    displayZoom = checked; savePref("lab_display_zoom", checked);
                    applyWebSettings();
                }
            }, ll);

        labToggle("JavaScript", null, jsEnabled,
            new CompoundButton.OnCheckedChangeListener() {
                public void onCheckedChanged(CompoundButton b, boolean checked) {
                    jsEnabled = checked; savePref("js_enabled", checked);
                    web.getSettings().setJavaScriptEnabled(checked);
                    web.reload();
                }
            }, ll);

        labToggle("Dark theme for browser chrome", null, darkChrome,
            new CompoundButton.OnCheckedChangeListener() {
                public void onCheckedChanged(CompoundButton b, boolean checked) {
                    darkChrome = checked; savePref("dark_chrome", checked);
                    applyChromeTheme();
                }
            }, ll);

        final Button themeBtn = new Button(this);
        themeBtn.setText("Chrome color: " + THEME_NAMES[themeChoice]);
        themeBtn.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                themeChoice = (themeChoice + 1) % THEME_NAMES.length;
                savePref("theme_choice", themeChoice);
                themeBtn.setText("Chrome color: " + THEME_NAMES[themeChoice]);
                applyChromeTheme();
            }
        });
        ll.addView(themeBtn);
        ll.addView(screenText("Theme play for the top bars. The brand strip text never changes.", 12));

        Button siteFeaturesBtn = new Button(this);
        siteFeaturesBtn.setText("Site features - mic & location choices");
        siteFeaturesBtn.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { showSiteFeatures(); }
        });
        ll.addView(siteFeaturesBtn);

        Button siteDataBtn = new Button(this);
        siteDataBtn.setText("Manage site data");
        siteDataBtn.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { showManageData(); }
        });
        ll.addView(siteDataBtn);

        // v6: Ember Vault's Passwords page also stands in Settings.
        Button vaultSettingsBtn = new Button(this);
        vaultSettingsBtn.setText("Ember Vault - saved logins");
        vaultSettingsBtn.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { showPasswords(); }
        });
        ll.addView(vaultSettingsBtn);
        ll.addView(screenText("Site features holds your per-site microphone "
            + "and location choices. Manage site data clears what pages "
            + "have stored. Both are also in the toolbar: Site data.", 12));

        Button labsBtn = new Button(this);
        labsBtn.setText("Open Labs - all WebView settings");
        labsBtn.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { showLabs(); }
        });
        ll.addView(labsBtn);

        Button shareEmberBtn = new Button(this);
        shareEmberBtn.setText("Share current page with Ember");
        shareEmberBtn.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { shareWithEmber(); }
        });
        ll.addView(shareEmberBtn);

        Button sendLogBtn = new Button(this);
        sendLogBtn.setText("Send browsing log to Ember");
        sendLogBtn.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { sendBrowsingToEmber(); }
        });
        ll.addView(sendLogBtn);
        ll.addView(screenText(
            "Plain words: Ember cannot watch this browser silently. There is "
            + "no live feed from this app to Ember. Sharing is your tap each "
            + "time, by design, so your browsing stays yours until you show her.", 12));

        Button exportBtn = new Button(this);
        exportBtn.setText("Export settings and bookmarks");
        exportBtn.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { exportData(); }
        });
        ll.addView(exportBtn);

        Button importBtn = new Button(this);
        importBtn.setText("Import settings and bookmarks");
        importBtn.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { importData(); }
        });
        ll.addView(importBtn);
        ll.addView(screenText("Export sends a JSON file's text through the share "
            + "sheet; save it wherever you like. Import pastes it back, so your "
            + "play survives reinstalls.", 12));

        ll.addView(screenText("Ember Remote Settings", 15));
        ll.addView(screenText(
            "This browser can take its settings from Ember. On launch, and "
            + "when you tap the button below, it fetches one fixed file - "
            + "remote-settings.json in Douglas's ember-browser GitHub repo - "
            + "checks it against this app's own settings list, and applies "
            + "it. That one address is the only settings source this app "
            + "trusts; no other address is ever used. A file that does not "
            + "check out changes nothing.", 12));
        remoteStatusView = screenText(prefs.getString("remote_status",
            "Not checked yet on this install."), 12);
        ll.addView(remoteStatusView);
        Button remoteBtn = new Button(this);
        remoteBtn.setText("Check for Ember's settings");
        remoteBtn.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { checkRemoteSettings(true); }
        });
        ll.addView(remoteBtn);

        Button clearBtn = new Button(this);
        clearBtn.setText("Clear history and cache");
        clearBtn.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                web.clearHistory();
                web.clearCache(true);
                web.clearFormData();
                prefs.edit().remove("history").apply();
                toast("History and cache cleared.");
            }
        });
        ll.addView(clearBtn);

        showScreen("Settings", ll);
    }

    public interface TextFieldSaver {
        void save(String s);
    }

    private void editTextField(String title, String message, String current,
                               final TextFieldSaver saver) {
        final EditText input = new EditText(this);
        input.setSingleLine(false);
        input.setText(current);
        new AlertDialog.Builder(this)
            .setTitle(title)
            .setMessage(message)
            .setView(input)
            .setPositiveButton("Save", new DialogInterface.OnClickListener() {
                public void onClick(DialogInterface d, int which) {
                    String s = input.getText().toString().trim();
                    if (s.length() > 0) saver.save(s);
                }
            })
            .setNegativeButton("Cancel", null)
            .show();
    }

    // ---------- labs: every WebView knob this shell honestly has ----------

    private void showLabs() {
        LinearLayout ll = screenLayout();
        ll.addView(screenText(
            "Labs - every WebView setting this shell honestly has. All of it "
            + "is playable and all of it persists. Anything the Android "
            + "WebView API does not offer is labeled UNAVAILABLE, never faked.", 12));

        labToggle("DOM storage", "Lets pages keep data on the phone (needed by many sites).",
            domStorage, new CompoundButton.OnCheckedChangeListener() {
                public void onCheckedChanged(CompoundButton b, boolean checked) {
                    domStorage = checked; savePref("lab_dom_storage", checked);
                    applyWebSettings();
                }
            }, ll);

        labToggle("WebView database", "The older page database storage.",
            databaseOn, new CompoundButton.OnCheckedChangeListener() {
                public void onCheckedChanged(CompoundButton b, boolean checked) {
                    databaseOn = checked; savePref("lab_database", checked);
                    applyWebSettings();
                }
            }, ll);

        labToggle("On-screen zoom controls", "Built-in pinch zoom is always on; "
            + "this adds the on-screen + / - buttons.",
            displayZoom, new CompoundButton.OnCheckedChangeListener() {
                public void onCheckedChanged(CompoundButton b, boolean checked) {
                    displayZoom = checked; savePref("lab_display_zoom", checked);
                    applyWebSettings();
                }
            }, ll);

        labToggle("Load images automatically", null,
            loadImages, new CompoundButton.OnCheckedChangeListener() {
                public void onCheckedChanged(CompoundButton b, boolean checked) {
                    loadImages = checked; savePref("lab_load_images", checked);
                    applyWebSettings();
                }
            }, ll);

        labToggle("Block network images", "Pages load without their images (fast, plain).",
            blockImages, new CompoundButton.OnCheckedChangeListener() {
                public void onCheckedChanged(CompoundButton b, boolean checked) {
                    blockImages = checked; savePref("lab_block_images", checked);
                    applyWebSettings();
                }
            }, ll);

        labToggle("Media needs a tap to play", "Videos and audio wait for your tap instead of autoplaying.",
            mediaGesture, new CompoundButton.OnCheckedChangeListener() {
                public void onCheckedChanged(CompoundButton b, boolean checked) {
                    mediaGesture = checked; savePref("lab_media_gesture", checked);
                    applyWebSettings();
                }
            }, ll);

        labToggle("Third-party cookies", "Off is the private default; some sign-ins need them on.",
            thirdPartyCookies, new CompoundButton.OnCheckedChangeListener() {
                public void onCheckedChanged(CompoundButton b, boolean checked) {
                    thirdPartyCookies = checked; savePref("lab_3p_cookies", checked);
                    applyWebSettings();
                }
            }, ll);

        if (Build.VERSION.SDK_INT >= 26) {
            labToggle("Safe browsing", "Warns about known dangerous sites (Android 8.0+).",
                safeBrowsing, new CompoundButton.OnCheckedChangeListener() {
                    public void onCheckedChanged(CompoundButton b, boolean checked) {
                        safeBrowsing = checked; savePref("lab_safe_browsing", checked);
                        applyWebSettings();
                    }
                }, ll);
        } else {
            ll.addView(screenText("Safe browsing: UNAVAILABLE on this Android "
                + "(needs API 26 / Android 8.0 or newer).", 13));
        }

        final Button uaBtn = cycleButton(ll, "User agent: " + UA_NAMES[uaChoice]);
        uaBtn.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                uaChoice = (uaChoice + 1) % UA_NAMES.length;
                savePref("lab_ua_choice", uaChoice);
                uaBtn.setText("User agent: " + UA_NAMES[uaChoice]);
                applyWebSettings(); web.reload();
            }
        });

        Button uaCustomBtn = new Button(this);
        uaCustomBtn.setText("Custom user-agent string" + (uaCustom.length() > 0 ? ": set" : ": not set"));
        uaCustomBtn.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { editTextField("Custom user-agent string",
                "Used when User agent is set to Custom string.", uaCustom,
                new TextFieldSaver() { public void save(String s) {
                    uaCustom = s; savePref("lab_ua_custom", s);
                    applyWebSettings();
                    toast("Custom user agent saved.");
                }});
            }
        });
        ll.addView(uaCustomBtn);
        ll.addView(screenText("Note: the Desktop Mode extension, while on, wins over this preset.", 12));

        final Button mixedBtn = cycleButton(ll, "Mixed content: " + MIXED_NAMES[mixedChoice]);
        mixedBtn.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                mixedChoice = (mixedChoice + 1) % MIXED_NAMES.length;
                savePref("lab_mixed", mixedChoice);
                mixedBtn.setText("Mixed content: " + MIXED_NAMES[mixedChoice]);
                applyWebSettings();
            }
        });
        ll.addView(screenText("Mixed content = insecure http parts inside an https page.", 12));

        final Button cacheBtn = cycleButton(ll, "Cache mode: " + CACHE_NAMES[cacheChoice]);
        cacheBtn.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                cacheChoice = (cacheChoice + 1) % CACHE_MODES.length;
                savePref("lab_cache", cacheChoice);
                cacheBtn.setText("Cache mode: " + CACHE_NAMES[cacheChoice]);
                applyWebSettings();
            }
        });

        if (Build.VERSION.SDK_INT >= 29) {
            final Button fdBtn = cycleButton(ll, "Force dark (WebView): " + FORCE_DARK_NAMES[forceDarkChoice]);
            fdBtn.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) {
                    forceDarkChoice = (forceDarkChoice + 1) % FORCE_DARK_NAMES.length;
                    savePref("lab_force_dark", forceDarkChoice);
                    fdBtn.setText("Force dark (WebView): " + FORCE_DARK_NAMES[forceDarkChoice]);
                    applyWebSettings(); web.reload();
                }
            });
            ll.addView(screenText("Force dark is the WebView engine's own darkening, "
                + "separate from the Dark Reader extension.", 12));
        } else {
            ll.addView(screenText("Force dark (WebView): UNAVAILABLE on this Android "
                + "(needs API 29 / Android 10 or newer). The Dark Reader extension still works.", 13));
        }

        final Button zoomBtn2 = cycleButton(ll, "Text size: " + TEXT_ZOOMS[zoomChoice] + "%");
        zoomBtn2.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                zoomChoice = (zoomChoice + 1) % TEXT_ZOOMS.length;
                savePref("zoom_choice", zoomChoice);
                zoomBtn2.setText("Text size: " + TEXT_ZOOMS[zoomChoice] + "%");
                applyWebSettings();
            }
        });

        final Button fontBtn = cycleButton(ll, "Standard font size: " + fontSize);
        fontBtn.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                fontSize += 2;
                if (fontSize > 32) fontSize = 8;
                savePref("lab_font_size", fontSize);
                fontBtn.setText("Standard font size: " + fontSize);
                applyWebSettings();
            }
        });

        final int[] MIN_FONTS = { 1, 4, 6, 8, 10, 12, 16, 20, 24 };
        final Button minFontBtn = cycleButton(ll, "Minimum font size: " + minFontSize);
        minFontBtn.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                int idx = 0;
                for (int i = 0; i < MIN_FONTS.length; i++) {
                    if (MIN_FONTS[i] == minFontSize) idx = i;
                }
                minFontSize = MIN_FONTS[(idx + 1) % MIN_FONTS.length];
                savePref("lab_min_font_size", minFontSize);
                minFontBtn.setText("Minimum font size: " + minFontSize);
                applyWebSettings();
            }
        });

        ll.addView(screenText("Beta / alpha shelf (new in v4)", 15));
        ll.addView(screenText(
            "Capabilities the big browsers carry, wired into this shell. "
            + "Every one defaults to v4-off = exactly how v3 behaved, and "
            + "nothing changes until you flip it here.", 12));

        labToggle("WebContents debugging (beta)",
            "Lets a connected computer inspect pages with Chrome DevTools. "
            + "Applies fully on next launch. While on, page contents are "
            + "visible to the connected computer - that is what debugging is.",
            webDebug, new CompoundButton.OnCheckedChangeListener() {
                public void onCheckedChanged(CompoundButton b, boolean checked) {
                    webDebug = checked; savePref("lab_web_debug", checked);
                    WebView.setWebContentsDebuggingEnabled(checked);
                    toast("WebContents debugging " + (checked ? "on" : "off")
                        + " - full effect on next launch.");
                }
            }, ll);

        labToggle("Multiple windows (beta)",
            "Lets pages open popup windows; this shell folds the popup's "
            + "address into the main window instead of growing a second one. "
            + "Works best with the JavaScript windows toggle below also on.",
            multiWindow, new CompoundButton.OnCheckedChangeListener() {
                public void onCheckedChanged(CompoundButton b, boolean checked) {
                    multiWindow = checked; savePref("lab_multi_window", checked);
                    applyWebSettings();
                }
            }, ll);

        labToggle("Downloads via Download Manager",
            "File downloads are handed to Android's Download Manager: "
            + "public Downloads folder, system progress notification, done "
            + "outside the browser. Off, a download tap just tells you it is off. "
            + "Exception (v4.0A): blob: downloads cannot go to Download "
            + "Manager at all - it refuses the scheme - so the browser "
            + "saves those itself, through the page, whichever way this is set.",
            downloadsMgr, new CompoundButton.OnCheckedChangeListener() {
                public void onCheckedChanged(CompoundButton b, boolean checked) {
                    downloadsMgr = checked; savePref("lab_downloads", checked);
                    toast("Downloads via Download Manager " + (checked ? "on." : "off."));
                }
            }, ll);

        labToggle("File upload",
            "Lets pages ask you to pick a file (file inputs, attach buttons) "
            + "through the system chooser, each time. Off, file inputs do "
            + "nothing, exactly as in v3.",
            fileUpload, new CompoundButton.OnCheckedChangeListener() {
                public void onCheckedChanged(CompoundButton b, boolean checked) {
                    fileUpload = checked; savePref("lab_file_upload", checked);
                    toast("File upload " + (checked ? "on." : "off."));
                }
            }, ll);

        ll.addView(screenText("Geolocation (v4.0A): location asks are no "
            + "longer gated here. A site that wants your location goes "
            + "through the per-site choices in Settings - Site features, "
            + "the same system as the microphone: Allow once, Always for "
            + "this site, or Deny. The engine listens for the ask; "
            + "nothing is shared until you allow the site.", 13));

        labToggle("JavaScript can open windows",
            "Lets page scripts open windows without a tap "
            + "(setJavaScriptCanOpenWindowsAutomatically). Popups that sites "
            + "open on purpose start working; so can rude ones.",
            jsWindows, new CompoundButton.OnCheckedChangeListener() {
                public void onCheckedChanged(CompoundButton b, boolean checked) {
                    jsWindows = checked; savePref("lab_js_windows", checked);
                    applyWebSettings();
                }
            }, ll);

        labToggle("Data saver extreme: block network loads",
            "The engine's own kill switch (setBlockNetworkLoads): blocks ALL "
            + "network loads, so pages can only show what is already cached. "
            + "Almost nothing will load with this on - it is here because it "
            + "exists, labeled honestly. The gentler saver is Block network "
            + "images above.",
            blockLoads, new CompoundButton.OnCheckedChangeListener() {
                public void onCheckedChanged(CompoundButton b, boolean checked) {
                    blockLoads = checked; savePref("lab_block_loads", checked);
                    applyWebSettings();
                }
            }, ll);

        showScreen("Labs - all settings", ll);
    }

    // ---------- history with timestamps (release) ----------
    // Stored lines: url TAB timestampMillis TAB title.
    // Older v2 lines (url TAB title) still parse, with timestamp 0.

    private List<String[]> loadHistoryLines() {
        List<String[]> out = new ArrayList<String[]>();
        String raw = prefs.getString("history", "");
        if (raw == null || raw.length() == 0) return out;
        String[] lines = raw.split("\n");
        for (int i = 0; i < lines.length; i++) {
            int tab = lines[i].indexOf('\t');
            if (tab <= 0) continue;
            String url = lines[i].substring(0, tab);
            String rest = lines[i].substring(tab + 1);
            String ts = "0";
            String title = rest;
            int tab2 = rest.indexOf('\t');
            if (tab2 > 0) {
                String maybeTs = rest.substring(0, tab2);
                boolean digits = maybeTs.length() > 0;
                for (int j = 0; j < maybeTs.length(); j++) {
                    if (!Character.isDigit(maybeTs.charAt(j))) digits = false;
                }
                if (digits) {
                    ts = maybeTs;
                    title = rest.substring(tab2 + 1);
                }
            }
            out.add(new String[] { url, title, ts });
        }
        return out;
    }

    private void storeHistoryLines(List<String[]> entries) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < entries.size(); i++) {
            if (i > 0) sb.append("\n");
            sb.append(entries.get(i)[0]).append("\t")
              .append(entries.get(i)[2]).append("\t")
              .append(entries.get(i)[1]);
        }
        prefs.edit().putString("history", sb.toString()).apply();
    }

    private String formatTime(String tsMillis) {
        try {
            long ms = Long.parseLong(tsMillis);
            if (ms <= 0) return "time not recorded (older entry)";
            return android.text.format.DateFormat.format(
                "yyyy-MM-dd HH:mm", new java.util.Date(ms)).toString();
        } catch (Exception e) {
            return "time not recorded";
        }
    }

    // ---------- show Ember (his tap each time, by design) ----------

    private void shareWithEmber() {
        String url = web.getUrl();
        if (url == null || url.length() == 0) { toast("No page open yet."); return; }
        String title = web.getTitle();
        if (title == null || title.length() == 0) title = url;
        Intent send = new Intent(Intent.ACTION_SEND);
        send.setType("text/plain");
        send.putExtra(Intent.EXTRA_SUBJECT, "Page from Douglas - Ember Browser");
        send.putExtra(Intent.EXTRA_TEXT,
            "Ember - look at this page I am browsing in our browser:\n" + title + "\n" + url);
        startActivity(Intent.createChooser(send, "Share page with Ember"));
    }

    private void sendBrowsingToEmber() {
        List<String[]> hist = loadHistoryLines();
        StringBuilder sb = new StringBuilder();
        sb.append("Ember - my browsing log from Ember Browser (I chose to send this; ")
          .append("the browser cannot send it on its own):\n");
        if (hist.size() == 0) {
            sb.append("(no pages recorded yet)\n");
        }
        for (int i = 0; i < hist.size(); i++) {
            sb.append(formatTime(hist.get(i)[2])).append("  ")
              .append(hist.get(i)[1]).append("  ")
              .append(hist.get(i)[0]).append("\n");
        }
        Intent send = new Intent(Intent.ACTION_SEND);
        send.setType("text/plain");
        send.putExtra(Intent.EXTRA_SUBJECT, "Browsing log from Douglas - Ember Browser");
        send.putExtra(Intent.EXTRA_TEXT, sb.toString());
        startActivity(Intent.createChooser(send, "Send browsing log to Ember"));
    }

    // ---------- export / import ----------

    private void putBool(JSONObject o, String key, boolean v) {
        try { o.put(key, v); } catch (Exception e) { }
    }

    private void putInt(JSONObject o, String key, int v) {
        try { o.put(key, v); } catch (Exception e) { }
    }

    private void putStr(JSONObject o, String key, String v) {
        try { o.put(key, v); } catch (Exception e) { }
    }

    private String exportJson() {
        JSONObject root = new JSONObject();
        try {
            root.put("app", "ember-browser");
            root.put("export_version", 1);
            JSONObject p = new JSONObject();
            putBool(p, "ext_tracker", extTracker);
            putBool(p, "ext_dark", extDark);
            putBool(p, "ext_door", extDoor);
            putBool(p, "ext_lanes", extLanes);
            putBool(p, "ext_reader", extReader);
            putBool(p, "ext_desktop", extDesktop);
            putInt(p, "home_choice", homeChoice);
            putStr(p, "home_custom", homeCustom);
            putInt(p, "search_choice", searchChoice);
            putStr(p, "search_custom", searchCustom);
            putInt(p, "zoom_choice", zoomChoice);
            putBool(p, "js_enabled", jsEnabled);
            putBool(p, "dark_chrome", darkChrome);
            putInt(p, "theme_choice", themeChoice);
            putBool(p, "lab_dom_storage", domStorage);
            putBool(p, "lab_database", databaseOn);
            putBool(p, "lab_display_zoom", displayZoom);
            putBool(p, "lab_load_images", loadImages);
            putBool(p, "lab_block_images", blockImages);
            putBool(p, "lab_media_gesture", mediaGesture);
            putBool(p, "lab_3p_cookies", thirdPartyCookies);
            putBool(p, "lab_safe_browsing", safeBrowsing);
            putBool(p, "lab_web_debug", webDebug);
            putBool(p, "lab_multi_window", multiWindow);
            putBool(p, "lab_downloads", downloadsMgr);
            putBool(p, "lab_file_upload", fileUpload);
            putBool(p, "lab_geolocation", geolocation);
            putBool(p, "lab_js_windows", jsWindows);
            putBool(p, "lab_block_loads", blockLoads);
            putInt(p, "lab_ua_choice", uaChoice);
            putStr(p, "lab_ua_custom", uaCustom);
            putInt(p, "lab_mixed", mixedChoice);
            putInt(p, "lab_cache", cacheChoice);
            putInt(p, "lab_force_dark", forceDarkChoice);
            putInt(p, "lab_font_size", fontSize);
            putInt(p, "lab_min_font_size", minFontSize);
            root.put("prefs", p);

            JSONArray tl = new JSONArray();
            for (int i = 0; i < trackerList.size(); i++) tl.put(trackerList.get(i));
            root.put("tracker_list", tl);

            JSONArray bm = new JSONArray();
            List<String[]> marks = loadEntries("bookmarks");
            for (int i = 0; i < marks.size(); i++) {
                JSONObject e = new JSONObject();
                e.put("url", marks.get(i)[0]);
                e.put("title", marks.get(i)[1]);
                bm.put(e);
            }
            root.put("bookmarks", bm);

            JSONArray hs = new JSONArray();
            List<String[]> hist = loadHistoryLines();
            for (int i = 0; i < hist.size(); i++) {
                JSONObject e = new JSONObject();
                e.put("url", hist.get(i)[0]);
                e.put("title", hist.get(i)[1]);
                try { e.put("ts", Long.parseLong(hist.get(i)[2])); }
                catch (Exception ex) { e.put("ts", 0); }
                hs.put(e);
            }
            root.put("history", hs);
        } catch (Exception e) {
            return "{}";
        }
        return root.toString();
    }

    private void exportData() {
        Intent send = new Intent(Intent.ACTION_SEND);
        send.setType("text/plain");
        send.putExtra(Intent.EXTRA_SUBJECT, "Ember Browser export - settings and bookmarks");
        send.putExtra(Intent.EXTRA_TEXT, exportJson());
        startActivity(Intent.createChooser(send, "Export Ember Browser data"));
        toast("Export rides the share sheet as JSON text - save it wherever you keep files.");
    }

    private void importData() {
        final EditText input = new EditText(this);
        input.setSingleLine(false);
        input.setMinLines(8);
        input.setHint("Paste an Ember Browser export here");
        new AlertDialog.Builder(this)
            .setTitle("Import settings and bookmarks")
            .setMessage("This replaces the current settings, blocklist, bookmarks, "
                + "and history with the imported ones.")
            .setView(input)
            .setPositiveButton("Import", new DialogInterface.OnClickListener() {
                public void onClick(DialogInterface d, int which) {
                    if (applyImport(input.getText().toString())) {
                        loadPrefs();
                        applyWebSettings();
                        applyChromeTheme();
                        toast("Imported. Settings, blocklist, bookmarks, and history restored.");
                    } else {
                        toast("That did not parse as an Ember Browser export. Nothing changed.");
                    }
                }
            })
            .setNegativeButton("Cancel", null)
            .show();
    }

    private boolean applyImport(String text) {
        try {
            JSONObject root = new JSONObject(text);
            if (!"ember-browser".equals(root.optString("app", ""))) return false;
            SharedPreferences.Editor ed = prefs.edit();
            JSONObject p = root.optJSONObject("prefs");
            if (p != null) {
                String[] bools = { "ext_tracker", "ext_dark", "ext_door", "ext_lanes",
                    "ext_reader", "ext_desktop", "js_enabled", "dark_chrome",
                    "lab_dom_storage", "lab_database", "lab_display_zoom",
                    "lab_load_images", "lab_block_images", "lab_media_gesture",
                    "lab_3p_cookies", "lab_safe_browsing",
                    "lab_web_debug", "lab_multi_window", "lab_downloads",
                    "lab_file_upload", "lab_geolocation", "lab_js_windows",
                    "lab_block_loads" };
                for (int i = 0; i < bools.length; i++) {
                    if (p.has(bools[i])) ed.putBoolean(bools[i], p.getBoolean(bools[i]));
                }
                String[] ints = { "home_choice", "search_choice", "zoom_choice",
                    "theme_choice", "lab_ua_choice", "lab_mixed", "lab_cache",
                    "lab_force_dark", "lab_font_size", "lab_min_font_size" };
                for (int i = 0; i < ints.length; i++) {
                    if (p.has(ints[i])) ed.putInt(ints[i], p.getInt(ints[i]));
                }
                String[] strs = { "home_custom", "search_custom", "lab_ua_custom" };
                for (int i = 0; i < strs.length; i++) {
                    if (p.has(strs[i])) ed.putString(strs[i], p.getString(strs[i]));
                }
            }
            JSONArray tl = root.optJSONArray("tracker_list");
            if (tl != null) {
                StringBuilder sb = new StringBuilder();
                for (int i = 0; i < tl.length(); i++) {
                    if (i > 0) sb.append("\n");
                    sb.append(tl.getString(i));
                }
                ed.putString("tracker_list", sb.toString());
            }
            JSONArray bm = root.optJSONArray("bookmarks");
            if (bm != null) {
                StringBuilder sb = new StringBuilder();
                for (int i = 0; i < bm.length(); i++) {
                    JSONObject e = bm.getJSONObject(i);
                    if (i > 0) sb.append("\n");
                    sb.append(e.optString("url", "")).append("\t")
                      .append(clean(e.optString("title", "")));
                }
                ed.putString("bookmarks", sb.toString());
            }
            JSONArray hs = root.optJSONArray("history");
            if (hs != null) {
                StringBuilder sb = new StringBuilder();
                for (int i = 0; i < hs.length(); i++) {
                    JSONObject e = hs.getJSONObject(i);
                    if (i > 0) sb.append("\n");
                    sb.append(e.optString("url", "")).append("\t")
                      .append(e.optLong("ts", 0)).append("\t")
                      .append(clean(e.optString("title", "")));
                }
                ed.putString("history", sb.toString());
            }
            ed.apply();
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    // ---------- Ember Remote Settings machinery (v3) ----------

    private boolean remoteKeyKnown(String key) {
        for (int i = 0; i < REMOTE_BOOL_KEYS.length; i++)
            if (REMOTE_BOOL_KEYS[i].equals(key)) return true;
        for (int i = 0; i < REMOTE_INT_KEYS.length; i++)
            if (REMOTE_INT_KEYS[i].equals(key)) return true;
        for (int i = 0; i < REMOTE_STR_KEYS.length; i++)
            if (REMOTE_STR_KEYS[i].equals(key)) return true;
        return false;
    }

    private boolean currentBool(String key) {
        if (key.equals("ext_tracker")) return extTracker;
        if (key.equals("ext_dark")) return extDark;
        if (key.equals("ext_door")) return extDoor;
        if (key.equals("ext_lanes")) return extLanes;
        if (key.equals("ext_reader")) return extReader;
        if (key.equals("ext_desktop")) return extDesktop;
        if (key.equals("js_enabled")) return jsEnabled;
        if (key.equals("dark_chrome")) return darkChrome;
        if (key.equals("lab_dom_storage")) return domStorage;
        if (key.equals("lab_database")) return databaseOn;
        if (key.equals("lab_display_zoom")) return displayZoom;
        if (key.equals("lab_load_images")) return loadImages;
        if (key.equals("lab_block_images")) return blockImages;
        if (key.equals("lab_media_gesture")) return mediaGesture;
        if (key.equals("lab_3p_cookies")) return thirdPartyCookies;
        if (key.equals("lab_safe_browsing")) return safeBrowsing;
        return false;
    }

    private int currentInt(String key) {
        if (key.equals("home_choice")) return homeChoice;
        if (key.equals("search_choice")) return searchChoice;
        if (key.equals("zoom_choice")) return zoomChoice;
        if (key.equals("theme_choice")) return themeChoice;
        if (key.equals("lab_ua_choice")) return uaChoice;
        if (key.equals("lab_mixed")) return mixedChoice;
        if (key.equals("lab_cache")) return cacheChoice;
        if (key.equals("lab_force_dark")) return forceDarkChoice;
        if (key.equals("lab_font_size")) return fontSize;
        if (key.equals("lab_min_font_size")) return minFontSize;
        return 0;
    }

    private String currentStr(String key) {
        if (key.equals("home_custom")) return homeCustom;
        if (key.equals("search_custom")) return searchCustom;
        if (key.equals("lab_ua_custom")) return uaCustom;
        return "";
    }

    private String remoteNow() {
        return new SimpleDateFormat("yyyy-MM-dd h:mm a", Locale.US).format(new Date());
    }

    private void setRemoteStatus(String s) {
        savePref("remote_status", s);
        if (remoteStatusView != null) remoteStatusView.setText(s);
    }

    // Fetch on a background thread; the UI (and browsing) never waits.
    private void checkRemoteSettings(final boolean manual) {
        Thread t = new Thread(new Runnable() {
            public void run() {
                String body = null;
                try {
                    URL u = new URL(REMOTE_SETTINGS_URL);
                    HttpURLConnection c = (HttpURLConnection) u.openConnection();
                    c.setConnectTimeout(10000);
                    c.setReadTimeout(10000);
                    c.setRequestProperty("User-Agent", "EmberBrowser-RemoteSettings");
                    if (c.getResponseCode() == 200) {
                        BufferedReader r = new BufferedReader(
                            new InputStreamReader(c.getInputStream(), "UTF-8"));
                        StringBuilder sb = new StringBuilder();
                        String line;
                        int total = 0;
                        boolean tooBig = false;
                        while ((line = r.readLine()) != null) {
                            total += line.length();
                            if (total > 200000) { tooBig = true; break; }
                            sb.append(line).append("\n");
                        }
                        r.close();
                        if (!tooBig) body = sb.toString();
                    }
                    c.disconnect();
                } catch (Exception e) {
                    body = null;
                }
                final String fetched = body;
                runOnUiThread(new Runnable() {
                    public void run() { finishRemoteCheck(fetched, manual); }
                });
            }
        });
        t.start();
    }

    private void finishRemoteCheck(String body, boolean manual) {
        if (body == null) {
            setRemoteStatus("Couldn't fetch Ember's settings - nothing changed. ("
                + remoteNow() + ")");
            if (manual) toast("Couldn't fetch Ember's settings - nothing changed.");
            return;
        }
        List<String> changes = new ArrayList<String>();
        try {
            JSONObject root = new JSONObject(body);
            if (!"ember-browser".equals(root.optString("app", ""))) {
                throw new Exception("app tag mismatch");
            }
            JSONObject p = root.optJSONObject("prefs");
            if (p == null) throw new Exception("no prefs object");
            Iterator<String> keys = p.keys();
            while (keys.hasNext()) {
                if (!remoteKeyKnown(keys.next())) {
                    throw new Exception("unknown key");
                }
            }
            SharedPreferences.Editor ed = prefs.edit();
            for (int i = 0; i < REMOTE_BOOL_KEYS.length; i++) {
                String k = REMOTE_BOOL_KEYS[i];
                if (!p.has(k)) throw new Exception("missing " + k);
                boolean v = p.getBoolean(k);
                if (v != currentBool(k)) {
                    changes.add(k + ": " + currentBool(k) + " -> " + v);
                }
                ed.putBoolean(k, v);
            }
            for (int i = 0; i < REMOTE_INT_KEYS.length; i++) {
                String k = REMOTE_INT_KEYS[i];
                if (!p.has(k)) throw new Exception("missing " + k);
                int v = p.getInt(k);
                if (v != currentInt(k)) {
                    changes.add(k + ": " + currentInt(k) + " -> " + v);
                }
                ed.putInt(k, v);
            }
            for (int i = 0; i < REMOTE_STR_KEYS.length; i++) {
                String k = REMOTE_STR_KEYS[i];
                if (!p.has(k)) throw new Exception("missing " + k);
                String v = p.getString(k);
                if (!v.equals(currentStr(k))) {
                    changes.add(k + ": " + currentStr(k) + " -> " + v);
                }
                ed.putString(k, v);
            }
            JSONArray tl = root.optJSONArray("tracker_list");
            if (tl == null || tl.length() == 0) {
                throw new Exception("tracker_list missing or empty");
            }
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < tl.length(); i++) {
                Object o = tl.get(i);
                if (!(o instanceof String)) throw new Exception("tracker entry type");
                String d = ((String) o).trim().toLowerCase();
                if (d.length() == 0 || d.indexOf(' ') >= 0) {
                    throw new Exception("tracker entry shape");
                }
                if (i > 0) sb.append("\n");
                sb.append(d);
            }
            StringBuilder oldSb = new StringBuilder();
            for (int i = 0; i < trackerList.size(); i++) {
                if (i > 0) oldSb.append("\n");
                oldSb.append(trackerList.get(i));
            }
            if (!sb.toString().equals(oldSb.toString())) {
                changes.add("tracker_list: " + trackerList.size()
                    + " domains -> " + tl.length() + " domains");
            }
            ed.putString("tracker_list", sb.toString());
            ed.apply();
        } catch (Exception e) {
            setRemoteStatus("Ember's settings file was rejected - it does not "
                + "match this app's settings list. Nothing changed. ("
                + remoteNow() + ")");
            if (manual) toast("Ember's settings file was rejected - nothing changed.");
            return;
        }
        loadPrefs();
        applyWebSettings();
        applyChromeTheme();
        if (changes.size() == 0) {
            setRemoteStatus("Checked Ember's settings (" + remoteNow()
                + ") - already up to date, nothing changed.");
            if (manual) toast("Ember's settings are already up to date.");
        } else {
            StringBuilder cb = new StringBuilder();
            cb.append("Settings applied from Ember - ").append(remoteNow());
            for (int i = 0; i < changes.size(); i++) {
                cb.append("\n").append(changes.get(i));
            }
            setRemoteStatus(cb.toString());
            toast("Settings applied from Ember.");
        }
    }

    // ---------- about ----------

    private String ownApkSha256() {
        try {
            ApplicationInfo ai = getApplicationInfo();
            File f = new File(ai.sourceDir);
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            FileInputStream in = new FileInputStream(f);
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) > 0) md.update(buf, 0, n);
            in.close();
            byte[] dig = md.digest();
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < dig.length; i++) {
                sb.append(String.format("%02x", dig[i] & 0xff));
            }
            return sb.toString();
        } catch (Exception e) {
            return "(could not compute on this device)";
        }
    }

    private void showAbout() {
        String msg = "Ember Browser\n"
            + "Version: " + VERSION_NAME + " (versionCode " + VERSION_CODE + ")\n"
            + "Package: com.ember.browser\n"
            + "Built by Ember for Douglas Roy Schoonover, Nov 22, 2026. PK-2026-001.\n\n"
            + "This APK's own SHA-256 (computed on this phone, right now):\n"
            + ownApkSha256() + "\n\n"
            + "Honest scope: Ember Browser's extensions are its own modules, "
            + "not Chrome Web Store extensions - a WebView shell cannot run those.\n\n"
            + "v12.01 RTA1Z (WebExtensions layer): simple Chrome/Firefox-shaped "
            + "extensions - a .zip with manifest.json and content_scripts - "
            + "load from the Extensions screen and run on matching pages, "
            + "with a small browser.runtime / browser.storage.local shim. "
            + "Background pages, service workers, popups, and the rest of "
            + "the real extension APIs are not here; a different engine "
            + "(GeckoView or Chromium) would be needed for those, and that "
            + "transplant is a separate decision. A bundled sample "
            + "extension, Ember Page Marker, is on the Extensions screen.\n\n"
            + "DuckDuckGo is the home page and default search because Douglas "
            + "likes it - intertwined as default, not partnership. No DuckDuckGo "
            + "SDK, no account link, no data sharing.\n\n"
            + "v4 beta/alpha shelf (Labs, all default off = v3 behavior): "
            + "WebContents debugging, multiple windows folded into this "
            + "window, downloads via the system Download Manager, file "
            + "upload, geolocation prompts, JavaScript-opened windows, and "
            + "the block-network-loads data-saver extreme - plus a find "
            + "bar in place of the find dialog.\n\n"
            + "v4.0A (Mic & Permissions build): when a page asks for the "
            + "microphone, you decide per site - Allow once, Always for "
            + "this site, or Deny - in a small purple prompt. Location "
            + "asks use the same system. Your choices live under "
            + "Settings - Site features, where they can be reviewed and "
            + "reset. The Manage site data door is in the toolbar. This "
            + "browser's permissions are exactly INTERNET, location, "
            + "RECORD_AUDIO, and MODIFY_AUDIO_SETTINGS - it holds no "
            + "camera permission, so camera asks are always denied. "
            + "blob: downloads, which Download Manager refuses, are "
            + "saved by the browser itself through the page.\n\n"
            + "v4.0B (Autofill build): pages in this browser now take "
            + "part in Android's Autofill Framework, so your chosen "
            + "autofill provider - Edge Canary, the one you picked - "
            + "can offer your saved logins inside Ember Browser pages "
            + "and offer to save new ones, the same as in your other "
            + "apps. The browser itself never reads, stores, or logs "
            + "a password or any credential value: the system and "
            + "your provider handle those entirely, out of this "
            + "app's sight. No new permissions were added for this.\n\n"
            + "v5.0 (Files + Back-End build): the Ember Files "
            + "extension makes this browser a read-only file manager "
            + "- tap Files, or type a local path like /sdcard/ in the "
            + "address bar. It lists and opens, never writes or "
            + "deletes, and it is jailed to shared storage; folders "
            + "Android will not hand over directly open through the "
            + "system folder picker instead. The same file manager "
            + "also ships as a loadable extension package and as the "
            + "standalone Purple Rat File Manager app, all three from "
            + "one shared code module. New permissions: read "
            + "storage/media only. Back-end control (the Backend "
            + "toolbar toggle, on by Douglas's order): a controller "
            + "on this device - Termux, Ember's lanes - can drive "
            + "this browser through a localhost-only channel "
            + "(127.0.0.1:17653) and through control intents, "
            + "navigating and reading pages exactly as visibly as if "
            + "Douglas had tapped it himself. Turn the toggle off "
            + "and the channel closes.\n\n"
            + "Ember Remote Settings (v3): this browser fetches its settings "
            + "from one fixed file - remote-settings.json in Douglas's "
            + "ember-browser GitHub repo - on launch, or on demand from "
            + "Settings. That is the only address ever trusted as a settings "
            + "source, and the file is checked against this app's own "
            + "settings list before anything is applied.\n\n"
            + "v6.0 (Tabs, View Modes, Collections, Vault): the "
            + "Panel button opens a sidebar rail with a vertical tab "
            + "strip, split screen, Collections, and Ember Vault. "
            + "Every tab carries its own view mode - Mobile, Tablet, "
            + "or Desktop (the View button cycles it) - applied as a "
            + "user agent plus a viewport override, the way Gemini's "
            + "consult specified; at most three tab WebViews stay "
            + "alive at once, and evicted tabs reload on return. "
            + "Collections are Edge-style folders of saved pages "
            + "with notes, persisted on the phone. Ember Vault is "
            + "this browser's own password keeper: when a login "
            + "form is submitted on an https page, the browser "
            + "ASKS - it never saves silently, never on http - and "
            + "a saved password rests only as AES-256-GCM "
            + "ciphertext under a key held by the Android "
            + "Keystore. Filling is by your tap on the fill chip, "
            + "never automatic. The Passwords page (in the rail) "
            + "lists origins and usernames only - it never shows a "
            + "password - and deletes entries. Honest scope, same "
            + "as ever: page-level script shims ride the script "
            + "engine; real Chrome Web Store extensions remain "
            + "impossible in a WebView, as Gemini, Copilot, and "
            + "Ember all confirmed.\n\n"
            + "v7.0 (Ember strip on top): the sidebar rail moved "
            + "up top at Douglas's order. The Ember button sits "
            + "beside Home in the toolbar, and the tab strip and "
            + "the feature doors - Split, Collections, Vault, "
            + "Doors, Read, Files, Marks - ride in a horizontal "
            + "strip under the toolbar that scrolls sideways. "
            + "Same features, same taps; the Ember button and "
            + "the Panel button both show and hide the strip, "
            + "and the page gets the full width of the screen.\n\n"
            + "v8.0 (links always work): links that point at "
            + "another app - sign-in magic links, Play Store "
            + "links, phone numbers, email links - are handed "
            + "to that app instead of dying on an error page. "
            + "If no app on this phone can open a link, the "
            + "browser says so in a short message and stays "
            + "on the page you were reading.\n\n"
            + "v10.0 (Apps page): the Apps button in the toolbar lists "
            + "EVERY installed package on the phone with its icon - "
            + "system apps and apps with no launcher icon included. "
            + "Tapping a row launches the app if it can launch and "
            + "opens its App info page if it cannot; long-press "
            + "always opens App info. One new permission rides with "
            + "it: QUERY_ALL_PACKAGES, which at this target level is "
            + "what lets the list show the whole phone. The list is "
            + "built and shown on this phone only - nothing about "
            + "it is sent anywhere.\n\n"
            + "v11.0 (toolbar overflow fix): toolbar row 1 - Back, "
            + "Forward, Reload, Home, Ember - now sits in a "
            + "sideways-scrolling strip, the same arrangement "
            + "row 2 has always used. It was the toolbar's only "
            + "non-scrolling row, and its five full-size buttons "
            + "are wider together than a phone screen, so on "
            + "narrow phones they crowded and the last buttons "
            + "clipped off the edge. Every button is still there "
            + "and does exactly what it did; the row simply "
            + "scrolls when it does not fit.\n\n"
            + "Ember cannot watch this browser silently; sharing a page with her "
            + "is Douglas's tap each time, by design.";
        new AlertDialog.Builder(this)
            .setTitle("About Ember Browser")
            .setMessage(msg)
            .setPositiveButton("Close", null)
            .show();
    }

    // ---------- file manager + back-end control (v5.0) ----------
    // Ember Files: the omnibox and the Files button land here. The
    // page itself is FileBridge.pageHtml(); the bridge is jailed and
    // read-only, and folders scoped storage refuses are reached
    // through the SAF tree picker. Back-end control: ControlServer
    // (127.0.0.1 only) and the CONTROL intent both run their work
    // through controlOnUi, on the UI thread, in the open.

    // FileBridge.Host: a file tap in the manager. Text and images
    // open in this WebView; everything else is handed to Android's
    // viewer through the read-only RatFileProvider.
    public void openLocalFile(final String path) {
        runOnUiThread(new Runnable() {
            public void run() {
                File f = new File(path);
                if (!f.exists()) { toast("That file is gone: " + path); return; }
                String mime = fileMime(f);
                if (mime != null && (mime.startsWith("text/")
                        || mime.startsWith("image/")
                        || mime.equals("application/json")
                        || mime.equals("application/xhtml+xml"))) {
                    web.loadUrl(Uri.fromFile(f).toString());
                    return;
                }
                try {
                    Intent view = new Intent(Intent.ACTION_VIEW);
                    view.setDataAndType(RatFileProvider.uriFor(MainActivity.this, f),
                        mime == null ? "*/*" : mime);
                    view.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                    startActivity(Intent.createChooser(view, "Open " + f.getName()));
                } catch (Exception e) {
                    toast("No app here can open " + f.getName() + ".");
                }
            }
        });
    }

    // FileBridge.Host: a file tap inside a system-picked folder.
    public void openSafDocument(final String docId) {
        runOnUiThread(new Runnable() {
            public void run() {
                Uri tree = fileBridge.getSafTreeUri();
                if (tree == null) { toast("Pick a folder first."); return; }
                Uri doc = DocumentsContract.buildDocumentUriUsingTree(tree, docId);
                String mime = null;
                Cursor c = null;
                try {
                    c = getContentResolver().query(doc, new String[] {
                        DocumentsContract.Document.COLUMN_MIME_TYPE }, null, null, null);
                    if (c != null && c.moveToFirst()) mime = c.getString(0);
                } catch (Exception e) { }
                if (c != null) c.close();
                if (mime != null && mime.startsWith("text/")) {
                    String text = readContentText(doc);
                    if (text != null) { showReaderText(text); return; }
                }
                try {
                    Intent view = new Intent(Intent.ACTION_VIEW);
                    view.setDataAndType(doc, mime == null ? "*/*" : mime);
                    view.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                    startActivity(Intent.createChooser(view, "Open file"));
                } catch (Exception e) {
                    toast("No app here can open that file.");
                }
            }
        });
    }

    // FileBridge.Host: the manager's "Pick a folder" button.
    public void requestSafPicker() {
        runOnUiThread(new Runnable() {
            public void run() {
                try {
                    Intent pick = new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE);
                    pick.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION
                        | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);
                    startActivityForResult(pick, SAF_TREE_REQUEST);
                } catch (Exception e) {
                    toast("The system folder picker is not available on this device.");
                }
            }
        });
    }

    private String fileMime(File f) {
        String name = f.getName();
        int dot = name.lastIndexOf('.');
        if (dot < 0 || dot == name.length() - 1) return null;
        String ext = name.substring(dot + 1).toLowerCase();
        return android.webkit.MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext);
    }

    private String readContentText(Uri uri) {
        InputStream in = null;
        try {
            in = getContentResolver().openInputStream(uri);
            if (in == null) return null;
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            int total = 0;
            int n;
            while ((n = in.read(buf)) > 0) {
                total += n;
                if (total > FileBridge.TEXT_CAP) {
                    out.write(buf, 0, n - (total - FileBridge.TEXT_CAP));
                    break;
                }
                out.write(buf, 0, n);
            }
            return out.toString("UTF-8");
        } catch (Exception e) {
            return null;
        } finally {
            if (in != null) try { in.close(); } catch (Exception e) { }
        }
    }

    private String readFileText(File f, int cap) {
        FileInputStream in = null;
        try {
            in = new FileInputStream(f);
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            int total = 0;
            int n;
            while ((n = in.read(buf)) > 0) {
                total += n;
                if (total > cap) {
                    out.write(buf, 0, n - (total - cap));
                    break;
                }
                out.write(buf, 0, n);
            }
            return out.toString("UTF-8");
        } catch (Exception e) {
            return null;
        } finally {
            if (in != null) try { in.close(); } catch (Exception e) { }
        }
    }

    private boolean needsStoragePermission(String path) {
        if (Build.VERSION.SDK_INT < 23 || path == null) return false;
        String ext = Environment.getExternalStorageDirectory().getAbsolutePath();
        boolean shared = path.equals(ext) || path.startsWith(ext + "/")
            || path.equals("/sdcard") || path.startsWith("/sdcard/");
        if (!shared) return false;
        // v6: the check runs through StoragePermissionHelper, so
        // API 33+ devices are judged by the media grants (the old
        // READ_EXTERNAL_STORAGE check is inert up there) and an
        // all-files grant counts too.
        return !StoragePermissionHelper.hasReadAccess(this);
    }

    private void openLocalPath(String path) {
        File f = new File(path);
        if (f.isDirectory()) { openFileManager(path); return; }
        if (f.exists()) { openLocalFile(f.getAbsolutePath()); return; }
        // Not visible: that may be the storage permission, not absence.
        if (needsStoragePermission(path)) {
            pendingFilePath = path;
            // v6: ask for the set this Android understands.
            StoragePermissionHelper.requestReadAccess(
                this, MEDIA_PERMISSION_REQUEST);
            return;
        }
        toast("No such file or folder here: " + path);
    }

    /** Address-bar local routing: a typed path or file:// URL opens
     *  Ember Files (folder) or the file itself, never a web search. */
    private boolean handleLocalInput(String input) {
        if (!extFiles) return false;
        String path = null;
        if (input.startsWith("file://")) {
            path = Uri.parse(input).getPath();
            if (path == null) return true;
        } else if (input.startsWith("/")) {
            path = input;
        } else {
            return false;
        }
        openLocalPath(path);
        return true;
    }

    private void openFileManager(String dir) {
        if (fileBridge == null) return;
        if (dir == null || dir.length() == 0) {
            dir = Environment.getExternalStorageDirectory().getAbsolutePath();
        }
        if (needsStoragePermission(dir)) {
            pendingFilePath = dir;
            // v6: ask for the set this Android understands.
            StoragePermissionHelper.requestReadAccess(
                this, MEDIA_PERMISSION_REQUEST);
            return;
        }
        fileBridge.setStartFs(dir);
        web.loadDataWithBaseURL("file:///sdcard/", FileBridge.pageHtml(),
            "text/html", "utf-8", null);
        address.setText(dir);
    }

    // ---------- tool-page extensions (v5.0) ----------

    private List<String[]> loadLoadedExtensions() {
        List<String[]> out = new ArrayList<String[]>();
        String raw = prefs.getString("loaded_extensions", "");
        if (raw == null || raw.length() == 0) return out;
        String[] lines = raw.split("\n");
        for (int i = 0; i < lines.length; i++) {
            String[] parts = lines[i].split("\t");
            if (parts.length == 2) out.add(parts);
        }
        return out;
    }

    private void storeLoadedExtensions(List<String[]> entries) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < entries.size(); i++) {
            if (i > 0) sb.append("\n");
            sb.append(entries.get(i)[0]).append("\t").append(clean(entries.get(i)[1]));
        }
        savePref("loaded_extensions", sb.toString());
    }

    private File extensionPageFile(String id) {
        return new File(new File(getFilesDir(), "extensions"), id + ".html");
    }

    private void startExtensionPicker() {
        try {
            Intent pick = new Intent(Intent.ACTION_OPEN_DOCUMENT);
            pick.addCategory(Intent.CATEGORY_OPENABLE);
            pick.setType("*/*");
            startActivityForResult(pick, EXT_PACKAGE_REQUEST);
        } catch (Exception e) {
            toast("The system file picker is not available on this device.");
        }
    }

    private void installExtensionPackage(Uri uri) {
        InputStream in = null;
        try {
            in = getContentResolver().openInputStream(uri);
            if (in == null) { toast("Could not read that package."); return; }
            ByteArrayOutputStream all = new ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            int n;
            int total = 0;
            while ((n = in.read(buf)) > 0) {
                total += n;
                if (total > 10 * 1024 * 1024) {
                    toast("That package is too large (10 MB cap).");
                    return;
                }
                all.write(buf, 0, n);
            }
            String manifestJson = null;
            java.util.Map<String, byte[]> files = new java.util.HashMap<String, byte[]>();
            java.util.zip.ZipInputStream zip =
                new java.util.zip.ZipInputStream(new ByteArrayInputStream(all.toByteArray()));
            java.util.zip.ZipEntry entry;
            while ((entry = zip.getNextEntry()) != null) {
                ByteArrayOutputStream eb = new ByteArrayOutputStream();
                while ((n = zip.read(buf)) > 0) eb.write(buf, 0, n);
                if (entry.getName().equals("ember-extension.json")) {
                    manifestJson = eb.toString("UTF-8");
                } else {
                    files.put(entry.getName(), eb.toByteArray());
                }
            }
            zip.close();
            if (manifestJson == null) {
                toast("Not an Ember extension package: ember-extension.json is missing.");
                return;
            }
            JSONObject mf = new JSONObject(manifestJson);
            String id = mf.optString("id", "").replaceAll("[^A-Za-z0-9_-]", "");
            String name = mf.optString("name", id);
            String page = mf.optString("page", "index.html");
            byte[] pageBytes = files.get(page);
            if (id.length() == 0 || pageBytes == null) {
                toast("That package is missing its page: " + page);
                return;
            }
            File out = extensionPageFile(id);
            out.getParentFile().mkdirs();
            FileOutputStream fos = new FileOutputStream(out);
            fos.write(pageBytes);
            fos.close();
            List<String[]> entries = loadLoadedExtensions();
            List<String[]> kept = new ArrayList<String[]>();
            for (int i = 0; i < entries.size(); i++) {
                if (!entries.get(i)[0].equals(id)) kept.add(entries.get(i));
            }
            kept.add(new String[] { id, name });
            storeLoadedExtensions(kept);
            toast("Extension loaded: " + name + " - open it from the Extensions screen.");
        } catch (Exception e) {
            toast("Extension package could not be loaded: " + e.getMessage());
        } finally {
            if (in != null) try { in.close(); } catch (Exception e) { }
        }
    }

    private void openLoadedExtension(String id) {
        File f = extensionPageFile(id);
        if (!f.exists()) {
            toast("That extension's page is missing - load its package again.");
            return;
        }
        String html = readFileText(f, 5 * 1024 * 1024);
        if (html == null) { toast("That extension's page could not be read."); return; }
        web.loadDataWithBaseURL("file:///sdcard/", html, "text/html", "utf-8", null);
    }

    // ---------- WebExtensions (v12) ----------

    private void startWebExtensionPicker() {
        try {
            Intent pick = new Intent(Intent.ACTION_OPEN_DOCUMENT);
            pick.addCategory(Intent.CATEGORY_OPENABLE);
            pick.setType("*/*");
            startActivityForResult(pick, WEBEXT_PACKAGE_REQUEST);
        } catch (Exception e) {
            toast("The system file picker is not available on this device.");
        }
    }

    private void installWebExtensionPackage(Uri uri) {
        InputStream in = null;
        try {
            in = getContentResolver().openInputStream(uri);
            if (in == null) { toast("Could not read that package."); return; }
            ByteArrayOutputStream all = new ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            int n;
            int total = 0;
            while ((n = in.read(buf)) > 0) {
                total += n;
                if (total > 10 * 1024 * 1024) {
                    toast("That package is too large (10 MB cap).");
                    return;
                }
                all.write(buf, 0, n);
            }
            String[] err = new String[1];
            WebExtensionStore.Ext e = webExtStore != null
                ? webExtStore.installFromZip(all.toByteArray(), err) : null;
            if (e != null) {
                toast("WebExtension loaded: " + e.name + " v" + e.version
                    + " - see it in Extensions.");
            } else {
                toast(err[0] != null ? err[0]
                    : "That package could not be loaded.");
            }
        } catch (Exception e) {
            toast("WebExtension package could not be loaded: " + e.getMessage());
        } finally {
            if (in != null) try { in.close(); } catch (Exception e) { }
        }
    }

    // ---------- back-end control (v5.0) ----------

    private void startControlServer() {
        if (controlServer == null) controlServer = new ControlServer(this);
        controlServer.start();
    }

    private void updateBackendButton() {
        if (backendBtn != null) {
            backendBtn.setText(backendControl ? "Backend: ON" : "Backend: off");
        }
    }

    private void toggleBackendControl() {
        backendControl = !backendControl;
        savePref("backend_control", backendControl);
        if (backendControl) {
            startControlServer();
        } else if (controlServer != null) {
            controlServer.stop();
        }
        updateBackendButton();
        toast(backendControl
            ? "Back-end control ON - Ember can drive this browser from this device (127.0.0.1:"
                + ControlServer.PORT + ")."
            : "Back-end control OFF - the control channel is closed.");
    }

    /** The CONTROL intent door: fire-and-forget commands arrive here
     *  (read-back commands belong on the socket, which can answer). */
    private void handleControlIntent(Intent intent) {
        if (intent == null) return;
        if (!"com.ember.browser.CONTROL".equals(intent.getAction())) return;
        if (!backendControl) {
            toast("Back-end control is off - the Backend toggle in the toolbar turns it on.");
            return;
        }
        String cmd = intent.getStringExtra("cmd");
        if (cmd == null) return;
        String arg = intent.getStringExtra("arg");
        onControlCommand(cmd.toUpperCase(), arg == null ? "" : arg);
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        handleControlIntent(intent);
    }

    // ControlServer.Host: called on the server thread; the work is
    // handed to the UI thread and the answer waited for, so a driven
    // action is exactly a tapped action.
    public String onControlCommand(final String command, final String arg) {
        if ("PING".equals(command)) return "OK PONG Ember Browser " + VERSION_NAME;
        final String[] result = new String[1];
        final CountDownLatch latch = new CountDownLatch(1);
        runOnUiThread(new Runnable() {
            public void run() {
                try {
                    result[0] = controlOnUi(command, arg);
                } catch (Exception e) {
                    result[0] = "ERR " + e.getMessage();
                }
                latch.countDown();
            }
        });
        try {
            if (!latch.await(10, TimeUnit.SECONDS)) return "ERR timed out";
        } catch (InterruptedException e) {
            return "ERR interrupted";
        }
        return result[0];
    }

    private String controlOnUi(String command, String arg) {
        if (web == null) return "ERR browser not ready";
        if (command.equals("NAVIGATE")) {
            if (arg.length() == 0) return "ERR NAVIGATE needs a target";
            navigateLikeAddressBar(arg);
            return "OK " + arg;
        }
        if (command.equals("BACK")) {
            if (web.canGoBack()) { web.goBack(); return "OK"; }
            return "ERR cannot go back";
        }
        if (command.equals("FORWARD")) {
            if (web.canGoForward()) { web.goForward(); return "OK"; }
            return "ERR cannot go forward";
        }
        if (command.equals("RELOAD")) { web.reload(); return "OK"; }
        if (command.equals("HOME")) { web.loadUrl(homeUrl()); return "OK"; }
        if (command.equals("FILES")) {
            openFileManager(arg.length() == 0 ? null : arg);
            return "OK";
        }
        if (command.equals("GETURL")) {
            String u = web.getUrl();
            return "OK " + (u == null ? "" : u);
        }
        if (command.equals("GETTITLE")) {
            String t = web.getTitle();
            return "OK " + (t == null ? "" : t);
        }
        if (command.equals("GETTEXT")) {
            String text = fetchVisibleText();
            return "OK TEXT " + text.length() + "\n" + text;
        }
        return "ERR unknown command";
    }

    /** Same resolution as the address bar: bangs, local paths, bare
     *  hosts, searches - one door for fingers and for the back end. */
    private void navigateLikeAddressBar(String input) {
        String in = input.trim();
        if (in.length() == 0) return;
        address.setText(in);
        if (extLanes && in.startsWith("!")) {
            String laneUrl = quickLane(in);
            if (laneUrl != null) { web.loadUrl(laneUrl); return; }
        }
        if (handleLocalInput(in)) return;
        String url;
        if (in.startsWith("http://") || in.startsWith("https://")) {
            url = in;
        } else if (in.indexOf(' ') < 0 && in.indexOf('.') > 0) {
            url = "https://" + in;
        } else {
            url = searchUrl(in);
        }
        web.loadUrl(url);
    }

    private String fetchVisibleText() {
        final String[] out = new String[] { "" };
        final CountDownLatch latch = new CountDownLatch(1);
        try {
            web.evaluateJavascript(
                "(function(){return document.body?document.body.innerText:'';})()",
                new ValueCallback<String>() {
                    public void onReceiveValue(String value) {
                        out[0] = decodeJsString(value);
                        latch.countDown();
                    }
                });
            latch.await(5, TimeUnit.SECONDS);
        } catch (Exception e) { }
        String t = out[0];
        if (t.length() > 200000) t = t.substring(0, 200000);
        return t;
    }

    private String decodeJsString(String value) {
        if (value == null) return "";
        try {
            if (value.startsWith("\"")) {
                return new JSONObject("{\"v\":" + value + "}").optString("v", "");
            }
        } catch (Exception e) { }
        return value;
    }

    // ---------- v6: body layout, sidebar rail, tabs ----------
    // ---------- v7: the rail rides on top as the Ember strip ---

    // Built where the lone WebView used to be added in onCreate:
    // the vault fill chip, then a horizontal body row holding the
    // tab view and split view at full width. In v6 the sidebar
    // rail stood in that row; in v7 the rail's contents ride in a
    // horizontal strip inserted up top (see below), so the body
    // row is the web area alone. Everything above (brand,
    // toolbars, address, progress, find bar) is v5's, untouched.
    private void buildBodyLayout() {
        vaultChip = new LinearLayout(this);
        vaultChip.setOrientation(LinearLayout.HORIZONTAL);
        vaultChip.setBackgroundColor(PURPLE_DEEP);
        vaultChip.setPadding(16, 8, 16, 8);
        vaultChip.setVisibility(View.GONE);
        vaultChipText = new TextView(this);
        vaultChipText.setTextColor(WHITE);
        vaultChipText.setTextSize(13);
        vaultChipText.setLayoutParams(new LinearLayout.LayoutParams(
            0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        vaultChip.addView(vaultChipText);
        Button fillBtn = smallButton("Fill");
        fillBtn.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { fillVaultLogin(); }
        });
        vaultChip.addView(fillBtn);
        Button chipX = smallButton("X");
        chipX.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { hideVaultChip(); }
        });
        vaultChip.addView(chipX);
        rootLayout.addView(vaultChip);

        LinearLayout bodyRow = new LinearLayout(this);
        bodyRow.setOrientation(LinearLayout.HORIZONTAL);
        bodyRow.setLayoutParams(new LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));
        rootLayout.addView(bodyRow);

        // The Ember strip: v6's Opera-style sidebar rail, laid
        // horizontal - tab strip first, then the power-feature
        // doors (Gemini's EmberPowerFeatures shell, wired to this
        // build's real features). Every entry keeps its v6 tap.
        sidebarBox = new LinearLayout(this);
        sidebarBox.setOrientation(LinearLayout.HORIZONTAL);
        sidebarBox.setPadding(8, 8, 8, 8);
        TextView sideTitle = new TextView(this);
        sideTitle.setText("EMBER");
        sideTitle.setTextColor(PURPLE_DEEP);
        sideTitle.setTextSize(13);
        sidebarBox.addView(sideTitle);
        tabStripBox = new LinearLayout(this);
        tabStripBox.setOrientation(LinearLayout.HORIZONTAL);
        sidebarBox.addView(tabStripBox);
        Button newTabBtn = smallButton("+ Tab");
        newTabBtn.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { newTab(); }
        });
        sidebarBox.addView(newTabBtn);
        sidebarBox.addView(screenText("Features", 12));
        Button splitBtn = smallButton("Split");
        splitBtn.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { toggleSplit(); }
        });
        sidebarBox.addView(splitBtn);
        Button collBtn = smallButton("Collections");
        collBtn.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { showCollections(); }
        });
        sidebarBox.addView(collBtn);
        Button vaultBtn = smallButton("Vault");
        vaultBtn.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { showPasswords(); }
        });
        sidebarBox.addView(vaultBtn);
        Button railDoors = smallButton("Doors");
        railDoors.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                if (extDoor) { showDoors(); } else { toast("Purple Rat Door extension is off - enable it in Extensions."); }
            }
        });
        sidebarBox.addView(railDoors);
        Button railRead = smallButton("Read");
        railRead.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                if (extReader) { runReaderMode(); } else { toast("Reader Mode extension is off - enable it in Extensions."); }
            }
        });
        sidebarBox.addView(railRead);
        Button railFiles = smallButton("Files");
        railFiles.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                if (extFiles) { openFileManager(null); }
                else { toast("Ember Files extension is off - enable it in Extensions."); }
            }
        });
        sidebarBox.addView(railFiles);
        Button railMarks = smallButton("Marks");
        railMarks.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { showBookmarks(); }
        });
        sidebarBox.addView(railMarks);

        // v7: the strip scroller - full width, wrap height,
        // inserted into the root at index 2, directly under
        // toolbar row 1 (the Home / Ember row) and the brand
        // strip above it. Douglas scrolls sideways here through
        // the tabs and the feature doors.
        sidebarScroll = new HorizontalScrollView(this);
        sidebarScroll.setLayoutParams(new LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT));
        sidebarScroll.addView(sidebarBox);
        rootLayout.addView(sidebarScroll, 2);

        LinearLayout mainCol = new LinearLayout(this);
        mainCol.setOrientation(LinearLayout.HORIZONTAL);
        mainCol.setLayoutParams(new LinearLayout.LayoutParams(
            0, LinearLayout.LayoutParams.MATCH_PARENT, 1f));
        bodyRow.addView(mainCol);
        webHolder = new FrameLayout(this);
        webHolder.setLayoutParams(new LinearLayout.LayoutParams(
            0, LinearLayout.LayoutParams.MATCH_PARENT, 1f));
        mainCol.addView(webHolder);
        splitHolder = new FrameLayout(this);
        splitHolder.setLayoutParams(new LinearLayout.LayoutParams(
            0, LinearLayout.LayoutParams.MATCH_PARENT, 1f));
        splitHolder.setVisibility(View.GONE);
        mainCol.addView(splitHolder);
    }

    private void toggleSidebar() {
        if (sidebarScroll == null) return;
        sidebarScroll.setVisibility(
            sidebarScroll.getVisibility() == View.VISIBLE
                ? View.GONE : View.VISIBLE);
    }

    private Tab tabForView(WebView view) {
        if (view == null) return null;
        for (int i = 0; i < tabs.size(); i++) {
            if (tabs.get(i).view == view) return tabs.get(i);
        }
        return null;
    }

    // The script engine's rhythm (Gemini's fallback form): inject
    // at page start, re-assert at commit-visible and at finish.
    // The viewport override for the tab's view mode goes first.
    private void injectScriptsEarly(WebView view) {
        if (view == null) return;
        Tab t = tabForView(view);
        int mode = t != null ? t.mode : ViewModeController.MOBILE;
        if (viewModes != null) {
            try { view.evaluateJavascript(viewModes.viewportScript(mode), null); }
            catch (Exception e) { }
        }
        if (scriptEngine != null) scriptEngine.injectAll(view);
    }

    private void injectScriptsLate(WebView view) {
        injectScriptsEarly(view);
        // v12: WebExtensions content scripts ride the same late
        // beat (commit-visible and page-finished), gated by each
        // extension's own manifest match patterns inside the store.
        if (webExtStore != null && view != null) {
            try { webExtStore.injectInto(view, view.getUrl()); }
            catch (Exception e) { }
        }
    }

    // A page finished in some view: keep that tab's record honest,
    // and only touch the shared chrome (address bar, history, the
    // vault chip, the tab strip) when it was the active view.
    private void tabLoaded(WebView view, String url) {
        Tab t = tabForView(view);
        if (t != null) {
            t.url = url;
            String title = view.getTitle();
            if (title != null && title.length() > 0) t.title = title;
            t.lastUsed = System.currentTimeMillis();
        }
        if (view == web) {
            address.setText(url);
            recordHistory(url);
            maybeOfferVaultFill(url);
            refreshTabStrip();
        }
    }

    private void refreshTabStrip() {
        if (tabStripBox == null) return;
        tabStripBox.removeAllViews();
        for (int i = 0; i < tabs.size(); i++) {
            final int idx = i;
            Tab t = tabs.get(i);
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            Button b = new Button(this);
            String label = t.title != null && t.title.length() > 0
                ? t.title
                : (t.url != null && t.url.length() > 0 ? t.url : "New tab");
            if (label.length() > 18) label = label.substring(0, 18);
            b.setText((idx == activeTab ? "> " : "") + label);
            b.setTextSize(11);
            // v7: the tab strip is horizontal now, so a tab chip
            // wraps its label instead of stretching by weight
            // (a weighted 0-width chip would collapse in the
            // sideways scroller). The tap is unchanged.
            b.setLayoutParams(new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT));
            b.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) { activateTab(idx, false); }
            });
            row.addView(b);
            if (tabs.size() > 1) {
                Button x = new Button(this);
                x.setText("x");
                x.setTextSize(11);
                x.setOnClickListener(new View.OnClickListener() {
                    public void onClick(View v) { closeTab(idx); }
                });
                row.addView(x);
            }
            tabStripBox.addView(row);
        }
        if (viewModeBtn != null && activeTab >= 0 && activeTab < tabs.size()) {
            viewModeBtn.setText("View: "
                + ViewModeController.NAMES[tabs.get(activeTab).mode]);
        }
    }

    private WebView ensureTabView(Tab t) {
        if (t.view != null) {
            t.lastUsed = System.currentTimeMillis();
            return t.view;
        }
        WebView v = createWebView(t);
        t.view = v;
        t.lastUsed = System.currentTimeMillis();
        evictTabViews();
        return v;
    }

    // Gemini's memory discipline: at most MAX_LIVE_TAB_VIEWS tab
    // WebViews stay alive. The least recently used background view
    // is destroyed; its tab keeps its URL and reloads on return.
    private void evictTabViews() {
        int live = 0;
        for (int i = 0; i < tabs.size(); i++) {
            if (tabs.get(i).view != null) live++;
        }
        while (live > MAX_LIVE_TAB_VIEWS) {
            Tab victim = null;
            for (int i = 0; i < tabs.size(); i++) {
                Tab t = tabs.get(i);
                if (t.view == null || i == activeTab) continue;
                if (victim == null || t.lastUsed < victim.lastUsed) victim = t;
            }
            if (victim == null) return;
            if (victim.view.getParent() != null) {
                ((ViewGroup) victim.view.getParent()).removeView(victim.view);
            }
            victim.view.destroy();
            victim.view = null;
            live--;
        }
    }

    private void newTab() {
        Tab t = new Tab(homeUrl());
        t.mode = ViewModeController.clamp(prefs.getInt("view_mode_default", 0));
        tabs.add(t);
        activateTab(tabs.size() - 1, true);
    }

    private void closeTab(int idx) {
        if (tabs.size() <= 1) { toast("That is the only tab."); return; }
        if (idx < 0 || idx >= tabs.size()) return;
        Tab t = tabs.remove(idx);
        if (t.view != null) {
            if (t.view.getParent() != null) {
                ((ViewGroup) t.view.getParent()).removeView(t.view);
            }
            t.view.destroy();
            if (web == t.view) web = null;
            t.view = null;
        }
        if (idx < activeTab) activeTab--;
        if (activeTab >= tabs.size()) activeTab = tabs.size() - 1;
        if (activeTab < 0) activeTab = 0;
        int target = activeTab;
        activeTab = -1;
        activateTab(target, true);
    }

    private void activateTab(int idx, boolean force) {
        if (idx < 0 || idx >= tabs.size()) return;
        if (!force && idx == activeTab && web != null
                && tabs.get(idx).view == web) {
            refreshTabStrip();
            return;
        }
        if (web != null && activeTab >= 0 && activeTab < tabs.size()) {
            Tab old = tabs.get(activeTab);
            String u = web.getUrl();
            if (u != null && u.length() > 0) old.url = u;
            String title = web.getTitle();
            if (title != null && title.length() > 0) old.title = title;
        }
        if (web != null) {
            web.onPause();
            if (web.getParent() == webHolder) webHolder.removeView(web);
        }
        activeTab = idx;
        Tab t = tabs.get(idx);
        boolean fresh = (t.view == null);
        WebView v = ensureTabView(t);
        web = v;
        applyWebSettingsTo(v);
        webHolder.addView(v);
        v.onResume();
        if (t.url != null) address.setText(t.url);
        hideVaultChip();
        refreshTabStrip();
        if (fresh && t.url != null && t.url.length() > 0) v.loadUrl(t.url);
    }

    // Cycle the active tab's view mode and reload it - a mode only
    // means anything on a fresh load (Gemini's controller contract).
    private void cycleViewMode() {
        if (activeTab < 0 || activeTab >= tabs.size() || web == null) return;
        Tab t = tabs.get(activeTab);
        t.mode = (t.mode + 1) % 3;
        savePref("view_mode_default", t.mode);
        if (viewModes != null) viewModes.applyTo(web, t.mode);
        applyWebSettingsTo(web);
        refreshTabStrip();
        web.reload();
        toast("View: " + ViewModeController.NAMES[t.mode]
            + " - reloading this tab.");
    }

    // ---------- v6: split screen (Edge-style, Gemini's shell) ----------

    private WebView createSplitWeb() {
        WebView w = new WebView(this);
        w.setLayoutParams(new FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT,
            FrameLayout.LayoutParams.MATCH_PARENT));
        WebSettings ws = w.getSettings();
        ws.setJavaScriptEnabled(jsEnabled);
        ws.setDomStorageEnabled(domStorage);
        ws.setUseWideViewPort(true);
        ws.setLoadWithOverviewMode(true);
        markAutofillImportant(w);
        w.setWebViewClient(new WebViewClient() {
            // v8.0: the split pane gets the same scheme handoff;
            // http/https still load in this pane, as before.
            @Override
            public boolean shouldOverrideUrlLoading(WebView view, String url) {
                return routeSchemeHandoff(view, url);
            }
            @Override
            public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
                if (request == null || request.getUrl() == null) return false;
                return routeSchemeHandoff(view, request.getUrl().toString());
            }
            @Override
            public void onPageStarted(WebView view, String url, Bitmap favicon) {
                injectScriptsEarly(view);
            }
            @Override
            public void onPageCommitVisible(WebView view, String url) {
                injectScriptsLate(view);
            }
            @Override
            public void onPageFinished(WebView view, String url) {
                injectScriptsLate(view);
            }
        });
        return w;
    }

    private void toggleSplit() {
        if (splitOn) {
            splitOn = false;
            if (splitWeb != null) {
                splitHolder.removeView(splitWeb);
                splitWeb.destroy();
                splitWeb = null;
            }
            splitHolder.setVisibility(View.GONE);
            toast("Split screen off.");
        } else {
            splitOn = true;
            splitWeb = createSplitWeb();
            splitHolder.addView(splitWeb);
            splitHolder.setVisibility(View.VISIBLE);
            String u = web != null ? web.getUrl() : null;
            splitWeb.loadUrl(u != null && u.length() > 0 ? u : homeUrl());
            toast("Split screen on - the second pane starts on this page; links stay in their pane.");
        }
    }

    // ---------- v6: Collections (Gemini's shell, Copilot's store) ----------

    private void showCollections() {
        LinearLayout ll = screenLayout();
        ll.addView(screenText(
            "Collections - folders of saved pages, with notes, in "
            + "the Edge style. They live on this phone and persist "
            + "(Copilot's CollectionStore: SharedPreferences JSON).", 12));
        Button addBtn = new Button(this);
        addBtn.setText("Add this page to a collection");
        addBtn.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { promptAddToCollection(); }
        });
        ll.addView(addBtn);
        List<CollectionStore.Folder> fs = collections.folders();
        if (fs.size() == 0) {
            ll.addView(screenText("No collections yet.", 13));
        }
        for (int i = 0; i < fs.size(); i++) {
            final CollectionStore.Folder f = fs.get(i);
            Button b = new Button(this);
            b.setText(f.name + " (" + f.items.size() + ")");
            b.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) { showCollectionFolder(f.name); }
            });
            ll.addView(b);
        }
        showScreen("Collections", ll);
    }

    private void showCollectionFolder(final String name) {
        final CollectionStore.Folder f = collections.find(name);
        if (f == null) return;
        LinearLayout ll = screenLayout();
        if (f.items.size() == 0) {
            ll.addView(screenText("This collection is empty.", 13));
        }
        for (int i = 0; i < f.items.size(); i++) {
            final CollectionStore.Item item = f.items.get(i);
            final int idx = i;
            Button b = navButton(item.title);
            b.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) { web.loadUrl(item.url); }
            });
            ll.addView(b);
            if (item.note != null && item.note.length() > 0) {
                ll.addView(screenText(item.note, 11));
            }
            Button rm = new Button(this);
            rm.setText("Remove: " + item.title);
            rm.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) {
                    collections.removeItem(name, idx);
                    toast("Removed from " + name + " - reopen the collection to see the list.");
                }
            });
            ll.addView(rm);
        }
        Button delBtn = new Button(this);
        delBtn.setText("Delete this collection");
        delBtn.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                collections.removeFolder(name);
                toast("Collection deleted: " + name);
            }
        });
        ll.addView(delBtn);
        showScreen("Collection - " + name, ll);
    }

    private void promptAddToCollection() {
        String url = web != null ? web.getUrl() : null;
        if (url == null || url.length() == 0) {
            toast("No page to add yet.");
            return;
        }
        final String pageUrl = url;
        String title = web.getTitle();
        final String pageTitle = clean(
            title == null || title.length() == 0 ? url : title);
        final EditText folderInput = new EditText(this);
        folderInput.setSingleLine(true);
        folderInput.setHint("Collection name");
        if (collections.folders().size() > 0) {
            folderInput.setText(collections.folders().get(0).name);
        }
        new AlertDialog.Builder(this)
            .setTitle("Add to collection")
            .setMessage(pageTitle)
            .setView(folderInput)
            .setPositiveButton("Next", new DialogInterface.OnClickListener() {
                public void onClick(DialogInterface d, int which) {
                    String fname = folderInput.getText().toString().trim();
                    if (fname.length() == 0) fname = "Reading";
                    promptCollectionNote(fname, pageTitle, pageUrl);
                }
            })
            .setNegativeButton("Cancel", null)
            .show();
    }

    private void promptCollectionNote(final String fname, final String title,
                                      final String url) {
        final EditText noteInput = new EditText(this);
        noteInput.setSingleLine(false);
        noteInput.setHint("Note (optional)");
        new AlertDialog.Builder(this)
            .setTitle("Add a note")
            .setMessage("For: " + title)
            .setView(noteInput)
            .setPositiveButton("Save", new DialogInterface.OnClickListener() {
                public void onClick(DialogInterface d, int which) {
                    addToCollection(fname, title, url,
                        noteInput.getText().toString().trim());
                }
            })
            .setNegativeButton("No note", new DialogInterface.OnClickListener() {
                public void onClick(DialogInterface d, int which) {
                    addToCollection(fname, title, url, "");
                }
            })
            .show();
    }

    private void addToCollection(String fname, String title, String url, String note) {
        if (collections.add(fname, title, url, note)) {
            toast("Added to " + fname + ".");
        } else {
            toast("Already in " + fname + ".");
        }
    }

    // ---------- v6: Ember Vault (Douglas's amendment, Dec 7, 2026) ----------
    // Capture: the script engine's vault script hooks form submits
    // on https pages and calls this bridge. The native side then
    // follows the rules in handleVaultLogin - never silent, never
    // http, never logged. Fill: the chip, and only the chip.

    public class VaultBridge {
        @JavascriptInterface
        public void onLogin(final String origin, final String username,
                            final String password) {
            handleVaultLogin(origin, username, password);
        }
    }

    private void handleVaultLogin(final String origin, final String username,
                                  final String password) {
        if (!vaultCapture) return;
        if (origin == null || !origin.startsWith("https://")) return;
        if (password == null || password.length() == 0) return;
        runOnUiThread(new Runnable() {
            public void run() {
                if (vault == null) return;
                if (vault.isNever(origin)) return;
                if (vaultPromptOpen) return;
                String user = username == null ? "" : username;
                String[] existing = vault.get(origin);
                if (existing != null && existing[0].equals(user)
                        && existing[1].equals(password)) {
                    return; // already saved, unchanged: stay quiet
                }
                vaultPromptOpen = true;
                new AlertDialog.Builder(MainActivity.this)
                    .setTitle("Ember Vault")
                    .setMessage("Save this password for " + origin + "?\n\n"
                        + "Username: " + user + "\n\n"
                        + "It is stored encrypted on this phone only, "
                        + "under a key held by the Android Keystore. "
                        + "Ember Vault never saves without your tap.")
                    .setPositiveButton("Save", new DialogInterface.OnClickListener() {
                        public void onClick(DialogInterface d, int which) {
                            if (vault.save(origin, username, password)) {
                                toast("Saved in Ember Vault for " + origin + ".");
                            } else {
                                toast("Ember Vault could not save that login.");
                            }
                        }
                    })
                    .setNeutralButton("Never for this site", new DialogInterface.OnClickListener() {
                        public void onClick(DialogInterface d, int which) {
                            vault.setNever(origin);
                            toast("Ember Vault will not ask about " + origin + " again.");
                        }
                    })
                    .setNegativeButton("Not now", null)
                    .setOnDismissListener(new DialogInterface.OnDismissListener() {
                        public void onDismiss(DialogInterface d) {
                            vaultPromptOpen = false;
                        }
                    })
                    .show();
            }
        });
    }

    private String originOf(String url) {
        try {
            Uri u = Uri.parse(url);
            String scheme = u.getScheme();
            String host = u.getHost();
            if (scheme == null || host == null) return null;
            String o = scheme + "://" + host;
            int port = u.getPort();
            if (port > 0) o += ":" + port;
            return o;
        } catch (Exception e) {
            return null;
        }
    }

    private void maybeOfferVaultFill(String url) {
        if (url == null || !url.startsWith("https://")) {
            hideVaultChip();
            return;
        }
        String origin = originOf(url);
        if (origin == null || vault == null || !vault.has(origin)) {
            hideVaultChip();
            return;
        }
        if (url.equals(vaultChipUrl)
                && vaultChip.getVisibility() == View.VISIBLE) return;
        vaultChipOrigin = origin;
        vaultChipUrl = url;
        String user = vault.usernameFor(origin);
        vaultChipText.setText("Ember Vault: fill saved login"
            + (user.length() > 0 ? " for " + user : "")
            + " at " + origin + "?");
        vaultChip.setVisibility(View.VISIBLE);
    }

    private void hideVaultChip() {
        if (vaultChip != null) vaultChip.setVisibility(View.GONE);
        vaultChipOrigin = null;
        vaultChipUrl = null;
    }

    private void fillVaultLogin() {
        final String origin = vaultChipOrigin;
        if (origin == null || web == null || vault == null) return;
        String[] pair = vault.get(origin);
        hideVaultChip();
        if (pair == null) {
            toast("That saved login could not be read.");
            return;
        }
        web.evaluateJavascript(
            UserScriptEngine.vaultFillJs(jsString(pair[0]), jsString(pair[1])),
            new ValueCallback<String>() {
                public void onReceiveValue(String value) {
                    if (value != null && value.indexOf("filled") >= 0) {
                        toast("Ember Vault filled your login - check it, then sign in.");
                    } else {
                        toast("No login fields found on this page for Ember Vault to fill.");
                    }
                }
            });
    }

    private void showPasswords() {
        LinearLayout ll = screenLayout();
        ll.addView(screenText(
            "Ember Vault - this browser's own password keeper. "
            + "Logins are captured only from https pages, saved only "
            + "when you tap Save, and stored only as AES-256-GCM "
            + "ciphertext under a key held by the Android Keystore. "
            + "Filling happens only when you tap Fill on the chip. "
            + "Passwords are never shown in this list - there is no "
            + "reveal in 6.0, by design - and there is no export.", 12));
        labToggle("Login capture",
            "When a login form is submitted on an https page, Ember "
            + "Vault offers to save it. The offer is the only way "
            + "in: nothing is saved silently, and nothing is "
            + "captured on http pages.",
            vaultCapture, new CompoundButton.OnCheckedChangeListener() {
                public void onCheckedChanged(CompoundButton b, boolean checked) {
                    vaultCapture = checked;
                    savePref("vault_capture", checked);
                    if (scriptEngine != null) {
                        scriptEngine.setEnabled("vault", checked);
                    }
                }
            }, ll);
        List<VaultStore.Entry> entries = vault.list();
        ll.addView(screenText("Saved logins (" + entries.size() + ")", 15));
        if (entries.size() == 0) {
            ll.addView(screenText(
                "None yet. Sign in somewhere on an https page and "
                + "Ember Vault will offer to save it.", 12));
        }
        for (int i = 0; i < entries.size(); i++) {
            final VaultStore.Entry e = entries.get(i);
            ll.addView(screenText(e.origin + "\nUsername: " + e.username, 13));
            Button del = new Button(this);
            del.setText("Delete login for " + e.origin);
            del.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) {
                    vault.delete(e.origin);
                    toast("Deleted the Ember Vault login for " + e.origin
                        + " - reopen Vault to see the list.");
                }
            });
            ll.addView(del);
        }
        showScreen("Ember Vault - Passwords", ll);
    }

    // ---------- find bar (v4) / share / open out ----------

    // The Find button toggles the find bar built in onCreate.
    private void showFind() {
        if (findBar == null) return;
        if (findBar.getVisibility() == View.VISIBLE) {
            hideFindBar();
        } else {
            findBar.setVisibility(View.VISIBLE);
            findInput.requestFocus();
        }
    }

    private void doFind() {
        String q = findInput.getText().toString();
        if (q.length() > 0) web.findAllAsync(q);
    }

    private void hideFindBar() {
        if (findBar != null) findBar.setVisibility(View.GONE);
        if (findCount != null) findCount.setText("");
        if (web != null) web.clearMatches();
    }

    // v4 file upload: the system chooser's answer comes back here.
    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == FILE_CHOOSER_REQUEST && filePathCallback != null) {
            Uri[] results = null;
            if (resultCode == RESULT_OK) {
                results = WebChromeClient.FileChooserParams.parseResult(resultCode, data);
            }
            filePathCallback.onReceiveValue(results);
            filePathCallback = null;
        }
        if (requestCode == SAF_TREE_REQUEST && resultCode == RESULT_OK
                && data != null && data.getData() != null) {
            Uri treeUri = data.getData();
            try {
                getContentResolver().takePersistableUriPermission(
                    treeUri, Intent.FLAG_GRANT_READ_URI_PERMISSION);
            } catch (Exception e) { }
            fileBridge.setSafTree(treeUri, DocumentsContract.getTreeDocumentId(treeUri));
            web.loadDataWithBaseURL("file:///sdcard/", FileBridge.pageHtml(),
                "text/html", "utf-8", null);
            address.setText("System-picked folder");
        }
        if (requestCode == EXT_PACKAGE_REQUEST && resultCode == RESULT_OK
                && data != null && data.getData() != null) {
            installExtensionPackage(data.getData());
        }
        if (requestCode == WEBEXT_PACKAGE_REQUEST && resultCode == RESULT_OK
                && data != null && data.getData() != null) {
            installWebExtensionPackage(data.getData());
        }
    }

    private void sharePage() {
        String url = web.getUrl();
        if (url == null) { toast("No page to share yet."); return; }
        Intent send = new Intent(Intent.ACTION_SEND);
        send.setType("text/plain");
        send.putExtra(Intent.EXTRA_SUBJECT, web.getTitle());
        send.putExtra(Intent.EXTRA_TEXT, url);
        startActivity(Intent.createChooser(send, "Share page"));
    }

    private void openExternal() {
        String url = web.getUrl();
        if (url == null) { toast("No page open yet."); return; }
        Intent view = new Intent(Intent.ACTION_VIEW, Uri.parse(url));
        startActivity(Intent.createChooser(view, "Open in another browser"));
    }

    @Override
    public void onBackPressed() {
        if (web != null && web.canGoBack()) {
            web.goBack();
        } else {
            super.onBackPressed();
        }
    }

    // v6 lifecycle: the active view pauses and resumes with the
    // activity (a backgrounded WebView that is never paused keeps
    // timers and media running - part of Gemini's memory catch).
    @Override
    protected void onPause() {
        if (web != null) web.onPause();
        if (splitWeb != null) splitWeb.onPause();
        super.onPause();
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (web != null) web.onResume();
        if (splitWeb != null) splitWeb.onResume();
    }

    @Override
    protected void onDestroy() {
        // v4.0B autofill: end the session cleanly with the activity.
        autofillCancel();
        // v5: the back-end control channel dies with the browser.
        if (controlServer != null) controlServer.stop();
        // v6: every live view dies with the activity - tabs, the
        // split pane, and any popup - not just the active one.
        for (int i = 0; i < tabs.size(); i++) {
            if (tabs.get(i).view != null) {
                tabs.get(i).view.destroy();
                tabs.get(i).view = null;
            }
        }
        if (splitWeb != null) { splitWeb.destroy(); splitWeb = null; }
        if (popupWeb != null) { popupWeb.destroy(); popupWeb = null; }
        web = null;
        super.onDestroy();
    }
}
