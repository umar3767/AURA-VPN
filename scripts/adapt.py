"""Apply AURA to a clean checkout of the verified upstream tag. Never edit the core."""
from pathlib import Path
import shutil, subprocess, sys

root = Path(__file__).resolve().parents[1]
client = Path(sys.argv[1]).resolve()
revision = '365a2f567aa83558eae990219f3185a32842484f'
if subprocess.check_output(['git', 'rev-parse', 'HEAD'], cwd=client, text=True).strip() != revision:
    sys.exit('Expected hiddify-app v5.9.15')
if subprocess.call(['git', 'diff', '--quiet', 'HEAD'], cwd=client):
    sys.exit('Apply only to a clean upstream checkout')


def edit(path, old, new):
    file = client / path
    text = file.read_text()
    if text.count(old) != 1:
        raise ValueError(f'Unexpected upstream in {path}: {old[:40]}')
    file.write_text(text.replace(old, new))


def section(path, start, end, new):
    text = (client/path).read_text()
    pos = text.index(start)
    edit(path, text[pos:text.index(end,pos)],new)


for filename in ['home_page.dart','policy.dart']:
    shutil.copy(root/'aura'/filename,client/'lib/features/home/widget'/filename)
shutil.copy(root/'aura/policy_test.dart',client/'test/aura_test.dart')
edit('lib/core/theme/theme_preferences.dart','return AppThemeMode.system;', 'return AppThemeMode.dark;')
edit('lib/core/preferences/general_preferences.dart','abstract class Preferences {', '''abstract class Preferences {
  static final auraPackage = PreferencesNotifier.create<String, String>('aura_package', '');''')
# Use the upstream regional filter throughout, including the generic import sheet.
free = 'lib/features/profile/add/widgets/free_btns.dart'
text = (client/free).read_text()
(client/free).write_text(text.replace('freeProfiles.value!', 'data'))

app = 'lib/features/app/widget/app.dart'
edit(app, "import 'dart:async';\n", '')
section(app,'      // outside a store,','    }, const []);','      return null;\n')
section(app,'const _telegramOfferDelay', 'class ', '')
for line in ['core/app_info/app_info_provider','core/preferences/general_preferences','core/router/dialog/dialog_notifier']:
    edit(app, f"import 'package:hiddify/{line}.dart';\n", '')
# Keep the app's own lifecycle and dialogs. Only schedule recovery after losing a working tunnel.
notifier = 'lib/features/connection/notifier/connection_notifier.dart'
edit(notifier, "import 'package:in_app_review/in_app_review.dart';\n",'')
edit(notifier, "import 'package:hiddify/features/profile/data/profile_data_providers.dart';", "import 'package:hiddify/features/home/widget/policy.dart';\nimport 'package:hiddify/features/profile/data/profile_data_providers.dart';")
section(notifier,'    listenSelf(', '    ref.listen(activeProfileProvider', '''    final recovery = Recovery();
    Timer? retry;
    ref.onDispose(() => retry?.cancel());
    listenSelf((previous, next) {
      if (!Platform.isAndroid || next is! AsyncData<ConnectionStatus>) return;
      retry?.cancel();
      final id = ref.read(activeProfileProvider).valueOrNull?.id;
      final delay = recovery.transition(next.value, id, DateTime.now());
      if (delay == null) return;
      retry = Timer(delay, () async {
        if (ref.read(activeProfileProvider).valueOrNull?.id != id ||
            !ref.read(Preferences.startedByUser) || state.valueOrNull is! Disconnected) { return; }
        await mayConnect();
      });
    });

''')
# Mirror the original notification / core settings storage. A missing package must abort TUN setup.
kt = 'android/app/src/main/kotlin/com/hiddify/hiddify/'
edit(kt+'Settings.kt','    var serviceMode: String', '''    val auraPackage: String
        get() = preferences.getString("flutter.aura_package", "").orEmpty()

    var serviceMode: String''')
edit(kt+'Settings.kt','get() = preferences.getString(SettingsKey.SERVICE_MODE, ServiceMode.VPN)!!',
     'get() = if (auraPackage.isNotEmpty()) ServiceMode.VPN else preferences.getString(SettingsKey.SERVICE_MODE, ServiceMode.VPN)!!')
tun = kt+'bg/VPNService.kt'
edit(tun,'.setSession("hiddify")','.setSession("AURA VPN")')
edit(tun,'        if (options.autoRoute) {','''        val target = Settings.auraPackage
        if (target.isNotEmpty()) {
            check(options.autoRoute) { "TikTok requires VPN routing" }
            check(target in setOf("com.zhiliaoapp.musically", "com.ss.android.ugc.trill",
                "com.zhiliaoapp.musically.go", "com.ss.android.ugc.tiktok.lite"))
            check(packageManager.getApplicationInfo(target, 0).enabled) { "TikTok unavailable" }
            builder.addAllowedApplication(target)
        }
        if (options.autoRoute) {''')
edit(tun,'if (Settings.perAppProxyEnabled) {','if (target.isNotEmpty()) {\n                // Already restricted above.\n            } else if (Settings.perAppProxyEnabled) {')
edit('android/app/build.gradle','applicationId "app.hiddify.com"','applicationId "dev.aura.vpn"')
manifest = 'android/app/src/main/AndroidManifest.xml'
edit(manifest,'android:label="Hiddify"','android:label="AURA VPN"')
edit(manifest,'    <uses-permission android:name="${installPackagesPermission}" />','')
edit(manifest,'android:icon="@mipmap/ic_launcher"','android:icon="@drawable/ic_launcher_foreground"')
edit(manifest,'android:roundIcon="@mipmap/ic_launcher_round"','android:roundIcon="@drawable/ic_launcher_foreground"')
icon = client/'android/app/src/main/res/drawable/ic_launcher_foreground.xml'
shutil.copy(root/'aura/logo.xml', icon)
for lang in (client/'assets/translations').glob('*.i18n.json'):
    text = lang.read_text()
    if '"appTitle": "Hiddify"' in text:
        lang.write_text(text.replace('"appTitle": "Hiddify"', '"appTitle": "AURA VPN"'))
edit('lib/core/model/environment.dart','bool get allowCustomUpdateChecker => this == general;', 'bool get allowCustomUpdateChecker => false;')
res = client/'android/app/src/main/res'
shutil.copy(icon, res/'drawable/android12splash.xml')
(res/'drawable/splash_window.xml').write_text('''<layer-list xmlns:android="http://schemas.android.com/apk/res/android">
  <item android:drawable="@color/splash_background"/>
  <item android:width="96dp" android:height="96dp" android:gravity="center" android:drawable="@drawable/ic_launcher_foreground"/>
</layer-list>
''')
for theme in ('values','values-night'):
    path=res/theme/'colors.xml'
    import re
    path.write_text(re.sub(r'(<color name="splash_background">)#[\da-fA-F]+',r'\g<1>#090E19',path.read_text()))
readme=client/'README.md'
readme.write_text((root/'aura/NOTICE.md').read_text()+'\n'+readme.read_text())
