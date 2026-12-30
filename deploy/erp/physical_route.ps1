param([Parameter(Mandatory=$true)][string]$ServerAddress)
$ErrorActionPreference='Stop'
function Get-ErpSourceAddress {
    param([Parameter(Mandatory=$true)][string]$Target)
    $up=@(Get-NetAdapter -Physical | Where-Object {$_.Status -eq 'Up' -and $_.InterfaceDescription -notmatch 'Virtual|VPN|TUN|TAP|Meta'} | Select-Object -ExpandProperty ifIndex)
    $defaults=Get-NetRoute -AddressFamily IPv4 -DestinationPrefix '0.0.0.0/0' | Where-Object {$_.InterfaceIndex -in $up -and $_.NextHop -ne '0.0.0.0'} | Sort-Object { $_.RouteMetric + $_.InterfaceMetric }
    foreach ($route in $defaults) {
        $index=$route.InterfaceIndex
        $source=Find-NetRoute -RemoteIPAddress $Target -InterfaceIndex $index -ErrorAction SilentlyContinue | Where-Object {$_.IPAddress -and $_.AddressFamily -eq 'IPv4'} | Select-Object -First 1
        if(!$source){continue}
        $ip=[string]$source.IPAddress
        $proof=Find-NetRoute -RemoteIPAddress $Target -LocalIPAddress $ip -ErrorAction SilentlyContinue | Where-Object {$_.NextHop -eq $route.NextHop -and $_.InterfaceIndex -eq $index}
        if($proof){return $ip}
    }
    throw 'No verified route through an active physical IPv4 gateway.'
}

Get-ErpSourceAddress -Target $ServerAddress
