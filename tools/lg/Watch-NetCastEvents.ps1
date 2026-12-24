# Goug Labs | LG NetCast temporary event monitor | Windows PowerShell 5.1 and PowerShell 7
# No firewall changes. Only accepts callbacks from the selected TV. Run as a script.
[CmdletBinding()]
param(
    [string]$ReportPath,
    [string]$TvIp='192.168.1.72',
    [ValidateRange(1024,65535)][int]$Port=18080,
    [ValidateRange(30,300)][int]$Seconds=180,
    [switch]$UpnpOnly,
    [switch]$SelfTest
)
$ErrorActionPreference='Stop'
# Service callbacks must be acknowledged even while the foreground thread is subscribing.
if (-not ('GougEventReceiver1' -as [type])) {
Add-Type -TypeDefinition @'
using System;
using System.Net;
using System.Net.Sockets;
using System.Text;
using System.Threading;
using System.Collections.Concurrent;
using System.IO;
public sealed class GougEventReceiver1 : IDisposable {
    readonly TcpListener listener;
    readonly IPAddress tv;
    readonly Thread worker;
    volatile bool done;
    public readonly ConcurrentQueue<string[]> Items = new ConcurrentQueue<string[]>();
    public int Port { get { return ((IPEndPoint)listener.LocalEndpoint).Port; } }
    public GougEventReceiver1(IPAddress local,IPAddress peer,int port) {
        tv=peer;
        listener=new TcpListener(local,port);
        listener.Start(8);
        worker=new Thread(Run);
        worker.IsBackground=true;
        worker.Start();
    }
    void Run(){
        while(!done) {
            try {
                using(TcpClient c=listener.AcceptTcpClient()){
                    if(!tv.Equals(((IPEndPoint)c.Client.RemoteEndPoint).Address)) continue;
                    c.ReceiveTimeout=2500; c.SendTimeout=2000;
                    Handle(c.GetStream());
                }
            } catch(Exception) { if(!done) Enqueue("Invalid","", "",""); }
        }
    }
    void Enqueue(string path,string sid,string seq,string xml){
        if(Items.Count<256) Items.Enqueue(new string[]{DateTime.Now.ToString("HH:mm:ss.fff"),path,sid,seq,xml});
    }
    void Write(NetworkStream s,string msg){
        byte[] b=Encoding.ASCII.GetBytes(msg);
        s.Write(b,0,b.Length);
    }
    void Handle(NetworkStream s){
        StringBuilder head=new StringBuilder();
        int tail=0;
        while(tail!=0x0d0a0d0a){
            int ch=s.ReadByte();
            if(ch<0 || head.Length>16384 || done) return;
            head.Append((char)ch); tail=(tail<<8)|ch;
        }
        string[] lines=head.ToString().Split(new string[]{"\r\n"},StringSplitOptions.None);
        string[] first=lines[0].Split(' ');
        if(first.Length!=3) return;
        string path=first[1].TrimEnd('/');
        if(!((first[0]=="POST" && (path=="/udap/api/event" || path=="/udap/api/pairing")) ||
            (first[0]=="NOTIFY" && (path=="/RenderingControl" || path=="/AVTransport")))) {
            Write(s,"HTTP/1.1 404 Not Found\r\nContent-Length: 0\r\nConnection: close\r\n\r\n"); return;
        }
        int size=-1; string sid="",seq="";
        foreach(string line in lines){
            int i=line.IndexOf(':'); if(i<1) continue;
            string v=line.Substring(i+1).Trim();
            switch(line.Substring(0,i).ToLowerInvariant()){
                case "content-length": size=int.Parse(v); break;
                case "sid": sid=v; break;
                case "seq": seq=v; break;
                case "expect": if(v.ToLowerInvariant()=="100-continue") Write(s,"HTTP/1.1 100 Continue\r\n\r\n"); break;
            }
        }
        if(size<1 || size>524288) throw new IOException();
        byte[] body=new byte[size];
        for(int n=0;n<size;){
            int got=s.Read(body,n,size-n); if(got==0 || done) return; n+=got;
        }
        Enqueue(path,sid,seq,Encoding.UTF8.GetString(body));
        Write(s,"HTTP/1.1 200 OK\r\nContent-Length: 0\r\nConnection: close\r\n\r\n");
    }
    public void Dispose(){done=true;listener.Stop();worker.Join(3000);}
}
'@
}
function Read-EventXml([string]$Text){
    $options=[Xml.XmlReaderSettings]::new()
    $options.DtdProcessing='Prohibit'
    $options.XmlResolver=$null
    $options.MaxCharactersInDocument=524288
    $reader=[Xml.XmlReader]::Create([IO.StringReader]::new($Text.Trim()),$options)
    try {
        $doc=[xml]::new()
        $doc.XmlResolver=$null
        $doc.Load($reader)
        return $doc
    } finally { $reader.Dispose() }
}
function Format-EventData([string]$Text){
    $xml=Read-EventXml $Text
    $last=$xml.SelectSingleNode("//*[local-name()='LastChange']")
    if ($last -and !$last.SelectSingleNode('./*') -and $last.InnerText.Trim()){
        $xml=Read-EventXml $last.InnerText
    }
    $pairs=foreach ($node in $xml.SelectNodes('//*[not(*)]')){
        $key=$node.LocalName
        if ($key -notmatch '^[a-zA-Z0-9_.-]{1,60}$'){continue}
        $v=if ($node.HasAttribute('val')) {$node.GetAttribute('val')} else {$node.InnerText.Trim()}
        $ch=$node.GetAttribute('channel')
        if ($ch -match '^[A-Za-z0-9]{1,12}$') { $key+="[$ch]" }
        # Omit URLs, media metadata, keyboard text, pairing data and raw event bodies.
        if ($node.LocalName -match '^(name|Volume|VolumeDB|Mute|TransportState|TransportStatus|CurrentPlayMode|mode|major|minor|inputSourceName|inputSourceIdx|level|channel|physicalNum|state|errorCode|InstanceID)$' -and $v -match '^[a-zA-Z0-9_. -]{1,64}$'){
            "$key=$v"
        } else { $key }
    }
    (@($pairs | Select-Object -First 50) -join ', ')
}
function Send-TvRequest([string]$Method,[uri]$Uri,[hashtable]$Fields,[string]$XmlBody){
    $r=[Net.WebRequest]::Create($Uri)
    $r.Method=$Method
    $r.Proxy=$null
    $r.AllowAutoRedirect=$false
    $r.KeepAlive=$false
    $r.Timeout=5000
    $r.ReadWriteTimeout=5000
    $r.UserAgent='UDAP/2.0'
    foreach($k in $Fields.Keys){$r.Headers[$k]=$Fields[$k]}
    if($XmlBody){
        $bytes=[Text.Encoding]::UTF8.GetBytes($XmlBody)
        $r.ContentType='text/xml; charset=utf-8'
        $r.ContentLength=$bytes.Length
        $stream=$r.GetRequestStream()
        try {$stream.Write($bytes,0,$bytes.Length)} finally {$stream.Dispose()}
    }
    $res=$r.GetResponse()
    try {
        if ([int]$res.StatusCode -ne 200){throw "HTTP $([int]$res.StatusCode)"}
        [pscustomobject]@{Sid=$res.Headers['SID']; Timeout=$res.Headers['TIMEOUT']}
    } finally {$res.Dispose()}
}
function Write-Record([string]$Message){
    Write-Host $Message
    Add-Content -LiteralPath $logPath -Value $Message -Encoding UTF8
}
function Receive-Events {
    [string[]]$entry=$null
    while($listener.Items.TryDequeue([ref]$entry)){
        $service=$entry[1].TrimStart('/')
        if ($service -eq 'Invalid'){ Write-Record "$($entry[0]) Unsupported or incomplete callback"; continue }
        $sequence=''
        if ($service -in 'RenderingControl','AVTransport'){
            if (!$subscriptions[$service] -or $subscriptions[$service].Sid -ne $entry[2]) {continue}
            if ($entry[3] -match '^\d{1,10}$'){ $sequence=" seq=$($entry[3])" }
            if ($entry[3] -eq '0'){ $sequence+=' initial' }
        }
        try {$summary=Format-EventData $entry[4]} catch {$summary='Unreadable XML'}
        Write-Record "$($entry[0]) $service$sequence $summary"
    }
}
if ($SelfTest){
    $loop=[ipaddress]::Loopback
    $listener=[GougEventReceiver1]::new($loop,$loop,0)
    $subscriptions=@{RenderingControl=@{Sid='uuid:demo'}}
    $logPath=(New-TemporaryFile).FullName
    try {
        $url="http://127.0.0.1:$($listener.Port)"
        $sample='<propertyset><property><LastChange>&lt;Event&gt;&lt;InstanceID val="0"&gt;&lt;Volume channel="Master" val="14"/&gt;&lt;Mute channel="Master" val="0"/&gt;&lt;/InstanceID&gt;&lt;/Event&gt;</LastChange></property></propertyset>'
        $null=Send-TvRequest NOTIFY "$url/RenderingControl" @{SID='uuid:demo';SEQ='0'} $sample
        $null=Send-TvRequest POST "$url/udap/api/event" @{} '<envelope><api type="event"><name>ChannelChanged</name><major>7</major><text>PRIVATE</text></api></envelope>'
        Receive-Events
        $out=Get-Content -Raw $logPath
        if (!$out.Contains('Volume[Master]=14') -or !$out.Contains('Mute[Master]=0') -or !$out.Contains('ChannelChanged') -or $out.Contains('PRIVATE')){throw 'Callback test failed'}
    } finally { $listener.Dispose(); Remove-Item $logPath }
    return
}
$address=[ipaddress]::Parse($TvIp)
if($address.ToString() -ne $TvIp -or $TvIp -notmatch '^(10\.|192\.168\.|172\.(1[6-9]|2\d|3[01])\.)'){ throw 'Enter the LAN IPv4 address of the TV.' }
if(!$ReportPath){throw 'Supply -ReportPath with the discovery JSON file.'}
$report=Get-Content -LiteralPath $ReportPath -Raw -Encoding UTF8 | ConvertFrom-Json
$urls=@{}
foreach($device in $report){
    foreach($item in $device.Services){
        if($item.Type -match '^urn:schemas-upnp-org:service:(RenderingControl|AVTransport):\d+$'){
            $service=$Matches[1]
            $uri=[uri]$item.EventUrl
            if(!$uri.IsAbsoluteUri -or $uri.Scheme -ne 'http' -or $uri.Host -ne $TvIp -or $uri.UserInfo){throw 'Event endpoint does not match TV IP.'}
            $urls[$service]=$uri
        }
    }
}
if(!$urls.Count){throw 'No matching event URLs in the report.'}
$route=[Net.Sockets.UdpClient]::new()
try {$route.Connect($address,8080); $local=$route.Client.LocalEndPoint.Address} finally {$route.Dispose()}
$logPath=Join-Path $env:TEMP ("NetCast-Events-{0}.log" -f (Get-Date -Format 'yyyyMMdd-HHmmss-fff'))
$pairUrl="http://${TvIp}:8080/udap/api/pairing"
$subscriptions=@{}
$paired=$false
if(!$UpnpOnly){
    $secret=Read-Host 'Enter the six-digit TV code (hidden)' -AsSecureString
}
$listener=[GougEventReceiver1]::new($local,$address,$Port)
try {
    Write-Host "Listening on ${local}:$Port for $TvIp only. Log: $logPath"
    if(!$UpnpOnly){
        try {
            $pin=[Net.NetworkCredential]::new('tv',$secret).Password -replace '\s',''
            if($pin -notmatch '^[0-9]{6}$'){throw 'Invalid code format'}
            $hello='<?xml version="1.0" encoding="utf-8"?><envelope><api type="pairing"><name>hello</name><value>'+ $pin +'</value><port>'+ $Port +'</port></api></envelope>'
            $null=Send-TvRequest POST $pairUrl @{} $hello
            $paired=$true
            Write-Record 'UDAP hello HTTP 200'
        } catch {Write-Record "UDAP pairing failed: $($_.Exception.GetBaseException().Message)"}
        finally { $pin=$null; $hello=$null; $secret.Dispose() }
    }
    foreach($service in $urls.Keys){
        try {
            $fields=@{CALLBACK="<http://${local}:$Port/$service>";NT='upnp:event';TIMEOUT="Second-$($Seconds+60)"}
            $answer=Send-TvRequest SUBSCRIBE $urls[$service] $fields
            if(!$answer.Sid){throw 'Missing subscription ID'}
            $subscriptions[$service]=$answer
            Write-Record "$service subscribed ($($answer.Timeout))"
        } catch {Write-Record "$service subscription failed: $($_.Exception.GetBaseException().Message)"}
    }
    if(!$subscriptions.Count -and !$paired){throw 'No active registrations. Verify TV power and rerun discovery.'}
    Write-Record "Monitoring for $Seconds seconds. Start testing now."
    $clock=[Diagnostics.Stopwatch]::StartNew()
    while($clock.Elapsed.TotalSeconds -lt $Seconds){
        Receive-Events
        Start-Sleep -Milliseconds 150
    }
    Receive-Events
} finally {
    try {
        foreach($service in $subscriptions.Keys){
            try {
                $null=Send-TvRequest UNSUBSCRIBE $urls[$service] @{SID=$subscriptions[$service].Sid}
                Write-Host "$service unsubscribed"
            } catch {Write-Warning "$service unsubscribe failed. The temporary lease may remain until expiry."}
        }
        if($paired){
            try {
                $bye='<envelope><api type="pairing"><name>byebye</name><port>'+ $Port +'</port></api></envelope>'
                $null=Send-TvRequest POST $pairUrl @{} $bye
            } catch {Write-Warning 'Could not close the temporary desktop UDAP session.'}
        }
    } finally { $listener.Dispose(); Write-Host "Listener closed. Log: $logPath" }
}
