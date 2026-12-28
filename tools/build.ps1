param(
    [string]$AndroidSdk = $env:ANDROID_HOME,
    [string]$Jdk = $env:JAVA_HOME,
    [string]$VersionName = "2.2.5",
    [int]$VersionCode = 11
)

$ErrorActionPreference = "Stop"
$root = Split-Path -Parent $PSScriptRoot

if ([string]::IsNullOrWhiteSpace($AndroidSdk) -or [string]::IsNullOrWhiteSpace($Jdk)) {
    throw "Set ANDROID_HOME and JAVA_HOME (JDK 17), or pass -AndroidSdk and -Jdk."
}

$env:JAVA_HOME = $Jdk
$env:ANDROID_HOME = $AndroidSdk
$env:Path = "$Jdk\bin;$AndroidSdk\build-tools\34.0.0;$env:Path"

$buildTools = Join-Path $AndroidSdk "build-tools\34.0.0"
$androidJar = Join-Path $AndroidSdk "platforms\android-34\android.jar"
$aapt2 = Join-Path $buildTools "aapt2.exe"
$d8 = Join-Path $buildTools "d8.bat"
$zipalign = Join-Path $buildTools "zipalign.exe"
$apksigner = Join-Path $buildTools "apksigner.bat"
$javac = Join-Path $Jdk "bin\javac.exe"
$keytool = Join-Path $Jdk "bin\keytool.exe"
$jar = Join-Path $Jdk "bin\jar.exe"

foreach ($required in @($androidJar, $aapt2, $d8, $zipalign, $apksigner, $javac, $keytool, $jar)) {
    if (-not (Test-Path -LiteralPath $required)) { throw "Missing build component: $required" }
}

$build = Join-Path $root "build"
$gen = Join-Path $build "gen"
$classes = Join-Path $build "classes"
$dex = Join-Path $build "dex"
foreach ($dir in @($gen, $classes, $dex)) {
    if (Test-Path -LiteralPath $dir) { Remove-Item -LiteralPath $dir -Recurse -Force }
    New-Item -ItemType Directory -Path $dir -Force | Out-Null
}

$compiledRes = Join-Path $build "compiled-res.zip"
$unsignedUnaligned = Join-Path $build "unsigned-unaligned.apk"
$aligned = Join-Path $build "aligned.apk"
foreach ($old in @($compiledRes, $unsignedUnaligned, $aligned)) {
    if (Test-Path -LiteralPath $old) { Remove-Item -LiteralPath $old -Force }
}

Write-Host "[1/7] aapt2 compile resources"
& $aapt2 compile --dir (Join-Path $root "res") -o $compiledRes
if ($LASTEXITCODE -ne 0) { throw "aapt2 compile failed" }

Write-Host "[2/7] aapt2 link resource table + manifest + R.java"
& $aapt2 link -o $unsignedUnaligned -I $androidJar --manifest (Join-Path $root "AndroidManifest.xml") `
    --java $gen --min-sdk-version 26 --target-sdk-version 34 `
    --version-code $VersionCode --version-name $VersionName --auto-add-overlay `
    -A (Join-Path $root "assets") $compiledRes
if ($LASTEXITCODE -ne 0) { throw "aapt2 link failed" }

Write-Host "[3/7] javac (Java 8 bytecode against android-34)"
$javaFiles = @(Get-ChildItem -LiteralPath (Join-Path $root "src"), $gen -Recurse -Filter "*.java" | ForEach-Object { $_.FullName })
& $javac -encoding UTF-8 -source 8 -target 8 -Xlint:-options -classpath $androidJar -d $classes @javaFiles
if ($LASTEXITCODE -ne 0) { throw "javac failed" }

Write-Host "[4/7] d8 dex"
$classFiles = @(Get-ChildItem -LiteralPath $classes -Recurse -Filter "*.class" | ForEach-Object { $_.FullName })
& $d8 --release --min-api 26 --lib $androidJar --output $dex @classFiles
if ($LASTEXITCODE -ne 0) { throw "d8 failed" }
if (-not (Test-Path -LiteralPath (Join-Path $dex "classes.dex"))) { throw "d8 produced no classes.dex" }

Write-Host "[5/7] package + zipalign"
& $jar --update --file $unsignedUnaligned -C $dex classes.dex
if ($LASTEXITCODE -ne 0) { throw "jar update failed" }
& $zipalign -f -p 4 $unsignedUnaligned $aligned
if ($LASTEXITCODE -ne 0) { throw "zipalign failed" }

Write-Host "[6/7] sign"
$keystore = Join-Path $build "footprint-tour.jks"
# Passwords are read by keytool/apksigner from the environment, never stored in this script.
if ([string]::IsNullOrEmpty($env:FT_KEYSTORE_PASS)) {
    throw "Set FT_KEYSTORE_PASS to the keystore password before building. Set FT_KEY_PASS only if the key password differs; optionally set FT_KEY_ALIAS (default: footprinttour)."
}
if ([string]::IsNullOrEmpty($env:FT_KEY_PASS)) { $env:FT_KEY_PASS = $env:FT_KEYSTORE_PASS }
$keyAlias = if ([string]::IsNullOrEmpty($env:FT_KEY_ALIAS)) { "footprinttour" } else { $env:FT_KEY_ALIAS }
if (-not (Test-Path -LiteralPath $keystore)) {
    & $keytool -genkeypair -keystore $keystore -storepass:env FT_KEYSTORE_PASS -keypass:env FT_KEY_PASS `
        -alias $keyAlias -keyalg RSA -keysize 2048 -validity 10000 `
        -dname "CN=Footprint Tour, OU=Local Build, O=Footprint Tour, L=Local, ST=Local, C=CN"
    if ($LASTEXITCODE -ne 0) { throw "keytool failed" }
}

$dist = Join-Path $root "dist"
New-Item -ItemType Directory -Path $dist -Force | Out-Null
$final = Join-Path $dist "FootprintTour-v$VersionName.apk"
& $apksigner sign --ks $keystore --ks-key-alias $keyAlias `
    --ks-pass "env:FT_KEYSTORE_PASS" --key-pass "env:FT_KEY_PASS" --out $final $aligned
if ($LASTEXITCODE -ne 0) { throw "apksigner sign failed" }

Write-Host "[7/7] verify"
& $apksigner verify --verbose --print-certs $final
if ($LASTEXITCODE -ne 0) { throw "apksigner verify failed" }

$hash = (Get-FileHash -LiteralPath $final -Algorithm SHA256).Hash.ToLowerInvariant()
$size = (Get-Item -LiteralPath $final).Length
Write-Host ""
Write-Host "APK: $final"
Write-Host "SIZE: $size bytes"
Write-Host "SHA256: $hash"
