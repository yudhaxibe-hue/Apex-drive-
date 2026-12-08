# Run as Administrator to allow ApexDrive Windows Companion LAN traffic
New-NetFirewallRule -DisplayName "ApexDrive Driving UDP (53535)" -Direction Inbound -Protocol UDP -LocalPort 53535 -Action Allow -Profile Private,Public -ErrorAction SilentlyContinue
New-NetFirewallRule -DisplayName "ApexDrive LAN Discovery UDP (53538)" -Direction Inbound -Protocol UDP -LocalPort 53538 -Action Allow -Profile Private,Public -ErrorAction SilentlyContinue
New-NetFirewallRule -DisplayName "ApexDrive Driving WebSocket (53536)" -Direction Inbound -Protocol TCP -LocalPort 53536 -Action Allow -Profile Private,Public -ErrorAction SilentlyContinue
New-NetFirewallRule -DisplayName "ApexDrive ETS2 Telemetry + ButtonBox (53537)" -Direction Inbound -Protocol TCP -LocalPort 53537 -Action Allow -Profile Private,Public -ErrorAction SilentlyContinue
New-NetFirewallRule -DisplayName "ApexDrive Web Companion Server (5173)" -Direction Inbound -Protocol TCP -LocalPort 5173 -Action Allow -Profile Private,Public -ErrorAction SilentlyContinue
Write-Host "ApexDrive firewall rules added for ports 53535, 53538 (UDP) and 53536, 53537, 5173 (TCP)."
