import assert from 'node:assert/strict'
import { execFileSync, spawn } from 'node:child_process'
import { mkdtemp, rm, writeFile } from 'node:fs/promises'
import { createServer } from 'node:net'
import { tmpdir } from 'node:os'
import { join, resolve } from 'node:path'
import { setTimeout as sleep } from 'node:timers/promises'

const exe = resolve(process.argv[2] || 'src-tauri/target/release/eclipe-client.exe')
const verifySignInWindow = process.argv.includes('--verify-sign-in-window')
const expectMicrosoftSignIn = verifySignInWindow || process.argv.includes('--microsoft-configured')
const testClientId = '5b1fa099-a80a-470a-a64b-b88803384666'
const temp = await mkdtemp(join(tmpdir(), 'eclipe-desktop-test-'))
const server = createServer()
await new Promise((resolve, reject) => { server.once('error', reject); server.listen(0, '127.0.0.1', resolve) })
const port = server.address().port
await new Promise(resolve => server.close(resolve))
const app = spawn(exe, [], {
  windowsHide: true, stdio: 'ignore',
  env: { ...process.env, APPDATA: temp, ECLIPE_MICROSOFT_CLIENT_ID: verifySignInWindow ? testClientId : '', WEBVIEW2_USER_DATA_FOLDER: join(temp,'webview'),
    WEBVIEW2_ADDITIONAL_BROWSER_ARGUMENTS: `--remote-debugging-port=${port} --enable-unsafe-swiftshader --use-angle=swiftshader` },
})
let ws
try {
  let page
  for (let i=0;i<100;i++) {
    try {
      const pages = await (await fetch(`http://127.0.0.1:${port}/json/list`)).json()
      page = pages.find(target => target.type === 'page')
      if (page) break
    } catch {}
    await sleep(250)
  }
  assert(page,'Unable to find the launcher WebView')
  ws = new WebSocket(page.webSocketDebuggerUrl)
  await new Promise((resolve,reject) => { ws.onopen=resolve; ws.onerror=reject })
  const pending = new Map()
  let sequence = 0
  ws.onmessage = ({ data }) => {
    const result = JSON.parse(data)
    const answer = pending.get(result.id)
    if (answer) { pending.delete(result.id); answer(result) }
  }
  const send = (method, params = {}) => new Promise((resolve,reject) => {
    const id = ++sequence
    pending.set(id,({ result,error }) => error ? reject(new Error(error.message)) : resolve(result))
    ws.send(JSON.stringify({ id,method,params }))
  })
  const evaluate = async expression => {
    const answer = await send('Runtime.evaluate',{ expression,awaitPromise:true,returnByValue:true })
    if (answer.exceptionDetails) throw new Error(answer.exceptionDetails.exception?.value || answer.exceptionDetails.exception?.description || answer.exceptionDetails.text)
    return answer.result.value
  }
  const wait = async (expression, message) => {
    for (let attempt=0;attempt<80;attempt++) {
      if (await evaluate(expression)) return
      await sleep(200)
    }
    throw new Error(message)
  }
  const request = (action,body={}) => evaluate(`window.__TAURI_INTERNALS__.invoke('request',${JSON.stringify({ action,body })})`)
  const clickText = text => evaluate(`[...document.querySelectorAll('button')].find(b=>b.textContent.trim()===${JSON.stringify(text)})?.click()`)
  const hasButton = text => `[...document.querySelectorAll('button')].some(b=>b.textContent.trim()===${JSON.stringify(text)} && !b.disabled)`
  await wait("document.body?.innerText.includes('Your Adventure.')",'Welcome did not render')
  assert.equal((await request('bootstrap')).accounts.length,0)
  assert.equal(await request('updateConfigured'), true, 'The release must have a signed HTTPS update feed')
  assert.equal(await evaluate(hasButton('Sign in with Microsoft')),expectMicrosoftSignIn)
  assert.equal(await evaluate(hasButton('Open official Minecraft Launcher')),false)
  assert.equal(await evaluate(hasButton('Eclipe sign-in settings')),false)
  await clickText('Add offline account')
  await wait("!!document.querySelector('dialog[open] input')",'Offline profile modal did not open')
  await evaluate(`(() => {
    const field=document.querySelector('dialog[open] input')
    Object.getOwnPropertyDescriptor(HTMLInputElement.prototype,'value').set.call(field,'SmokeTester')
    field.dispatchEvent(new Event('input',{bubbles:true}))
  })()`)
  await clickText('Create profile')
  await wait("document.querySelector('.hero h2')?.textContent.includes('SmokeTester')",'Home did not reflect the new profile')
  assert.equal((await request('bootstrap')).accounts[0].kind,'offline')
  assert.equal((await request('bootstrap')).launchAccount,'verifyOwnership')
  assert.equal((await request('bootstrap')).offlineReady,false)
  const instance = await request('addInstance',{ instance:{ name:'Smoke instance',version:'1.21.11',loader:'vanilla' } })
  assert(instance.id)
  await assert.rejects(request('launch',{ id:instance.id }),/verify Minecraft Java Edition ownership/i)
  await assert.rejects(request('launch',{ id:instance.id,offline:true }),/verify Minecraft Java Edition ownership/i)
  assert.equal((await request('downloads')).length,0)
  const info = await request('instanceInfo',{ id:instance.id })
  assert.equal(info.content,0)
  const skin = await request('addSkin',{ name:'Original Eclipse',path:resolve('public/default-skins/lunar.png') })
  await request('applySkin',{ id:skin.id })
  assert.equal((await request('bootstrap')).accounts[0].skin,skin.image)
  await clickText('Cosmetics')
  await wait("document.body.innerText.includes('Player preview')",'Wardrobe did not load')
  await clickText('Equip')
  await wait("(async()=> (await window.__TAURI_INTERNALS__.invoke('request',{action:'bootstrap',body:{}})).cosmetics.equipped?.Capes === 'cape-arcanum')()",'Wardrobe selection did not persist')
  await clickText('Home')
  await wait("!!document.querySelector('.hero canvas') && !document.querySelector('.hero canvas').hidden",'Home 3D preview was unavailable')
  await wait("[...document.querySelectorAll('button')].some(b=>b.textContent.trim()==='Sign in to play' && !b.disabled)",'Play did not show the account action')
  await clickText('Sign in to play')
  await wait("document.querySelector('h1')?.textContent === 'Accounts'",'The play button did not open Accounts')
  assert.equal((await request('bootstrap')).microsoftConfigured,expectMicrosoftSignIn)
  assert.equal(await evaluate(hasButton('Sign in with Microsoft')),expectMicrosoftSignIn)
  assert.equal(await evaluate(hasButton('Open official Minecraft Launcher')),false)
  assert.equal(await evaluate(hasButton('Eclipe sign-in settings')),false)
  assert.equal(await evaluate(hasButton('Add offline account')),true)
  if (!expectMicrosoftSignIn) await assert.rejects(request('microsoft'),/sign-in is unavailable/i)
  if (verifySignInWindow) {
    await clickText('Sign in with Microsoft')
    let signInPage
    for (let attempt=0;attempt<80;attempt++) {
      const pages = await (await fetch(`http://127.0.0.1:${port}/json/list`)).json()
      signInPage = pages.find(target => target.type === 'page' && target.id !== page.id &&
        target.url.startsWith('https://login.microsoftonline.com/'))
      if (signInPage) break
      await sleep(200)
    }
    assert(signInPage,'A separate window did not open Microsoft sign-in')
    const signInUrl = new URL(signInPage.url)
    assert.equal(signInUrl.searchParams.get('client_id'),testClientId)
    assert.equal(signInUrl.searchParams.get('code_challenge_method'),'S256')
    assert.equal(signInUrl.searchParams.get('prompt'),'select_account')
    execFileSync('powershell.exe', ['-NoProfile','-NonInteractive','-Command',`
      Add-Type @'
      using System;
      using System.Runtime.InteropServices;
      using System.Text;
      public static class SignInTestWindow {
          private delegate bool VisitWindow(IntPtr hwnd, IntPtr lParam);
          [DllImport("user32.dll")] private static extern bool EnumWindows(VisitWindow visit, IntPtr lParam);
          [DllImport("user32.dll")] private static extern uint GetWindowThreadProcessId(IntPtr hwnd, out uint pid);
          [DllImport("user32.dll", CharSet = CharSet.Unicode)] private static extern int GetWindowText(IntPtr hwnd, StringBuilder text, int size);
          [DllImport("user32.dll")] private static extern bool PostMessage(IntPtr hwnd, uint msg, IntPtr wParam, IntPtr lParam);
          public static bool Close(uint pid) {
              bool posted = false;
              EnumWindows((hwnd, lParam) => {
                  uint owner;
                  GetWindowThreadProcessId(hwnd, out owner);
                  if (owner != pid) return true;
                  var title = new StringBuilder(256);
                  GetWindowText(hwnd, title, title.Capacity);
                  if (title.ToString() != "Sign in with Microsoft") return true;
                  posted = PostMessage(hwnd, 0x0010, IntPtr.Zero, IntPtr.Zero);
                  return false;
              }, IntPtr.Zero);
              return posted;
          }
      }
'@
      if (-not [SignInTestWindow]::Close(${app.pid})) { exit 1 }
    `], { windowsHide:true })
    await wait(hasButton('Sign in with Microsoft'),'Closing the sign-in window did not release the launcher')
    assert.equal((await request('bootstrap')).accounts.length,1)
  }
  await clickText('Home')
  await wait("!!document.querySelector('.hero canvas')",'Home did not return')
  if (process.env.ECLIPE_SMOKE_SCREENSHOT) {
    await sleep(900)
    const capture=await send('Page.captureScreenshot',{ format:'png',captureBeyondViewport:false })
    await writeFile(resolve(process.env.ECLIPE_SMOKE_SCREENSHOT),Buffer.from(capture.data,'base64'))
  }
  const destination=join(temp,'instance.zip')
  await request('fileAction',{ id:instance.id,operation:'exportInstance',destination })
  const preview=await request('previewImport',{ path:destination })
  assert.equal(preview.kind,'eclipe')
  assert.equal(preview.version,'1.21.11')
  const importJob=await request('import',{ path:destination,name:'Imported smoke instance' })
  await wait(`(async()=> (await window.__TAURI_INTERNALS__.invoke('request',{action:'downloads',body:{}})).some(j=>j.id===${JSON.stringify(importJob)}&&j.status==='completed'))()`,'Instance import did not complete')
  const exported=join(temp,'backup.zip')
  await request('backupLauncher',{ destination:exported })
  await request('restoreLauncher',{ source:exported })
  assert.equal((await request('bootstrap')).instances.length,4)
  await request('deleteInstance',{ id:instance.id })
  assert.equal((await request('bootstrap')).instances.length,3)
  console.log('Desktop smoke test passed (Microsoft sign-in, profiles, skin apply, wardrobe, WebGL, instance import and backup restore).')
} finally {
  ws?.close()
  app.kill()
  await sleep(1200)
  try { await rm(temp,{ recursive:true,force:true,maxRetries:5,retryDelay:250 }) } catch { console.log(`Isolated smoke test data remains in ${temp}`) }
}
