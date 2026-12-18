import { useEffect, useRef, useState } from 'react'
import { SkinViewer, IdleAnimation, RunningAnimation, WalkingAnimation, WaveAnimation } from 'skinview3d'
import { BoxGeometry, Group, Mesh, MeshStandardMaterial, OctahedronGeometry, Points, PointsMaterial, BufferGeometry, Float32BufferAttribute, RingGeometry } from 'three'
import { Crosshair, RotateCcw, RotateCw, UserRound } from 'lucide-react'
import { useLauncher } from '../stores/launcher'
import type { Account, CosmeticConfig } from '../types'

export const defaultSkin = '/default-skins/arcanum.png'
export type Animation = 'Idle' | 'Walk' | 'Run' | 'Wave' | 'Still'
type CameraSide = 'front' | 'back' | 'side'
const animations = { Idle: IdleAnimation, Walk: WalkingAnimation, Run: RunningAnimation, Wave: WaveAnimation }

function resetCamera(viewer: SkinViewer, side: CameraSide) {
  viewer.resetCameraPose()
  const position = viewer.camera.position
  if (side === 'back') { position.x *= -1; position.z *= -1 }
  if (side === 'side') { position.x = position.z; position.z = 0 }
  viewer.controls.update()
}

export function PlayerSkin({ account, skin, model, cape, cosmetics, animation = 'Idle', layers = true, side = 'front', visibleParts, controls = true, spin = true }: {
  account?: Account; skin?: string; model?: 'default' | 'slim'; cape?: string; cosmetics?: CosmeticConfig; animation?: Animation;
  layers?: boolean; side?: CameraSide; controls?: boolean; spin?: boolean; visibleParts?: string[]
}) {
  const wrap = useRef<HTMLDivElement>(null)
  const canvas = useRef<HTMLCanvasElement>(null)
  const viewer = useRef<SkinViewer | null>(null)
  const [failed, setFailed] = useState(false)
  const [rotate, setRotate] = useState(spin)
  const settings = useLauncher(s => s.data?.settings)
  const motion = (settings?.motion ?? true) && !matchMedia('(prefers-reduced-motion: reduce)').matches
  useEffect(() => {
    if (!canvas.current || !wrap.current) return
    const node = wrap.current
    let preview: SkinViewer
    try {
      preview = new SkinViewer({ canvas: canvas.current, zoom: .83, fov: 46, pixelRatio: settings?.lowPerformance ? 1 : Math.min(devicePixelRatio, 1.7) })
    } catch { setFailed(true); return }
    viewer.current = preview
    preview.globalLight.intensity = 2.9
    preview.cameraLight.intensity = 1.1
    preview.controls.enableDamping = true
    const resize = new ResizeObserver(() => preview.setSize(Math.max(1, node.clientWidth), Math.max(1, node.clientHeight)))
    resize.observe(node)
    let intersecting = true
    const update = () => {
      const gameInForeground = !document.hasFocus() && useLauncher.getState().jobs.some(job => job.status === 'running')
      preview.renderPaused = document.hidden || !intersecting || gameInForeground
    }
    const intersection = new IntersectionObserver(([entry]) => { intersecting = entry.isIntersecting; update() })
    intersection.observe(node)
    const unsubscribe = useLauncher.subscribe((state, previous) => { if (state.jobs !== previous.jobs) update() })
    document.addEventListener('visibilitychange', update)
    window.addEventListener('focus', update)
    window.addEventListener('blur', update)
    update()
    return () => {
      unsubscribe()
      resize.disconnect()
      intersection.disconnect()
      document.removeEventListener('visibilitychange', update)
      window.removeEventListener('focus', update)
      window.removeEventListener('blur', update)
      preview.dispose()
      viewer.current = null
    }
  }, [settings?.lowPerformance])
  useEffect(() => {
    const preview = viewer.current
    if (!preview) return
    let current = true
    const source = skin || account?.skin || defaultSkin
    const image = new Image()
    if (source.startsWith('https:')) image.crossOrigin = 'anonymous'
    image.onload = () => { if (current && !preview.disposed) { try { preview.loadSkin(image, { model: model || account?.model || 'default' }); preview.render() } catch { void preview.loadSkin(defaultSkin).catch(() => setFailed(true)) } } }
    image.onerror = () => { if (current && !preview.disposed) void preview.loadSkin(defaultSkin).catch(() => setFailed(true)) }
    image.src = source
    return () => { current = false }
  }, [skin, account?.skin, account?.model, model, settings?.lowPerformance])
  useEffect(() => {
    const preview = viewer.current
    if (!preview) return
    const wardrobe = cosmetics?.equipped || {}
    const texture = cape ?? (wardrobe.Capes ? `/cosmetic-assets/${wardrobe.Capes}.png` : account?.cape)
    if (!texture) preview.loadCape(null)
    else {
      const image = new Image()
      if (texture.startsWith('https:')) image.crossOrigin = 'anonymous'
      image.onload = () => { if (!preview.disposed) preview.loadCape(image) }
      image.onerror = () => { if (!preview.disposed) preview.loadCape(null) }
      image.src = texture
      return () => { image.onload = null; image.onerror = null }
    }
  }, [cape, cosmetics?.equipped, account?.cape, settings?.lowPerformance])
  useEffect(() => {
    const preview = viewer.current
    if (!preview) return
    preview.autoRotate = rotate && motion
    preview.autoRotateSpeed = 0.22 * (settings?.animationIntensity ?? 1)
    preview.animation = motion && animation !== 'Still' ? new animations[animation]() : null
    if (preview.animation) preview.animation.speed = (cosmetics?.speed ?? 1) * (settings?.animationIntensity ?? 1)
    preview.playerObject.skin.setOuterLayerVisible(layers)
    for (const part of ['head', 'body', 'leftArm', 'rightArm', 'leftLeg', 'rightLeg'] as const) preview.playerObject.skin[part].visible = !visibleParts || visibleParts.includes(part)
    resetCamera(preview, side)
  }, [animation, rotate, layers, side, visibleParts, motion, cosmetics?.speed, settings?.animationIntensity, settings?.lowPerformance])
  useEffect(() => {
    const preview = viewer.current
    if (!preview) return
    const equipped = cosmetics?.equipped || {}
    const material = new MeshStandardMaterial({ color: cosmetics?.color || '#c084fc', emissive: cosmetics?.color || '#702bd1', emissiveIntensity: .25 })
    const group = new Group()
    const head = new Group()
    const wing = new Group()
    const add = (parent: Group, x: number, y: number, z: number, w: number, h: number, d: number) => {
      const mesh = new Mesh(new BoxGeometry(w, h, d), material)
      mesh.position.set(x,y,z); parent.add(mesh); return mesh
    }
    if (equipped.Hats || equipped.Crowns) {
      const id = equipped.Hats || equipped.Crowns
      if (id?.includes('halo')) {
        const ring = new Mesh(new RingGeometry(5,5.7,32), material)
        ring.rotation.x = -Math.PI / 2; ring.position.y = 4.8; head.add(ring)
      } else if (id?.includes('horn') || id?.includes('ears')) {
        add(head,-3.5,2,0,1.5,3,1.5).rotation.z = .32
        add(head,3.5,2,0,1.5,3,1.5).rotation.z = -.32
      } else {
        add(head,0,1.8,0,9,1,9)
        for (const x of [-3.7,0,3.7]) add(head,x,3,4.1,1.1,id?.includes('wizard') ? 3.8 : 2.3,1)
      }
    }
    if (equipped.Wings) {
      for (const side of [-1,1]) {
        const panel = new Group()
        panel.position.set(side * 2.8, -2, -3)
        for (const i of [0,1,2,3]) add(panel,side * (2.4+i*1.9),3.5-i*.9,-i*.38,2.6,6-i*.55,.45).rotation.z = side * (.48 + i * .12)
        wing.add(panel)
      }
      preview.playerObject.skin.body.add(wing)
    }
    if (equipped.Accessories || equipped['Back Accessories']) {
      const id = equipped.Accessories || equipped['Back Accessories']
      if (id?.includes('mask')) add(head,0,-2.7,4.25,6,2,.5)
      else if (id?.includes('backpack')) add(wing,0,-6,-3.7,6,7,2)
      else if (id?.includes('sword')) add(wing,0,-4,-3.8,1.2,13,1).rotation.z = .46
      else {
        const gem = new Mesh(new OctahedronGeometry(2), material)
        gem.position.set(7,-2,0); group.add(gem)
      }
      if (!wing.parent) preview.playerObject.skin.body.add(wing)
    }
    if (equipped.Particles || equipped.Auras) {
      const count = settings?.lowPerformance ? 10 : 35
      const positions = Array.from({ length: count }, (_, i) => {
        const theta = i * 2.399963
        const radius = 8 + i % 5 * .55
        return [Math.cos(theta)*radius, -10+i%13*1.7, Math.sin(theta)*radius]
      }).flat()
      const geometry = new BufferGeometry().setAttribute('position', new Float32BufferAttribute(positions,3))
      const points = new Points(geometry, new PointsMaterial({ color: cosmetics?.particleColor || '#bf90ff', transparent: true, opacity: .75, size: .53 }))
      group.add(points)
    }
    preview.playerObject.skin.head.add(head)
    preview.playerObject.add(group)
    let frame = 0
    const animate = (time: number) => {
      if (!preview.renderPaused) {
        const phase = time / 1000 * (cosmetics?.speed ?? 1)
        group.rotation.y = phase * .5
        wing.children.filter(child => child instanceof Group).forEach((child,i) => { child.rotation.y = Math.sin(phase * 2.6) * .28 * (i === 0 ? -1 : 1) })
      }
      frame = requestAnimationFrame(animate)
    }
    if (motion && (group.children.length || equipped.Wings)) frame = requestAnimationFrame(animate)
    return () => {
      cancelAnimationFrame(frame)
      for (const item of [head, wing, group]) {
        item.removeFromParent()
        item.traverse((child) => {
          if (child instanceof Mesh || child instanceof Points) {
            child.geometry.dispose()
            if (child.material !== material && !Array.isArray(child.material)) child.material.dispose()
          }
        })
      }
      material.dispose()
    }
  }, [cosmetics, motion, settings?.lowPerformance])
  return <div className="player" ref={wrap}>
    <div className="player-shadow"/>
    <canvas ref={canvas} aria-label="Interactive Minecraft skin preview" hidden={failed}/>
    {failed && <div className="player-unavailable"><UserRound size={36}/> 3D preview requires WebGL</div>}
    {controls && !failed && <div className="player-controls">
      <button className="icon-btn" title="Reset camera" onClick={() => { setRotate(false); if (viewer.current) resetCamera(viewer.current, side) }}><Crosshair size={15}/></button>
      <button className={`icon-btn ${rotate ? 'selected' : ''}`} title={rotate ? 'Pause rotation' : 'Auto rotate'} onClick={() => setRotate(!rotate)}>{rotate ? <RotateCcw size={15}/> : <RotateCw size={15}/>}</button>
    </div>}
  </div>
}
