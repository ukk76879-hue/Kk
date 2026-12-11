"""Assemble the patched APK from the ORIGINAL archive, replacing only changed entries.

resources.arsc, res/, native libs and every untouched dex/asset stay byte-identical to
GRIT-AXIOM-Theme.apk. Only the manifest, the MainActivity dex, the themed JS bundle and a
new dex with the notch-ring classes differ.
Usage: python assemble.py ORIGINAL.apk APKTOOL_BUILT.apk PATCHED_JS NOTCH_DEX OUT_UNSIGNED.apk
"""
import sys
import zipfile

original, rebuilt, patched_js, notch_dex, out = sys.argv[1:6]
JS = "assets/public/assets/index-grit-axiom-polish.js"
MAIN_ACTIVITY_DEX = "classes8.dex"

with zipfile.ZipFile(original) as src, zipfile.ZipFile(rebuilt) as reb:
    names = src.namelist()
    if JS not in names or MAIN_ACTIVITY_DEX not in names:
        sys.exit("assemble: original APK layout is unexpected")
    if b"Lcom/grit/app/MainActivity;" not in src.read(MAIN_ACTIVITY_DEX):
        sys.exit(f"assemble: MainActivity is not in {MAIN_ACTIVITY_DEX}")
    rebuilt_main = next(
        (n for n in reb.namelist() if n.endswith(".dex") and b"Lcom/grit/app/NotchRingPlugin;" in reb.read(n)
         and b"Lcom/grit/app/MainActivity;" in reb.read(n)),
        None,
    )
    if rebuilt_main is None:
        sys.exit("assemble: patched MainActivity dex not found in rebuilt APK")
    dex_numbers = [int(n[7:-4] or 1) for n in names if n.startswith("classes") and n.endswith(".dex") and "/" not in n]
    new_dex = f"classes{max(dex_numbers) + 1}.dex"
    replacements = {
        "AndroidManifest.xml": reb.read("AndroidManifest.xml"),
        MAIN_ACTIVITY_DEX: reb.read(rebuilt_main),
        JS: open(patched_js, "rb").read(),
    }
    with zipfile.ZipFile(out, "w") as dst:
        for info in src.infolist():
            if info.filename.startswith("META-INF/") and info.filename.upper().endswith((".SF", ".RSA", ".DSA", ".EC", "MANIFEST.MF")):
                continue  # old v1 signature material, if any
            data = replacements.get(info.filename)
            if data is None:
                data = src.read(info.filename)
            zi = zipfile.ZipInfo(info.filename, date_time=info.date_time)
            zi.compress_type = info.compress_type
            zi.external_attr = info.external_attr
            dst.writestr(zi, data)
        zi = zipfile.ZipInfo(new_dex, date_time=(1981, 1, 1, 1, 1, 2))
        zi.compress_type = zipfile.ZIP_DEFLATED
        dst.writestr(zi, open(notch_dex, "rb").read())
print(f"assemble: wrote {out} (notch dex as {new_dex})")
