"""Apply to the exact GRIT AXIOM themed Capacitor bundle, with strict match guards."""
import pathlib, sys
p=pathlib.Path(sys.argv[1]); s=p.read_text(encoding='utf-8')
needle='function xa({children:e})'; assert s.count(needle)==1 and 'const gritNotchRing=' not in s
insert='''const gritNotchRing=Qn('NotchRing');
function useGritNotchRing(loading,timer,records){
 (0,_.useEffect)(()=>{if(loading||!Zn.isNativePlatform())return;let active=true;
 const sync=()=>{if(!active||document.visibilityState==='hidden')return;const row=timer&&records.find(r=>r.commitmentId===timer.commitmentId&&r.date===timer.dayDate);
 const payload=row?{status:timer.status,targetSeconds:row.targetSeconds,baseSeconds:(Number(timer.baselineSeconds)||0)+(Number(timer.accumulatedSeconds)||0),runStartedAt:timer.runStartedAt??0}:{status:'idle'};
 gritNotchRing.sync(payload).catch(()=>{});};
 sync(); document.addEventListener('visibilitychange',sync);window.addEventListener('grit-notch-change',sync);
 return()=>{active=false;document.removeEventListener('visibilitychange',sync);window.removeEventListener('grit-notch-change',sync);};
 },[loading,timer,records]);
}
function GritNotchRingSettings(){
 const [state,setState]=(0,_.useState)(null),[error,setError]=(0,_.useState)('');
 (0,_.useEffect)(()=>{let live=true;const read=()=>gritNotchRing.getState().then(v=>{if(live)setState(v)}).catch(()=>{if(live)setError('Ring unavailable on this build.');});read();document.addEventListener('visibilitychange',read);return()=>{live=false;document.removeEventListener('visibilitychange',read);};},[]);
 async function toggle(on){try{setError('');const v=await gritNotchRing.setEnabled({enabled:on});setState(v);window.dispatchEvent(new Event('grit-notch-change'));}catch(e){setError('Could not change ring setting.');}}
 return (0,F.jsxs)('section',{className:'lens settings-section',children:[(0,F.jsx)('div',{className:'lens-head',children:(0,F.jsx)('h2',{className:'label',children:'Focus pill'})}),(0,F.jsxs)('div',{className:'settings-row',children:[(0,F.jsx)('span',{className:'settings-row-label',children:'Show focus pill'}),(0,F.jsxs)('label',{className:'settings-switch',children:[(0,F.jsx)('input',{type:'checkbox',role:'switch','aria-label':'Show focus pill',checked:!!state?.enabled,disabled:!state,onChange:e=>void toggle(e.target.checked)}),(0,F.jsx)('span',{className:'settings-switch-track','aria-hidden':true})]})]}),(0,F.jsx)('p',{className:'settings-capability-note',children:'A thin green progress line floats over other apps during a timer. Drag it anywhere. Requires display over other apps permission.'}),state?.enabled&&!state.permission&&(0,F.jsx)('button',{className:'btn btn-ghost',onClick:()=>void toggle(true),children:'Grant overlay permission'}),error&&(0,F.jsx)('p',{role:'alert',children:error})]});
}
'''
s=s.replace(needle,insert+needle)
needle='g.current=l;let v=';assert s.count(needle)==1;s=s.replace(needle,'g.current=l;useGritNotchRing(t,l,s);let v=')
needle='(0,F.jsx)(GritInlineBlockerSettings,{})';assert s.count(needle)==1;s=s.replace(needle,needle+', (0,F.jsx)(GritNotchRingSettings,{})')
p.write_text(s,encoding='utf-8')
