# SPDX-FileCopyrightText: 2026 P-Dog1873 and contributors
# SPDX-License-Identifier: GPL-3.0-or-later

<#
.SYNOPSIS
Lets two riders gather and ride by radio with two real MeshCore boards, on a PC with Bluetooth.
.EXAMPLE
.\radio-test.ps1 -Boards 'MeshCore-One,MeshCore-Two' -Pins '123456,654321' -Beat 10
.EXAMPLE
.\radio-test.ps1 -Boards 'MeshCore-One' -PasswordFile room.txt
Joins the room of a phone with this password.
#>
param(
	[Parameter(Mandatory)][string]$Boards, # Bluetooth names, separated by commas
	[string]$Pins = '', # in the same order, not needed once the PC is paired
	[ValidateSet(10, 20, 30)][int]$Beat = 20,
	[string]$PasswordFile = ''
)
$ErrorActionPreference = 'Stop'
$root = Split-Path (Split-Path $PSScriptRoot)
$bridge = "$root\build\radio-test\bridge.exe"
New-Item -ItemType Directory -Force (Split-Path $bridge) | Out-Null

$metadata = "$env:windir\System32\WinMetadata"
$references = @('Windows.Devices', 'Windows.Foundation', 'Windows.Storage' | ForEach-Object { "/r:$metadata\$_.winmd" })
$references += 'System.Runtime', 'System.Threading.Tasks', 'System.Runtime.InteropServices.WindowsRuntime' | ForEach-Object {
	Get-ChildItem "$env:windir\Microsoft.NET\assembly\GAC_MSIL\$_\*\$_.dll" -ErrorAction SilentlyContinue | Select-Object -First 1 | ForEach-Object { "/r:$($_.FullName)" }
}
& "$env:windir\Microsoft.NET\Framework64\v4.0.30319\csc.exe" /nologo "/out:$bridge" $references "$PSScriptRoot\bridge.cs"
if ($LASTEXITCODE) { throw 'The bridge does not compile' }

$env:KONVOI_RADIO = $bridge
$env:KONVOI_BOARDS = $Boards
$env:KONVOI_PINS = $Pins
$env:KONVOI_BEAT = $Beat
$env:KONVOI_JOIN = if ($PasswordFile) { (Resolve-Path $PasswordFile).Path } else { $null }
Push-Location $root
try {
	& .\gradlew.bat --console=plain -q :app:testDebugUnitTest --rerun --tests '*RadioPeer'
	$result = $LASTEXITCODE
	[xml]$report = Get-Content 'app\build\test-results\testDebugUnitTest\TEST-io.github.p_dog1873.konvoi.RadioPeer.xml'
	$report.testsuite.'system-out'.InnerText
} finally {
	Pop-Location
	'RADIO', 'BOARDS', 'PINS', 'BEAT', 'JOIN' | ForEach-Object { Remove-Item "env:KONVOI_$_" -ErrorAction SilentlyContinue }
}
exit $result
