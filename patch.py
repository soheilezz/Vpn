"""Turns the mlmvpn source in the current folder into SoliVPN. Run from the project root."""
import pathlib, re, shutil

SOLI = pathlib.Path(__file__).parent
M = pathlib.Path("app/src/main")
J = M / "java/com/mlmvpn/scanner"

def edit(path, old, new, regex=False):
    p = pathlib.Path(path)
    s = p.read_text(encoding="utf-8")
    s, n = re.subn(old if regex else re.escape(old), new if regex else (lambda m: new), s, count=1)
    assert n == 1, f"patch failed: {p}: {old[:60]}"
    p.write_text(s, encoding="utf-8")

def put(name, folder):
    folder.mkdir(parents=True, exist_ok=True)
    shutil.copy(SOLI / name, folder / name)

for img in ("soli_bg.jpg", "soli_wave.jpg", "soli_avatar.jpg", "soli_page.jpg"):
    put(img, M / "res/drawable-nodpi")
put("SoliHome.kt", J / "ui/home")
put("WsnetStub.kt", M / "java/com/wsnet/lib")
put("SoliAether.kt", J / "ui/home")
put("SoliSmart.kt", J / "ui/home")
put("SoliResolvers.kt", J / "ui/home")
put("SoliExtras.kt", J / "ui/home")
put("SoliDns.kt", J / "ui/home")
edit(M / "AndroidManifest.xml", "</application>",
     '''    <service
            android:name="com.mlmvpn.scanner.ui.home.SoliDnsService"
            android:exported="false"
            android:permission="android.permission.BIND_VPN_SERVICE">
            <intent-filter>
                <action android:name="android.net.VpnService" />
            </intent-filter>
        </service>
    </application>''')

# crash pop-ups are gone; reports are read under Logs
screen = J / "ui/AppScreen.kt"
edit(screen, "if (crashNotice && !proxyWarn", "if (false && crashNotice && !proxyWarn")
edit(screen, "if (crashOffer && !crashNotice", "if (false && crashOffer && !crashNotice")
edit(J / "ui/CloudTab.kt", 'title = "MLM",', 'title = "Soli",')
put("TProxyService.kt", M / "java/com/najishab/aether/core")
assert (M / "jniLibs/arm64-v8a/libsoliaether.so").exists(), "patch failed: Aether core not downloaded"

# stopping a core that never loaded must not crash the app
engine = M / "java/com/mlmvpn/core/tunnel/TunnelEngine.kt"
edit(engine, "fun stop(): Int {", "fun stop(): Int {\n        if (!isAvailable) return 0")
edit(engine, "fun stopForProbe(): Int = nativeStop()", "fun stopForProbe(): Int = if (isAvailable) nativeStop() else 0")
edit(M / "AndroidManifest.xml", "</application>",
     '''    <service
            android:name="com.mlmvpn.scanner.ui.home.SoliAetherService"
            android:exported="false"
            android:foregroundServiceType="specialUse"
            android:permission="android.permission.BIND_VPN_SERVICE">
            <property android:name="android.app.PROPERTY_SPECIAL_USE_FGS_SUBTYPE" android:value="vpn" />
            <intent-filter>
                <action android:name="android.net.VpnService" />
            </intent-filter>
        </service>
    </application>''')

# home screen, name, version
edit(J / "ui/home/HomeScreen.kt", r"(?m)^fun HomeScreen\(", "internal fun BoardHomeScreen(", True)
edit(M / "AndroidManifest.xml", r'(<application\b[^>]*?android:label=)"[^"]*"', r'\1"SoliVPN"', True)
edit("app/build.gradle", r'versionName "[^"]*"', 'versionName "1.0"', True)
for f in M.glob("res/values*/strings.xml"):
    s = f.read_text(encoding="utf-8")
    s = re.sub(r">([^<]*)<", lambda m: ">" + re.sub(r"MLM[ -]?VPN", "SoliVPN", m[1], flags=re.I) + "<", s)
    f.write_text(s, encoding="utf-8")

# launcher icon and the system start-up screen
man = M / "AndroidManifest.xml"
x = man.read_text(encoding="utf-8")
x, n = re.subn(r'android:(icon|roundIcon)="[^"]*"', r'android:\1="@drawable/soli_avatar"', x)
assert n >= 1, "patch failed: icon"
man.write_text(x, encoding="utf-8")
for f in M.glob("res/values*/*.xml"):
    x = f.read_text(encoding="utf-8")
    y = re.sub(r'(name="(?:android:)?windowSplashScreenAnimatedIcon"\s*>)[^<]*', r"\1@drawable/soli_avatar", x)
    y = re.sub(r'(name="(?:android:)?windowSplashScreenBackground"\s*>)[^<]*', r"\1#FF0B0907", y)
    if y != x:
        f.write_text(y, encoding="utf-8")

# no updates or crash reports to or from the original developer
edit(J / "update/UpdateChecker.kt", r"(suspend fun checkForUpdate\([^)]*\) \{)", r"\1\n        if (true) return", True)
edit(J / "CrashReporter.kt", r"fun autoSend\(\): Boolean = [^\n]*", "fun autoSend(): Boolean = false", True)
# "Send report" must not reach the original developer: open the share sheet instead
edit(J / "CrashReporter.kt", r"(suspend fun upload\([^)]*\): Boolean \{)", r"\1\n        if (true) { share(context); return false }", True)
settings = J / "ui/settings/SettingsScreen.kt"
edit(settings, r"(?s)SettingsRow\(\s*title = stringResource\(R\.string\.settings_software_update\),.*?push\(P_UPDATE\) \},\s*\)\s*Separator\(\)", "", True)
edit(settings, r"(?s)var crashAutoSend by remember.*?tint = Ios\.Orange,\s*\)\s*Separator\(\)", "", True)
edit(settings, "com.mlmvpn.scanner.ui.AboutScreen(", "com.mlmvpn.scanner.ui.home.SoliAbout(")

# retro look on every other screen
main = J / "MainActivity.kt"
edit(main, r"com\.mlmvpn\.scanner\.ui\.home\.HomeWallpaper\(\s*wallpaperId = [^\n]*\n\s*blurPercent = [^\n]*\n\s*\)",
     "androidx.compose.foundation.Image(\n"
     "    androidx.compose.ui.res.painterResource(R.drawable.soli_page), null,\n"
     "    androidx.compose.ui.Modifier.fillMaxSize(),\n"
     "    contentScale = androidx.compose.ui.layout.ContentScale.Crop,\n"
     ")", True)
edit(main, r"(mutableStateOf\(\s*)com\.mlmvpn\.scanner\.ui\.IntroState\.played(\s*\))", r"\1true\2", True)
if "import com.mlmvpn.scanner.R\n" not in main.read_text(encoding="utf-8"):
    edit(main, r"(?m)^import ", "import com.mlmvpn.scanner.R\nimport ", True)
if "import androidx.compose.foundation.layout.fillMaxSize\n" not in main.read_text(encoding="utf-8"):
    edit(main, r"(?m)^import ", "import androidx.compose.foundation.layout.fillMaxSize\nimport ", True)
edit(J / "ui/AppScreen.kt", "!com.mlmvpn.scanner.ui.home.Appearance.wallpaperEverywhere ->", "false ->")

ios = J / "ui/settings/IosSettings.kt"
edit(ios, r"(?m)^import ", "import androidx.compose.foundation.background\nimport androidx.compose.foundation.border\nimport ", True)
s = ios.read_text(encoding="utf-8")
a = s.index("fun SettingsSectionHeader(")
b = s.index("fun SettingsGroup(")
head = s[a:b].replace("color = Ios.SecondaryLabel", "color = androidx.compose.ui.graphics.Color(0xFFF0B354)").replace("fontSize = 13.sp", "fontSize = 15.sp")
assert head != s[a:b], "patch failed: section header"
s = s[:a] + head + s[b:]
old = ".frostedGlass(RowShape),"
i = s.index(old, s.index("fun SettingsGroup("))
s = s[:i] + (".frostedGlass(RowShape)\n"
    "            .background(androidx.compose.ui.graphics.Color(0xB314110D), RowShape)\n"
    "            .border(1.5.dp, androidx.compose.ui.graphics.Color(0xFF8A6A3A), RowShape),") + s[i + len(old):]
ios.write_text(s, encoding="utf-8")

# every connect button: green lamp inside a rusty metal ring
dial = J / "ui/tunnel/TransportScreen.kt"
edit(dial, "    Box(modifier = modifier, contentAlignment = Alignment.Center) {\n        Box(\n            modifier = Modifier\n                .size(196.dp)",
"""    @Suppress("NAME_SHADOWING")
    val accent = if (accent == Ios.Red) accent else Color(0xFF2FE07C)
    Box(modifier = modifier, contentAlignment = Alignment.Center) {
        Box(
            modifier = Modifier
                .size(218.dp)
                .border(
                    11.dp,
                    Brush.sweepGradient(listOf(Color(0xFF8A6A3A), Color(0xFF2A1E12), Color(0xFFC98A42), Color(0xFF2A1E12), Color(0xFF8A6A3A))),
                    CircleShape,
                )
        )
        Box(
            modifier = Modifier
                .size(196.dp)""")
# the product names that still say MLM
for f in list(J.rglob("*.kt")) + list(M.glob("res/values*/strings.xml")):
    x = f.read_text(encoding="utf-8")
    y = re.sub(r"MLM (Scout|Gateway)", r"Soli \1", x).replace("MLM VPN crash report", "SoliVPN crash report")
    if y != x:
        f.write_text(y, encoding="utf-8")
# any remaining MLM in text people read; identifiers, keys and addresses are left alone
def brand(text):
    return re.sub(r"\bMLM\b", "Soli", re.sub(r"\bMLM[ -]?VPN\b", "SoliVPN", text))

def in_literal(m):
    t = m[0]
    if " " not in t or "://" in t or "mlmvpn." in t:
        return t
    return brand(t)

for f in J.rglob("*.kt"):
    x = f.read_text(encoding="utf-8")
    y = re.sub(r'"(?:[^"\\\n]|\\.)*"', in_literal, x)
    if y != x:
        f.write_text(y, encoding="utf-8")
for f in M.glob("res/values*/strings.xml"):
    x = f.read_text(encoding="utf-8")
    y = re.sub(r">([^<]*)<", lambda m: ">" + brand(m[1]) + "<", x)
    if y != x:
        f.write_text(y, encoding="utf-8")
# Settings: crash logs under About, colour under Display
edit(settings, r"(?s)val reportCount = remember \{ com\.mlmvpn\.scanner\.CrashReporter\.reportCount\(\) \}\s*SettingsRow\(.*?\)\.show\(\)\s*\},\s*\)",
     "com.mlmvpn.scanner.ui.home.SoliCrashRow()", True)
edit(settings, r"(onClick = \{ push\(P_DISPLAY\) \},\s*\))",
     r"\1\n                Separator()\n                com.mlmvpn.scanner.ui.home.SoliColourRow()", True)

# run at the screen's highest refresh rate
edit(main, "super.onCreate(savedInstanceState)", '''super.onCreate(savedInstanceState)
        runCatching {
            @Suppress("DEPRECATION")
            val screen = windowManager.defaultDisplay
            val current = screen.mode
            screen.supportedModes
                .filter { it.physicalWidth == current.physicalWidth && it.physicalHeight == current.physicalHeight }
                .maxByOrNull { it.refreshRate }
                ?.let { best -> window.attributes = window.attributes.apply { preferredDisplayModeId = best.modeId } }
        }''')
print("SoliVPN patches applied")
