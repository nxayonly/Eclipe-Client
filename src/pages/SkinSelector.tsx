import { Download, ImagePlus, Link2, Pencil, Plus, ScanFace, Star, Trash2 } from 'lucide-react'
import { useState } from 'react'
import { api, pick, saveAt } from '../services/launcher'
import { activeAccount, perform, useLauncher } from '../stores/launcher'
import { Confirm, Empty, Modal, PageHeading, SearchBox, Select } from '../components/ui'
import { PlayerSkin, type Animation } from '../components/PlayerSkin'
import type { Skin } from '../types'

export const skinPresets: Skin[]=['arcanum','lunar','ember'].map(id=>({ id,name:id[0].toUpperCase()+id.slice(1),image:`/default-skins/${id}.png`,model:'default',favorite:false }))
export async function asDataURL(source:string) {
  if(source.startsWith('data:'))return source
  const blob=await (await fetch(source)).blob()
  return new Promise<string>((resolve,reject)=>{const reader=new FileReader();reader.onload=()=>resolve(String(reader.result));reader.onerror=reject;reader.readAsDataURL(blob)})
}
export default function SkinSelector() {
  const { data,go }=useLauncher()
  const account=activeAccount(data)
  const [search,setSearch]=useState('')
  const [chosen,setChosen]=useState('')
  const [favorite,setFavorite]=useState(false)
  const [animation,setAnimation]=useState<Animation>('Idle')
  const [side,setSide]=useState<'front'|'back'|'side'>('front')
  const [layers,setLayers]=useState(true)
  const [cape,setCape]=useState(true)
  const [customModel,setCustomModel]=useState<Skin['model']>()
  const [urlOpen,setUrlOpen]=useState(false)
  const [url,setUrl]=useState('')
  const [entryName,setEntryName]=useState('')
  const [rename,setRename]=useState(false)
  const [remove,setRemove]=useState(false)
  const library=[...(data?.skins??[]),...skinPresets]
  const selected=library.find(s=>s.id===chosen)
  const preset=skinPresets.some(s=>s.id===chosen)
  const label=selected?.name || account?.name || 'Current appearance'
  const model=customModel || selected?.model || account?.model || 'default'
  const choose=(id:string)=>{setChosen(id);setCustomModel(undefined)}
  const upload=async()=>{
    const path=await pick('Choose Minecraft skin',['png'])
    if(path){const skin=await api<Skin>('addSkin',{ name:path.split(/[\\/]/).pop()?.replace(/\.png$/i,'') || 'Uploaded skin',path });choose(skin.id)}
  }
  const add=async(args:Record<string,unknown>)=>{const skin=await api<Skin>('addSkin',args);choose(skin.id);return skin}
  const storeSkin=async(name:string)=>{
    const image=selected?.image || account?.skin
    if(!image)throw new Error('Choose a skin first')
    if(image.startsWith('https:'))return add({ name,url:image,model })
    return add({ name,image:await asDataURL(image),model })
  }
  const apply=async()=>{
    if(!account)throw new Error('Select an account before applying a skin.')
    const saved=selected&&!preset?selected:await storeSkin(label)
    if(saved.model!==model)await api('editSkin',{ id:saved.id,model })
    await api('applySkin',{ id:saved.id })
  }
  const edit=async()=>{
    const image=await asDataURL(selected?.image || '/default-skins/arcanum.png')
    await api('draft',{ draft:{ name:label,image,model } });await useLauncher.getState().load();go('editor')
  }
  const shown=library.filter(s=>s.name.toLowerCase().includes(search.toLowerCase())&&(!favorite||s.favorite))
  return <><PageHeading title="Skin Selector" subtitle="Organize your skins and preview your player in 3D." icon={<ScanFace/>} actions={<button className="btn primary" onClick={()=>go('editor')}><Plus size={17}/> Create Skin</button>}/>
    <div className="studio-grid"><section className="panel form-stack"><div className="section-head"><h2>Skin library</h2><button className={`icon-btn ${favorite?'selected':''}`} title="Favorite skins only" onClick={()=>setFavorite(!favorite)}><Star size={18}/></button></div><SearchBox value={search} onChange={setSearch} placeholder="Search skins"/><div className="actions"><button className="btn small" onClick={()=>void perform(upload,'Skin added')}><ImagePlus size={15}/> Upload</button><button className="btn small" onClick={()=>{setUrlOpen(true);setEntryName('');setUrl('')}}><Link2 size={15}/> Import URL</button>{account?.skin&&<button className="btn small" onClick={()=>void perform(()=>add({ name:`${account.name} skin`,...(account.skin.startsWith('https:')?{url:account.skin}:{image:account.skin}),model:account.model }),'Account skin saved')}>Save account skin</button>}</div>
      <div className="skin-library"><button className={`skin-tile ${chosen===''?'selected':''}`} onClick={()=>choose('')}><span className="skin-preview" style={{ backgroundImage:`url("${account?.skin || skinPresets[0].image}")` }}/><strong>Active profile</strong></button>{shown.map(s=><button key={s.id} className={`skin-tile ${chosen===s.id?'selected':''}`} onClick={()=>choose(s.id)}><span className="skin-preview" style={{ backgroundImage:`url("${s.image}")` }}/><strong>{s.name}{s.favorite&&<Star size={12} fill="currentColor"/>}</strong><small>{skinPresets.includes(s)?'Preset':s.model==='slim'?'Alex':'Steve'}</small></button>)}</div>
      {!shown.length&&<Empty title="No matching skins"/>}
    </section><section className="panel studio-stage"><div className="section-head"><div><h2>{label}</h2><p>{model==='slim'?'Alex slim model':'Steve classic model'}</p></div>{selected&&!preset&&<button className="icon-btn" title="Toggle favorite" onClick={()=>void perform(()=>api('editSkin',{ id:chosen,favorite:!selected.favorite }))}><Star fill={selected.favorite?'currentColor':'none'} size={18}/></button>}</div><div className="stage"><PlayerSkin account={account} skin={selected?.image} model={model} animation={animation} layers={layers} side={side} cape={!cape?'':undefined} cosmetics={data?.cosmetics} spin={false}/></div>
      <div className="filter-bar"><Select aria-label="Skin model" value={model} onChange={e=>setCustomModel(e.target.value as Skin['model'])}><option value="default">Steve</option><option value="slim">Alex slim</option></Select><Select aria-label="Skin animation" value={animation} onChange={e=>setAnimation(e.target.value as Animation)}>{['Idle','Walk','Run','Wave','Still'].map(a=><option key={a}>{a}</option>)}</Select><Select aria-label="Camera view" value={side} onChange={e=>setSide(e.target.value as typeof side)}>{['front','back','side'].map(v=><option key={v}>{v}</option>)}</Select></div><div className="actions"><label className="check"><input type="checkbox" checked={layers} onChange={e=>setLayers(e.target.checked)}/> Outer layer</label><label className="check"><input type="checkbox" checked={cape} onChange={e=>setCape(e.target.checked)}/> Cape</label></div>
      <div className="actions studio-actions"><button className="btn primary" disabled={!selected} onClick={()=>void perform(apply,'Skin applied')}>Apply Skin</button><button className="btn" onClick={()=>void perform(edit,undefined,false)}><Pencil size={15}/> Edit</button><button className="btn" disabled={!selected||preset} onClick={()=>void perform(async()=>{const path=await saveAt(`${label}.png`,['png']);if(path)await api('exportSkin',{ id:chosen,path })},undefined,false)}><Download size={15}/> Export</button>{selected&&!preset&&<><button className="btn small" onClick={()=>{setEntryName(label);setRename(true)}}>Rename</button><button className="btn small" onClick={()=>void perform(()=>storeSkin(`${label} Copy`),'Skin duplicated')}>Duplicate</button><button className="icon-btn danger-text" title="Delete skin" onClick={()=>setRemove(true)}><Trash2 size={16}/></button></>}</div>
    </section></div>
    {(urlOpen||rename)&&<Modal title={rename?'Rename skin':'Import a skin from URL'} onClose={()=>{setUrlOpen(false);setRename(false)}}><form className="form-stack" onSubmit={async e=>{e.preventDefault();const ok=await perform(async()=>rename?api<object>('editSkin',{ id:chosen,name:entryName }).then(()=>true):add({ url,name:entryName }),rename?'Skin renamed':'Skin imported');if(ok){setUrlOpen(false);setRename(false)}}}><label>Name<input required value={entryName} onChange={e=>setEntryName(e.target.value)} autoFocus maxLength={80}/></label>{urlOpen&&<label>HTTPS skin URL<input required type="url" value={url} onChange={e=>setUrl(e.target.value)} placeholder="https://textures.minecraft.net/texture/…"/></label>}<div className="modal-actions"><button className="btn primary">Save skin</button></div></form></Modal>}
    {remove&&<Confirm title={`Delete ${label}?`} text="This removes the skin from your library." confirm="Delete skin" onClose={()=>setRemove(false)} onConfirm={()=>void perform(async()=>{await api('deleteSkin',{ id:chosen });choose('')},'Skin removed')}/>}
  </>
}
