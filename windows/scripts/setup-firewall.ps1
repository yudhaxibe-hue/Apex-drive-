# Run in an elevated PowerShell prompt (Run as Administrator)
$rules = @(
    @{ Name = "ApexDrive UDP 53535 (APEX)"; Protocol = "UDP"; Port = 53535 },
    @{ Name = "ApexDrive WS 53536 (APEX)"; Protocol = "TCP"; Port = 53536 },
    @{ Name = "ApexDrive WS 53537 (Telemetry + ButtonBox)"; Protocol = "TCP"; Port = 53537 },
    @{ Name = "ApexDrive Web Cockpit 5173"; Protocol = "TCP"; Port = 5173 }
)

foreach ($r in $rules) {
    netsh advfirewall firewall delete rule name="$($r.Name)" | Out-Null
    netsh advfirewall firewall add rule name="$($r.Name)" dir=in action=allow protocol=$($r.Protocol) localport=$($r.Port) profile=private
}

Write-Host "ApexDrive private-profile firewall rules configured."
