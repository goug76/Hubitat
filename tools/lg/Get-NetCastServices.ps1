# Goug Labs NetCast diagnostics 0.3.1 | Windows PowerShell 5.1 or PowerShell 7
# Reads service metadata only. No pairing, subscription, remote commands or uploads.
[CmdletBinding()]
param(
    [string]$TvIp = '192.168.1.72',
    [switch]$Multicast,
    [string]$DescriptionUrl,
    [string]$ReportPath
)
$ErrorActionPreference = 'Stop'
$address = [ipaddress]::Parse($TvIp)
if ($address.ToString() -ne $TvIp -or $TvIp -notmatch '^(10\.|192\.168\.|172\.(1[6-9]|2\d|3[01])\.)') {
    throw 'Specify the private IPv4 address of your TV.'
}
function Resolve-TvUrl([uri]$Base, [string]$Value) {
    if ([string]::IsNullOrWhiteSpace($Value)) { return }
    $u = [uri]::new($Base, $Value.Trim())
    if ($u.Scheme -notin 'http','https' -or $u.Host -ne $TvIp -or $u.UserInfo) {
        throw 'Skipped a URL outside the selected TV.'
    }
    $u.AbsoluteUri
}
function Read-TvXml([string]$Url) {
    $request = [System.Net.WebRequest]::Create([uri]$Url)
    $request.Proxy = $null
    $request.AllowAutoRedirect = $false
    $request.Timeout = 4000
    $request.ReadWriteTimeout = 4000
    $response = $request.GetResponse()
    try {
        if ([int]$response.StatusCode -ne 200) { throw "HTTP $([int]$response.StatusCode)" }
        $options = [System.Xml.XmlReaderSettings]::new()
        $options.DtdProcessing = 'Prohibit'
        $options.XmlResolver = $null
        $options.MaxCharactersInDocument = 4194304
        $reader = [System.Xml.XmlReader]::Create($response.GetResponseStream(),$options)
        try {
            $doc = [xml]::new()
            $doc.XmlResolver = $null
            $doc.Load($reader)
            return $doc
        } finally { $reader.Dispose() }
    } finally { $response.Dispose() }
}
function Get-ChildText($Node,[string]$Tag) {
    $child = $Node.SelectSingleNode("./*[local-name()='$Tag']")
    if ($child) { $child.InnerText.Trim() }
}
function Find-TvDescription {
    $route = [Net.Sockets.UdpClient]::new()
    try {
        $route.Connect($address,1900)
        $local = $route.Client.LocalEndPoint.Address
    } finally { $route.Dispose() }
    $udp = [Net.Sockets.UdpClient]::new([Net.IPEndPoint]::new($local,0))
    try {
        $udp.Client.ReceiveTimeout = 400
        $destination = $TvIp
        if ($Multicast) {
            $destination = '239.255.255.250'
            $udp.Ttl = 1
            $udp.Client.SetSocketOption([Net.Sockets.SocketOptionLevel]::IP,[Net.Sockets.SocketOptionName]::MulticastInterface,$local.GetAddressBytes())
        }
        $endpoint = [Net.IPEndPoint]::new([ipaddress]::Parse($destination),1900)
        $source = [Net.IPEndPoint]::new([ipaddress]::Any,0)
        foreach ($target in 'ssdp:all','urn:schemas-upnp-org:device:MediaRenderer:1') {
            $lines = @('M-SEARCH * HTTP/1.1',"HOST: ${destination}:1900",'MAN: "ssdp:discover"','MX: 2',"ST: $target",'','')
            $bytes = [Text.Encoding]::ASCII.GetBytes(($lines -join "`r`n"))
            [void]$udp.Send($bytes,$bytes.Length,$endpoint)
            $timer = [Diagnostics.Stopwatch]::StartNew()
            while ($timer.Elapsed.TotalSeconds -lt 3) {
                try { $packet = $udp.Receive([ref]$source) }
                catch [Net.Sockets.SocketException] {
                    if ($_.Exception.SocketErrorCode -in 'TimedOut','WouldBlock','ConnectionReset') { continue }
                    throw
                }
                if ($source.Address.ToString() -ne $TvIp) { continue }
                $text = [Text.Encoding]::ASCII.GetString($packet)
                if ($text -match '(?im)^location:\s*([^\r\n]+)') {
                    try { Resolve-TvUrl "http://$TvIp/" $Matches[1] }
                    catch { Write-Warning $_.Exception.Message }
                }
            }
        }
    } finally { $udp.Dispose() }
}
function Get-TvService($Service,[uri]$Base) {
    $type = Get-ChildText $Service 'serviceType'
    $row = [ordered]@{
        Type=$type
        EventUrl=$null
        ControlUrl=$null
        Description=$null
        Actions=@()
        Evented=@()
        AudioVariables=@()
        AudioEvents='Unconfirmed'
        Errors=@()
    }
    foreach ($pair in @{'EventUrl'='eventSubURL';'ControlUrl'='controlURL';'Description'='SCPDURL'}.GetEnumerator()) {
        try { $row[$pair.Key] = Resolve-TvUrl $Base (Get-ChildText $Service $pair.Value) }
        catch { $row.Errors += "$($pair.Key) skipped" }
    }
    try {
        if (!$row.Description) { throw 'No service description URL' }
        $scpd = Read-TvXml $row.Description
        if ($scpd.DocumentElement.LocalName -ne 'scpd') { throw 'Unexpected service XML' }
        $row.Actions = @($scpd.SelectNodes("//*[local-name()='action']/*[local-name()='name']") | ForEach-Object { $_.InnerText.Trim() })
        foreach ($v in $scpd.SelectNodes("//*[local-name()='stateVariable']")) {
            $name = Get-ChildText $v 'name'
            $flag = $v.GetAttribute('sendEvents')
            if (!$flag) { $flag = Get-ChildText $v 'sendEventsAttribute' }
            if ($flag -in 'yes','1','true') { $row.Evented += $name }
            if ($name -in 'Mute','Volume') { $row.AudioVariables += $name }
        }
        if (!$row.EventUrl) { $row.AudioEvents='No event URL' }
        elseif ($row.Evented -contains 'Volume' -or $row.Evented -contains 'Mute') {
            $row.AudioEvents='Direct audio event candidate'
        } elseif ($type -match ':RenderingControl:' -and $row.Evented -contains 'LastChange') {
            $row.AudioEvents='LastChange candidate'
        }
    } catch { $row.Errors += $_.Exception.Message }
    [pscustomobject]$row
}
$urls = if ($DescriptionUrl) { Resolve-TvUrl "http://$TvIp/" $DescriptionUrl } else { Find-TvDescription }
$urls = @($urls | Sort-Object -Unique | Select-Object -First 12)
if (!$urls.Count) {
    Write-Warning 'No matching SSDP reply. Check TV power and IP. Try -Multicast from the same LAN. This does not rule out event support.'
    return
}
$devices = foreach ($url in $urls) {
    try {
        $root = Read-TvXml $url
        $base = Resolve-TvUrl $url (Get-ChildText $root.DocumentElement 'URLBase')
        if (!$base) { $base=$url }
        foreach ($device in $root.SelectNodes("//*[local-name()='device']")) {
            $services = @(
                foreach ($s in $device.SelectNodes("./*[local-name()='serviceList']/*[local-name()='service']")) {
                    Get-TvService $s $base
                }
            )
            [pscustomobject]@{Model=(Get-ChildText $device 'modelName');Description=$url;Services=$services}
        }
    } catch { Write-Warning "Description $url failed. $($_.Exception.Message)" }
}
if (!$devices) { Write-Warning 'No usable UPnP device XML. Retry with -Multicast or a known -DescriptionUrl.'; return }
if (!$ReportPath) { $ReportPath=Join-Path (Get-Location).Path ("NetCast-{0}.json" -f (Get-Date -Format 'yyyyMMdd-HHmmss-fff')) }
$json = ConvertTo-Json -InputObject @($devices) -Depth 8
Set-Content -LiteralPath $ReportPath -Value $json -Encoding UTF8
Write-Host "Local report: $ReportPath"
foreach ($device in $devices) {
    Write-Host "Model: $($device.Model)"
    foreach ($svc in $device.Services) {
        Write-Host "$($svc.Type) - $($svc.AudioEvents)"
        Write-Host "  Events: $($svc.Evented -join ', ')"
        if ($svc.Errors) { Write-Warning ($svc.Errors -join ', ') }
    }
}
