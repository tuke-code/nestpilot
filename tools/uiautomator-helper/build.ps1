param(
    [string]$AndroidHome = $env:ANDROID_HOME,
    [string]$JavaHome = $env:JAVA_HOME
)

$ErrorActionPreference = 'Stop'
$root = Split-Path -Parent $MyInvocation.MyCommand.Path
$repo = Resolve-Path (Join-Path $root '..\..')
$build = Join-Path $root 'build'
$classes = Join-Path $build 'classes'
$dex = Join-Path $build 'dex'
if (-not $AndroidHome) { throw 'ANDROID_HOME is not set' }
if (-not $JavaHome) { $JavaHome = Split-Path -Parent (Split-Path -Parent (Get-Command javac).Source) }
$javac = Join-Path $JavaHome 'bin\javac.exe'
$jarTool = Join-Path $JavaHome 'bin\jar.exe'
$androidJar = Get-ChildItem (Join-Path $AndroidHome 'platforms') -Directory |
    Sort-Object Name -Descending |
    ForEach-Object { Join-Path $_.FullName 'android.jar' } |
    Where-Object { Test-Path $_ } |
    Select-Object -First 1
if (-not $androidJar) { throw 'No Android platform android.jar found' }
$d8 = Get-ChildItem (Join-Path $AndroidHome 'build-tools') -Directory |
    Sort-Object Name -Descending |
    ForEach-Object { Join-Path $_.FullName 'd8.bat' } |
    Where-Object { Test-Path $_ } |
    Select-Object -First 1
if (-not $d8) { throw 'No d8.bat found under build-tools' }

Remove-Item -Recurse -Force $build -ErrorAction SilentlyContinue
New-Item -ItemType Directory -Force $classes, $dex | Out-Null
$sources = @(
    (Join-Path $root 'stubs\com\android\uiautomator\core\UiDevice.java'),
    (Join-Path $root 'stubs\com\android\uiautomator\testrunner\UiAutomatorTestCase.java'),
    (Join-Path $root 'stubs\junit\framework\TestCase.java'),
    (Join-Path $root 'src\org\nestbox\app\pilot\NestPilotUiDumpTest.java')
)
& $javac --release 8 -encoding UTF-8 -classpath $androidJar -d $classes @sources
if ($LASTEXITCODE -ne 0) { throw 'javac failed' }

$helperJar = Join-Path $build 'helper-classes.jar'
& $jarTool cf $helperJar -C $classes 'org/nestbox/app/pilot/NestPilotUiDumpTest.class'
if ($LASTEXITCODE -ne 0) { throw 'jar failed' }
& $d8 --release --min-api 26 --lib $androidJar --classpath $classes --output $dex $helperJar
if ($LASTEXITCODE -ne 0) { throw 'd8 failed' }

$assets = Join-Path $repo 'app\src\main\assets\uiautomator'
New-Item -ItemType Directory -Force $assets | Out-Null
$out = Join-Path $assets 'nestpilot-uiautomator.jar'
& $jarTool cfM $out -C $dex 'classes.dex'
if ($LASTEXITCODE -ne 0) { throw 'packaging the dex jar failed' }
Write-Output "Built $out"
