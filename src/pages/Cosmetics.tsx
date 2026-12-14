import { Award, Check, Crown, Gem, Layers3, Plus, Shirt, Shuffle, Sparkles, Star, Trash2, WandSparkles, Wind } from 'lucide-react'
import { useState } from 'react'
import { api } from '../services/launcher'
import { activeAccount, perform, useLauncher } from '../stores/launcher'
import { Empty, Modal, PageHeading, SearchBox, Select } from '../components/ui'
import { PlayerSkin, type Animation } from '../components/PlayerSkin'
import type { CosmeticConfig } from '../types'

const wardrobe = {
  Capes: { icon:Shirt, items:['Arcanum Cape','Lunar Eclipse Cape','Void Cape','Galaxy Cape','Crimson Eclipse Cape','Frost Cape','Solar Cape','Sung Jin-Woo Cape','Arcane Pulse Cape','Ghost Cape'], ids:['cape-arcanum','cape-lunar','cape-void','cape-galaxy','cape-crimson','cape-frost','cape-solar','cape-sung-jin-woo','cape-arcane-pulse','cape-ghost'] },
  Hats: { icon:Layers3,items:['Lunar Halo','Shadow Horns','Wizard Hat','Cat Ears','Angel Halo','Top Hat','Black Hat'] },
  Crowns: { icon:Crown,items:['Void Crown','Eclipse Crown'] },
  Wings: { icon:Wind,items:['Arcanum Wings','Angel Wings','Shadow Wings','Dragon Wings','Galaxy Wings','Crystal Wings'] },
  Accessories: { icon:Gem,items:['Floating Crystal','Shoulder Companion','Magical Orb','Eclipse Mask'] },
  'Back Accessories': { icon:Layers3,items:['Arcane Sword','Lunar Backpack'] },
  Particles: { icon:Sparkles,items:['Purple Magic','Galaxy Stars','Lunar Sparks','Void Energy','Crystal Dust','Rainbow Particles'] },
  Auras: { icon:WandSparkles,items:['Fire Aura','Snow Aura'] },
  Badges: { icon:Award,items:['Eclipe Member','Lunar Knight','Void Master'] },
}
type Category=keyof typeof wardrobe
const itemId=(group:Category,name:string,index:number)=>group==='Capes'?wardrobe.Capes.ids[index]:group==='Badges'?name:name.toLowerCase().replaceAll(' ','-')
export default function Cosmetics(){
  const { data }=useLauncher()
  const value=data?.cosmetics ?? {}
  const account=activeAccount(data)
  const [category,setCategory]=useState<Category>('Capes')
  const [query,setQuery]=useState('')
  const [favorites,setFavorites]=useState(false)
  const [preview,setPreview]=useState<{ group:Category;id:string }>()
  const [animation,setAnimation]=useState<Animation>('Idle')
  const [preset,setPreset]=useState(false)
  const [name,setName]=useState('')
  const save=(value:CosmeticConfig)=>void perform(()=>api('cosmetics',{ value }))
  const equipped=value.equipped || {}
  const proposed=preview?{ ...value,equipped:{ ...equipped,[preview.group]:preview.id } }:value
  function equip(id:string){
    const next={ ...equipped }
    if(next[category]===id)delete next[category]
    else next[category]=id
    if(category==='Hats'&&next.Hats)delete next.Crowns
    if(category==='Crowns'&&next.Crowns)delete next.Hats
    setPreview(undefined);save({ ...value,equipped:next })
  }
  const items=wardrobe[category].items.map((name,index)=>({ name,id:itemId(category,name,index) })).filter(it=>it.name.toLowerCase().includes(query.toLowerCase())&&(!favorites||value.favorites?.includes(it.id)))
  function randomize(){
    const keys:Category[]=['Capes','Crowns','Wings','Accessories','Particles']
    const selected=Object.fromEntries(keys.map(group=>{const list=wardrobe[group].items;const i=Math.floor(Math.random()*list.length);return [group,itemId(group,list[i],i)]}))
    setPreview(undefined);save({ ...value,equipped:selected })
  }
  return <><PageHeading title="Arcanum Wardrobe" subtitle="Equip cosmetics for your launcher player preview." icon={<Sparkles/>} actions={<button className="btn" onClick={randomize}><Shuffle size={16}/> Randomize</button>}/>
    <div className="studio-grid wardrobe-grid"><section className="panel form-stack"><div className="section-head"><h2>Cosmetics</h2><button className={`icon-btn ${favorites?'selected':''}`} title="Favorites only" onClick={()=>setFavorites(!favorites)}><Star size={17}/></button></div><SearchBox value={query} onChange={setQuery} placeholder="Search cosmetics"/><div className="chip-row">{(Object.keys(wardrobe) as Category[]).map(group=>{const Icon=wardrobe[group].icon;return <button className={`chip ${category===group?'selected':''}`} key={group} onClick={()=>{setCategory(group);setPreview(undefined)}}><Icon size={15}/>{group}</button>})}</div>
      {items.map(({ name,id })=>{const Icon=wardrobe[category].icon;const fav=value.favorites?.includes(id);return <div className={`resource-row cosmetic-row ${equipped[category]===id?'equipped':''}`} key={id}><button className="row-icon icon-btn" title={`Preview ${name}`} onClick={()=>setPreview({ group:category,id })}><Icon size={19}/></button><button className="row-description text-btn" onClick={()=>setPreview({ group:category,id })}><strong>{name}</strong><span>{equipped[category]===id?'Equipped':preview?.id===id?'Previewing':'Click to preview'}</span></button><button className="icon-btn" title={fav?'Remove favorite':'Favorite'} onClick={()=>save({ ...value,favorites:fav?value.favorites?.filter(v=>v!==id):[...(value.favorites||[]),id] })}><Star size={15} fill={fav?'currentColor':'none'}/></button><button className="btn small" onClick={()=>equip(id)}>{equipped[category]===id?<><Check size={14}/> Unequip</>:'Equip'}</button></div>})}
      {!items.length&&<Empty title="No matching cosmetics"/>}
    </section><section className="panel studio-stage form-stack"><div className="section-head"><h2>Player preview</h2><span className="meta-pill">Launcher only</span></div><div className="stage"><PlayerSkin account={account} cosmetics={proposed} animation={animation}/></div>
      <div className="form-grid"><label>Cosmetic color<input type="color" value={value.color||'#c084fc'} onChange={e=>save({ ...value,color:e.target.value })}/></label><label>Particle color<input type="color" value={value.particleColor||'#bf90ff'} onChange={e=>save({ ...value,particleColor:e.target.value })}/></label><label>Animation<Select value={animation} onChange={e=>setAnimation(e.target.value as Animation)}>{['Idle','Walk','Run','Wave','Still'].map(a=><option key={a}>{a}</option>)}</Select></label><label>Animation speed<input type="range" value={value.speed??1} min={.2} max={2} step={.1} onChange={e=>save({ ...value,speed:+e.target.value })}/></label></div>
      <div className="actions"><button className="btn small" onClick={()=>{setPreview(undefined);save({ ...value,equipped:{} })}}>Reset equipment</button>{preview&&<button className="btn small ghost" onClick={()=>setPreview(undefined)}>End preview</button>}</div>
      <div className="section-head"><h3>Presets</h3><button className="btn small" onClick={()=>{setName('');setPreset(true)}}><Plus size={14}/> Save preset</button></div>{data?.presets.map(p=><div className="resource-row" key={p.id}><div className="row-description"><strong>{p.name}</strong></div><button className="btn small" onClick={()=>{setPreview(undefined);save(p.value)}}>Load</button><button className="icon-btn danger-text" title="Delete preset" onClick={()=>void perform(()=>api('deletePreset',{ id:p.id }))}><Trash2 size={15}/></button></div>)}
    </section></div>
    {preset&&<Modal title="Save cosmetic preset" onClose={()=>setPreset(false)}><form className="form-stack" onSubmit={e=>{e.preventDefault();void perform(()=>api('savePreset',{ name,value }),'Preset saved');setPreset(false)}}><label>Preset name<input autoFocus required value={name} onChange={e=>setName(e.target.value)}/></label><div className="modal-actions"><button className="btn primary">Save preset</button></div></form></Modal>}
  </>
}
