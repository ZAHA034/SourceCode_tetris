# core 규칙 엔진을 컴파일하고 fixtures/ 전체를 돌린다. 빌드 도구가 정해지기 전까지 쓰는 임시 스크립트.
# 실행: powershell -ExecutionPolicy Bypass -File tools\run-fixtures.ps1
# JDK: JAVA_HOME 이 있으면 그것을, 없으면 PATH 의 javac 를, 그것도 없으면 VS Code Java 확장에 들어 있는 JDK 를 쓴다.
$ErrorActionPreference = 'Stop'
$root = Split-Path -Parent $PSScriptRoot

function Find-JavaBin {
    if ($env:JAVA_HOME -and (Test-Path (Join-Path $env:JAVA_HOME 'bin\javac.exe'))) { return (Join-Path $env:JAVA_HOME 'bin') }
    $cmd = Get-Command javac -ErrorAction SilentlyContinue
    if ($cmd) { return (Split-Path -Parent $cmd.Source) }
    $ext = Get-ChildItem "$env:USERPROFILE\.vscode\extensions" -Recurse -Filter javac.exe -ErrorAction SilentlyContinue | Select-Object -First 1
    if ($ext) { return $ext.DirectoryName }
    # PowerShell 5.1 은 BOM 없는 스크립트를 시스템 코드페이지로 읽으므로 문자열은 ASCII 로 둔다.
    throw 'javac not found. Install JDK 17+ or set JAVA_HOME.'
}

$bin = Find-JavaBin
$out = Join-Path ([System.IO.Path]::GetTempPath()) 'tetris2026-fixtures'
if (Test-Path $out) { Remove-Item -Recurse -Force $out }
New-Item -ItemType Directory -Force $out | Out-Null

$sources = @(Get-ChildItem (Join-Path $root 'src\kr\ac\jbnu\se\tetris\core') -Filter *.java) +
           @(Get-ChildItem (Join-Path $root 'test\kr\ac\jbnu\se\tetris\fixture') -Filter *.java)
& (Join-Path $bin 'javac.exe') --release 17 -encoding UTF-8 -Xlint:all -d $out ($sources | ForEach-Object { $_.FullName })
if ($LASTEXITCODE -ne 0) { exit $LASTEXITCODE }

& (Join-Path $bin 'java.exe') '-Dstdout.encoding=UTF-8' -cp $out kr.ac.jbnu.se.tetris.fixture.FixtureRunner (Join-Path $root 'fixtures')
exit $LASTEXITCODE
