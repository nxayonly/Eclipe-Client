import { Camera, Download, FolderOpen, Image, RefreshCw, Trash2 } from 'lucide-react'
import { useEffect, useState } from 'react'
import { api, bytes, date, desktop, saveAt } from '../services/launcher'
import { perform, selectedInstance, useLauncher } from '../stores/launcher'
import { Confirm, Empty, Modal, PageHeading, SearchBox, Select } from '../components/ui'
import type { FileEntry } from '../types'

type Shot = FileEntry & { instanceId: string; instanceName: string; path: string }

export default function Screenshots() {
  const { data } = useLauncher()
  const instances = data?.instances ?? []
  const current = selectedInstance(data)
  const [target, setTarget] = useState<string>('all')
  const [shots, setShots] = useState<Shot[]>([])
  const [thumbs, setThumbs] = useState<Record<string, string>>({})
  const [search, setSearch] = useState('')
  const [preview, setPreview] = useState<Shot>()
  const [remove, setRemove] = useState<Shot>()
  const [loading, setLoading] = useState(false)

  const refresh = async () => {
    if (!desktop || !instances.length) { setShots([]); return }
    setLoading(true)
    const list = target === 'all' ? instances : instances.filter(i => i.id === target)
    const gathered: Shot[] = []
    for (const inst of list) {
      try {
        const rows = await api<FileEntry[]>('fileList', { id: inst.id, path: 'screenshots' })
        for (const row of rows) {
          if (!row.directory && /\.(png|jpg|jpeg|webp)$/i.test(row.name)) {
            gathered.push({ ...row, instanceId: inst.id, instanceName: inst.name, path: `screenshots/${row.name}` })
          }
        }
      } catch {
        // Instance may not have a screenshots folder yet.
      }
    }
    gathered.sort((a, b) => b.modified - a.modified)
    setShots(gathered)
    setLoading(false)
  }

  useEffect(() => { void refresh() }, [target, instances.length])

  useEffect(() => {
    let live = true
    const missing = shots.filter(s => !thumbs[`${s.instanceId}:${s.path}`]).slice(0, 24)
    if (!missing.length) return
    void (async () => {
      for (const shot of missing) {
        if (!live) break
        const key = `${shot.instanceId}:${shot.path}`
        try {
          const image = await api<string>('fileAction', { id: shot.instanceId, operation: 'image', path: shot.path })
          if (live) setThumbs(prev => ({ ...prev, [key]: image }))
        } catch {
          // Ignore unreadable thumbnails.
        }
      }
    })()
    return () => { live = false }
  }, [shots])

  const shown = shots.filter(s => s.name.toLowerCase().includes(search.toLowerCase()) || s.instanceName.toLowerCase().includes(search.toLowerCase()))
  const openFolderId = target === 'all' ? (current?.id ?? instances[0]?.id) : target

  const saveCopy = async (shot: Shot) => {
    const ext = shot.name.split('.').at(-1) || 'png'
    const destination = await saveAt(shot.name, [ext])
    if (destination) await api('fileAction', { id: shot.instanceId, operation: 'save', path: shot.path, destination })
  }

  return <>
    <PageHeading title="Screenshots" subtitle="View, save, and manage in-game screenshots across your instances." icon={<Camera/>} actions={<>
      <button className="btn small" disabled={loading || !instances.length} onClick={() => void refresh()}><RefreshCw size={15}/> Refresh</button>
      {openFolderId && <button className="btn small" onClick={() => void perform(() => api('fileAction', { id: openFolderId, operation: 'open', path: 'screenshots' }), undefined, false)}><FolderOpen size={15}/> Open folder</button>}
    </>}/>
    <section className="panel form-stack">
      <div className="filter-bar">
        <SearchBox value={search} onChange={setSearch} placeholder="Search screenshots"/>
        <Select aria-label="Filter by instance" value={target} onChange={e => setTarget(e.target.value)}>
          <option value="all">All instances ({instances.length})</option>
          {instances.map(i => <option key={i.id} value={i.id}>{i.name}</option>)}
        </Select>
      </div>
      {shown.length ? <div className="screenshots-grid">
        {shown.map(shot => {
          const key = `${shot.instanceId}:${shot.path}`
          const img = thumbs[key]
          return <div className="resource-row" key={key}>
            <span className="row-icon">{img ? <img src={img} alt={shot.name}/> : <Image size={18}/>}</span>
            <button className="row-description text-btn" onClick={() => setPreview(shot)}>
              <strong>{shot.name}</strong>
              <span>{shot.instanceName} · {bytes(shot.size)} · {date(shot.modified)}</span>
            </button>
            <button className="icon-btn" title="Save copy" onClick={() => void perform(() => saveCopy(shot), 'Screenshot saved', false)}><Download size={16}/></button>
            <button className="icon-btn danger-text" title="Delete screenshot" onClick={() => setRemove(shot)}><Trash2 size={16}/></button>
          </div>
        })}
      </div> : <Empty title={loading ? 'Loading screenshots…' : 'No screenshots yet'} text="Press F2 in Minecraft to capture a screenshot."/>}
    </section>
    {preview && <Modal title={`${preview.name} · ${preview.instanceName}`} wide onClose={() => setPreview(undefined)}>
      {thumbs[`${preview.instanceId}:${preview.path}`]
        ? <img className="screenshot-image" src={thumbs[`${preview.instanceId}:${preview.path}`]} alt={preview.name} onDoubleClick={e => void e.currentTarget.requestFullscreen()}/>
        : <Empty title="Loading image…"/>}
    </Modal>}
    {remove && <Confirm title={`Delete ${remove.name}?`} text="This screenshot will be permanently deleted from the instance." confirm="Delete" onClose={() => setRemove(undefined)} onConfirm={() => void perform(async () => {
      await api('fileAction', { id: remove.instanceId, operation: 'delete', path: remove.path })
      setRemove(undefined)
      await refresh()
    }, 'Screenshot deleted', false)}/>}
  </>
}
