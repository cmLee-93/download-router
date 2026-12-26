# 프로그램을 끝내고, 자동 실행과 시작 메뉴 등록을 지운 뒤 프로그램 폴더를 지운다.
# 정리해 둔 파일과 설정(%LOCALAPPDATA%\DownloadRouter)은 남긴다.
$ErrorActionPreference = 'Stop'

$name = 'Download Router'
$destination = Join-Path $env:LOCALAPPDATA "Programs\$name"
$program = Join-Path $destination "$name.exe"

if (Test-Path -LiteralPath $program) {
    $quit = Start-Process -FilePath $program -ArgumentList '--quit' -Wait -PassThru
    if ($quit.ExitCode -ne 0) { throw '실행 중인 프로그램이 끝나지 않았습니다. 트레이 아이콘에서 종료한 뒤 다시 시도해 주세요.' }
    Get-Process -Name $name -ErrorAction SilentlyContinue | Where-Object Path -eq $program | Wait-Process -Timeout 20
}

$startup = 'HKCU:\Software\Microsoft\Windows\CurrentVersion'
foreach ($key in "$startup\Run", "$startup\Explorer\StartupApproved\Run") {
    Remove-ItemProperty -Path $key -Name $name -ErrorAction SilentlyContinue
}
$shortcut = Join-Path ([Environment]::GetFolderPath('Programs')) "$name.lnk"
if (Test-Path -LiteralPath $shortcut) { Remove-Item -LiteralPath $shortcut }

Set-Location $env:TEMP
if (Test-Path -LiteralPath $destination) { Remove-Item -LiteralPath $destination -Recurse -Force }
Remove-Item -Path "$startup\Uninstall\$name" -Recurse -ErrorAction SilentlyContinue
