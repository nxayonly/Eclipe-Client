import { AppWindow, Database, ExternalLink, FolderOpen, Gamepad2, ImagePlus, Info, Palette, RefreshCw, Save, Settings as SettingsIcon, ShieldCheck, Wifi } from 'lucide-react'
import { useEffect, useState } from 'react'
import { check } from '@tauri-apps/plugin-updater'
import { api, bytes, loaderName, loaders, message, pick, saveAt } from '../services/launcher'
import { activeAccount, perform, useLauncher } from '../stores/launcher'
import { themes } from '../App'
import { Confirm, Modal, PageHeading, Select } from '../components/ui'
import type { Settings } from '../types'

type Runtime = { path:string; version:number; x64:boolean }
const tabs=[['General',AppWindow],['Appearance',Palette],['Minecraft',Gamepad2],['Network',Wifi],['Storage',Database],['Privacy',ShieldCheck],['About',Info]] as const
export default function SettingsPage(){
  const { data,go,update,notify }=useLauncher()
  const original=data?.settings
  const [value,setValue]=useState(original)
  const [tab,setTab]=useState<typeof tabs[number][0]>('General')
  const [sizes,setSizes]=useState<Record<string,number>>()
  const [runtimes,setRuntimes]=useState<Runtime[]>()
  const [scanning,setScanning]=useState(false)
  const [busy,setBusy]=useState(false)
  const [clear,setClear]=useState<'cache'|'logs'>()
  const [release,setRelease]=useState<Awaited<ReturnType<typeof check>>>()
  const [updateStatus,setUpdateStatus]=useState('')
  const [updateError,setUpdateError]=useState('')
  const [progress,setProgress]=useState('')
  const [downloaded,setDownloaded]=useState(false)
  const [notices,setNotices]=useState(false)
  useEffect(()=>{if(tab==='Storage')void perform(()=>api<Record<string,number>>('storage').then(setSizes),undefined,false)},[tab])
  useEffect(()=>() => { if (release) void release.close().catch(() => {}) }, [release])
  if(!value || !original)return null
  const settings=value
  function change(patch:Partial<Settings>){setValue(v=>v?{ ...v,...patch }:v)}
  const toggle=(key:keyof Settings,label:string)=><label className="setting-toggle" key={key}><span>{label}</span><input type="checkbox" checked={Boolean(settings[key])} onChange={e=>change({ [key]:e.target.checked })}/></label>
  const number=(key:keyof Settings,label:string,min:number,max:number)=><label key={key}>{label}<input type="number" min={min} max={max} value={Number(settings[key])} onChange={e=>change({ [key]:+e.target.value })}/></label>
  const text=(key:keyof Settings,label:string,placeholder='')=><label key={key}>{label}<input value={String(settings[key])} placeholder={placeholder} onChange={e=>change({ [key]:e.target.value })}/></label>
  const range=(key:keyof Settings,label:string,min:number,max:number,step:number)=><label key={key}>{label} <span className="muted">{String(settings[key])}</span><input type="range" value={Number(settings[key])} min={min} max={max} step={step} onChange={e=>change({ [key]:+e.target.value })}/></label>
  async function detect(){
    setScanning(true)
    const list=await perform(()=>api<Runtime[]>('java'),undefined,false)
    if(list)setRuntimes(list)
    setScanning(false)
  }
  async function updateCheck(){
    setBusy(true)
    setUpdateStatus('')
    setUpdateError('')
    setProgress('')
    setDownloaded(false)
    try{
      if(!await api<boolean>('updateConfigured')) {
        setUpdateStatus('This build has no configured update feed.')
        return
      }
      const update=await check({ timeout: 20_000 })
      if(update)setRelease(update)
      else setUpdateStatus('Eclipe Client is up to date.')
    }catch(error){setUpdateError(`Could not check for updates. ${message(error)}`)}
    finally{setBusy(false)}
  }
  async function installUpdate(){
    if(!release)return
    setBusy(true)
    setUpdateError('')
    try{
      await api('ensureUpdateIdle')
      if(!downloaded) {
        let received = 0, total = 0
        setProgress('Starting download…')
        await release.download(event=>{
          if(event.event==='Started')total=event.data.contentLength || 0
          else if(event.event==='Progress'){
            received+=event.data.chunkLength
            setProgress(`Downloading ${bytes(received)}${total ? ` / ${bytes(total)}` : ''}`)
          } else setProgress('Verifying the update signature…')
        })
        setDownloaded(true)
      }
      await api('ensureUpdateIdle')
      setProgress('Installing. Eclipe Client will reopen automatically.')
      await release.install({ restartAfterInstall: true })
    }catch(error){
      setProgress('')
      setUpdateError(message(error))
    }finally{setBusy(false)}
  }
  function dismissUpdate(){
    if(busy)return
    setRelease(undefined)
    setProgress('')
    setUpdateError('')
  }
  async function backup(){
    const destination=await saveAt('Eclipe-Backup.zip',['zip'])
    if(destination){await api('backupLauncher',{ destination });notify('Launcher backup saved','success')}
  }
  async function restore(){
    const source=await pick('Choose Eclipe backup',['zip'])
    if(source){await api('restoreLauncher',{ source });await useLauncher.getState().load();setValue(useLauncher.getState().data?.settings);notify('Backup restored','success')}
  }
  return <><PageHeading title="Settings" subtitle="Configure Eclipe Client and Minecraft defaults." icon={<SettingsIcon/>} actions={<button className="btn primary" onClick={()=>void perform(()=>update(settings,true),undefined,false)}><Save size={17}/> Save settings</button>}/>
    <div className="settings-layout"><nav aria-label="Settings categories" className="panel settings-nav">{tabs.map(([key,Icon])=><button key={key} className={`nav-item ${tab===key?'active':''}`} onClick={()=>setTab(key)}><Icon size={18}/>{key}</button>)}</nav><section className="panel form-stack settings-panel"><div className="section-head"><h2>{tab==='Privacy'?'Privacy and Security':tab}</h2></div>
      {tab==='General'&&<><div className="section-head"><div><h3>Launcher updates</h3><p className="muted">Current version: {data?.version || '1.0.4'}</p></div><button className="btn primary small" disabled={busy} onClick={()=>void updateCheck()}><RefreshCw size={15}/> {busy && !release ? 'Checking…' : 'Check for updates'}</button></div>{updateStatus && <p className="muted" role="status">{updateStatus}</p>}{!release && updateError && <p className="notice error" role="alert">{updateError}</p>}<label>Launcher language<Select value={settings.consoleLanguage} onChange={e=>change({ consoleLanguage:e.target.value })}><option>English</option></Select></label>{toggle('startWithWindows','Start with Windows')}{toggle('startMinimized','Start minimized')}{toggle('tray','Close to system tray')}{toggle('hideGame','Hide launcher when Minecraft starts')}{toggle('restoreGame','Restore launcher when Minecraft closes')}{toggle('notifications','Show launcher notifications')}{toggle('rememberInstance','Remember selected instance')}</>}
      {tab==='Appearance'&&<><label>Theme<Select value={settings.theme} onChange={e=>change({ theme:e.target.value })}>{Object.keys(themes).map(theme=><option key={theme}>{theme}</option>)}</Select></label>{settings.theme==='Custom RGB'&&<div className="form-grid">{(['primary','secondary','accent'] as const).map(key=><label key={key}>{key}<div className="input-action"><input type="color" value={settings[key]} onChange={e=>change({ [key]:e.target.value })}/><input aria-label={`${key} HEX`} maxLength={7} value={settings[key]} onChange={e=>change({ [key]:e.target.value })}/></div></label>)}</div>}
        <div className="actions"><button className="btn" onClick={()=>void perform(async()=>{const path=await pick('Choose launcher background',['png','jpg','jpeg','webp']);if(path)change({ background:await api<string>('image',{ path }) })},undefined,false)}><ImagePlus size={17}/> Background image</button>{settings.background&&<button className="btn" onClick={()=>change({ background:'' })}>Remove background</button>}</div>
        <div className="form-grid">{range('opacity','Background opacity',0,1,.05)}{range('blur','Background blur',0,30,1)}{range('animationIntensity','Animation intensity',0,2,.1)}{range('scale','Interface scale',.8,1.25,.05)}</div>{toggle('motion','Enable animations')}{toggle('compact','Compact layout')}{toggle('collapsed','Collapse sidebar')}{toggle('lowPerformance','Low-performance 3D mode')}
        <button className="btn" onClick={()=>change({ theme:'Arcanum Purple',primary:'#8b5cf6',secondary:'#6d28d9',accent:'#c084fc',background:'',opacity:.25,blur:0,motion:true,animationIntensity:1,scale:1,compact:false,collapsed:false,lowPerformance:false })}>Reset appearance</button></>}
      {tab==='Minecraft'&&<><div className="form-grid">{number('minRam','Minimum RAM (MB)',256,131072)}{number('maxRam','Maximum RAM (MB)',256,131072)}{number('width','Game width',320,16384)}{number('height','Game height',200,16384)}{text('defaultVersion','Default Minecraft version','Choose during instance creation')}<label>Default loader<Select value={settings.defaultLoader} onChange={e=>change({ defaultLoader:e.target.value })}>{loaders.map(loader=><option value={loader} key={loader}>{loaderName(loader)}</option>)}</Select></label></div>
        <label>Default Java executable<div className="input-action"><input value={settings.java} onChange={e=>change({ java:e.target.value })} placeholder="Automatic Java selection"/><button className="btn" onClick={()=>void perform(async()=>{const path=await pick('Choose java.exe',['exe']);if(path)change({ java:path })},undefined,false)}><FolderOpen size={17}/></button></div></label>
        {text('jvm','Default JVM arguments')}{toggle('lowPerformance','Low-PC / Laptop Max FPS Boost (optimizes Minecraft graphics & smooth frame pacing)')}{toggle('autoJava','Automatically detect or download Java')}{toggle('fullscreen','Launch Minecraft fullscreen')}{toggle('showConsole','Open game console when Minecraft starts')}<button className="btn" onClick={()=>void perform(()=>api('openRoot'),undefined,false)}><FolderOpen size={16}/> Open launcher data directory</button></>}
      {tab==='Network'&&<><div className="form-grid">{number('connections','Concurrent downloads',1,16)}{number('bandwidth','Download limit (bytes/sec, 0 for unlimited)',0,2147483647)}{number('timeout','Request timeout (seconds)',10,300)}{number('retries','Download retries',0,5)}</div>{text('proxy','Proxy URL','System default')}<button className="btn" onClick={()=>setClear('cache')}>Clear network cache</button></>}
      {tab==='Storage'&&<><div className="section-head"><h3>Storage usage</h3><strong>{sizes?bytes(Object.values(sizes).reduce((s,v)=>s+v,0)):'Calculating…'}</strong></div>{sizes&&<dl className="facts">{Object.entries(sizes).map(([key,size])=><div key={key}><dt>{key}</dt><dd>{bytes(size)}</dd></div>)}</dl>}
        <div className="actions"><button className="btn" onClick={()=>setClear('cache')}>Clear download cache</button><button className="btn" onClick={()=>void perform(backup,undefined,false)}>Back up launcher</button><button className="btn" onClick={()=>void perform(restore,undefined,false)}>Restore backup</button></div>
        <div className="section-head"><h3>Java runtimes</h3><button className="btn small" disabled={scanning} onClick={()=>void detect()}><RefreshCw size={15}/> {scanning?'Scanning…':'Scan runtimes'}</button></div>
        {runtimes?.map(runtime=><div className="resource-row" key={runtime.path}><div className="row-description"><strong>Java {runtime.version} {runtime.x64?'x64':'x86'}</strong><span className="wrap">{runtime.path}</span></div><button className="btn small" disabled={!runtime.x64} onClick={()=>change({ java:runtime.path })}>Use</button></div>)}</>}
      {tab==='Privacy'&&<><div className="notice"><ShieldCheck size={19}/> Microsoft tokens are stored in Windows Credential Manager. Diagnostic sharing is disabled.</div><p className="muted">{activeAccount(data)?.kind==='microsoft'?'Microsoft profile selected':activeAccount(data)?'Local offline profile selected':'No account selected'}</p><div className="actions"><button className="btn" onClick={()=>go('accounts')}>Manage accounts</button><button className="btn" onClick={()=>setClear('logs')}>Clear launcher console logs</button><button className="btn" onClick={()=>void perform(()=>api('external',{ url:'https://privacy.microsoft.com/privacystatement' }),undefined,false)}>Microsoft Privacy <ExternalLink size={15}/></button></div></>}
      {tab==='About'&&<><div className="about-brand"><img src="/logo.svg" alt=""/><div><h2>Eclipe Client</h2><p>Eclipe Arcanum · {data?.version} · Windows x64</p></div></div><p className="muted">Built with Tauri, Rust, React, Three.js and Skinview3D. Minecraft and Microsoft services are provided by their respective owners.</p><div className="actions"><button className="btn primary" disabled={busy} onClick={()=>void updateCheck()}><RefreshCw size={16}/> {busy && !release ? 'Checking…' : 'Check for updates'}</button><button className="btn" onClick={()=>setNotices(true)}>Changelog and licenses</button></div>
        {updateStatus && <p className="muted" role="status">{updateStatus}</p>}
        {!release && updateError && <p className="notice error" role="alert">{updateError}</p>}
      </>}
    </section></div>
    {clear&&<Confirm title={clear==='cache'?'Clear download cache?':'Clear launcher console logs?'} text={clear==='cache'?'Temporary downloads and metadata caches will be removed. Installed game files remain available.':'Eclipe console logs will be removed. Minecraft’s own logs stay in each game directory.'} confirm="Clear" onClose={()=>setClear(undefined)} onConfirm={()=>void perform(async()=>{await api(clear==='cache'?'clearCache':'clearLogs');setSizes(await api<Record<string,number>>('storage'))},'Cleared',false)}/>}
    {release&&<Modal title={`Update Eclipe Client to ${release.version}`} onClose={dismissUpdate}>
      {release.body && <p className="markdown-text">{release.body}</p>}
      {progress && <p className="muted" role="status">{progress}</p>}
      {updateError && <p className="notice error" role="alert">{updateError}</p>}
      <div className="modal-actions">
        <button className="btn" onClick={dismissUpdate} disabled={busy}>Later</button>
        <button className="btn primary" disabled={busy} onClick={()=>void installUpdate()}>Update and restart</button>
      </div>
    </Modal>}
    {notices&&<Modal title="Changelog and licenses" onClose={()=>setNotices(false)}><div className="form-stack"><h3>1.0.0</h3><p className="muted">Initial Eclipe Arcanum release. Includes instance management, Modrinth browsing and desktop player customization.</p><p className="muted">Eclipe Client source is licensed under MIT. Third-party dependencies retain their original licenses.</p><a className="btn" href="/licenses.txt" download="Eclipe-Third-Party-Notices.txt">Save third-party license notices</a></div></Modal>}
  </>
}
