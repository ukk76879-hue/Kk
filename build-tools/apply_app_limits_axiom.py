#!/usr/bin/env python3
"""AXIOM-theme adaptation of app-limits/apply_app_limits.py.

The upstream script targets GRIT-Pearl-Layout (a `GritShieldScreen` section). This build is
the AXIOM theme, which has no Shield screen: its blocker switches live on the Settings screen.
Per the patch README ("If anchors differ, adapt changes manually ... preserve the notch ring"),
this script inserts the same UI (app-limits-ui.js, unmodified) next to the existing blocker
and focus-pill settings, adds the same reset-hour sync effect, and links the same CSS.
Run after patch_bundle.py. Guarded: every anchor must match exactly once; idempotent.
Usage: python apply_app_limits_axiom.py DECODED_DIR
"""
import pathlib
import re
import sys

root = pathlib.Path(sys.argv[1])
src = pathlib.Path(__file__).resolve().parent.parent / "app-limits"
web = root / "assets/public"
index = web / "index.html"
html = index.read_text(encoding="utf-8")
m = re.search(r'<script\b[^>]*type="module"[^>]*src="([^"]+)"', html)
if not m:
    sys.exit("apply_app_limits_axiom: main module missing")
bundle = web / "assets" / m[1].split("/")[-1]
s = bundle.read_text(encoding="utf-8")


def rep(old, new):
    global s
    if s.count(old) != 1:
        sys.exit(f"apply_app_limits_axiom: anchor mismatch ({s.count(old)}): {old[:120]}")
    s = s.replace(old, new, 1)


if "function GritAppLimits()" not in s:
    if "function GritNotchRingSettings(){" not in s:
        sys.exit("apply_app_limits_axiom: run patch_bundle.py (focus pill) first")
    # Module-scope definitions, beside the other GRIT native-plugin settings components.
    rep("function GritNotchRingSettings(){", (src / "app-limits-ui.js").read_text(encoding="utf-8") + "\nfunction GritNotchRingSettings(){")
    # Render after the existing blocker switches and focus-pill toggle on the Settings screen.
    rep("(0,F.jsx)(GritNotchRingSettings,{})", "(0,F.jsx)(GritNotchRingSettings,{}),(0,F.jsx)(GritAppLimits,{})")
    # Same reset-hour sync as upstream (anchor identical in AXIOM and Pearl bundles).
    rep(
        "function Po(){let{loading:e}=_a(),{settings:t}=ya();return Ca()",
        "function Po(){let{loading:e}=_a(),{settings:t}=ya();(0,_.useEffect)(()=>{if(!e&&Number.isInteger(t.dailyResetHour))gritAppLimits.setResetHour({hour:t.dailyResetHour}).catch(()=>{});},[e,t.dailyResetHour]);return Ca()",
    )
    bundle.write_text(s, encoding="utf-8")

css_href = m[1].rsplit("/", 1)[0] + "/grit-app-limits.css"
if "GRIT APP LIMITS ASSETS" not in html:
    if html.count("</head>") != 1:
        sys.exit("apply_app_limits_axiom: </head> anchor mismatch")
    html = html.replace("</head>", f'<!-- GRIT APP LIMITS ASSETS -->\n<link rel="stylesheet" href="{css_href}">\n</head>', 1)
    index.write_text(html, encoding="utf-8")
(web / "assets/grit-app-limits.css").write_bytes((src / "app-limits.css").read_bytes())
print("apply_app_limits_axiom: app limits UI added to Settings")
