import { ArrowLeft, Box, Clipboard, Download, Ellipsis, FileText, Folder, FolderOpen, Image, Plus, RefreshCw, Trash2, Upload } from 'lucide-react'
import { useEffect, useState } from 'react'
import { listen } from '@tauri-apps/api/event'
import { getCurrentWindow } from '@tauri-apps/api/window'
import { api, bytes, categories, currentJob, date, duration, loaderName, pick, saveAt } from '../services/launcher'
import { perform, useLauncher } from '../stores/launcher'
import type { FileEntry, Installed, Instance, ProjectVersion } from '../types'
import { Confirm, Empty, InstanceIcon, Loading, Modal, Progress, SearchBox, Select } from '../components/ui'
import { PlayButton } from '../components/instances'
import { InstanceAdvanced, InstanceAppearance } from '../components/InstanceForm'
import { InstanceMenu } from './Instances'
import BrowseContent from './BrowseContent'

const tabs = ['Content','Files','Worlds','Logs','Overview','Screenshots','Settings'] as const
const sodiumProject = { id: 'AANobbMI', title: 'Sodium', kind: 'mod' }
type Tab = typeof tabs[number]
type Info = { directory: string; size: number; content: number }
async function fileAction<T=void>(id: string, operation: string, path = '', extra = {}) { return api<T>('fileAction',{ id,operation,path,...extra }) }

function ContentPanel({ entry }: { entry: Instance }) {
  const notify = useLauncher(s => s.notify)
  const jobs = useLauncher(s => s.jobs)
  const [items,setItems] = useState<Installed[]>([])
  const [filter,setFilter] = useState('all')
  const [search,setSearch] = useState('')
  const [browsing,setBrowsing] = useState<'content' | 'sodium' | null>(null)
  const [updates,setUpdates] = useState<Record<string,ProjectVersion>>({})
  const [checking,setChecking] = useState(false)
  const [remove,setRemove] = useState<Installed>()
  const [deploy,setDeploy] = useState<{ item: Installed; worlds: FileEntry[]; world: string }>()
  const refresh = () => void perform(() => api<Installed[]>('contents',{ id:entry.id }).then(setItems),undefined,false)
  const active = jobs.find(j => j.instance===entry.id && currentJob(j.status))
  const canAddSodium = entry.loader === 'fabric' && entry.version === '1.21.11'
    && !items.some(item => item.project === sodiumProject.id || /^sodium(?:[-_.]|$)/i.test(item.title))
  useEffect(refresh,[entry.id,active?.id])
  const shown = items.filter(i => (filter === 'all' || i.category === filter) && i.title.toLowerCase().includes(search.toLowerCase()))
  const upload = async (path?: string) => {
    const chosen = path || await pick('Choose content file', filter === 'all' ? ['jar','zip'] : filter === 'mod' ? ['jar'] : ['zip'])
    if (!chosen) return
    const targetCategory = filter === 'all' ? (chosen.toLowerCase().endsWith('.jar') ? 'mod' : 'resourcepack') : filter
    await api('uploadContent',{ id:entry.id,category:targetCategory,path:chosen })
    notify('File added. Check compatibility with this instance before playing.','info'); refresh()
  }
  useEffect(() => {
    const listener = getCurrentWindow().onDragDropEvent(({ payload }) => { if (payload.type==='drop' && payload.paths[0]) void perform(() => upload(payload.paths[0]),undefined,false) })
    return () => { void listener.then(fn => fn()) }
  }, [entry.id,filter])
  const check = async () => {
    setChecking(true)
    const result: Record<string,ProjectVersion> = {}
    for (const item of shown.filter(i => i.project)) {
      const versions = await perform(() => api<ProjectVersion[]>('projectVersions',{ id:item.project,instance:entry.id,category:item.category }),undefined,false)
      const v = versions?.find(v => v.version_type==='release') || versions?.[0]
      if (v && v.id!==item.versionId) result[item.id]=v
    }
    setUpdates(result); setChecking(false)
    if (!Object.keys(result).length) notify('No compatible updates found','info')
  }
  async function updateItems(targets: Installed[]) {
    for (const item of targets) {
      const version = updates[item.id]
      if (!version) continue
      const key = await api<string>('install',{ id:entry.id,project:item.project,version:version.id })
      for (;;) {
        await new Promise(res => setTimeout(res,350))
        const { jobs } = useLauncher.getState()
        const job = jobs.find(j => j.id===key)
        if (job && !currentJob(job.status)) {
          if (job.status!=='completed') throw new Error(job.error || 'Update interrupted')
          break
        }
      }
    }
    refresh(); setUpdates({})
  }
  if (browsing) {
    return <section className="panel form-stack"><BrowseContent targetInstance={entry}
      initialCategory={browsing === 'sodium' || filter === 'all' ? 'mod' : filter as keyof typeof categories}
      initialInstall={browsing === 'sodium' ? sodiumProject : undefined}
      onBack={() => { setBrowsing(null); refresh() }}/></section>
  }
  const contentTabs: [string, string][] = [['all', 'All'], ['mod', 'Mods'], ['resourcepack', 'Resource Packs'], ['shader', 'Shaders'], ['datapack', 'Data Packs']]
  const hasFlashback = items.some(i => i.project === '4das1Fjq' || i.title.toLowerCase().includes('flashback') || i.file.toLowerCase().includes('flashback'))
  return <section className="panel form-stack"><div className="section-head"><div><h2>Installed content</h2><p>{items.length} files</p></div><div className="actions">
    {entry.loader === 'fabric' && (hasFlashback
      ? <button className="btn small" onClick={()=>void perform(()=>fileAction(entry.id,'open','flashback'),undefined,false)}><FolderOpen size={15}/> Replays</button>
      : <button className="btn small" disabled={!!active} onClick={()=>void perform(()=>api('install',{ id:entry.id,project:'4das1Fjq',version:'' }),'Installing Flashback Replay…')}><Download size={15}/> Add Flashback</button>)}
    {canAddSodium && <button className="btn small" disabled={!!active} onClick={()=>setBrowsing('sodium')}><Download size={15}/> Add Sodium</button>}
    <button className="btn small" onClick={()=>void perform(()=>upload(),undefined,false)}><Upload size={15}/> Upload file</button><button className="btn primary small" onClick={()=>setBrowsing('content')}>Browse Content</button>
  </div></div>
    <div className="tabs" aria-label="Content filters">{contentTabs.map(([key,label])=><button key={key} className={filter===key?'selected':''} onClick={()=>setFilter(key)}>{label}</button>)}</div>
    <div className="filter-bar"><SearchBox value={search} onChange={setSearch} placeholder="Search installed content"/><button className="btn small" disabled={checking || !!active} onClick={()=>void check()}><RefreshCw size={15}/> {checking?'Checking…':'Check updates'}</button>{Object.keys(updates).length>0&&<button className="btn small" disabled={!!active} onClick={()=>void perform(()=>updateItems(shown),'Updates installed',false)}>Update all</button>}</div>
    <p className="muted">Uploaded mods and packs need a compatible game version. Deploy an enabled data pack to the world that will use it.</p>
    {shown.length?shown.map(item=><div className="resource-row" key={item.id}><span className="row-icon">{item.icon?<img src={item.icon} alt=""/>:<Box size={18}/>}</span><div className="row-description"><strong>{item.title} {filter==='all'&&<span className="meta-pill">{categories[item.category as keyof typeof categories] ?? item.category}</span>}</strong><span>{item.version || 'Local file'} · {bytes(item.size)} {updates[item.id]&&`· Update ${updates[item.id].version_number}`}</span></div><button className="btn small" disabled={!!active} onClick={()=>void perform(async()=>{await api('toggleContent',{ id:entry.id,path:item.file });refresh()},undefined,false)}>{item.enabled?'Disable':'Enable'}</button>{updates[item.id]&&<button className="btn small" disabled={!!active} onClick={()=>void perform(()=>updateItems([item]),'Content updated',false)}>Update</button>}<button className="icon-btn" title="Open content folder" onClick={()=>void perform(()=>fileAction(entry.id,'open',item.file),undefined,false)}><FolderOpen size={16}/></button><button className="icon-btn danger-text" title="Delete content" onClick={()=>setRemove(item)}><Trash2 size={16}/></button></div>):<Empty title="No content here yet" text="Drop a compatible file or browse Modrinth."/>}
    {filter==='datapack'&&shown.some(item=>item.enabled)&&<div className="actions">{shown.filter(item=>item.enabled).map(item=><button className="btn small" key={item.id} disabled={!!active} onClick={()=>void perform(async()=>{
      const worlds=(await api<FileEntry[]>('fileList',{ id:entry.id,path:'saves' })).filter(row=>row.directory)
      setDeploy({ item,worlds,world:worlds[0]?.name || '' })
    },undefined,false)}>Deploy {item.title}</button>)}</div>}
    {deploy&&<Modal title="Deploy to world" onClose={()=>setDeploy(undefined)}><div className="form-stack">
      {deploy.worlds.length ? <label>World<Select value={deploy.world} onChange={e=>setDeploy({ ...deploy,world:e.target.value })}>{deploy.worlds.map(world=><option key={world.name}>{world.name}</option>)}</Select></label> : <p className="muted">Create or import a world for this instance first.</p>}
      <div className="modal-actions"><button className="btn primary" disabled={!deploy.world} onClick={()=>void perform(async()=>{await api('deployDatapack',{ id:entry.id,path:deploy.item.file,world:deploy.world });setDeploy(undefined)},'Data pack deployed',false)}>Deploy data pack</button></div>
    </div></Modal>}
    {remove&&<Confirm title={`Delete ${remove.title}?`} text="The file will be removed from this instance." confirm="Delete file" onClose={()=>setRemove(undefined)} onConfirm={()=>void perform(async()=>{await api('removeContent',{ id:entry.id,path:remove.file });refresh()},'Content removed',false)}/>}
  </section>
}

function FilePanel({ entry, tab }: { entry: Instance; tab: 'Files'|'Worlds'|'Screenshots' }) {
  const base = tab==='Worlds'?'saves':tab==='Screenshots'?'screenshots':''
  const [dir,setDir] = useState(base)
  const [rows,setRows] = useState<FileEntry[]>([])
  const [search,setSearch] = useState('')
  const [preview,setPreview] = useState<{name:string;image:string}>()
  const [confirm,setConfirm] = useState<FileEntry>()
  const [naming,setNaming] = useState<{ path:string;mode:'create'|'rename'|'restore';name:string;source?:string }>()
  const path = (file: string) => [dir,file].filter(Boolean).join('/')
  const refresh = () => void perform(()=>api<FileEntry[]>('fileList',{ id:entry.id,path:dir }).then(setRows),undefined,false)
  useEffect(refresh,[entry.id,dir])
  const shown=rows.filter(r=>r.name.toLowerCase().includes(search.toLowerCase())&&(tab==='Worlds'?r.directory:tab==='Screenshots'?!r.directory&&/\.(png|jpg|jpeg|webp)$/i.test(r.name):r.name!=='.eclipe-instance'))
  const save=async(row:FileEntry)=>{
    const ext=tab==='Worlds'?'zip':row.name.split('.').at(-1)||'txt'
    const destination=await saveAt(tab==='Worlds'?`${row.name}.zip`:row.name,[ext])
    if (destination) await fileAction(entry.id,tab==='Worlds'?'backup':'save',path(row.name),{ destination })
  }
  return <div className="panel form-stack"><div className="section-head"><div><h2>{tab}</h2><p className="wrap">{dir || 'Instance directory'}</p></div><div className="actions"><button className="btn small" onClick={refresh}><RefreshCw size={15}/> Refresh</button><button className="btn small" onClick={()=>void perform(()=>fileAction(entry.id,'open',dir),undefined,false)}><FolderOpen size={15}/> Open folder</button>{tab==='Files'&&<><button className="btn small" onClick={()=>setNaming({ path:dir,mode:'create',name:'' })}><Plus size={15}/> Folder</button><button className="btn small" onClick={()=>void perform(async()=>{const source=await pick('Choose file');if(source){await fileAction(entry.id,'upload',dir,{ source });refresh()}},undefined,false)}><Upload size={15}/> Upload</button></>}{tab==='Worlds'&&<button className="btn small" onClick={()=>void perform(async()=>{const source=await pick('Choose world backup',['zip']);if(source)setNaming({ path:dir,mode:'restore',name:'Restored world',source })},undefined,false)}>Restore backup</button>}</div></div>
    <div className="filter-bar"><SearchBox value={search} onChange={setSearch} placeholder={`Search ${tab.toLowerCase()}`}/>{dir!==base&&<button className="btn small" onClick={()=>setDir(dir.split('/').slice(0,-1).join('/'))}><ArrowLeft size={15}/> Parent</button>}<button className="btn small" onClick={()=>void perform(async()=>navigator.clipboard.writeText(await fileAction<string>(entry.id,'path',dir)),'Path copied',false)}><Clipboard size={15}/> Copy path</button></div>
    {shown.length?<div className={tab==='Screenshots'?'screenshots-grid':'file-list'}>{shown.map(row=><div className="resource-row" key={row.name}><span className="row-icon">{row.directory?<Folder size={17}/>:tab==='Screenshots'?<Image size={18}/>:<FileText size={17}/>}</span><button className="row-description text-btn" onClick={()=>{ if (row.directory&&tab==='Files') setDir(path(row.name)); else if (tab==='Screenshots') void perform(async()=>setPreview({ name:row.name,image:await fileAction<string>(entry.id,'image',path(row.name)) }),undefined,false); else void perform(()=>fileAction(entry.id,'open',path(row.name)),undefined,false) }}><strong>{row.name}</strong><span>{row.directory?'Directory':bytes(row.size)} · {date(row.modified)}</span></button>
      {tab==='Files'?<><button className="btn small" onClick={()=>setNaming({ path:path(row.name),mode:'rename',name:row.name })}>Rename</button><button className="icon-btn" title="Copy file path" onClick={()=>void perform(async()=>navigator.clipboard.writeText(await fileAction<string>(entry.id,'path',path(row.name))),'Path copied',false)}><Clipboard size={15}/></button></>:<button className="icon-btn" title={tab==='Worlds'?'Backup or export world':'Save copy'} onClick={()=>void perform(()=>save(row),undefined,false)}><Download size={17}/></button>}
      <button className="icon-btn danger-text" title="Delete" onClick={()=>setConfirm(row)}><Trash2 size={16}/></button></div>)}</div>:<Empty title={`No ${tab.toLowerCase()} found`}/>}
    {confirm&&<Confirm title={`Delete ${confirm.name}?`} text="This will permanently remove the selected item from the game directory." confirm="Delete" onClose={()=>setConfirm(undefined)} onConfirm={()=>void perform(async()=>{await fileAction(entry.id,'delete',path(confirm.name));refresh()},'Deleted',false)}/>}
    {naming&&<Modal title={naming.mode==='rename'?'Rename file':naming.mode==='restore'?'Restore world backup':'Create folder'} onClose={()=>setNaming(undefined)}><form className="form-stack" onSubmit={e=>{e.preventDefault();void perform(async()=>{await fileAction(entry.id,naming.mode,naming.path,{ name:naming.name,source:naming.source });setNaming(undefined);refresh()},undefined,false)}}><label>Name<input autoFocus value={naming.name} onChange={e=>setNaming({ ...naming,name:e.target.value })} required/></label><div className="modal-actions"><button className="btn primary">Save</button></div></form></Modal>}
    {preview&&<Modal title={preview.name} wide onClose={()=>setPreview(undefined)}><img className="screenshot-image" src={preview.image} alt={preview.name} onDoubleClick={e=>void e.currentTarget.requestFullscreen()}/></Modal>}
  </div>
}
function Logs({ entry }: { entry: Instance }) {
  const [source,setSource]=useState('.eclipe/console.log')
  const [text,setText]=useState('')
  const [search,setSearch]=useState('')
  const [reports,setReports]=useState<FileEntry[]>([])
  const refresh=()=>{void fileAction<string>(entry.id,'text',source).then(setText).catch(()=>setText(''));void api<FileEntry[]>('fileList',{ id:entry.id,path:'crash-reports' }).then(setReports).catch(()=>setReports([]))}
  useEffect(refresh,[entry.id,source])
  useEffect(()=>{
    const off=listen<{ id:string;line:string }>('game-log',({ payload })=>{if(payload.id===entry.id&&source==='.eclipe/console.log')setText(t=>(t+'\n'+payload.line).slice(-450000))})
    return ()=>{void off.then(unlisten=>unlisten())}
  },[entry.id,source])
  return <section className="panel form-stack"><div className="section-head"><h2>Game logs</h2><div className="actions"><button className="btn small" onClick={refresh}><RefreshCw size={15}/> Refresh</button><button className="btn small" onClick={()=>void perform(()=>navigator.clipboard.writeText(text),'Logs copied',false)}><Clipboard size={15}/> Copy</button><button className="btn small" disabled={!text} onClick={()=>void perform(async()=>{const destination=await saveAt('minecraft.log',['log','txt']);if(destination)await fileAction(entry.id,'save',source,{ destination })},undefined,false)}><Download size={15}/> Export</button></div></div><div className="filter-bar"><SearchBox value={search} onChange={setSearch} placeholder="Search logs"/><Select aria-label="Log file" value={source} onChange={e=>setSource(e.target.value)}><option value=".eclipe/console.log">Launcher console (live)</option><option value="logs/latest.log">Minecraft latest.log</option>{reports.map(r=><option key={r.name} value={`crash-reports/${r.name}`}>{r.name}</option>)}</Select></div><pre className="log-view">{text?text.split('\n').filter(line=>line.toLowerCase().includes(search.toLowerCase())).slice(-3000).map((line,i)=><span key={i} className={/error|exception|fatal/i.test(line)?'error-line':/warn/i.test(line)?'warning-line':''}>{line}{'\n'}</span>):'No log output yet.'}</pre></section>
}

function SettingsTab({ entry }: { entry: Instance }) {
  const [value,setValue]=useState(entry)
  const change=(patch:Partial<Instance>)=>setValue(v=>({ ...v,...patch }))
  return <section className="two-panels"><div className="panel form-stack"><h2>Instance appearance</h2><InstanceAppearance value={value} change={change}/></div><div className="panel form-stack"><h2>Launch configuration</h2><InstanceAdvanced value={value} change={change}/><button className="btn primary" onClick={()=>void perform(()=>api('editInstance',{ instance:value }),'Instance settings saved')}>Save changes</button></div></section>
}
export default function InstanceDetails() {
  const { detail,data,jobs,go }=useLauncher()
  const entry=data?.instances.find(i=>i.id===detail)
  const [tab,setTab]=useState<Tab>('Content')
  const [info,setInfo]=useState<Info>()
  const [menu,setMenu]=useState(false)
  const job=jobs.find(j=>j.instance===detail)
  useEffect(()=>{if(entry)void api<Info>('instanceInfo',{ id:entry.id }).then(setInfo).catch(()=>setInfo(undefined))},[entry?.id,job?.status,tab])
  useEffect(()=>{if(entry&&data?.settings.showConsole&&job?.status==='running')setTab('Logs')},[job?.status,entry?.id,data?.settings.showConsole])
  if(!entry)return <Empty title="Instance unavailable" action={<button className="btn" onClick={()=>go('instances')}>Back to instances</button>}/>
  return <><button className="btn ghost small breadcrumb" onClick={()=>go('instances')}><ArrowLeft size={15}/> Instances</button><section className="instance-hero"><InstanceIcon entry={entry} size={72}/><div><h1>{entry.name}</h1><p>Minecraft {entry.version} · {loaderName(entry.loader)} {entry.loaderVersion}</p>{entry.description&&<p className="muted">{entry.description}</p>}</div><div className="actions"><PlayButton entry={entry} large/><button className="btn" aria-label="Instance menu" onClick={()=>setMenu(true)}><Ellipsis size={20}/></button></div></section>
    {job&&currentJob(job.status)&&<div className="panel compact-panel"><Progress job={job}/></div>}
    <div className="tabs" aria-label="Instance tabs">{tabs.map(key=><button key={key} className={tab===key?'selected':''} onClick={()=>setTab(key)}>{key}</button>)}</div>
    {tab==='Overview'&&<section className="two-panels"><div className="panel"><h2>Instance details</h2><dl className="facts"><dt>Version</dt><dd>{entry.version}</dd><dt>Mod loader</dt><dd>{loaderName(entry.loader)} {entry.loaderVersion}</dd><dt>Java</dt><dd>{entry.java || data?.settings.java || 'Automatic'}</dd><dt>Memory</dt><dd>{entry.minRam||data?.settings.minRam}–{entry.maxRam||data?.settings.maxRam} MB</dd><dt>Installed files</dt><dd>{info?.content ?? '—'}</dd><dt>Instance storage</dt><dd>{info ? bytes(info.size):'—'}</dd><dt>Last played</dt><dd>{date(entry.lastPlayed)}</dd><dt>Playtime</dt><dd>{duration(entry.playtime)}</dd></dl></div><div className="panel form-stack"><h2>Installation</h2><p className="muted">{entry.installed?'Minecraft has been installed for this instance.':'The launcher downloads Minecraft when this instance is installed or played.'}</p>{job&&<Progress job={job}/>}<div className="actions"><button className="btn small" disabled={!!job&&currentJob(job.status)} onClick={()=>void perform(()=>api('repair',{ id:entry.id }))}><RefreshCw size={15}/> {entry.installed?'Repair installation':'Install Minecraft'}</button><button className="btn small" onClick={()=>void perform(()=>fileAction(entry.id,'open'),undefined,false)}><FolderOpen size={15}/> Open folder</button></div></div></section>}
    {tab==='Content'&&<ContentPanel entry={entry}/>}
    {(tab==='Files'||tab==='Worlds'||tab==='Screenshots')&&<FilePanel key={tab} entry={entry} tab={tab}/>}
    {tab==='Logs'&&<Logs entry={entry}/>}
    {tab==='Settings'&&<SettingsTab entry={entry}/>}
    {menu&&<InstanceMenu entry={entry} close={()=>setMenu(false)}/>}
  </>
}
