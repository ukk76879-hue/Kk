#!/usr/bin/env python3
"""Merge manifest, Capacitor registration and accessibility lifecycle hooks into APKTool decoded GRIT.
Requires compiled AppLimits classes to be disassembled and added separately before building.
"""
import argparse,json,re,xml.etree.ElementTree as ET
from pathlib import Path
p=argparse.ArgumentParser();p.add_argument('decoded',type=Path);a=p.parse_args();root=a.decoded
ns='http://schemas.android.com/apk/res/android';ET.register_namespace('android',ns);A='{'+ns+'}'
manifest=root/'AndroidManifest.xml';tree=ET.parse(manifest);r=tree.getroot()
if r.get('package')!='com.grit.app':raise SystemExit('Unexpected package')
services=[s for s in r.findall('./application/service') if s.get(A+'name','') in ('.DistractionBlocker','com.grit.app.DistractionBlocker')]
if len(services)!=1:raise SystemExit('Existing blocker service not found')
if not any(x.get(A+'name')=='android.permission.PACKAGE_USAGE_STATS' for x in r.findall('uses-permission')):r.insert(0,ET.Element('uses-permission',{A+'name':'android.permission.PACKAGE_USAGE_STATS'}))
q=r.find('queries')
if q is None:q=ET.Element('queries');r.insert(0,q)
for cat in ('android.intent.category.LAUNCHER','android.intent.category.HOME'):
 if not any(i.find('action') is not None and i.find('action').get(A+'name')=='android.intent.action.MAIN' and any(c.get(A+'name')==cat for c in i.findall('category')) for i in q.findall('intent')):
  i=ET.SubElement(q,'intent');ET.SubElement(i,'action',{A+'name':'android.intent.action.MAIN'});ET.SubElement(i,'category',{A+'name':cat})
plugins=root/'assets/capacitor.plugins.json';j=json.loads(plugins.read_text());klass='com.grit.app.AppLimitsPlugin'
if not any(x.get('classpath')==klass for x in j):j.append({'pkg':'grit-app-limits','classpath':klass})
files=list(root.glob('smali*/com/grit/app/DistractionBlocker.smali'))
if len(files)!=1:raise SystemExit('Expected exactly one blocker class')
f=files[0];s=f.read_text()
for method,hook in [('onServiceConnected','attach'),('onDestroy','detach')]:
 call=f'    invoke-static {{p0}}, Lcom/grit/app/AppLimits;->{hook}(Landroid/accessibilityservice/AccessibilityService;)V'
 if call in s:continue
 pattern=rf'(?m)^\.method[^\n]*\b{method}\(\)V\s*\n[\s\S]*?^\.end method'
 m=re.search(pattern,s)
 if m:
  body=m.group();regs=re.search(r'(?m)^\s*\.(locals|registers)\s+\d+\s*$',body)
  if not regs:raise SystemExit('Unrecognized lifecycle method: '+method)
  body=body[:regs.end()]+'\n'+call+'\n'+body[regs.end():];s=s[:m.start()]+body+s[m.end():]
 else:
  visibility="public" if method=="onDestroy" else "protected"
  s+=f'\n.method {visibility} {method}()V\n    .locals 0\n    invoke-super {{p0}}, Landroid/accessibilityservice/AccessibilityService;->{method}()V\n{call}\n    return-void\n.end method\n'
# All checks passed; write changes. Do not replace other native methods or services.
tree.write(manifest,encoding='utf-8',xml_declaration=True);plugins.write_text(json.dumps(j,indent=2));f.write_text(s)
print('Lifecycle and plugin hooks installed. Add compiled native classes before APKTool build.')
