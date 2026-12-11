"""Apply the notch-ring native registration to an apktool-decoded GRIT-AXIOM-Theme.apk.

Edits are additive and guarded: each patch must match exactly once and is skipped
if already applied. Existing components (blocker service, plugins, providers) are untouched.
Usage: python patch_decoded.py DECODED_DIR VERSION_CODE
"""
import pathlib
import re
import sys

root = pathlib.Path(sys.argv[1])
version_code = int(sys.argv[2])


def replace_once(text, old, new, label):
    if text.count(old) != 1:
        sys.exit(f"patch_decoded: expected exactly one match for {label}, found {text.count(old)}")
    return text.replace(old, new)


# 1. Manifest: permissions + overlay foreground service.
manifest_path = root / "AndroidManifest.xml"
m = manifest_path.read_text(encoding="utf-8")
if "com.grit.app.NotchRingService" not in m:
    perms = "".join(
        f'    <uses-permission android:name="android.permission.{p}"/>\n'
        for p in ("SYSTEM_ALERT_WINDOW", "FOREGROUND_SERVICE", "FOREGROUND_SERVICE_SPECIAL_USE")
        if f'"android.permission.{p}"' not in m
    )
    m = replace_once(m, "    <application ", perms + "    <application ", "<application>")
    service = (
        '        <service android:exported="false" android:foregroundServiceType="specialUse" '
        'android:name="com.grit.app.NotchRingService">\n'
        '            <property android:name="android.app.PROPERTY_SPECIAL_USE_FGS_SUBTYPE" '
        'android:value="User-enabled live focus timer progress ring around display camera cutout"/>\n'
        "        </service>\n"
    )
    m = replace_once(m, "    </application>", service + "    </application>", "</application>")
    manifest_path.write_text(m, encoding="utf-8")

# 2. MainActivity: registerPlugin(NotchRingPlugin.class) before super.onCreate().
smali = next(root.glob("smali*/com/grit/app/MainActivity.smali"), None)
if smali is None:
    sys.exit("patch_decoded: MainActivity.smali not found")
s = smali.read_text(encoding="utf-8")
if "NotchRingPlugin" not in s:
    if ".method protected onCreate(" in s or ".method public onCreate(" in s:
        # Existing onCreate: insert the registration as the first statement.
        s, n = re.subn(
            r"(\.method (?:protected|public) onCreate\(Landroid/os/Bundle;\)V\n\s*\.locals )(\d+)\n",
            lambda mo: f"{mo.group(1)}{max(1, int(mo.group(2)))}\n\n"
            "    const-class v0, Lcom/grit/app/NotchRingPlugin;\n\n"
            "    invoke-virtual {p0, v0}, Lcom/grit/app/MainActivity;->registerPlugin(Ljava/lang/Class;)V\n",
            s,
            count=1,
        )
        if n != 1:
            sys.exit("patch_decoded: could not patch existing onCreate")
    else:
        s += """

# virtual methods
.method protected onCreate(Landroid/os/Bundle;)V
    .locals 1

    const-class v0, Lcom/grit/app/NotchRingPlugin;

    invoke-virtual {p0, v0}, Lcom/grit/app/MainActivity;->registerPlugin(Ljava/lang/Class;)V

    invoke-super {p0, p1}, Lcom/getcapacitor/BridgeActivity;->onCreate(Landroid/os/Bundle;)V

    return-void
.end method
"""
    smali.write_text(s, encoding="utf-8")

# 3. Version code bump so the build installs as an update (same package id).
yml_path = root / "apktool.yml"
y = yml_path.read_text(encoding="utf-8")
y, n = re.subn(r"(\n\s+versionCode: )'?(\d+)'?", lambda mo: f"{mo.group(1)}{max(version_code, int(mo.group(2)))}", y, count=1)
if n != 1:
    sys.exit("patch_decoded: versionCode not found in apktool.yml")
yml_path.write_text(y, encoding="utf-8")
print("patch_decoded: manifest, MainActivity and versionCode patched")
