$ErrorActionPreference='Stop'
$path='tools/lg/Get-NetCastServices.ps1'
$code=Get-Content -Raw $path
[void][scriptblock]::Create($code)
$mock=@'
function Read-TvXml([string]$Url){
    if ($Url -eq 'http://192.168.1.72:8080/device.xml'){
        return [xml]'<root xmlns="urn:schemas-upnp-org:device-1-0"><URLBase>http://192.168.1.72:9000/test/</URLBase><device><modelName>LG Test</modelName><serviceList><service><serviceType>urn:schemas-upnp-org:service:RenderingControl:1</serviceType><eventSubURL>/evt</eventSubURL><SCPDURL>audio.xml</SCPDURL></service><service><serviceType>other</serviceType><SCPDURL>http://192.168.1.99/private</SCPDURL></service></serviceList><deviceList><device><serviceList><service><serviceType>audio</serviceType><eventSubURL>notify</eventSubURL><SCPDURL>direct.xml</SCPDURL></service></serviceList></device></deviceList></device></root>'
    }
    if ($Url -eq 'http://192.168.1.72:9000/test/audio.xml'){
        return [xml]'<scpd xmlns="urn:schemas-upnp-org:service-1-0"><actionList><action><name>GetVolume</name></action></actionList><serviceStateTable><stateVariable sendEvents="yes"><name>LastChange</name></stateVariable><stateVariable sendEvents="no"><name>Volume</name></stateVariable></serviceStateTable></scpd>'
    }
    if ($Url -like '*/direct.xml'){return [xml]'<scpd><stateVariable sendEvents="yes"><name>Mute</name></stateVariable></scpd>'}
    throw 'Unexpected mock URL'
}
'@
$script=[scriptblock]::Create($code.Replace('function Get-ChildText',($mock+[Environment]::NewLine+'function Get-ChildText')))
$file=New-TemporaryFile
try{
    & $script -DescriptionUrl 'http://192.168.1.72:8080/device.xml' -ReportPath $file.FullName
    $result=Get-Content -Raw $file.FullName | ConvertFrom-Json
    $audio=$result[0].Services[0]
    if ($audio.AudioEvents -ne 'LastChange candidate' -or $audio.Actions -notcontains 'GetVolume' -or $audio.EventUrl -ne 'http://192.168.1.72:9000/evt'){throw 'RenderingControl failed'}
    if ($result[0].Services[1].Description -or !$result[0].Services[1].Errors){throw 'Off-device URL accepted'}
    if ($result[1].Services[0].AudioEvents -ne 'Direct audio event candidate'){throw 'Embedded device failed'}
} finally {Remove-Item $file.FullName}
