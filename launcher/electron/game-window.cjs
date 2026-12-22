const {t:__t}=require('./i18n.cjs');
const { execFile } = require('node:child_process');
const { promisify } = require('node:util');
const exec = promisify(execFile);

function windowCommand(pid, focus) {
  if (!Number.isSafeInteger(pid) || pid < 1) throw new Error(__t("Некорректный процесс игры"));
  return `$ErrorActionPreference = 'Stop'
Add-Type -TypeDefinition @'
using System;
using System.Text;
using System.Runtime.InteropServices;
public class ApexWindow {
  public delegate bool EnumProc(IntPtr h, IntPtr l);
  [DllImport("user32.dll")] static extern bool EnumWindows(EnumProc f, IntPtr l);
  [DllImport("user32.dll")] static extern uint GetWindowThreadProcessId(IntPtr h, out uint pid);
  [DllImport("user32.dll", CharSet=CharSet.Unicode)] static extern int GetClassName(IntPtr h, StringBuilder s, int n);
  [DllImport("user32.dll")] static extern bool IsWindowVisible(IntPtr h);
  [DllImport("user32.dll")] static extern bool ShowWindow(IntPtr h, int cmd);
  [DllImport("user32.dll")] static extern bool SetForegroundWindow(IntPtr h);
  public static bool Find(uint target, bool focus) {
    bool found = false;
    EnumWindows((h,l)=> {
      uint pid; GetWindowThreadProcessId(h,out pid); if(pid!=target) return true;
      var cls = new StringBuilder(128); GetClassName(h,cls,128);
      if(cls.ToString() != "LWJGL" && cls.ToString() != "GLFW30") return true;
      if(focus) { ShowWindow(h,9); ShowWindow(h,5); SetForegroundWindow(h); }
      found = IsWindowVisible(h); return !found;
    },IntPtr.Zero);
    return found;
  }
}
'@
if ([ApexWindow]::Find(${pid}, $${focus ? 'true' : 'false'})) { 'visible' } else { 'missing' }`;
}

async function findGameWindow(pid, { focus = false } = {}) {
  if (process.platform !== 'win32') return true;
  const command = Buffer.from(windowCommand(pid, focus), 'utf16le').toString('base64');
  const { stdout } = await exec('powershell.exe', ['-NoProfile', '-NonInteractive', '-EncodedCommand', command], { windowsHide: true, timeout: 10000 });
  return stdout.trim() === 'visible';
}
module.exports = { findGameWindow, windowCommand };
async function gameWindows(){
 if(process.platform!=='win32')return [];
 const script=`$ErrorActionPreference='Stop'
Add-Type -TypeDefinition @'
using System;using System.Text;using System.Collections.Generic;using System.Runtime.InteropServices;
public class ApexCaptureWindows {
 public delegate bool EnumProc(IntPtr h,IntPtr l);
 [DllImport("user32.dll")]static extern bool EnumWindows(EnumProc f,IntPtr l);
 [DllImport("user32.dll")]static extern uint GetWindowThreadProcessId(IntPtr h,out uint p);
 [DllImport("user32.dll",CharSet=CharSet.Unicode)]static extern int GetClassName(IntPtr h,StringBuilder s,int n);
 [DllImport("user32.dll")]static extern bool IsIconic(IntPtr h);
 public class Window {public string handle;public uint pid;public bool minimized;}
 public static Window[] List(){var list=new List<Window>();EnumWindows((h,l)=>{var cls=new StringBuilder(128);GetClassName(h,cls,128);if(cls.ToString()=="LWJGL"||cls.ToString()=="GLFW30"){uint pid;GetWindowThreadProcessId(h,out pid);list.Add(new Window{handle=h.ToInt64().ToString(),pid=pid,minimized=IsIconic(h)});}return true;},IntPtr.Zero);return list.ToArray();}
}
@END@
ConvertTo-Json -InputObject @([ApexCaptureWindows]::List()) -Compress`;
 const command=Buffer.from(script.replace('@END@',"'@"),'utf16le').toString('base64');const {stdout}=await exec('powershell.exe',['-NoProfile','-NonInteractive','-EncodedCommand',command],{windowsHide:true,timeout:10000});const result=JSON.parse(stdout.replace(/^\uFEFF/,''));return Array.isArray(result)?result:result?[result]:[];
}
module.exports.gameWindows=gameWindows;
