"""Assemble the patched APK from the ORIGINAL archive, replacing only changed entries.

resources.arsc, res/, and every untouched dex/asset stay byte-identical to
GRIT-AXIOM-Theme.apk. Replaced: the manifest, the dex files whose smali was patched
(taken from the apktool rebuild), and any asset whose decoded copy was modified.
New assets and one new dex with the feature classes are added.
Usage: python assemble.py ORIGINAL.apk APKTOOL_BUILT.apk DECODED_DIR FEATURE_DEX OUT.apk CHANGED_DEX...
"""
import pathlib
import sys
import zipfile

original, rebuilt, decoded, feature_dex, out, *changed_dex = sys.argv[1:]
decoded = pathlib.Path(decoded)
if not changed_dex:
    sys.exit("assemble: no patched dex given")

with zipfile.ZipFile(original) as src, zipfile.ZipFile(rebuilt) as reb:
    names = src.namelist()
    replacements = {"AndroidManifest.xml": reb.read("AndroidManifest.xml")}
    for dex in changed_dex:
        if dex not in names or dex not in reb.namelist():
            sys.exit(f"assemble: {dex} missing from original or rebuilt APK")
        replacements[dex] = reb.read(dex)
    # Assets: replace modified ones, add new ones.
    added = {}
    for f in sorted((decoded / "assets").rglob("*")):
        if not f.is_file():
            continue
        name = f.relative_to(decoded).as_posix()
        data = f.read_bytes()
        if name in names:
            if src.read(name) != data:
                replacements[name] = data
        else:
            added[name] = data
    for name in names:
        if name.startswith("assets/") and not (decoded / name).is_file():
            sys.exit(f"assemble: decoded asset missing: {name}")
    dex_numbers = [int(n[7:-4] or 1) for n in names if n.startswith("classes") and n.endswith(".dex") and "/" not in n]
    new_dex = f"classes{max(dex_numbers) + 1}.dex"
    added[new_dex] = open(feature_dex, "rb").read()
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
        for name, data in added.items():
            zi = zipfile.ZipInfo(name, date_time=(1981, 1, 1, 1, 1, 2))
            zi.compress_type = zipfile.ZIP_DEFLATED
            dst.writestr(zi, data)
print(f"assemble: replaced {sorted(replacements)}; added {sorted(added)}")
