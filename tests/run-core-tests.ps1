# 编译 Java 传输核心，并在 JVM 上跑自检 + 接口集成测试（与 Android APK 里是同一份核心代码）
$ErrorActionPreference = 'Stop'
$proj = Split-Path -Parent $PSScriptRoot
$app = Join-Path $proj 'tv-app'
$build = Join-Path $app 'build\core-classes'
$testOut = Join-Path $app 'build\core-test-classes'
$received = Join-Path $app 'build\core-received'
$log = Join-Path $app 'build\core-server.log'

$javaHome = 'D:\rea\jdk21\jdk-21.0.13.1+2'
if (!(Test-Path "$javaHome\bin\javac.exe")) { $javaHome = $env:JAVA_HOME }
$javac = Join-Path $javaHome 'bin\javac.exe'
$java = Join-Path $javaHome 'bin\java.exe'

Remove-Item -Recurse -Force $build, $testOut, $received -ErrorAction SilentlyContinue
New-Item -ItemType Directory -Force -Path $build, $testOut, $received | Out-Null

$coreFiles = Get-ChildItem (Join-Path $app 'src\com\lumalink\transfer\core') -Filter *.java | ForEach-Object { $_.FullName }
$testFiles = Get-ChildItem (Join-Path $app 'test\src') -Recurse -Filter *.java | ForEach-Object { $_.FullName }
Write-Output "== javac core ($($coreFiles.Count) files) =="
& $javac -encoding UTF-8 -source 8 -target 8 -Xlint:-options -d $build @coreFiles
if ($LASTEXITCODE -ne 0) { throw 'core compile failed' }
Write-Output "== javac test ($($testFiles.Count) files) =="
& $javac -encoding UTF-8 -source 8 -target 8 -Xlint:-options -cp $build -d $testOut @testFiles
if ($LASTEXITCODE -ne 0) { throw 'test compile failed' }

Write-Output "== CoreSelfTest =="
& $java -cp "$build;$testOut" com.lumalink.transfer.coretest.CoreSelfTest
if ($LASTEXITCODE -ne 0) { throw 'self test failed' }

Write-Output "== start CoreServerMain =="
$port = 18989
if (Test-Path $log) { Remove-Item $log -Force }
$p = Start-Process -FilePath $java -ArgumentList @('-cp', "$build;$testOut", 'com.lumalink.transfer.coretest.CoreServerMain', '--dir', $received, '--port', $port, '--code', 'TEST', '--name', '客厅电视') -PassThru -WindowStyle Hidden -RedirectStandardOutput $log -RedirectStandardError "$log.err"
try {
    $ready = $false
    for ($i = 0; $i -lt 50; $i++) {
        Start-Sleep -Milliseconds 200
        if ((Test-Path $log) -and (Select-String -Path $log -Pattern 'READY' -Quiet)) { $ready = $true; break }
    }
    if (-not $ready) { Get-Content $log, "$log.err" -ErrorAction SilentlyContinue; throw 'core server did not start' }
    Write-Output "== python tests/test_server.py (Java core :$port) =="
    & python (Join-Path $proj 'tests\test_server.py') --host 127.0.0.1 --port $port --code TEST --root $received
    $code = $LASTEXITCODE
    if ($code -ne 0) { throw "interface tests failed ($code)" }
    Write-Output '== JAVA CORE TESTS ALL PASSED =='
} finally {
    if ($p -and !$p.HasExited) { Stop-Process -Id $p.Id -Force -ErrorAction SilentlyContinue }
}