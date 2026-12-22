$ErrorActionPreference='Stop'
[Console]::InputEncoding=New-Object System.Text.UTF8Encoding($false)
[Console]::OutputEncoding=New-Object System.Text.UTF8Encoding($false)
Add-Type -AssemblyName System.Runtime.WindowsRuntime
Add-Type -TypeDefinition @"
using System;
using System.IO;
using System.Runtime.InteropServices;
using System.Runtime.InteropServices.ComTypes;
public static class ApexArtwork {
 [DllImport("shcore.dll",PreserveSig=false)]
 private static extern void CreateStreamOverRandomAccessStream([MarshalAs(UnmanagedType.IUnknown)]object input,ref Guid iid,[MarshalAs(UnmanagedType.Interface)]out IStream stream);
 public static string Read(object input) {
  IStream stream=null;IntPtr count=Marshal.AllocHGlobal(4);
  try {
   Guid iid=new Guid("0000000c-0000-0000-C000-000000000046");
   CreateStreamOverRandomAccessStream(input,ref iid,out stream);
   System.Runtime.InteropServices.ComTypes.STATSTG stat;stream.Stat(out stat,1);
   if(stat.cbSize<1||stat.cbSize>1048576)return "";
   using(var output=new MemoryStream()) {
    var bytes=new byte[16384];long remaining=stat.cbSize;
    while(remaining>0){stream.Read(bytes,(int)Math.Min(bytes.Length,remaining),count);int read=Marshal.ReadInt32(count);if(read<1)break;output.Write(bytes,0,read);remaining-=read;}
    return Convert.ToBase64String(output.ToArray());
   }
  }finally{Marshal.FreeHGlobal(count);if(stream!=null)Marshal.ReleaseComObject(stream);}
 }
}
"@
$managerType=[Windows.Media.Control.GlobalSystemMediaTransportControlsSessionManager,Windows.Media.Control,ContentType=WindowsRuntime]
$propertiesType=[Windows.Media.Control.GlobalSystemMediaTransportControlsSessionMediaProperties,Windows.Media.Control,ContentType=WindowsRuntime]
$streamType=[Windows.Storage.Streams.IRandomAccessStreamWithContentType,Windows.Storage.Streams,ContentType=WindowsRuntime]
$asTask=([System.WindowsRuntimeSystemExtensions].GetMethods()|Where-Object {$_.Name -eq 'AsTask' -and $_.IsGenericMethod -and $_.GetParameters().Count -eq 1 -and $_.GetGenericArguments().Count -eq 1 -and $_.GetParameters()[0].ParameterType.Name -eq 'IAsyncOperation`1'})[0]
function Await($operation,$type){$task=$asTask.MakeGenericMethod($type).Invoke($null,@($operation));if(!$task.Wait(5000)){throw 'Media request timed out'};return $task.Result}
$manager=Await ($managerType::RequestAsync()) $managerType
$lastCoverKey='';$lastCover=''
$known=New-Object 'System.Collections.Generic.Dictionary[object,string]'
while($null -ne ($line=[Console]::ReadLine())){
 $request=$null
 try {
  $request=$line|ConvertFrom-Json
  $sessions=@($manager.GetSessions()|Select-Object -First 16);$rows=@();$live=@{}
  foreach($session in $sessions){if(!$known.ContainsKey($session)){$known[$session]=[guid]::NewGuid().ToString('N')};$id=$known[$session];$live[$id]=$session;$info=Await ($session.TryGetMediaPropertiesAsync()) $propertiesType;$rows+=@{id=$id;appId=$session.SourceAppUserModelId;title=$info.Title;artist=$info.Artist}}
  foreach($old in @($known.Keys)){if(!$sessions.Contains($old)){$known.Remove($old)|Out-Null}}
  $chosen=$null
  if($request.sourceId -and $live.ContainsKey([string]$request.sourceId)){$chosen=$live[[string]$request.sourceId]}
  if($request.action -ne 'status' -and $request.sourceId -and !$chosen){throw 'Music source is no longer available'}
  if(!$chosen -and $request.appId){$chosen=$sessions|Where-Object {$_.SourceAppUserModelId -eq $request.appId}|Select-Object -First 1}
  if(!$chosen){$current=$manager.GetCurrentSession();if($current){$chosen=$sessions|Where-Object {$_.SourceAppUserModelId -eq $current.SourceAppUserModelId}|Select-Object -First 1};if(!$chosen -and $sessions.Count){$chosen=$sessions[0]}}
  $result=@{available=$true;active=($null -ne $chosen);sources=$rows}
  if($chosen){
   $info=Await ($chosen.TryGetMediaPropertiesAsync()) $propertiesType;$playback=$chosen.GetPlaybackInfo();$timeline=$chosen.GetTimelineProperties();$controls=$playback.Controls
   $result.sourceId=$known[$chosen];$result.appId=$chosen.SourceAppUserModelId;$result.title=$info.Title;$result.artist=$info.Artist;$result.playing=([string]$playback.PlaybackStatus -eq 'Playing');$result.position=[math]::Max(0,$timeline.Position.TotalSeconds);$result.duration=[math]::Max(0,$timeline.EndTime.TotalSeconds);$result.canToggle=($controls.IsPauseEnabled -or $controls.IsPlayEnabled);$result.canNext=$controls.IsNextEnabled;$result.canPrevious=$controls.IsPreviousEnabled;$result.canSeek=$controls.IsPlaybackPositionEnabled
   if($request.action -ne 'status'){
    $operation=switch($request.action){'toggle'{$chosen.TryTogglePlayPauseAsync()};'next'{$chosen.TrySkipNextAsync()};'previous'{$chosen.TrySkipPreviousAsync()};'seek'{$chosen.TryChangePlaybackPositionAsync([long]([math]::Max(0,[math]::Min($result.duration,[double]$request.position))*10000000))};default{throw 'Unsupported media action'}}
    $result.accepted=Await $operation ([bool])
   }
   if($result.playing){$elapsed=([DateTimeOffset]::Now-$timeline.LastUpdatedTime).TotalSeconds;if($elapsed -gt 0 -and $elapsed -lt 86400){$result.position=[math]::Min($result.duration,$result.position+$elapsed)}}
   $coverKey=$result.sourceId+'|'+$info.Title+'|'+$info.Artist
   if($coverKey -ne $lastCoverKey){$lastCoverKey=$coverKey;$lastCover=''}
   if(!$lastCover -and $info.Thumbnail){
    try{$stream=Await ($info.Thumbnail.OpenReadAsync()) $streamType;$lastCover=[ApexArtwork]::Read($stream)}catch{}
   }
   $result.cover=$lastCover
  }elseif($request.action -ne 'status'){throw 'No active music player'}
  @{id=$request.id;data=$result}|ConvertTo-Json -Compress -Depth 6|ForEach-Object {[Console]::WriteLine($_)}
 }catch{@{id=$request.id;error=$_.Exception.Message}|ConvertTo-Json -Compress|ForEach-Object {[Console]::WriteLine($_)}}
}
