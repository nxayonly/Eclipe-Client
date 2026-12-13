import { Box, Download, FolderOpen, Grid2X2, List, Plus, Star } from 'lucide-react'
import { useState } from 'react'
import { api, loaderName, loaders, saveAt } from '../services/launcher'
import { perform, useLauncher } from '../stores/launcher'
import { InstanceCard, NewInstanceCard, PlayButton } from '../components/instances'
import { Confirm, Empty, Modal, PageHeading, SearchBox, Select } from '../components/ui'
import type { Instance } from '../types'

export function InstanceMenu({ entry, close }: { entry: Instance; close: () => void }) {
  const go = useLauncher(s => s.go)
  const [confirm,setConfirm] = useState(false)
  const [rename,setRename] = useState(false)
  const [name,setName] = useState(entry.name)
  async function action(type: string) {
    if (type === 'export') {
      const destination = await saveAt(`${entry.name}.zip`,['zip'])
      if (destination) await api('fileAction',{ id:entry.id,operation:'exportInstance',destination })
    } else if (type === 'backup') {
      const path = await api<string>('fileAction',{ id:entry.id,operation:'exportInstance' })
      useLauncher.getState().notify(`Backup saved to ${path}`,'success')
    } else if (type === 'open') await api('fileAction',{ id:entry.id,operation:'open' })
    else await api(type,{ id:entry.id })
  }
  if (confirm) return <Confirm title={`Delete ${entry.name}?`} text="Eclipe will move the game directory to launcher backups and remove this instance from your library." confirm="Delete instance" onClose={close} onConfirm={() => void perform(() => api('deleteInstance',{ id: entry.id }),'Instance removed').then(() => go('instances'))}/>
  if (rename) return <Modal title="Rename instance" onClose={close}><form className="form-stack" onSubmit={e => { e.preventDefault(); void perform(() => api('editInstance',{ instance:{ ...entry,name } }),'Instance renamed'); close() }}><label>Name<input autoFocus value={name} onChange={e => setName(e.target.value)} required maxLength={80}/></label><div className="modal-actions"><button className="btn primary">Save name</button></div></form></Modal>
  return <Modal title={entry.name} onClose={close}><div className="menu-grid"><PlayButton entry={entry}/><button className="btn" onClick={() => { go('detail',entry.id); close() }}>Edit</button><button className="btn" onClick={() => setRename(true)}>Rename</button>{([['duplicate','Duplicate'],['favorite',entry.favorite?'Remove favorite':'Favorite'],['export','Export'],['backup','Backup'],['repair','Repair'],['open','Open folder']] as const).map(([key,label]) => <button key={key} className="btn" onClick={() => { close(); void perform(() => action(key),key==='export'?'Instance exported':undefined) }}>{label}</button>)}<button className="btn danger" onClick={() => setConfirm(true)}>Delete</button></div></Modal>
}
export default function Instances() {
  const { data,go } = useLauncher()
  const [search,setSearch] = useState('')
  const [filter,setFilter] = useState('')
  const [sort,setSort] = useState('last')
  const [group,setGroup] = useState('')
  const [favorite,setFavorite] = useState(false)
  const [list,setList] = useState(false)
  const [menu,setMenu] = useState<Instance>()
  const entries = data?.instances ?? []
  const shown = entries.filter(i => i.name.toLowerCase().includes(search.toLowerCase()) && (!filter || i.loader===filter) && (!group || i.group===group) && (!favorite || i.favorite)).sort((a,b) => sort==='name'?a.name.localeCompare(b.name):sort==='created'?b.created-a.created:sort==='version'?b.version.localeCompare(a.version,undefined,{ numeric:true }):b.lastPlayed-a.lastPlayed)
  return <><PageHeading title="Instances" subtitle={`${entries.length} Minecraft setups in your library`} icon={<Box/>} actions={<><button className="btn" onClick={() => go('import')}><Download size={16}/> Import</button><button className="btn primary" onClick={() => go('new')}><Plus size={17}/> New Instance</button></>}/>
    <div className="filter-bar"><SearchBox value={search} onChange={setSearch} placeholder="Search instances"/><Select aria-label="Filter by loader" value={filter} onChange={e => setFilter(e.target.value)}><option value="">All loaders</option>{loaders.map(i => <option key={i} value={i}>{loaderName(i)}</option>)}</Select><Select aria-label="Sort instances" value={sort} onChange={e => setSort(e.target.value)}><option value="last">Last played</option><option value="name">Name</option><option value="created">Date created</option><option value="version">Game version</option></Select><Select aria-label="Filter instance groups" value={group} onChange={e => setGroup(e.target.value)}><option value="">All groups</option>{[...new Set(entries.map(i=>i.group).filter(Boolean))].map(i=><option key={i}>{i}</option>)}</Select><button className={`icon-btn ${favorite?'selected':''}`} title="Favorites only" onClick={() => setFavorite(!favorite)}><Star size={17}/></button><button className="icon-btn" title={list?'Grid view':'List view'} onClick={() => setList(!list)}>{list?<Grid2X2 size={18}/>:<List size={18}/>}</button></div>
    {shown.length ? <div className={list?'instance-list':'instance-grid'}>{shown.map(entry=><InstanceCard entry={entry} key={entry.id} list={list} onMenu={() => setMenu(entry)}/>)}</div> : entries.length ? <Empty title="No matching instances" text="Adjust the search or filters." icon={<FolderOpen/>}/> : <div className="instance-grid"><NewInstanceCard action={() => go('new')}/></div>}
    {menu && <InstanceMenu entry={menu} close={() => setMenu(undefined)}/>}
  </>
}
