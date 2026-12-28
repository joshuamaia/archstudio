<#
Exports root certificates of an antivirus or corporate proxy that inspects TLS, so that image builds can trust them.
Example: powershell -File scripts/export-tls-inspection-ca.ps1 -Name "Norton"
#>
param([Parameter(Mandatory = $true)][string]$Name)

$folder = Join-Path $PSScriptRoot '..\infrastructure\docker\certs'
$found = Get-ChildItem Cert:\LocalMachine\Root, Cert:\CurrentUser\Root |
    Where-Object { $_.Subject -like "*$Name*" -and $_.NotAfter -gt (Get-Date) } |
    Sort-Object Thumbprint -Unique
if (-not $found) { Write-Error "No trusted root certificate contains '$Name'."; exit 1 }
foreach ($certificate in $found) {
    $body = [Convert]::ToBase64String($certificate.RawData, 'InsertLineBreaks') -replace "`r", ''
    $file = Join-Path $folder "$($certificate.Thumbprint.Substring(0, 12)).crt"
    [IO.File]::WriteAllText($file, "-----BEGIN CERTIFICATE-----`n$body`n-----END CERTIFICATE-----`n")
    Write-Output "$($certificate.Subject) -> $file"
}
