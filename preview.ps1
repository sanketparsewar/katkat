# Run from PowerShell on Windows with an installed Android SDK and a test emulator.
param([string]$Serial = "emulator-5578")
$ErrorActionPreference = "Stop"
Push-Location $PSScriptRoot
try {
  if (Test-Path ".gradle/sdk/platform-tools/adb.exe") {
    $env:ANDROID_HOME = "$PSScriptRoot\.gradle\sdk"
    $env:ANDROID_AVD_HOME = "$PSScriptRoot\.gradle\avd"
    $env:GRADLE_USER_HOME = "$PSScriptRoot\.gradle\home"
    $jdk = Get-ChildItem .gradle/tools -Directory -Filter 'jdk*' | Select-Object -First 1
    if ($jdk) { $env:JAVA_HOME = $jdk.FullName }
  }
  $adb = Join-Path $env:ANDROID_HOME 'platform-tools\adb.exe'
  if (!(Test-Path $adb)) { throw 'Install Android platform-tools and set ANDROID_HOME.' }
  if ($Serial -notmatch '^emulator-[0-9]+$') { throw 'Choose a test emulator serial.' }
  & .\gradlew.bat assembleDebug
  if ($LASTEXITCODE) { throw 'Debug build failed.' }
  $connected = & $adb devices
  if (!($connected -match "^$Serial\s+device")) {
    if ($Serial -ne "emulator-5578" -or !(Test-Path "$env:ANDROID_AVD_HOME\KatkatPreview.ini")) {
      throw "Start $Serial in Android Studio and try again."
    }
    Start-Process -FilePath "$env:ANDROID_HOME\emulator\emulator.exe" -ArgumentList '-avd KatkatPreview -port 5578 -no-audio -no-snapshot -gpu swiftshader_indirect -no-boot-anim'
  }
  $deadline = (Get-Date).AddMinutes(8)
  do {
    Start-Sleep -Seconds 3
    if ((Get-Date) -gt $deadline) { throw 'The emulator did not finish booting.' }
    $state = & $adb devices
    if ($state -match "^$Serial\s+device") {
      $boot = & $adb -s $Serial shell getprop sys.boot_completed
    }
  } until ($boot -eq '1')
  & $adb -s $Serial install -r app\build\outputs\apk\debug\app-debug.apk
  if ($LASTEXITCODE) { throw 'Installation failed.' }
  & $adb -s $Serial shell am start -W -n com.aistudio.katkat.dating/com.example.MainActivity
  if ($LASTEXITCODE) { throw 'Launch failed.' }
} finally {
  Pop-Location
}
