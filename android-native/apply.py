#!/usr/bin/env python3
"""يضيف إلى مشروع Capacitor المولَّد (android/): مكوّن تحديث APK + تجميع الإشعارات. آمن عند التكرار."""
import re, shutil, sys
from pathlib import Path

APP_ID_PATH = "com/doyunigaza/debts"
here = Path(__file__).resolve().parent
root = Path(sys.argv[1]) if len(sys.argv) > 1 else Path("android")

java_dir = root / "app/src/main/java" / APP_ID_PATH
manifest = root / "app/src/main/AndroidManifest.xml"
res_dir = root / "app/src/main/res"
app_gradle = root / "app/build.gradle"

def fail(msg):
    print("::error::" + msg)
    sys.exit(1)

if not (java_dir / "MainActivity.java").exists():
    fail("MainActivity.java not found at " + str(java_dir))
if not manifest.exists():
    fail("AndroidManifest.xml not found")
if not app_gradle.exists():
    fail("app/build.gradle not found")
if not (root.resolve().parent / "node_modules/@capacitor/push-notifications").exists():
    fail("@capacitor/push-notifications is not installed")

# 1) ملفات Java
for name in ("AppUpdaterPlugin.java", "UpdateFileProvider.java",
             "GroupedMessagingService.java", "NativeBiometricPlugin.java", "MainActivity.java"):
    shutil.copy(here / name, java_dir / name)

# 2) موارد: مسارات مزوّد التحديث + أيقونة الإشعار الصغيرة
(res_dir / "xml").mkdir(parents=True, exist_ok=True)
(res_dir / "xml" / "update_paths.xml").write_text(
    '<?xml version="1.0" encoding="utf-8"?>\n'
    '<paths xmlns:android="http://schemas.android.com/apk/res/android">\n'
    '    <cache-path name="updates" path="updates/" />\n'
    '</paths>\n'
)
(res_dir / "drawable").mkdir(parents=True, exist_ok=True)
(res_dir / "drawable" / "ic_stat_debt.xml").write_text(
    '<?xml version="1.0" encoding="utf-8"?>\n'
    '<vector xmlns:android="http://schemas.android.com/apk/res/android"\n'
    '    android:width="24dp" android:height="24dp"\n'
    '    android:viewportWidth="24" android:viewportHeight="24">\n'
    '    <path android:fillColor="#FFFFFFFF"\n'
    '        android:pathData="M12,22c1.1,0 2,-0.9 2,-2h-4c0,1.1 0.89,2 2,2zM18,16v-5c0,-3.07 '
    '-1.64,-5.64 -4.5,-6.32V4c0,-0.83 -0.67,-1.5 -1.5,-1.5s-1.5,0.67 -1.5,1.5v0.68C7.63,5.36 '
    '6,7.92 6,11v5l-2,2v1h16v-1l-2,-2z" />\n'
    '</vector>\n'
)

# 3) AndroidManifest
m = manifest.read_text()
if "xmlns:tools" not in m:
    m, n = re.subn(r"<manifest\b", '<manifest xmlns:tools="http://schemas.android.com/tools"', m, count=1)
    if n != 1:
        fail("<manifest> tag not found")

perms = {
    "REQUEST_INSTALL_PACKAGES": '<uses-permission android:name="android.permission.REQUEST_INSTALL_PACKAGES" />',
    "POST_NOTIFICATIONS": '<uses-permission android:name="android.permission.POST_NOTIFICATIONS" />',
    "USE_BIOMETRIC": '<uses-permission android:name="android.permission.USE_BIOMETRIC" />',
}
for key, line in perms.items():
    if key not in m:
        if "</manifest>" not in m:
            fail("</manifest> not found")
        m = m.replace("</manifest>", "    " + line + "\n</manifest>", 1)

blocks = []
if "updateprovider" not in m:
    blocks.append(
        '<provider\n'
        '            android:name=".UpdateFileProvider"\n'
        '            android:authorities="${applicationId}.updateprovider"\n'
        '            android:exported="false"\n'
        '            android:grantUriPermissions="true">\n'
        '            <meta-data\n'
        '                android:name="android.support.FILE_PROVIDER_PATHS"\n'
        '                android:resource="@xml/update_paths" />\n'
        '        </provider>\n')
if "GroupedMessagingService" not in m:
    blocks.append(
        '<service\n'
        '            android:name="com.capacitorjs.plugins.pushnotifications.MessagingService"\n'
        '            tools:node="remove" />\n'
        '        <service\n'
        '            android:name=".GroupedMessagingService"\n'
        '            android:exported="false">\n'
        '            <intent-filter>\n'
        '                <action android:name="com.google.firebase.MESSAGING_EVENT" />\n'
        '            </intent-filter>\n'
        '        </service>\n')
if blocks:
    if "</application>" not in m:
        fail("</application> not found")
    m = m.replace("</application>", "        " + "        ".join(blocks) + "    </application>", 1)
manifest.write_text(m)

# 4) تبعيات Gradle: Firebase Messaging مطلوبة لترجمة الخدمة
g = app_gradle.read_text()
if "firebase-messaging" not in g:
    g += (
        "\n\ndependencies {\n"
        "    implementation platform('com.google.firebase:firebase-bom:33.1.2')\n"
        "    implementation 'com.google.firebase:firebase-messaging'\n"
        "}\n"
    )
    app_gradle.write_text(g)

# 4b) مكتبة البصمة الأصلية
g = app_gradle.read_text()
if "androidx.biometric" not in g:
    g += (
        "\n\ndependencies {\n"
        "    implementation 'androidx.biometric:biometric:1.1.0'\n"
        "}\n"
    )
    app_gradle.write_text(g)

# 5) تحقق نهائي
m = manifest.read_text()
for needle in ("REQUEST_INSTALL_PACKAGES", "POST_NOTIFICATIONS", "updateprovider",
               "UpdateFileProvider", "update_paths", "GroupedMessagingService", "USE_BIOMETRIC", 'tools:node="remove"'):
    if needle not in m:
        fail("manifest check failed: " + needle)
if "registerPlugin(AppUpdaterPlugin.class)" not in (java_dir / "MainActivity.java").read_text():
    fail("MainActivity does not register AppUpdaterPlugin")
if "firebase-messaging" not in app_gradle.read_text():
    fail("firebase-messaging dependency missing")
if "registerPlugin(NativeBiometricPlugin.class)" not in (java_dir / "MainActivity.java").read_text():
    fail("MainActivity does not register NativeBiometricPlugin")
if "androidx.biometric" not in app_gradle.read_text():
    fail("androidx.biometric dependency missing")
print("In-app updater and grouped notifications added to the Android project.")
