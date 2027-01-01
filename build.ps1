# PowerShell 7 with a JDK and Android build-tools on Windows.
param(
    [string]$Jar = "$env:ANDROID_HOME\platforms\android-35\android.jar",
    [string]$Tools = "$env:ANDROID_HOME\build-tools\35.0.0",
    [string]$Key = "$PSScriptRoot\.local\private.jks",
    [string]$Jdk = $env:JAVA_HOME
)
$ErrorActionPreference = 'Stop'
if (!$Jdk) { throw 'Set JAVA_HOME to the JDK directory.' }
if (!(Test-Path $Jar) -or !(Test-Path "$Tools\aapt2.exe")) { throw 'Check ANDROID_HOME or pass -Jar and -Tools.' }
function Assert-BuildStep { if ($LASTEXITCODE) { throw "Build step failed ($LASTEXITCODE)" } }
$originalPass = $env:ROOM_PASS
Push-Location $PSScriptRoot
try {
    if (!$env:ROOM_PASS) { $env:ROOM_PASS = Read-Host 'Local signing password' -MaskInput }
    if ($env:ROOM_PASS.Length -lt 8) { throw 'Choose at least eight characters.' }
    $bin = Join-Path $Jdk bin
    $out = Join-Path 'build' ([guid]::NewGuid().ToString('N'))
    New-Item -Force -ItemType Directory "$out\classes","$out\dex" | Out-Null
    & "$Tools\aapt2.exe" compile --dir res -o "$out\res.zip"
    Assert-BuildStep
    & "$Tools\aapt2.exe" link -o "$out\base.apk" -I $Jar --manifest AndroidManifest.xml "$out\res.zip"
    Assert-BuildStep
    & "$bin\javac.exe" --release 11 -encoding UTF-8 -cp $Jar -d "$out\classes" (Get-ChildItem src/*.java).FullName
    Assert-BuildStep
    & "$bin\java.exe" -cp "$Tools\lib\d8.jar" com.android.tools.r8.D8 --min-api 29 --lib $Jar --output "$out\dex" (Get-ChildItem "$out\classes" -Recurse -Filter *.class).FullName
    Assert-BuildStep
    & "$bin\jar.exe" uf "$out\base.apk" -C "$out\dex" classes.dex
    Assert-BuildStep
    & "$Tools\zipalign.exe" -f 4 "$out\base.apk" "$out\aligned.apk"
    Assert-BuildStep
    if (!(Test-Path $Key)) {
        New-Item -Force -ItemType Directory (Split-Path -Parent $Key) | Out-Null
        & "$bin\keytool.exe" -genkeypair -keystore $Key -alias room -keyalg RSA -keysize 3072 -validity 10000 -dname 'CN=Keeproom Local' -storepass:env ROOM_PASS
        Assert-BuildStep
    }
    & "$bin\java.exe" -jar "$Tools\lib\apksigner.jar" sign --ks $Key --ks-pass env:ROOM_PASS --out build\Keeproom.apk "$out\aligned.apk"
    Assert-BuildStep
    & "$bin\java.exe" -jar "$Tools\lib\apksigner.jar" verify build\Keeproom.apk
    Assert-BuildStep
    Get-FileHash build\Keeproom.apk -Algorithm SHA256
} finally {
    $env:ROOM_PASS = $originalPass
    Pop-Location
}
