# Sword Rain live QA (development only). Usage: powershell -NoProfile -File tools/sword-qa/run.ps1 <log>
# Needs build/fuga-qa/sword-pristine (a copy of the flat "Gate QA" world); every run starts from it, since 開天 digs a real fissure.
param([string]$log = 'build/fuga-qa/sword.log')
Remove-Item Env:NoDefaultCurrentDirectoryInExePath -ErrorAction SilentlyContinue
$p='C:\Program Files\Microsoft\jdk-17.0.21.21-hotspot,C:\Program Files\Microsoft\jdk-21.0.8.9-hotspot,C:\Program Files\Microsoft\jdk-25.0.5.21-hotspot'
[Environment]::SetEnvironmentVariable('ORG_GRADLE_PROJECT_org.gradle.java.installations.paths',$p,'Process')
$j='C:\Program Files\Microsoft\jdk-21.0.8.9-hotspot\bin'
Set-Location (Split-Path -Parent (Split-Path -Parent $PSScriptRoot))
Remove-Item build/fuga-qa/stop -ErrorAction SilentlyContinue
if (Test-Path build/fuga-qa/sword-pristine) { robocopy build/fuga-qa/sword-pristine "build/fuga-qa/run/saves/Gate QA" /MIR /NFL /NDL /NJH /NJS /NP | Out-Null }
& .\gradlew.bat -I tools/fuga-qa.gradle :fabric:classes :fabric:writeFugaQaClasspath --offline --console=plain "-Porg.gradle.java.installations.paths=$p" *> $log
Remove-Item -Recurse -Force build/fuga-qa/sword-classes -ErrorAction SilentlyContinue
New-Item -ItemType Directory -Force build/fuga-qa/sword-classes | Out-Null
if (-not (Test-Path build/fuga-qa/classpath.txt)) { 'EXIT 2'; exit 2 }
& "$j\javac.exe" -proc:none --release 21 -cp (Get-Content build/fuga-qa/classpath.txt -Raw).Trim() -d build/fuga-qa/sword-classes (Get-ChildItem tools/sword-qa/*.java).FullName *>> $log
if ($LASTEXITCODE -ne 0) { 'EXIT javac'; exit 3 }
& "$j\jar.exe" cf build/fuga-qa/probe.jar -C build/fuga-qa/sword-classes . -C tools/sword-qa fabric.mod.json -C tools/sword-qa sword-qa.mixins.json
& .\gradlew.bat -I tools/fuga-qa.gradle :fabric:runClient --offline --console=plain "-Porg.gradle.java.installations.paths=$p" "-PfugaQaWorld=Gate QA" *>> $log
"EXIT $LASTEXITCODE"
