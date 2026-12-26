# 빌드한 프로그램을 현재 사용자에게 설치하고 실행한다. 관리자 권한은 필요 없다.
# 이미 설치되어 있으면 새 버전으로 바꾼다. 설정과 정리 기록은 다른 폴더에 있어 그대로 남는다.
param(
    [Parameter(Mandatory)] [string] $Package,
    [Parameter(Mandatory)] [string] $Version,
    # 창을 열지 않고 트레이로만 시작한다.
    [switch] $Background
)
$ErrorActionPreference = 'Stop'

$name = 'Download Router'
$destination = Join-Path $env:LOCALAPPDATA "Programs\$name"
$program = Join-Path $destination "$name.exe"
$shortcutFile = Join-Path ([Environment]::GetFolderPath('Programs')) "$name.lnk"
$uninstallKey = "HKCU:\Software\Microsoft\Windows\CurrentVersion\Uninstall\$name"

# 도중에 실패해도 쓰던 버전이 망가지지 않도록, 새 버전을 옆에 다 복사한 뒤 폴더 이름만 바꾼다.
$staging = "$destination.new"
$previous = "$destination.old"
foreach ($leftover in $staging, $previous) {
    if (Test-Path -LiteralPath $leftover) { Remove-Item -LiteralPath $leftover -Recurse -Force }
}
Copy-Item -LiteralPath $Package -Destination $staging -Recurse
Copy-Item -LiteralPath (Join-Path $PSScriptRoot 'uninstall.ps1') -Destination $staging

if (Test-Path -LiteralPath $program) {
    $quit = Start-Process -FilePath $program -ArgumentList '--quit' -Wait -PassThru
    if ($quit.ExitCode -ne 0) { throw '실행 중인 프로그램이 끝나지 않아 설치를 멈췄습니다. 트레이 아이콘에서 종료한 뒤 다시 시도해 주세요.' }
    Get-Process -Name $name -ErrorAction SilentlyContinue | Where-Object Path -eq $program | Wait-Process -Timeout 20
}
if (Test-Path -LiteralPath $destination) { Move-Item -LiteralPath $destination -Destination $previous }
Move-Item -LiteralPath $staging -Destination $destination
if (Test-Path -LiteralPath $previous) { Remove-Item -LiteralPath $previous -Recurse -Force }

$shortcut = (New-Object -ComObject WScript.Shell).CreateShortcut($shortcutFile)
$shortcut.TargetPath = $program
$shortcut.WorkingDirectory = $destination
$shortcut.Save()

# Windows 설정의 "설치된 앱"에서 찾아 지울 수 있게 한다.
New-Item -Path $uninstallKey -Force | Out-Null
$uninstall = Join-Path $destination 'uninstall.ps1'
$size = (Get-ChildItem -LiteralPath $destination -Recurse -File | Measure-Object -Property Length -Sum).Sum
@{
    DisplayName     = $name
    DisplayVersion  = $Version
    DisplayIcon     = $program
    Publisher       = 'cmLee-93'
    InstallLocation = $destination
    UninstallString = "powershell.exe -NoProfile -ExecutionPolicy Bypass -File `"$uninstall`""
}.GetEnumerator() | ForEach-Object { Set-ItemProperty -Path $uninstallKey -Name $_.Key -Value $_.Value }
Set-ItemProperty -Path $uninstallKey -Name EstimatedSize -Value ([int]($size / 1KB)) -Type DWord
Set-ItemProperty -Path $uninstallKey -Name NoModify -Value 1 -Type DWord
Set-ItemProperty -Path $uninstallKey -Name NoRepair -Value 1 -Type DWord

# 설치하는 터미널의 환경 변수를 물려받지 않도록, 바탕 화면(탐색기)에 실행을 맡긴다.
$options = if ($Background) { '--background' } else { '' }
$desktop = (New-Object -ComObject Shell.Application).Windows().FindWindowSW(0, 0, 8, [ref] 0, 1)
$desktop.Document.Application.ShellExecute($program, $options)
Write-Output "설치했습니다: $destination"
