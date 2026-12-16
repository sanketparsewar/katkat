$ErrorActionPreference = 'Stop'
Set-Location $PSScriptRoot
$jdk = Get-ChildItem .gradle/tools/jdk* -Directory -ErrorAction SilentlyContinue | Select-Object -First 1
if ($jdk) { $env:JAVA_HOME = $jdk.FullName }
if (Test-Path .gradle/sdk) { $env:ANDROID_HOME = "$PWD\.gradle\sdk" }
if (Test-Path .gradle/home) { $env:GRADLE_USER_HOME = "$PWD\.gradle\home" }
$directory = Join-Path $env:LOCALAPPDATA 'KatkatSigning'
$original = @($env:KEYSTORE_PATH, $env:STORE_PASSWORD, $env:KEY_PASSWORD)
try {
  if (!$env:KEYSTORE_PATH) {
    $env:KEYSTORE_PATH = Join-Path $directory 'katkat-upload.p12'
    $protected = Get-Content -LiteralPath (Join-Path $directory 'upload.dpapi') | ConvertTo-SecureString
    $env:STORE_PASSWORD = [System.Net.NetworkCredential]::new('', $protected).Password
    $env:KEY_PASSWORD = $env:STORE_PASSWORD
  }
  if (!(Test-Path $env:KEYSTORE_PATH) -or !$env:STORE_PASSWORD -or !$env:KEY_PASSWORD) {
    throw 'Release signing credentials are incomplete.'
  }
  if (!(Test-Path app/google-services.json)) { throw 'Missing Firebase Android configuration.' }
  & .\gradlew.bat --no-configuration-cache --no-parallel --max-workers=1 --no-daemon '-Dorg.gradle.jvmargs=-Xmx2304m -XX:ActiveProcessorCount=3 -Dfile.encoding=UTF-8' --console=plain assembleRelease bundleRelease lintRelease testDebugUnitTest
  if ($LASTEXITCODE) { throw 'Release checks or packaging failed.' }
  $apk = 'app/build/outputs/apk/release/app-release.apk'
  $bundle = 'app/build/outputs/bundle/release/app-release.aab'
  $signer = Get-ChildItem "$env:ANDROID_HOME\build-tools\*\apksigner.bat" | Sort-Object FullName -Descending | Select-Object -First 1
  & $signer.FullName verify --print-certs $apk
  if ($LASTEXITCODE) { throw 'APK verification failed.' }
  $check = & "$env:JAVA_HOME\bin\jarsigner.exe" -verify $bundle
  if ($LASTEXITCODE -or !($check -match 'jar verified')) { throw 'Bundle verification failed.' }
  Get-FileHash $apk,$bundle -Algorithm SHA256
} finally {
  $env:KEYSTORE_PATH, $env:STORE_PASSWORD, $env:KEY_PASSWORD = $original
}
