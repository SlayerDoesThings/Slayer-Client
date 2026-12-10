# Reliable Client one-click installer
# Downloads Java 25 + Gradle into this folder (nothing installed system-wide),
# builds the mod, installs Fabric Loader for 26.3, and puts Reliable Client + Fabric API in your mods folder.
# -FromLauncher: run by the Reliable Client Launcher (no "press Enter" waits, doesn't close/open the Minecraft Launcher)
param([switch]$FromLauncher, [string]$ModsDir = '')

$ErrorActionPreference = 'Stop'
$ProgressPreference = 'SilentlyContinue'
[Net.ServicePointManager]::SecurityProtocol = [Net.SecurityProtocolType]::Tls12

$Root   = Split-Path -Parent $MyInvocation.MyCommand.Path
$Tools  = Join-Path $Root '.tools'
$McDir  = Join-Path $env:APPDATA '.minecraft'
$Mods   = if ($ModsDir) { $ModsDir } else { Join-Path $McDir 'mods' }
$McVer  = '26.3'
$GradleVer = '9.8.2'

function Step($msg) { Write-Host ""; Write-Host ">> $msg" -ForegroundColor Magenta }
function Ok($msg)   { Write-Host "   $msg" -ForegroundColor DarkMagenta }
function Fail($msg) {
    Write-Host ""
    Write-Host "!! $msg" -ForegroundColor Red
    if (-not $FromLauncher) { Read-Host "Press Enter to close" }
    exit 1
}

Write-Host "=====================================" -ForegroundColor Magenta
Write-Host "        RELIABLE CLIENT INSTALLER      " -ForegroundColor Magenta
Write-Host "=====================================" -ForegroundColor Magenta

# ---------- Minecraft Launcher: find / close / open ----------
# Every way the launcher can show up: the old MinecraftLauncher.exe and the Xbox / Microsoft Store one (minecraft.exe).
# The game itself runs as javaw.exe and is never touched here.
function Get-LauncherProcs {
    @(Get-Process -Name 'MinecraftLauncher', 'Minecraft' -ErrorAction SilentlyContinue |
        Where-Object { -not $_.Path -or $_.Path -match 'Minecraft Launcher|MinecraftLauncher|XboxGames' })
}

function Close-Launcher {
    $procs = Get-LauncherProcs
    if ($procs.Count -eq 0) { Ok "Minecraft Launcher is not open"; return }
    Ok "Minecraft Launcher is open - closing it"
    foreach ($lp in $procs) { try { [void]$lp.CloseMainWindow() } catch {} }
    # give it 5 seconds to close by itself, then make sure
    for ($i = 0; $i -lt 10 -and (Get-LauncherProcs).Count -gt 0; $i++) { Start-Sleep -Milliseconds 500 }
    foreach ($lp in Get-LauncherProcs) { try { Stop-Process -Id $lp.Id -Force -ErrorAction SilentlyContinue } catch {} }
    Start-Sleep -Seconds 1
    if ((Get-LauncherProcs).Count -gt 0) { Write-Host "   Couldn't close the launcher - close it yourself." -ForegroundColor Yellow }
    else { Ok "Minecraft Launcher closed" }
}

function Open-Launcher {
    $exePaths = @(
        "C:\XboxGames\Minecraft Launcher\Content\Minecraft.exe",
        "${env:ProgramFiles(x86)}\Minecraft Launcher\MinecraftLauncher.exe",
        "$env:ProgramFiles\Minecraft Launcher\MinecraftLauncher.exe",
        "$env:LOCALAPPDATA\Programs\Minecraft Launcher\MinecraftLauncher.exe"
    )
    # Xbox / Store launcher on any drive (XboxGames folder)
    foreach ($d in (Get-PSDrive -PSProvider FileSystem -ErrorAction SilentlyContinue)) {
        $exePaths += (Join-Path $d.Root 'XboxGames\Minecraft Launcher\Content\Minecraft.exe')
    }
    $pkg = Get-AppxPackage -Name 'Microsoft.4297127D64EC6' -ErrorAction SilentlyContinue
    if ($pkg) {
        # the proper way to start the Store version
        Start-Process "shell:AppsFolder\$($pkg.PackageFamilyName)!Minecraft"
        return $true
    }
    foreach ($p in $exePaths) {
        if (Test-Path $p) { Start-Process $p; return $true }
    }
    return $false
}

# ---------- 0. Close the launcher first (it can hold old files and shows old versions) ----------
if (-not $FromLauncher) {
    Step "Checking for an open Minecraft Launcher..."
    Close-Launcher
}

New-Item -ItemType Directory -Force -Path $Tools | Out-Null

# ---------- 1. Java 25 (portable, only for building) ----------
$Jdk = Join-Path $Tools 'jdk'
if (-not (Test-Path (Join-Path $Jdk 'bin\java.exe'))) {
    Step "Downloading Java 25 (Eclipse Temurin, ~200 MB)..."
    $zip = Join-Path $Tools 'jdk.zip'
    try {
        Invoke-WebRequest 'https://api.adoptium.net/v3/binary/latest/25/ga/windows/x64/jdk/hotspot/normal/eclipse' -OutFile $zip
    } catch { Fail "Could not download Java 25: $_" }
    $tmp = Join-Path $Tools 'jdk-tmp'
    if (Test-Path $tmp) { Remove-Item $tmp -Recurse -Force }
    Expand-Archive $zip $tmp
    Move-Item (Get-ChildItem $tmp -Directory | Select-Object -First 1).FullName $Jdk
    Remove-Item $tmp -Recurse -Force; Remove-Item $zip -Force
}
Ok "Java 25 ready"
$env:JAVA_HOME = $Jdk
$Java = Join-Path $Jdk 'bin\java.exe'

# ---------- 2. Gradle (portable) ----------
$Gradle = Join-Path $Tools "gradle-$GradleVer"
if (-not (Test-Path (Join-Path $Gradle 'bin\gradle.bat'))) {
    Step "Downloading Gradle $GradleVer (~140 MB)..."
    $zip = Join-Path $Tools 'gradle.zip'
    try {
        Invoke-WebRequest "https://services.gradle.org/distributions/gradle-$GradleVer-bin.zip" -OutFile $zip
    } catch { Fail "Could not download Gradle: $_" }
    Expand-Archive $zip $Tools
    Remove-Item $zip -Force
}
Ok "Gradle ready"

# ---------- 3. Build Reliable Client ----------
Step "Building Reliable Client (first time downloads Minecraft 26.3 + Fabric, takes a few minutes)..."
$log = Join-Path $Root 'build-log.txt'
Push-Location $Root
$gradleBat = Join-Path $Gradle 'bin\gradle.bat'
$ErrorActionPreference = 'Continue'
# Version: 1.0, 1.1, 1.2 ... goes up by one only when the code has changed since the last install
$props = Join-Path $Root 'gradle.properties'
$propText = Get-Content $props -Raw
$curVer = [regex]::Match($propText, '(?m)^mod_version=(.+)$').Groups[1].Value.Trim()
$srcFiles = @(Get-ChildItem (Join-Path $Root 'src') -Recurse -File) + @(Get-Item (Join-Path $Root 'build.gradle'))
$srcHash = (($srcFiles | Sort-Object FullName | ForEach-Object { (Get-FileHash $_.FullName).Hash }) -join '')
$srcHash = [BitConverter]::ToString([Security.Cryptography.SHA256]::Create().ComputeHash([Text.Encoding]::UTF8.GetBytes($srcHash))).Replace('-', '')
$hashFile = Join-Path $Tools 'last-source-hash.txt'
$lastHash = if (Test-Path $hashFile) { (Get-Content $hashFile -Raw).Trim() } else { '' }
$BuildVer = $curVer
if ($srcHash -ne $lastHash) {
    $parts = $curVer.Split('.')
    $major = [int]$parts[0]
    $minor = if ($parts.Length -gt 1) { [int]$parts[1] } else { 0 }
    $BuildVer = "$major.$($minor + 1)"
    $propText = [regex]::Replace($propText, '(?m)^mod_version=.+$', "mod_version=$BuildVer")
    [IO.File]::WriteAllText($props, $propText)
    Ok "Code changed - new version: $BuildVer"
} else {
    Ok "No code changes - reinstalling version $BuildVer"
}
cmd /c "`"$gradleBat`" clean build --no-daemon --console=plain > `"$log`" 2>&1"
$code = $LASTEXITCODE
$ErrorActionPreference = 'Stop'
Get-Content $log | Select-Object -Last 40
Pop-Location

# Keep a copy of the Minecraft code where Claude can read it, to fix build errors
$mcCopy = Join-Path $Tools 'mc'
New-Item -ItemType Directory -Force -Path $mcCopy | Out-Null
Get-ChildItem (Join-Path $Root '.gradle\loom-cache\minecraftMaven') -Recurse -Filter '*.jar' -ErrorAction SilentlyContinue |
    ForEach-Object { Copy-Item $_.FullName $mcCopy -Force }
Get-ChildItem (Join-Path $env:USERPROFILE '.gradle\caches\modules-2\files-2.1\net.fabricmc.fabric-api') -Recurse -Filter '*.jar' -ErrorAction SilentlyContinue |
    Where-Object { $_.Name -notmatch 'sources' } | ForEach-Object { Copy-Item $_.FullName $mcCopy -Force }
if ($code -ne 0) {
    Fail "Build failed. Send Claude the file build-log.txt (in the Slayer-Client folder) and it will fix the code."
}
$Jar = Get-Item (Join-Path $Root "build\libs\Reliable-Client-$BuildVer.jar") -ErrorAction SilentlyContinue
if (-not $Jar) { Fail "Build finished but Reliable-Client-$BuildVer.jar was not found in build\libs." }
Set-Content $hashFile $srcHash
Ok "Built $($Jar.Name)"

# ---------- 4. Fabric Loader for 26.3 ----------
Step "Installing Fabric Loader for Minecraft $McVer..."
try {
    $installers = Invoke-RestMethod 'https://meta.fabricmc.net/v2/versions/installer'
    $inst = $installers | Where-Object { $_.stable } | Select-Object -First 1
    if (-not $inst) { $inst = $installers | Select-Object -First 1 }
    $instJar = Join-Path $Tools 'fabric-installer.jar'
    Invoke-WebRequest $inst.url -OutFile $instJar
} catch { Fail "Could not download the Fabric installer: $_" }
& $Java -jar $instJar client -dir $McDir -mcversion $McVer
if ($LASTEXITCODE -ne 0) { Fail "Fabric installer failed (is Minecraft $McVer available in the launcher?)." }
Ok "Fabric Loader installed (launcher profile: fabric-loader-$McVer)"

# ---------- 5. Mods folder ----------
Step "Copying mods into $Mods ..."
New-Item -ItemType Directory -Force -Path $Mods | Out-Null
# Remove every old Reliable Client jar (any version / name spelling)
$oldJars = @(Get-ChildItem $Mods -File -ErrorAction SilentlyContinue |
    Where-Object { $_.Name -match '^((slayer|reliable)[-_ ]?client).*\.jar(\.disabled)?$' })
while ($true) {
    $stuck = @()
    foreach ($o in $oldJars) {
        if (Test-Path $o.FullName) {
            try { Remove-Item $o.FullName -Force -ErrorAction Stop; Ok "Removed old $($o.Name)" }
            catch { $stuck += $o }
        }
    }
    if ($stuck.Count -eq 0) { break }
    if ($FromLauncher) { Fail "Minecraft is still running with the old Reliable Client - close the game and try again." }
    Write-Host ""
    Write-Host "   Minecraft is still running and is using the old Reliable Client." -ForegroundColor Yellow
    Write-Host "   Close Minecraft completely, then press Enter to continue." -ForegroundColor Yellow
    Read-Host | Out-Null
    $oldJars = $stuck
}
Copy-Item $Jar.FullName $Mods -Force
$installed = Join-Path $Mods $Jar.Name
if ((Get-FileHash $installed).Hash -ne (Get-FileHash $Jar.FullName).Hash) { Fail "Copying the new Reliable Client into mods failed." }
Ok "Installed $($Jar.Name)"

$existingApi = Get-ChildItem $Mods -Filter 'fabric-api-*.jar' -ErrorAction SilentlyContinue
$apiFor263 = $existingApi | Where-Object { $_.Name -match '\+26\.3' }
if ($apiFor263) {
    Ok "Fabric API already there: $($apiFor263[0].Name)"
} else {
    try {
        $url = 'https://api.modrinth.com/v2/project/fabric-api/version?loaders=%5B%22fabric%22%5D&game_versions=%5B%2226.3%22%5D'
        $versions = Invoke-RestMethod $url -Headers @{ 'User-Agent' = 'Reliable-Client-Installer/1.0' }
        $file = ($versions | Select-Object -First 1).files | Where-Object { $_.primary } | Select-Object -First 1
        if (-not $file) { $file = ($versions | Select-Object -First 1).files | Select-Object -First 1 }
        Invoke-WebRequest $file.url -OutFile (Join-Path $Mods $file.filename)
        Ok "Fabric API downloaded: $($file.filename)"
    } catch { Fail "Could not download Fabric API: $_" }
    $others = $existingApi | Where-Object { $_.Name -notmatch '\+26\.3' }
    if ($others) {
        Write-Host ""
        Write-Host "   WARNING: your mods folder also has Fabric API for another version:" -ForegroundColor Yellow
        $others | ForEach-Object { Write-Host "     $($_.Name)" -ForegroundColor Yellow }
        Write-Host "   Move those out of the mods folder or Minecraft 26.3 will crash." -ForegroundColor Yellow
    }
}

Write-Host ""
Write-Host "=====================================" -ForegroundColor Magenta
Write-Host "  DONE! Opening the Minecraft Launcher" -ForegroundColor Magenta
Write-Host "  Pick 'fabric-loader-$McVer', Play,  " -ForegroundColor Magenta
Write-Host "  then press RIGHT SHIFT in game.     " -ForegroundColor Magenta
Write-Host "=====================================" -ForegroundColor Magenta

# ---------- 5b. Publish new versions to GitHub (only on the PC that has publish-to-github.txt) ----------
# The first time it asks you to sign in to GitHub once (a code + your browser). After that every new
# Reliable Client version (v1.43, v1.44, ...) is put on GitHub as a Release by itself, with the update log as notes.
$PublishFile = Join-Path $Root 'publish-to-github.txt'
if (Test-Path $PublishFile) {
    try {
        $Repo = (Get-Content $PublishFile -Raw).Trim()
        Step "Publishing Reliable Client $BuildVer to GitHub ($Repo)..."
        $GhDir = Join-Path $Tools 'gh'
        $Gh = Join-Path $GhDir 'bin\gh.exe'
        if (-not (Test-Path $Gh)) {
            $rel = Invoke-RestMethod 'https://api.github.com/repos/cli/cli/releases/latest' -Headers @{ 'User-Agent' = 'Reliable-Client-Installer' }
            $asset = $rel.assets | Where-Object { $_.name -match 'windows_amd64\.zip$' } | Select-Object -First 1
            $zip = Join-Path $Tools 'gh.zip'
            Invoke-WebRequest $asset.browser_download_url -OutFile $zip
            if (Test-Path $GhDir) { Remove-Item $GhDir -Recurse -Force }
            Expand-Archive $zip $GhDir
            Remove-Item $zip -Force
        }
        $ErrorActionPreference = 'Continue'
        & $Gh auth status *> $null
        if ($LASTEXITCODE -ne 0) {
            if ($FromLauncher) {
                Write-Host "   Not signed in to GitHub yet - run INSTALL Reliable-Client.bat once to sign in, then new versions go up by themselves." -ForegroundColor Yellow
            } else {
                Write-Host "   Sign in to GitHub once (a code shows here, your browser opens):" -ForegroundColor Yellow
                & $Gh auth login --hostname github.com --git-protocol https --web --scopes repo
            }
        }
        & $Gh auth status *> $null
        if ($LASTEXITCODE -eq 0) {
            # an empty repo can't have releases: give it a README first
            & $Gh api "repos/$Repo/commits?per_page=1" *> $null
            if ($LASTEXITCODE -ne 0) {
                $readme = [Convert]::ToBase64String([Text.Encoding]::UTF8.GetBytes("# Reliable Client`n`nDownload the newest version from [Releases](https://github.com/$Repo/releases).`n"))
                & $Gh api -X PUT "repos/$Repo/contents/README.md" -f message="Add README" -f content=$readme *> $null
            }
            # release notes = the update log's newest entry
            $ul = Get-Content (Join-Path $Root 'src\client\java\dev\slayer\client\gui\UpdateLog.java') -Raw
            $m = [regex]::Match($ul, 'new Entry\(NEXT,\s*"((?:[^"\\]|\\.)*)",\s*List\.of\((.*?)\)\)', 'Singleline')
            $notes = "## Reliable Client $BuildVer`n"
            if ($m.Success) {
                $notes += [regex]::Unescape($m.Groups[1].Value) + "`n`n"
                foreach ($l in [regex]::Matches($m.Groups[2].Value, '"((?:[^"\\]|\\.)*)"')) { $notes += "- " + [regex]::Unescape($l.Groups[1].Value) + "`n" }
            }
            $notes += "`nInstall: get **Reliable-Client-Setup.exe** from the newest launcher release, or put this jar in your mods folder."
            $notesFile = Join-Path $Tools 'release-notes.md'
            [IO.File]::WriteAllText($notesFile, $notes)
            & $Gh release view "v$BuildVer" --repo $Repo *> $null
            if ($LASTEXITCODE -ne 0) {
                & $Gh release create "v$BuildVer" $Jar.FullName --repo $Repo --title "Reliable Client $BuildVer" --notes-file $notesFile --latest
                if ($LASTEXITCODE -eq 0) { Ok "Put Reliable Client $BuildVer on GitHub" } else { Write-Host "   GitHub didn't take the release (see above)." -ForegroundColor Yellow }
            } else {
                Ok "Reliable Client $BuildVer is already on GitHub"
            }
            # a new launcher setup next to this script: put it up too (tag launcher-vX.Y.Z)
            # new launcher setups next to this script: put them up too (tag launcher-vX.Y.Z, both editions in one release)
            $pkg = Join-Path $Root 'launcher\package.json'
            $setups = @('Reliable-Client-Setup.exe', 'Reliable-Dev-Client-Setup.exe') | ForEach-Object { Join-Path $Root $_ } | Where-Object { Test-Path $_ }
            if ($setups.Count -gt 0 -and (Test-Path $pkg)) {
                $lv = (Get-Content $pkg -Raw | ConvertFrom-Json).version
                & $Gh release view "launcher-v$lv" --repo $Repo *> $null
                if ($LASTEXITCODE -ne 0) {
                    & $Gh release create "launcher-v$lv" @setups --repo $Repo --title "Reliable Client Launcher $lv" --notes "**Reliable-Client-Setup.exe** - the launcher for everyone.`n`nRun it, press PLAY. Reliable Client is a toolkit for server operators and singleplayer - its server features only work where you're OP." --latest=false
                    if ($LASTEXITCODE -eq 0) { Ok "Put Reliable Client Launcher $lv on GitHub" }
                } else {
                    & $Gh release upload "launcher-v$lv" @setups --repo $Repo --clobber *> $null
                }
            }
        }
        $ErrorActionPreference = 'Stop'
    } catch {
        $ErrorActionPreference = 'Stop'
        Write-Host "   Couldn't publish to GitHub: $_ (the install itself worked)" -ForegroundColor Yellow
    }
}

if ($FromLauncher) { Write-Host "SLAYER_BUILD_OK $BuildVer"; exit 0 }

# ---------- 6. Open a fresh Minecraft Launcher ----------
# If one was opened again while installing, close it so the new one shows the update
if ((Get-LauncherProcs).Count -gt 0) { Close-Launcher }
Step "Opening a new Minecraft Launcher..."
$opened = Open-Launcher
if (-not $opened) {
    Write-Host "   Couldn't find the Minecraft Launcher - open it yourself." -ForegroundColor Yellow
    Read-Host "Press Enter to close"
} else {
    Start-Sleep -Seconds 3
}
