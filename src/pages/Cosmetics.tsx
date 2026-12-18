import { Award, Check, Crown, Gem, Layers3, Plus, Shirt, Shuffle, Sparkles, Star, Trash2, WandSparkles, Wind } from 'lucide-react'
import { useState, type CSSProperties } from 'react'
import { api } from '../services/launcher'
import { activeAccount, perform, useLauncher } from '../stores/launcher'
import { Empty, Modal, PageHeading, SearchBox, Select } from '../components/ui'
import { PlayerSkin, type Animation } from '../components/PlayerSkin'
import type { CosmeticConfig } from '../types'
import './cosmetics.css'

type CosmeticItem = { id: string; name: string; tint?: string }

const capes: CosmeticItem[] = [
  { id: 'cape-arcanum', name: 'Arcanum Cape', tint: '#9161ff' },
  { id: 'cape-lunar', name: 'Lunar Eclipse Cape', tint: '#76baff' },
  { id: 'cape-void', name: 'Void Cape', tint: '#8974af' },
  { id: 'cape-galaxy', name: 'Galaxy Cape', tint: '#b170ff' },
  { id: 'cape-crimson', name: 'Crimson Eclipse Cape', tint: '#ff6476' },
  { id: 'cape-frost', name: 'Frost Cape', tint: '#8deaff' },
  { id: 'cape-solar', name: 'Solar Cape', tint: '#ffbc64' },
  { id: 'cape-sung-jin-woo', name: 'Sung Jin-Woo Cape', tint: '#8bace9' },
  { id: 'cape-arcane-pulse', name: 'Arcane Pulse Cape', tint: '#d7ad7e' },
  { id: 'cape-ghost', name: 'Ghost Cape', tint: '#a9b9d6' },
]

const namedItems = (...names: string[]) => names.map(name => ({ name, id: name.toLowerCase().replaceAll(' ', '-') }))
const wardrobe = {
  Capes: { icon: Shirt, items: capes },
  Hats: { icon: Layers3, items: namedItems('Lunar Halo', 'Shadow Horns', 'Wizard Hat', 'Cat Ears', 'Angel Halo', 'Top Hat', 'Black Hat') },
  Crowns: { icon: Crown, items: namedItems('Void Crown', 'Eclipse Crown') },
  Wings: { icon: Wind, items: namedItems('Arcanum Wings', 'Angel Wings', 'Shadow Wings', 'Dragon Wings', 'Galaxy Wings', 'Crystal Wings') },
  Accessories: { icon: Gem, items: namedItems('Floating Crystal', 'Shoulder Companion', 'Magical Orb', 'Eclipse Mask') },
  'Back Accessories': { icon: Layers3, items: namedItems('Arcane Sword', 'Lunar Backpack') },
  Particles: { icon: Sparkles, items: namedItems('Purple Magic', 'Galaxy Stars', 'Lunar Sparks', 'Void Energy', 'Crystal Dust', 'Rainbow Particles') },
  Auras: { icon: WandSparkles, items: namedItems('Fire Aura', 'Snow Aura') },
  Badges: { icon: Award, items: ['Eclipe Member', 'Lunar Knight', 'Void Master'].map(name => ({ name, id: name })) },
}
type Category = keyof typeof wardrobe
const categories = Object.keys(wardrobe) as Category[]
const animations: Animation[] = ['Idle', 'Walk', 'Run', 'Wave', 'Still']
const views = ['front', 'back'] as const

function CosmeticCard({ item, category, equipped, previewing, favorite, onPreview, onFavorite, onEquip }: {
  item: CosmeticItem; category: Category; equipped: boolean; previewing: boolean; favorite: boolean
  onPreview: () => void; onFavorite: () => void; onEquip: () => void
}) {
  const Icon = wardrobe[category].icon
  const action = equipped ? 'Unequip' : 'Equip'
  const favoriteAction = favorite ? 'Remove from favorites' : 'Add to favorites'
  return <article className="wardrobe-card" data-previewing={previewing} data-equipped={equipped}>
    <button type="button" className="wardrobe-card-preview" aria-label={`Preview ${item.name}`} aria-pressed={previewing} onClick={onPreview}>
      <span className="wardrobe-art" style={{ '--art-tint': item.tint } as CSSProperties}>
        {category === 'Capes'
          ? <span className="wardrobe-cape"><img src={`/cosmetic-assets/${item.id}.png`} alt="" loading="lazy" decoding="async"/></span>
          : <Icon size={43} strokeWidth={1.35} aria-hidden="true"/>}
      </span>
      <strong>{item.name}</strong>
    </button>
    <button type="button" className={`icon-btn wardrobe-favorite ${favorite ? 'selected' : ''}`}
      aria-label={`Favorite ${item.name}`} aria-pressed={favorite} title={favoriteAction} onClick={onFavorite}>
      <Star size={15} fill={favorite ? 'currentColor' : 'none'}/>
    </button>
    <div className="wardrobe-card-footer">
      <span className="wardrobe-card-status">
        {previewing ? <><span className="wardrobe-status-dot"/>Previewing</> : equipped ? <><Check size={12}/> Equipped</> : null}
      </span>
      <button type="button" className="btn small wardrobe-equip" aria-label={`${action} ${item.name}`} onClick={onEquip}>{action}</button>
    </div>
  </article>
}

export default function Cosmetics() {
  const data = useLauncher(state => state.data)
  const value = data?.cosmetics ?? {}
  const account = activeAccount(data)
  const [category, setCategory] = useState<Category>('Capes')
  const [query, setQuery] = useState('')
  const [favorites, setFavorites] = useState(false)
  const [preview, setPreview] = useState<{ group: Category; item: CosmeticItem }>()
  const [view, setView] = useState<typeof views[number]>('back')
  const [animation, setAnimation] = useState<Animation>('Idle')
  const [preset, setPreset] = useState(false)
  const [name, setName] = useState('')
  const save = (value: CosmeticConfig) => void perform(() => api('cosmetics', { value }))
  const equipped = value.equipped || {}
  const proposed = preview ? { ...value, equipped: { ...equipped, [preview.group]: preview.item.id } } : value
  const equippedCape = capes.find(item => item.id === equipped.Capes)
  const search = query.trim().toLowerCase()
  const items = wardrobe[category].items.filter(item => item.name.toLowerCase().includes(search) && (!favorites || value.favorites?.includes(item.id)))

  function equip(id: string) {
    const next = { ...equipped }
    if (next[category] === id) delete next[category]
    else next[category] = id
    if (category === 'Hats' && next.Hats) delete next.Crowns
    if (category === 'Crowns' && next.Crowns) delete next.Hats
    setPreview(undefined)
    save({ ...value, equipped: next })
  }

  function toggleFavorite(id: string) {
    const saved = value.favorites ?? []
    save({ ...value, favorites: saved.includes(id) ? saved.filter(item => item !== id) : [...saved, id] })
  }

  function previewItem(item: CosmeticItem) {
    setView(category === 'Capes' || category === 'Wings' || category === 'Back Accessories' ? 'back' : 'front')
    setPreview({ group: category, item })
  }

  function randomize() {
    const groups: Category[] = ['Capes', 'Crowns', 'Wings', 'Accessories', 'Particles']
    const selected = Object.fromEntries(groups.map(group => {
      const list = wardrobe[group].items
      return [group, list[Math.floor(Math.random() * list.length)].id]
    }))
    setPreview(undefined)
    save({ ...value, equipped: selected })
  }

  return <div className="wardrobe">
    <PageHeading title="Arcanum Wardrobe" subtitle="Browse cosmetics and try them on your player." icon={<Sparkles/>}
      actions={<button type="button" className="btn" onClick={randomize}><Shuffle size={16}/> Randomize</button>}/>
    <div className="wardrobe-grid">
      <section className="panel wardrobe-collection" aria-labelledby="wardrobe-category">
        <div className="wardrobe-filters">
          <SearchBox value={query} onChange={setQuery} placeholder="Search cosmetics"/>
          <button type="button" className={`chip ${favorites ? 'selected' : ''}`} aria-pressed={favorites} onClick={() => setFavorites(!favorites)}>
            <Star size={15} fill={favorites ? 'currentColor' : 'none'}/> Favorites
          </button>
        </div>
        <div className="chip-row wardrobe-categories" role="group" aria-label="Cosmetic categories">
          {categories.map(group => {
            const Icon = wardrobe[group].icon
            return <button type="button" className={`chip ${category === group ? 'selected' : ''}`} aria-pressed={category === group} key={group}
              onClick={() => { setCategory(group); setPreview(undefined) }}><Icon size={15}/>{group}</button>
          })}
        </div>
        <div className="section-head wardrobe-collection-heading">
          <h2 id="wardrobe-category">{category}</h2>
          <span className="muted" aria-live="polite">{items.length} {items.length === 1 ? 'item' : 'items'}</span>
        </div>
        {items.length > 0
          ? <div className="wardrobe-cards">
            {items.map(item => <CosmeticCard key={item.id} item={item} category={category}
              equipped={equipped[category] === item.id} previewing={preview?.item.id === item.id}
              favorite={value.favorites?.includes(item.id) ?? false} onPreview={() => previewItem(item)}
              onFavorite={() => toggleFavorite(item.id)} onEquip={() => equip(item.id)}/>)}
          </div>
          : <Empty title="No matching cosmetics" icon={favorites ? <Star/> : <Shirt/>}/>}
      </section>
      <section className="panel wardrobe-studio" aria-labelledby="wardrobe-preview">
        <div className="section-head">
          <h2 id="wardrobe-preview">Player preview</h2>
          <span className="meta-pill">Launcher only</span>
        </div>
        <div className="stage wardrobe-stage">
          <PlayerSkin account={account} cosmetics={proposed} animation={animation} side={view} spin={false}/>
        </div>
        <div className="wardrobe-view-row">
          <div className="wardrobe-view-caption" aria-live="polite">
            <span>{preview ? 'Previewing' : equippedCape ? 'Equipped cape' : 'Player outfit'}</span>
            <strong>{preview?.item.name ?? equippedCape?.name ?? account?.name ?? 'Current outfit'}</strong>
          </div>
          <div className="wardrobe-view-controls" role="group" aria-label="Camera view">
            {views.map(side => <button type="button" key={side} aria-pressed={view === side} onClick={() => setView(side)}>{side}</button>)}
          </div>
        </div>
        <div className="form-grid wardrobe-options">
          <label>Cosmetic color<input type="color" value={value.color || '#c084fc'} onChange={e => save({ ...value, color: e.target.value })}/></label>
          <label>Particle color<input type="color" value={value.particleColor || '#bf90ff'} onChange={e => save({ ...value, particleColor: e.target.value })}/></label>
          <label>Animation<Select value={animation} onChange={e => setAnimation(e.target.value as Animation)}>{animations.map(option => <option key={option}>{option}</option>)}</Select></label>
          <label>Animation speed<input type="range" value={value.speed ?? 1} min={.2} max={2} step={.1} onChange={e => save({ ...value, speed: +e.target.value })}/></label>
        </div>
        <div className="actions">
          <button type="button" className="btn small" onClick={() => { setPreview(undefined); save({ ...value, equipped: {} }) }}>Reset equipment</button>
          {preview && <button type="button" className="btn small ghost" onClick={() => setPreview(undefined)}>End preview</button>}
        </div>
        <div className="wardrobe-presets">
          <div className="section-head">
            <h3>Presets</h3>
            <button type="button" className="btn small" onClick={() => { setName(''); setPreset(true) }}><Plus size={14}/> Save preset</button>
          </div>
          {data?.presets.map(p => <div className="resource-row" key={p.id}>
            <div className="row-description"><strong>{p.name}</strong></div>
            <button type="button" className="btn small" onClick={() => { setPreview(undefined); save(p.value) }}>Load</button>
            <button type="button" className="icon-btn danger-text" title="Delete preset" onClick={() => void perform(() => api('deletePreset', { id: p.id }))}><Trash2 size={15}/></button>
          </div>)}
        </div>
      </section>
    </div>
    {preset && <Modal title="Save cosmetic preset" onClose={() => setPreset(false)}>
      <form className="form-stack" onSubmit={e => {
        e.preventDefault()
        void perform(() => api('savePreset', { name, value }), 'Preset saved')
        setPreset(false)
      }}>
        <label>Preset name<input autoFocus required value={name} onChange={e => setName(e.target.value)}/></label>
        <div className="modal-actions"><button className="btn primary">Save preset</button></div>
      </form>
    </Modal>}
  </div>
}
