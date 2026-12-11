# Ice Domain QA video: runs the probe in video mode and joins the frames into an MP4 (20 fps, real time).
# Usage: powershell -NoProfile -File tools/ice-qa/video.ps1 [out.mp4]
param([string]$out = 'build/ice-qa-video.mp4')
Set-Location (Split-Path -Parent (Split-Path -Parent $PSScriptRoot))
New-Item -ItemType File -Force build/fuga-qa/video | Out-Null
try { powershell -NoProfile -File tools/ice-qa/run.ps1 build/fuga-qa/ice.log } finally { Remove-Item build/fuga-qa/video -ErrorAction SilentlyContinue }
$run = Get-ChildItem build/fuga-qa/run/screenshots -Directory -Filter 'ice-*' | Sort-Object LastWriteTime -Descending | Select-Object -First 1
if (-not $run -or -not (Test-Path "$($run.FullName)/v-0000.png")) { 'NO FRAMES'; exit 2 }
# Frames renumbered without gaps first: ffmpeg's numbered pattern stops at the first missing number (a dropped tick ended the video early).
$i = 0
Get-ChildItem $run.FullName -Filter 'v-*.png' | Sort-Object Name | ForEach-Object { Rename-Item $_.FullName ('w-{0:D4}.png' -f $i); $i++ }
ffmpeg -y -loglevel error -framerate 20 -i "$($run.FullName)/w-%04d.png" -c:v libx264 -pix_fmt yuv420p -crf 23 $out
Get-ChildItem $run.FullName -Filter 'w-*.png' | Remove-Item -Force
Get-ChildItem $run.FullName -Filter 'v-*.png' | Remove-Item -Force
# Only the latest run's stills are kept (disk).
Get-ChildItem build/fuga-qa/run/screenshots -Directory -Filter 'ice-*' | Sort-Object LastWriteTime -Descending | Select-Object -Skip 1 | Remove-Item -Recurse -Force
"VIDEO $out"
