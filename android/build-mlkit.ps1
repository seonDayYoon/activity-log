param(
    [Parameter(Mandatory)] [string]$Sdk,
    [Parameter(Mandatory)] [string]$Jdk,
    [Parameter(Mandatory)] [string]$Gradle
)

$ErrorActionPreference = 'Stop'
$env:ANDROID_HOME = $Sdk
$env:JAVA_HOME = $Jdk
$tools = Join-Path $Sdk 'build-tools/35.0.0'
if (!(Test-Path -LiteralPath (Join-Path $PSScriptRoot 'build/local-test.p12'))) {
    throw '먼저 build.ps1을 실행해 로컬 테스트 서명 키를 준비하세요.'
}

& $Gradle --project-dir $PSScriptRoot --no-daemon --console=plain '-Pandroid.overridePathCheck=true' assembleDebug
if ($LASTEXITCODE -ne 0) { throw 'ML Kit APK 빌드에 실패했습니다.' }
$apk = Get-ChildItem -LiteralPath (Join-Path $PSScriptRoot 'build/outputs/apk/debug') -Filter '*.apk'
if ($apk.Count -ne 1) { throw 'ML Kit APK 빌드 결과를 하나로 확인할 수 없습니다.' }
& "$tools/apksigner.bat" verify --verbose $apk.FullName
if ($LASTEXITCODE -ne 0) { throw 'ML Kit APK 서명 검증에 실패했습니다.' }
$permissions = & "$tools/aapt2.exe" dump permissions $apk.FullName
if ($LASTEXITCODE -ne 0 -or ($permissions -match 'android.permission.INTERNET')) {
    throw 'ML Kit APK의 네트워크 권한을 확인하세요.'
}
$output = Join-Path (Split-Path -Parent $PSScriptRoot) 'artifacts/cheheom-calendar-s22-mlkit.apk'
Copy-Item -LiteralPath $apk.FullName -Destination $output -Force
Get-FileHash -LiteralPath $output -Algorithm SHA256
