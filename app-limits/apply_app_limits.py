#!/usr/bin/env python3
"""Add app-limits UI to the known Pearl Layout web bundle. Native plugin required."""
from pathlib import Path
import argparse,re,subprocess,tempfile,shutil
p=argparse.ArgumentParser();p.add_argument('directory',type=Path);a=p.parse_args();root=a.directory.resolve();here=Path(__file__).resolve().parent
web=next((x for x in (root/'assets/public',root/'android/app/src/main/assets/public',root/'dist-capacitor',root/'www',root/'dist',root) if (x/'index.html').is_file() and (x/'assets').is_dir()),None)
if web is None:raise SystemExit('Cannot find built web assets')
index=web/'index.html';html=index.read_text();m=re.search(r'<script\b[^>]*type="module"[^>]*src="([^"]+)"',html)
if not m:raise SystemExit('Main module missing')
bundle=web/'assets'/m[1].split('/')[-1];s=bundle.read_text()
if 'function GritAppLimits()' not in s:
 def rep(old,new):
  global s
  if s.count(old)!=1:raise SystemExit('Anchor mismatch, no files modified: '+old[:140])
  s=s.replace(old,new,1)
 rep('function GritShieldScreen(){', (here/'app-limits-ui.js').read_text()+'\nfunction GritShieldScreen(){')
 rep('(0,F.jsx)(GritInlineBlockerSettings,{})]})}function GritAccordion', '(0,F.jsx)(GritInlineBlockerSettings,{}),(0,F.jsx)(GritAppLimits,{})]})}function GritAccordion')
 rep('function Po(){let{loading:e}=_a(),{settings:t}=ya();return Ca()', 'function Po(){let{loading:e}=_a(),{settings:t}=ya();(0,_.useEffect)(()=>{if(!e&&Number.isInteger(t.dailyResetHour))gritAppLimits.setResetHour({hour:t.dailyResetHour}).catch(()=>{});},[e,t.dailyResetHour]);return Ca()')
with tempfile.TemporaryDirectory() as d:
 f=Path(d)/'bundle.mjs';f.write_text(s);subprocess.run(['node','--check',str(f)],check=True)
if 'GRIT APP LIMITS ASSETS' not in html:html=html.replace('</head>','<!-- GRIT APP LIMITS ASSETS -->\n<link rel="stylesheet" href="'+m[1].rsplit('/',1)[0]+'/grit-app-limits.css">\n</head>',1)
bundle.write_text(s);index.write_text(html);shutil.copyfile(here/'app-limits.css',web/'assets/grit-app-limits.css')
print('App limits UI added. Native integration and testing still required.')
