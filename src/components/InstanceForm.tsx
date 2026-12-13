import { useEffect, useState } from 'react'
import { FolderOpen, ImagePlus, Shuffle } from 'lucide-react'
import { api, date, loaderName, loaders, pick } from '../services/launcher'
import { perform, useLauncher } from '../stores/launcher'
import type { Instance, Loader, Manifest } from '../types'
import { InstanceIcon, Loading, Select } from './ui'

export const newInstance: Instance = {
  id:'',name:'',description:'',version:'',loader:'vanilla',loaderVersion:'',color:'#8b5cf6',icon:'',background:'',group:'',favorite:false,created:0,lastPlayed:0,playtime:0,customDirectory:'',minRam:0,maxRam:0,java:'',jvm:'',width:0,height:0,fullscreen:null,installed:false,
}
export function InstanceAppearance({ value, change }: { value: Instance; change: (patch: Partial<Instance>) => void }) {
  const colors = ['#8b5cf6','#3b82f6','#35bfa3','#ef628e','#f6b94d','#b8b8c7']
  async function choose(key: 'icon' | 'background') {
    const path = await pick('Instance image',['png','jpg','jpeg','webp'])
    if (path) { const image = await api<string>('image',{ path }); change({ [key]: image }) }
  }
  return <div className="form-stack"><div className="appearance-row"><InstanceIcon entry={value} size={76}/><div className="form-stack"><div className="actions"><button className="btn small" onClick={() => void perform(() => choose('icon'),undefined,false)}><ImagePlus size={15}/> Upload icon</button><button className="btn small" onClick={() => change({ color: colors[(colors.indexOf(value.color)+1+Math.floor(Math.random()*(colors.length-1)))%colors.length], icon:'' })}><Shuffle size={15}/> Randomize</button><button className="btn small ghost" onClick={() => change({ icon:'',color:'#8b5cf6' })}>Reset icon</button></div><div className="swatches">{colors.map(color => <button aria-label={`Set icon color ${color}`} className={color === value.color ? 'selected' : ''} key={color} style={{ background:color }} onClick={() => change({ color,icon:'' })}/>)}<input title="Custom icon color" type="color" value={value.color || '#8b5cf6'} onChange={e => change({ color:e.target.value })}/></div></div></div>
    <label>Instance name<input value={value.name} onChange={e => change({ name:e.target.value })} maxLength={80} placeholder="Survival, creative, modded…"/></label>
    <label>Description<textarea rows={3} value={value.description} onChange={e => change({ description:e.target.value })} maxLength={8000}/></label>
    <label>Group<input placeholder="Optional" value={value.group} onChange={e => change({ group:e.target.value })} maxLength={80}/></label>
    <div className="actions"><button className="btn small" onClick={() => void perform(() => choose('background'),undefined,false)}><ImagePlus size={15}/> {value.background ? 'Change background' : 'Upload background'}</button>{value.background && <button className="btn small ghost" onClick={() => change({ background:'' })}>Clear</button>}</div>
  </div>
}
export function VersionPicker({ value, change }: { value: Instance; change: (patch: Partial<Instance>) => void }) {
  const [manifest,setManifest] = useState<Manifest>()
  const [filter,setFilter] = useState('release')
  const [error,setError] = useState('')
  const [query,setQuery] = useState('')
  const installed = useLauncher(s => s.data?.instances) ?? []
  const load = () => { setError(''); void api<Manifest>('versions').then(setManifest).catch(e => setError(String(e))) }
  useEffect(load, [])
  if (error) return <div className="notice error">{error}<button className="btn small" onClick={load}>Retry</button></div>
  if (!manifest) return <Loading label="Loading official Minecraft versions"/>
  const items = manifest.versions.filter(v => {
    if (!v.id.toLowerCase().includes(query.toLowerCase())) return false
    switch (filter) {
      case 'latest': return v.id === manifest.latest.release
      case 'release': return v.type === 'release'
      case 'snapshot': return v.type === 'snapshot'
      case 'older': return v.type.startsWith('old') || v.type === 'release' && /^1\.(?:[0-9]|1[0-6])(?:\.|$)/.test(v.id)
      case 'installed': return installed.some(i => i.installed && i.version === v.id)
      default: return true
    }
  }).slice(0,250)
  return <div className="form-stack"><div className="form-grid"><label>Version filter<Select value={filter} onChange={e => setFilter(e.target.value)}><option value="latest">Latest release</option><option value="release">Release versions</option><option value="snapshot">Snapshots</option><option value="older">Older versions</option><option value="installed">Installed versions</option><option value="all">All official versions</option></Select></label><label>Find a version<input value={query} placeholder={manifest.latest.release} onChange={e => setQuery(e.target.value)}/></label></div>
    <div className="option-list" aria-label="Minecraft versions">{items.length ? items.map(v => <button key={v.id} className={`option-row ${v.id === value.version ? 'selected' : ''}`} onClick={() => change({ version:v.id, loaderVersion:'' })}><strong>{v.id}</strong><span>{v.id === manifest.latest.release ? 'Latest release' : v.type.replace('_',' ')}</span><time>{date(Date.parse(v.releaseTime)/1000)}</time></button>) : <p className="muted">No versions match these filters.</p>}</div></div>
}
export function LoaderPicker({ value, change }: { value: Instance; change: (patch: Partial<Instance>) => void }) {
  const [options,setOptions] = useState<Loader[]>([])
  const [busy,setBusy] = useState(false)
  const [error,setError] = useState('')
  const [filter,setFilter] = useState('stable')
  const [reload,setReload] = useState(0)
  useEffect(() => {
    let valid = true
    setOptions([]); setError('')
    if (!value.version || value.loader === 'vanilla') { setBusy(false); return }
    setBusy(true)
    void api<Loader[]>('loaders',{ game:value.version,loader:value.loader }).then(list => { if (valid) setOptions(list) }).catch(e => { if (valid) setError(String(e)) }).finally(() => { if (valid) setBusy(false) })
    return () => { valid = false }
  }, [value.version,value.loader,reload])
  const filtered = options.filter(v => filter === 'stable' ? v.stable : filter === 'beta' ? !v.stable : true)
  return <div className="form-stack"><div className="chip-row">{loaders.map(loader => <button className={`chip ${value.loader === loader ? 'selected' : ''}`} key={loader} onClick={() => change({ loader,loaderVersion:'' })}>{loaderName(loader)}</button>)}</div>
    {value.loader === 'vanilla' ? <p className="muted">Use Mojang’s official client and libraries.</p> : busy ? <Loading label="Checking loader compatibility"/> : error ? <div className="notice error">{error}<button className="btn small" onClick={() => setReload(v => v+1)}>Retry</button></div> : <>
      <div className="actions"><button disabled={!options.length} className="btn small" onClick={() => change({ loaderVersion: (options.find(v => v.recommended) || options.find(v => v.stable) || options[0])?.id || '' })}>Recommended</button><button disabled={!options.length} className="btn small" onClick={() => change({ loaderVersion:options[0]?.id || '' })}>Latest</button><Select aria-label="Loader stability" value={filter} onChange={e => setFilter(e.target.value)}><option value="stable">Stable</option><option value="beta">Beta</option><option value="all">All releases</option></Select></div>
      <div className="option-list">{filtered.length ? filtered.slice(0,150).map(v => <button className={`option-row ${v.id===value.loaderVersion?'selected':''}`} key={v.id} onClick={() => change({ loaderVersion:v.id })}><strong>{v.id}</strong><span>{v.recommended ? 'Recommended' : v.stable ? 'Stable' : 'Beta'}</span></button>) : <p className="muted">No matching {loaderName(value.loader)} builds for Minecraft {value.version}.</p>}</div>
    </>}
  </div>
}
export function InstanceAdvanced({ value, change, custom = false }: { value: Instance; change: (patch: Partial<Instance>) => void; custom?: boolean }) {
  const s = useLauncher(x => x.data?.settings)
  async function chooseJava() { const path = await pick('Choose java.exe',['exe']); if (path) change({ java:path }) }
  async function chooseDir() { const path = await pick('Choose an empty game directory',undefined,true); if (path) change({ customDirectory:path }) }
  return <div className="form-stack"><div className="form-grid">
    {([['minRam','Minimum RAM (MB)',s?.minRam],['maxRam','Maximum RAM (MB)',s?.maxRam],['width','Game width',s?.width],['height','Game height',s?.height]] as const).map(([key,label,placeholder]) => <label key={key}>{label}<input type="number" min={0} value={value[key] || ''} placeholder={String(placeholder || 'Default')} onChange={e => change({ [key]:Number(e.target.value) })}/></label>)}
    <label>Fullscreen<Select value={value.fullscreen==null?'default':String(value.fullscreen)} onChange={e => change({ fullscreen:e.target.value==='default'?null:e.target.value==='true' })}><option value="default">Use launcher default</option><option value="true">On</option><option value="false">Off</option></Select></label>
  </div><label>Java runtime<div className="input-action"><input value={value.java} onChange={e => change({ java:e.target.value })} placeholder="Automatic / launcher default"/><button className="btn" onClick={() => void perform(chooseJava,undefined,false)}><FolderOpen size={16}/> Browse</button></div></label>
    <label>JVM arguments<input value={value.jvm} onChange={e => change({ jvm:e.target.value })} placeholder="Use launcher defaults"/></label>
    {custom && <label>Custom game directory<div className="input-action"><input readOnly value={value.customDirectory} placeholder="Use Eclipe’s isolated instance directory"/><button className="btn" onClick={() => void perform(chooseDir,undefined,false)}><FolderOpen size={16}/></button>{value.customDirectory && <button className="btn" onClick={() => change({ customDirectory:'' })}>Reset</button>}</div></label>}
  </div>
}
