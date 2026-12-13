import { ArrowLeft, Download, FileArchive, FolderOpen, UploadCloud } from 'lucide-react'
import { useEffect, useState } from 'react'
import { getCurrentWindow } from '@tauri-apps/api/window'
import { api, desktop, loaderName, loaders, pick } from '../services/launcher'
import { perform, useLauncher } from '../stores/launcher'
import { PageHeading, Select } from '../components/ui'

type Preview = { name: string; version: string; loader: string; loaderVersion: string; kind: string; description?: string }
export default function ImportInstance() {
  const go = useLauncher(s => s.go)
  const [source,setSource] = useState('')
  const [info,setInfo] = useState<Preview>()
  const [busy,setBusy] = useState(false)
  async function preview(path: string) {
    setBusy(true)
    const result = await perform(() => api<Preview>('previewImport',{ path }),undefined,false)
    if (result) { setSource(path); setInfo(result) }
    setBusy(false)
  }
  useEffect(() => {
    if (!desktop) return
    const cleanup = getCurrentWindow().onDragDropEvent(({ payload }) => { if (payload.type === 'drop' && payload.paths[0]) void preview(payload.paths[0]) })
    return () => { void cleanup.then(fn => fn()) }
  }, [])
  const choose = async (folder: boolean) => { const path = await pick(folder?'Minecraft installation':'Instance archive',folder?undefined:['mrpack','zip'],folder); if (path) await preview(path) }
  const start = async () => {
    if (!info) return
    const id = await perform(() => api<string>('import',{ path:source,name:info.name,gameVersion:info.version,loader:info.loader,loaderVersion:info.loaderVersion }))
    if (id) go('downloads')
  }
  return <><PageHeading title="Import Instance" subtitle="Bring an existing setup into Eclipe Client." icon={<FolderOpen/>} actions={<button className="btn" onClick={() => go('instances')}><ArrowLeft size={16}/> Instances</button>}/>
    <div className="panel drop-area"><UploadCloud size={38}/><h2>{busy ? 'Reading instance…' : 'Drop an archive or installation folder here'}</h2><p className="muted">Modrinth, CurseForge, Prism, MultiMC, Eclipe backups and Minecraft folders</p><div className="actions"><button className="btn primary" onClick={() => void perform(() => choose(false),undefined,false)}><FileArchive size={17}/> Choose archive</button><button className="btn" onClick={() => void perform(() => choose(true),undefined,false)}><FolderOpen size={17}/> Choose folder</button></div></div>
    {info && <section className="panel form-stack"><div className="section-head"><h2>Import preview</h2><span className="meta-pill">{info.kind}</span></div><p className="muted wrap">{source}</p><div className="form-grid"><label>Instance name<input value={info.name || ''} onChange={e => setInfo({ ...info,name:e.target.value })}/></label><label>Minecraft version<input value={info.version || ''} onChange={e => setInfo({ ...info,version:e.target.value })} placeholder="Official version ID"/></label><label>Loader<Select value={info.loader} onChange={e => setInfo({ ...info,loader:e.target.value,loaderVersion:'' })}>{loaders.map(i => <option value={i} key={i}>{loaderName(i)}</option>)}</Select></label>{info.loader !== 'vanilla' && <label>Loader version<input value={info.loaderVersion || ''} onChange={e => setInfo({ ...info,loaderVersion:e.target.value })}/></label>}</div><div className="actions"><button className="btn primary" disabled={!info.name || !info.version || info.loader!=='vanilla'&&!info.loaderVersion} onClick={() => void start()}><Download size={17}/> Import Instance</button></div></section>}
  </>
}
