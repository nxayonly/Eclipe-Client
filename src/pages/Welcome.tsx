import { ArrowRight, Box, ShieldCheck, Sparkles, UserRound } from 'lucide-react'
import { useState } from 'react'
import { api, desktop } from '../services/launcher'
import { perform, useLauncher } from '../stores/launcher'
import { Modal, Select } from '../components/ui'
import { PlayerSkin } from '../components/PlayerSkin'
import { MicrosoftSignIn } from '../components/MicrosoftSignIn'

export function ProfileModal({ close }: { close: () => void }) {
  const [name, setName] = useState('')
  const [waiting, setWaiting] = useState(false)
  const go = useLauncher(s => s.go)
  return <Modal title="Add an offline account" onClose={close}><form className="form-stack" onSubmit={async e => {
    e.preventDefault(); setWaiting(true)
    const account = await perform(() => api<object>('offline',{ name }), 'Local profile created')
    setWaiting(false)
    if (account) { close(); go('home') }
  }}><p className="muted">Use a local username to play single-player, LAN, or offline servers.</p>
    <label>Username<input autoFocus value={name} onChange={e => setName(e.target.value)} pattern="[A-Za-z0-9_]{3,16}" maxLength={16} required placeholder="3–16 letters, digits or underscores"/></label>
    <div className="modal-actions"><button type="button" className="btn" onClick={close}>Cancel</button><button className="btn primary" disabled={waiting}>Create profile</button></div>
  </form></Modal>
}
export default function Welcome() {
  const [local, setLocal] = useState(false)
  const welcome = useLauncher(s => s.welcome)
  const accounts = useLauncher(s => s.data?.accounts)
  const microsoftConfigured = useLauncher(s => s.data?.microsoftConfigured)
  return <main className="welcome">
    <div className="welcome-backdrop"/>
    <div className="welcome-content">
      <div className="welcome-brand"><img src="/logo.svg" alt=""/><div><strong>Eclipe Client</strong><span>ARCANUM EDITION</span></div></div>
      <span className="hero-kicker"><Sparkles size={14}/> MINECRAFT JAVA EDITION LAUNCHER</span>
      <h1>Your World.<br/><em>Your Adventure.</em></h1>
      <p>Welcome to Eclipe Arcanum. Manage your Minecraft instances, discover mods, and make your player your own.</p>
      <div className="welcome-actions">
        {!!accounts?.length && <button className="btn primary" onClick={welcome}>Choose a saved account <ArrowRight size={18}/></button>}
        <MicrosoftSignIn/>
        <button className="btn ghost" disabled={!desktop} onClick={() => setLocal(true)}><UserRound size={17}/> Add offline account</button>
      </div>
      {desktop && !microsoftConfigured && <p className="muted">Online sign-in is unavailable in this build.</p>}
      {!desktop && <div className="notice"><Box size={17}/> Open Eclipe Client for Windows to manage accounts and launch Minecraft.</div>}
      <div className="welcome-links">
        <button onClick={() => void perform(() => api('external',{ url: 'https://www.minecraft.net/eula' }), undefined, false)}>Minecraft EULA</button>
        <button onClick={() => void perform(() => api('external',{ url: 'https://privacy.microsoft.com/privacystatement' }), undefined, false)}>Microsoft Privacy</button>
        <Select aria-label="Launcher language" defaultValue="English"><option>English</option></Select>
      </div>
    </div>
    <div className="welcome-player"><PlayerSkin controls={false}/><div className="welcome-caption"><ShieldCheck size={15}/> Microsoft account sign-in</div></div>
    {local && <ProfileModal close={() => setLocal(false)}/>}
  </main>
}
