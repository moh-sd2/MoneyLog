# Builds MoneyLog.apk without Gradle, using the Android SDK + Android Studio's JDK.
#   powershell -ExecutionPolicy Bypass -File build.ps1
# IMPORTANT: keep keystore\moneylog.jks + keystore\password.txt safe. Every update must be signed
# with the same key, otherwise Android refuses to install it over the old app (and data would be lost).
$ErrorActionPreference = 'Stop'
$here  = $PSScriptRoot
$sdk   = if ($env:ANDROID_HOME) { $env:ANDROID_HOME } else { "$env:LOCALAPPDATA\Android\Sdk" }
$bt    = Get-ChildItem "$sdk\build-tools" | Sort-Object { [version]$_.Name } | Select-Object -Last 1 -ExpandProperty FullName
$plat  = Get-ChildItem "$sdk\platforms" | Sort-Object Name | Select-Object -Last 1 -ExpandProperty FullName
$jar   = "$plat\android.jar"
$jdk   = "C:\Program Files\Android\Android Studio\jbr\bin"
$src   = "$here\app\src"
$out   = "$here\build"
$ks    = "$here\keystore\moneylog.jks"
$pwF   = "$here\keystore\password.txt"
$apkName = 'MoneyLog.apk'

if (Test-Path $out) { Remove-Item -Recurse -Force $out }
New-Item -ItemType Directory -Force "$out\res", "$out\classes", "$out\dex" | Out-Null

# 1. one-time signing key
if (-not (Test-Path $ks)) {
  New-Item -ItemType Directory -Force (Split-Path $ks) | Out-Null
  $pw = -join ((48..57) + (65..90) + (97..122) | Get-Random -Count 24 | ForEach-Object { [char]$_ })
  Set-Content -Path $pwF -Value $pw -NoNewline -Encoding ascii
  & "$jdk\keytool.exe" -genkeypair -keystore $ks -alias moneylog -keyalg RSA -keysize 2048 -validity 36500 `
     -storepass $pw -keypass $pw -dname "CN=MoneyLog" | Out-Null
  Write-Host "Created signing key: $ks (back it up!)"
}
$pw = (Get-Content $pwF -Raw).Trim()

# 2. resources + manifest + assets
& "$bt\aapt2.exe" compile --dir "$src\res" -o "$out\res.zip"; if ($LASTEXITCODE) { throw 'aapt2 compile failed' }
$assets = "$src\assets"
& "$bt\aapt2.exe" link -o "$out\base.apk" -I $jar --manifest "$src\AndroidManifest.xml" "$out\res.zip" --auto-add-overlay
if ($LASTEXITCODE) { throw 'aapt2 link failed' }
# aapt2 on Windows names files in sub-folders with a backslash (assets/tut\x.webp), and Android can not find them.
# So the assets are added with jar, which writes the names correctly.
New-Item -ItemType Directory -Force "$out\stage" | Out-Null
Copy-Item -Recurse $assets "$out\stage\assets"
Push-Location "$out\stage"; & "$jdk\jar.exe" -uf "$out\base.apk" assets; $code = $LASTEXITCODE; Pop-Location
if ($code) { throw 'adding the assets failed' }

# 3. java -> dex
$java = Get-ChildItem -Recurse "$src\java" -Filter *.java | ForEach-Object FullName
& "$jdk\javac.exe" -source 8 -target 8 -nowarn -Xlint:-options -encoding UTF-8 -classpath $jar -d "$out\classes" @java
if ($LASTEXITCODE) { throw 'javac failed' }
$classes = Get-ChildItem -Recurse "$out\classes" -Filter *.class | ForEach-Object FullName
$env:JAVA_HOME = Split-Path $jdk
& "$bt\d8.bat" --release --min-api 26 --lib $jar --output "$out\dex" @classes
if ($LASTEXITCODE) { throw 'd8 failed' }

# 4. package, align, sign
Push-Location "$out\dex"; & "$jdk\jar.exe" -uf "$out\base.apk" classes.dex; Pop-Location
& "$bt\zipalign.exe" -f -p 4 "$out\base.apk" "$out\aligned.apk"; if ($LASTEXITCODE) { throw 'zipalign failed' }
& "$bt\apksigner.bat" sign --ks $ks --ks-pass "pass:$pw" --ks-key-alias moneylog --out "$here\$apkName" "$out\aligned.apk"
if ($LASTEXITCODE) { throw 'apksigner failed' }
& "$bt\apksigner.bat" verify "$here\$apkName"; if ($LASTEXITCODE) { throw 'verify failed' }
Write-Host "Built $here\$apkName ($([math]::Round((Get-Item "$here\$apkName").Length/1KB)) KB)"

# 5. a copy named with the version, ready to upload to GitHub Releases
$ver = ([regex]::Match((Get-Content "$src\AndroidManifest.xml" -Raw), 'android:versionName="([^"]+)"')).Groups[1].Value
New-Item -ItemType Directory -Force "$here\release" | Out-Null
Copy-Item "$here\$apkName" "$here\release\MoneyLog-$ver.apk" -Force
Write-Host "Release copy: release\MoneyLog-$ver.apk  (upload this one to GitHub Releases)"
