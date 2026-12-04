param(
    [Parameter(Mandatory)] [string]$Sdk,
    [Parameter(Mandatory)] [string]$Jdk
)

$ErrorActionPreference = 'Stop'
$env:JAVA_HOME = $Jdk
$tools = Join-Path $Sdk 'build-tools/35.0.0'
$platform = Join-Path $Sdk 'platforms/android-36/android.jar'
$work = Join-Path $PSScriptRoot 'build'
$classes = Join-Path $work 'classes'
$dex = Join-Path $work 'dex'
$artifacts = Join-Path (Split-Path -Parent $PSScriptRoot) 'artifacts'
$unsigned = Join-Path $work 'resources.apk'
$assembled = Join-Path $work 'assembled.apk'
$aligned = Join-Path $work 'aligned.apk'
$keystore = Join-Path $work 'local-test.p12'
$apkName = 'cheheom-calendar-s22-v2.apk'
$apk = Join-Path $artifacts $apkName
$ocrDependencies = Join-Path $PSScriptRoot 'ocr-deps'
$ocrAar = Join-Path $ocrDependencies 'ocr.aar'
$ocrJar = Join-Path $work 'ocr.jar'

function Invoke-Checked([string]$Executable, [string[]]$Arguments) {
    & $Executable @Arguments
    if ($LASTEXITCODE -ne 0) { throw "$Executable failed with exit code $LASTEXITCODE" }
}

New-Item -ItemType Directory -Force -Path $classes, $dex, $artifacts | Out-Null
Add-Type -AssemblyName System.IO.Compression.FileSystem
$ocr = [IO.Compression.ZipFile]::OpenRead($ocrAar)
try {
    [IO.Compression.ZipFileExtensions]::ExtractToFile($ocr.GetEntry('classes.jar'), $ocrJar, $true)
} finally {
    $ocr.Dispose()
}
# Native SDK tools on Windows need relative paths in workspaces with localized names.
Copy-Item -LiteralPath $platform -Destination (Join-Path $work 'android.jar') -Force
$generated = Join-Path $work 'generated'
New-Item -ItemType Directory -Force -Path $generated | Out-Null
Push-Location -LiteralPath $PSScriptRoot
try {
    Invoke-Checked "$tools/aapt2.exe" @('compile', '--dir', 'res', '-o', 'build/resources.zip')
    Invoke-Checked "$tools/aapt2.exe" @('link', '-I', 'build/android.jar', '--manifest', 'AndroidManifest.xml',
        '--java', 'build/generated', '-o', 'build/resources.apk', 'build/resources.zip')
} finally {
    Pop-Location
}
$sources = @(Get-ChildItem -LiteralPath (Join-Path $PSScriptRoot 'src'), (Join-Path $PSScriptRoot 'legacy'), $generated -Recurse -Filter '*.java' |
    ForEach-Object { $_.FullName })
Invoke-Checked "$Jdk/bin/javac.exe" (@('-encoding', 'UTF-8', '--release', '11', '-classpath', "$platform;$ocrJar", '-d', $classes) + $sources)
Invoke-Checked "$Jdk/bin/jar.exe" @('--create', '--file', (Join-Path $work 'classes.jar'), '-C', $classes, '.')
Invoke-Checked "$tools/d8.bat" @('--release', '--min-api', '30', '--lib', $platform, '--output', $dex, (Join-Path $work 'classes.jar'), $ocrJar)
$checkClasses = Join-Path $work 'checks'
New-Item -ItemType Directory -Force -Path $checkClasses | Out-Null
Invoke-Checked "$Jdk/bin/javac.exe" @('-encoding', 'UTF-8', '--release', '11', '-classpath', "$classes;$platform",
    '-d', $checkClasses, (Join-Path $PSScriptRoot 'checks/ParserCheck.java'))
Invoke-Checked "$Jdk/bin/java.exe" @('-cp', "$classes;$checkClasses;$platform", 'kr.cheheom.calendar.ParserCheck')

Push-Location -LiteralPath $PSScriptRoot
try {
    Copy-Item -LiteralPath $unsigned -Destination $assembled -Force
    $archive = [IO.Compression.ZipFile]::Open($assembled, [IO.Compression.ZipArchiveMode]::Update)
    $ocr = [IO.Compression.ZipFile]::OpenRead($ocrAar)
    try {
        [IO.Compression.ZipFileExtensions]::CreateEntryFromFile(
            $archive, (Join-Path $dex 'classes.dex'), 'classes.dex',
            [IO.Compression.CompressionLevel]::NoCompression
        ) | Out-Null
        foreach ($native in $ocr.Entries | Where-Object FullName -Match '^jni/[^/]+/[^/]+\.so$') {
            $entry = $archive.CreateEntry(($native.FullName -replace '^jni/', 'lib/'), [IO.Compression.CompressionLevel]::NoCompression)
            $source = $native.Open()
            $destination = $entry.Open()
            try { $source.CopyTo($destination) } finally { $destination.Dispose(); $source.Dispose() }
        }
        foreach ($asset in @('kor.traineddata', 'kor_fast.traineddata', 'eng.traineddata', 'LICENSE')) {
            [IO.Compression.ZipFileExtensions]::CreateEntryFromFile(
                $archive, (Join-Path $ocrDependencies $asset), "assets/ocr/$asset"
            ) | Out-Null
        }
    } finally {
        $archive.Dispose()
        $ocr.Dispose()
    }
    Invoke-Checked "$tools/zipalign.exe" @('-P', '16', '-f', '4', 'build/assembled.apk', 'build/aligned.apk')
} finally {
    Pop-Location
}
if (!(Test-Path -LiteralPath $keystore)) {
    Invoke-Checked "$Jdk/bin/keytool.exe" @('-genkeypair', '-keystore', $keystore, '-storetype', 'PKCS12',
        '-storepass', 'android', '-alias', 's22-test', '-keyalg', 'RSA', '-keysize', '3072',
        '-validity', '3650', '-dname', 'CN=Cheheom Calendar Local Test')
}
Invoke-Checked "$tools/apksigner.bat" @('sign', '--ks', $keystore, '--ks-pass', 'pass:android',
    '--v2-signing-enabled', 'true', '--v3-signing-enabled', 'true',
    '--v4-signing-enabled', 'false', '--out', $apk, $aligned)
Invoke-Checked "$tools/apksigner.bat" @('verify', '--min-sdk-version', '24', '--verbose', $apk)
Push-Location -LiteralPath $artifacts
try {
    Invoke-Checked "$tools/zipalign.exe" @('-P', '16', '-c', '4', $apkName)
    Invoke-Checked "$tools/aapt2.exe" @('dump', 'permissions', $apkName)
} finally {
    Pop-Location
}
Get-FileHash -LiteralPath $apk -Algorithm SHA256
