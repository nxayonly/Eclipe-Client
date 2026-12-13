import { useEffect, useRef, useState, type PointerEvent } from 'react'
import { ArrowLeft, Download, Eraser, Grid2X2, Minus, PaintBucket, Pencil, Pipette, Plus, Redo2, Save, Square, Undo2, Upload } from 'lucide-react'
import { api, pick } from '../services/launcher'
import { perform, useLauncher } from '../stores/launcher'
import { atlas, contains, fill, line, normalizeSkin, whole } from '../services/pixels'
import type { Skin } from '../types'
import { Confirm, PageHeading, Select } from '../components/ui'
import { defaultSkin, PlayerSkin } from '../components/PlayerSkin'

const brushes = [{ id:'pencil',icon:Pencil },{ id:'eraser',icon:Eraser },{ id:'fill',icon:PaintBucket },{ id:'picker',icon:Pipette },{ id:'line',icon:Minus },{ id:'rectangle',icon:Square }] as const
const parts:Record<string,string>={ head:'Head',body:'Body',leftArm:'Left arm',rightArm:'Right arm',leftLeg:'Left leg',rightLeg:'Right leg' }
type Point = { x:number;y:number }
export default function SkinEditor() {
  const { data,go }=useLauncher()
  const draft=data?.editor
  const [name,setName]=useState(draft?.name || 'Untitled skin')
  const [model,setModel]=useState<Skin['model']>(draft?.model || 'default')
  const [image,setImage]=useState(draft?.image || defaultSkin)
  const [color,setColor]=useState('#a78bfa')
  const [recent,setRecent]=useState(['#a78bfa','#6d28d9','#222039','#e9d7fd','#f8fafc'])
  const [tool,setTool]=useState<typeof brushes[number]['id']>('pencil')
  const [brush,setBrush]=useState(1)
  const [opacity,setOpacity]=useState(1)
  const [zoom,setZoom]=useState(7)
  const [grid,setGrid]=useState(true)
  const [mirror,setMirror]=useState(false)
  const [part,setPart]=useState('')
  const [layer,setLayer]=useState<'base'|'outer'>('base')
  const [outer,setOuter]=useState(true)
  const [isolate,setIsolate]=useState(false)
  const [reset,setReset]=useState(false)
  const [undoCount,setUndoCount]=useState(0)
  const [redoCount,setRedoCount]=useState(0)
  const canvas=useRef<HTMLCanvasElement>(null)
  const undo=useRef<ImageData[]>([])
  const redo=useRef<ImageData[]>([])
  const stroke=useRef<{ first:Point;last:Point;initial:ImageData }|null>(null)
  const original=useRef(draft?.image || defaultSkin)
  const area=part?atlas[part][layer]:whole
  const context=()=>canvas.current?.getContext('2d',{ willReadFrequently:true })
  const capture=()=>{if(canvas.current)setImage(canvas.current.toDataURL('image/png'))}
  const counts=()=>{setUndoCount(undo.current.length);setRedoCount(redo.current.length)}
  function load(source:string,clear:boolean){
    const picture=new Image()
    picture.onload=()=>{const ctx=context();if(!ctx)return;normalizeSkin(ctx,picture);if(clear){undo.current=[];redo.current=[];counts()}capture()}
    picture.src=source
  }
  useEffect(()=>{load(original.current,true)},[])
  useEffect(()=>{
    if(!image.startsWith('data:'))return
    const timer=setTimeout(()=>{void api('draft',{ draft:{ name:name.trim()||'Untitled skin',image,model } }).catch(()=>{})},480)
    return ()=>clearTimeout(timer)
  },[name,image,model])
  function history(initial:ImageData){
    undo.current=[...undo.current.slice(-39),initial];redo.current=[];counts()
  }
  function step(back:boolean){
    const ctx=context();if(!ctx)return
    const from=back?undo:redo,to=back?redo:undo
    const state=from.current.pop();if(!state)return
    to.current.push(ctx.getImageData(0,0,64,64));ctx.putImageData(state,0,0);counts();capture()
  }
  function position(e:PointerEvent<HTMLCanvasElement>):Point {
    const box=e.currentTarget.getBoundingClientRect()
    return { x:Math.max(0,Math.min(63,Math.floor((e.clientX-box.left)*64/box.width))), y:Math.max(0,Math.min(63,Math.floor((e.clientY-box.top)*64/box.height))) }
  }
  function draw(x:number,y:number,eraser=false){
    const ctx=context();if(!ctx)return
    ctx.fillStyle=color;ctx.globalAlpha=opacity
    const half=Math.floor(brush/2)
    for(let dy=0;dy<brush;dy++)for(let dx=0;dx<brush;dx++){
      const px=x+dx-half,py=y+dy-half
      const places=mirror?[px,area.x+area.w-1-(px-area.x)]:[px]
      for(const at of new Set(places))if(contains(area,at,py)){
        if(eraser)ctx.clearRect(at,py,1,1)
        else ctx.fillRect(at,py,1,1)
      }
    }
    ctx.globalAlpha=1
  }
  function start(e:PointerEvent<HTMLCanvasElement>){
    const ctx=context();if(!ctx||e.button!==0)return
    const p=position(e)
    if(!contains(area,p.x,p.y))return
    const initial=ctx.getImageData(0,0,64,64)
    if(tool==='picker'){
      const rgba=ctx.getImageData(p.x,p.y,1,1).data
      setColor('#'+[...rgba.slice(0,3)].map(v=>v.toString(16).padStart(2,'0')).join(''));return
    }
    if(tool==='fill'){
      history(initial)
      const copy=ctx.getImageData(0,0,64,64)
      const rgba=[...color.slice(1).matchAll(/../g)].map(v=>parseInt(v[0],16)).concat(Math.floor(opacity*255))
      fill(copy.data,p.x,p.y,rgba,area)
      if(mirror){fill(copy.data,area.x+area.w-1-(p.x-area.x),p.y,rgba,area)}
      ctx.putImageData(copy,0,0);capture();return
    }
    stroke.current={ first:p,last:p,initial }
    e.currentTarget.setPointerCapture(e.pointerId);draw(p.x,p.y,tool==='eraser')
  }
  function move(e:PointerEvent<HTMLCanvasElement>){
    const active=stroke.current,ctx=context();if(!active||!ctx)return
    const p=position(e)
    if(p.x===active.last.x&&p.y===active.last.y)return
    const from=active.first
    if(tool==='pencil'||tool==='eraser')line(active.last.x,active.last.y,p.x,p.y,(x,y)=>draw(x,y,tool==='eraser'))
    else{
      ctx.putImageData(active.initial,0,0)
      if(tool==='line')line(from.x,from.y,p.x,p.y,draw)
      else{
        line(from.x,from.y,p.x,from.y,draw);line(from.x,p.y,p.x,p.y,draw)
        line(from.x,from.y,from.x,p.y,draw);line(p.x,from.y,p.x,p.y,draw)
      }
    }
    active.last=p
  }
  function end(){
    if(!stroke.current)return
    history(stroke.current.initial);stroke.current=null;capture()
    if(tool!=='eraser')setRecent(r=>[color,...r.filter(v=>v!==color)].slice(0,8))
  }
  function clear(all=false){
    const ctx=context();if(!ctx)return
    history(ctx.getImageData(0,0,64,64));const a=all?whole:area;ctx.clearRect(a.x,a.y,a.w,a.h);capture()
  }
  async function saveSkin(apply=false){
    const png=canvas.current?.toDataURL('image/png')
    if(!png)throw new Error('No skin is open')
    const skin=await api<Skin>('addSkin',{ name:name.trim()||'Untitled skin',image:png,model })
    if(apply)await api('applySkin',{ id:skin.id })
    return skin
  }
  return <><PageHeading title="Skin Editor" subtitle="Paint on the skin texture and check it on the player." icon={<Pencil/>} actions={<button className="btn" onClick={()=>go('skins')}><ArrowLeft size={16}/> Skin library</button>}/>
    <div className="studio-grid editor-grid"><section className="panel form-stack"><div className="filter-bar"><input aria-label="Skin name" value={name} onChange={e=>setName(e.target.value)} maxLength={80}/><button className="btn small" onClick={()=>{clear(true);setName('Untitled skin')}}><Plus size={15}/> New</button><button className="btn small" onClick={()=>void perform(async()=>{const path=await pick('Import PNG skin',['png']);if(path){const s=await api<Skin>('addSkin',{ name:'Imported skin',path });original.current=s.image;setName(s.name);setModel(s.model);load(s.image,true)}},undefined,false)}><Upload size={15}/> Import</button></div>
      <div className="editor-tools">{brushes.map(({ id,icon:Icon })=><button key={id} className={`icon-btn ${tool===id?'selected':''}`} aria-label={id} title={id} onClick={()=>setTool(id)}><Icon size={17}/></button>)}<button className="icon-btn" title="Undo" disabled={!undoCount} onClick={()=>step(true)}><Undo2 size={17}/></button><button className="icon-btn" title="Redo" disabled={!redoCount} onClick={()=>step(false)}><Redo2 size={17}/></button><button className={`icon-btn ${grid?'selected':''}`} title="Pixel grid" onClick={()=>setGrid(!grid)}><Grid2X2 size={17}/></button></div>
      <div className="editor-paint"><div className={`canvas-frame ${grid?'pixel-grid':''}`} style={{ width:64*zoom,height:64*zoom,'--pixel':`${zoom}px` } as React.CSSProperties}><canvas width={64} height={64} ref={canvas} aria-label="64 by 64 pixel skin editor" onPointerDown={start} onPointerMove={move} onPointerUp={end} onPointerCancel={end}/>{part&&<div className="canvas-selection" style={{ left:area.x*zoom,top:area.y*zoom,width:area.w*zoom,height:area.h*zoom }}/>}</div></div>
      <div className="editor-tools"><input type="color" aria-label="Artist color" value={color} onChange={e=>setColor(e.target.value)}/><input className="hex-input" aria-label="Custom hex color" maxLength={7} value={color} onChange={e=>setColor(e.target.value)}/><div className="swatches">{recent.map(v=><button key={v} title={v} aria-label={v} style={{ background:v }} onClick={()=>setColor(v)}/>)}</div></div>
      <div className="form-grid"><label>Brush size<input type="range" min={1} max={8} value={brush} onChange={e=>setBrush(+e.target.value)}/></label><label>Opacity<input type="range" min={.05} max={1} step={.05} value={opacity} onChange={e=>setOpacity(+e.target.value)}/></label><label>Zoom<input type="range" min={3} max={11} value={zoom} onChange={e=>setZoom(+e.target.value)}/></label><label className="check"><input type="checkbox" checked={mirror} onChange={e=>setMirror(e.target.checked)}/> Mirror strokes</label></div>
    </section><section className="panel studio-stage form-stack"><h2>Live Preview</h2><div className="stage"><PlayerSkin skin={image} model={model} layers={outer} visibleParts={isolate&&part?[part]:undefined} spin={false}/></div>
      <div className="form-grid"><label>Body part<Select value={part} onChange={e=>setPart(e.target.value)}><option value="">Full texture</option>{Object.entries(parts).map(([id,name])=><option value={id} key={id}>{name}</option>)}</Select></label><label>Texture layer<Select value={layer} onChange={e=>setLayer(e.target.value as typeof layer)}><option value="base">Base</option><option value="outer">Outer</option></Select></label><label>Model<Select value={model} onChange={e=>setModel(e.target.value as Skin['model'])}><option value="default">Steve</option><option value="slim">Alex slim</option></Select></label></div>
      <div className="actions"><label className="check"><input type="checkbox" checked={outer} onChange={e=>setOuter(e.target.checked)}/> Outer layer</label><label className="check"><input type="checkbox" checked={isolate} onChange={e=>setIsolate(e.target.checked)}/> Isolate body part</label></div>
      <div className="actions"><button className="btn small" onClick={()=>clear()}>Clear selection</button><button className="btn small" onClick={()=>setReset(true)}>Reset changes</button></div>
      <div className="actions"><button className="btn primary" onClick={()=>void perform(()=>saveSkin(),'Skin saved')}><Save size={16}/> Save as</button><button className="btn" onClick={()=>{const a=document.createElement('a');a.href=image;a.download=`${name||'skin'}.png`;a.click()}}><Download size={16}/> Export PNG</button><button className="btn" onClick={()=>void perform(()=>saveSkin(true),'Skin applied')}>Apply</button></div>
    </section></div>
    {reset&&<Confirm title="Reset the skin?" text="Return to the original texture for this project." confirm="Reset" onClose={()=>setReset(false)} onConfirm={()=>load(original.current,true)}/>}
  </>
}
