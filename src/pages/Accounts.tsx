import { Check, LogIn, Pencil, Plus, RefreshCw, ShieldCheck, Trash2, UserRound, Users } from 'lucide-react'
import { useState } from 'react'
import { api, date, desktop } from '../services/launcher'
import { activeAccount, perform, useLauncher } from '../stores/launcher'
import { Avatar, Confirm, Empty, Modal, PageHeading } from '../components/ui'
import { MicrosoftSignIn } from '../components/MicrosoftSignIn'
import { ProfileModal } from './Welcome'
import type { Account } from '../types'

export default function Accounts() {
  const { data,go,load }=useLauncher()
  const [local,setLocal]=useState(false)
  const [busy,setBusy]=useState(false)
  const [refreshing,setRefreshing]=useState<string>()
  const [remove,setRemove]=useState<Account>()
  const [rename,setRename]=useState<Account>()
  const [name,setName]=useState('')
  const active=activeAccount(data)
  const configured=data?.microsoftConfigured ?? false
  const signInHelp = !configured
    ? 'Online sign-in is unavailable in this build.'
    : data?.launchAccount === 'reauthenticate'
      ? 'Sign in again to reconnect your saved Microsoft account.'
      : 'Sign in with your Minecraft Java Edition account to play on online multiplayer servers and Realms.'
  const refresh=async(id:string)=>{
    setRefreshing(id)
    const account=await perform(()=>api<Account>('refresh',{ id }),'Microsoft session refreshed')
    if(!account)await load()
    setRefreshing(undefined)
  }
  return <><PageHeading title="Accounts" subtitle="Use a Microsoft account for online play or an offline account for local and offline play." icon={<Users/>} actions={<button className="btn" disabled={!desktop} onClick={()=>setLocal(true)}><Plus size={17}/> Add offline account</button>}/>
    <div className="panel account-banner">
      <div className="heading-icon"><ShieldCheck/></div>
      <div><h2>Microsoft sign-in</h2><p>{signInHelp}</p></div>
      <div className="actions">
        <MicrosoftSignIn disabled={!!refreshing} onBusyChange={setBusy}/>
      </div>
    </div>
    <section className="panel form-stack">
      <div className="section-head"><h2>Saved accounts</h2></div>
      {data?.accounts.length ? data.accounts.map(account=><div className="resource-row" key={account.id}>
        <Avatar account={account}/>
        <div className="row-description">
          <strong>{account.name} {active?.id===account.id&&<span className="meta-pill"><Check size={12}/> Active</span>}</strong>
          <span>{account.kind==='microsoft'?'Microsoft · Java Edition':'Offline · Local profile'} · Last used {date(account.lastUsed)}</span>
        </div>
        {active?.id!==account.id&&<button className="btn small" disabled={busy||!!refreshing} onClick={()=>void perform(()=>api('switch',{ id:account.id }),'Account switched').then(()=>go('home'))}><LogIn size={15}/> Switch</button>}
        {account.kind==='microsoft'
          ? <button className="icon-btn" title="Refresh sign-in" disabled={busy||!!refreshing} onClick={()=>void refresh(account.id)}><RefreshCw size={16}/></button>
          : <button className="icon-btn" title="Rename profile" onClick={()=>{setRename(account);setName(account.name)}}><Pencil size={16}/></button>}
        <button className="icon-btn danger-text" title="Remove account" disabled={busy||!!refreshing} onClick={()=>setRemove(account)}><Trash2 size={16}/></button>
      </div>) : <Empty title="No saved accounts" text="Sign in with Microsoft or create a local profile." icon={<UserRound/>}/>}
    </section>
    {local&&<ProfileModal close={()=>setLocal(false)}/>}
    {rename&&<Modal title="Rename offline profile" onClose={()=>setRename(undefined)}><form className="form-stack" onSubmit={async e=>{e.preventDefault();const updated=await perform(()=>api<Account>('renameAccount',{ id:rename.id,name }),'Profile renamed');if(updated)setRename(undefined)}}><label>Username<input autoFocus required pattern="[A-Za-z0-9_]{3,16}" value={name} onChange={e=>setName(e.target.value)}/></label><div className="modal-actions"><button className="btn primary">Save name</button></div></form></Modal>}
    {remove&&<Confirm title={`Remove ${remove.name}?`} text="This removes the saved profile and any credentials stored by Eclipe for it." confirm="Remove account" onClose={()=>setRemove(undefined)} onConfirm={()=>void perform(()=>api('removeAccount',{ id:remove.id }),'Account removed')}/>}
  </>
}
