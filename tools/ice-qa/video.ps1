# Ice Domain QA video: runs the probe in video mode and joins the frames into an MP4 (20 fps, real time).
# Usage: powershell -NoProfile -File tools/ice-qa/video.ps1 [out.mp4]
param([string]$out = 'build/ice-qa-video.mp4')
Set-Location (Split-Path -Parent (Split-Path -Parent $PSScriptRoot))
New-Item -ItemType File -Force build/fuga-qa/video | Out-Null
try { powershell -NoProfile -File tools/ice-qa/run.ps1 build/fuga-qa/ice.log } finally { Remove-Item build/fuga-qa/video -ErrorAction SilentlyContinue }
$run = Get-ChildItem build/fuga-qa/run/screenshots -Directory -Filter 'ice-*' | Sort-Object LastWriteTime -Descending | Select-Object -First 1
if (-not $run -or -not (Test-Path "$($run.FullName)/v-0000.png")) { 'NO FRAMES'; exit 2 }
ffmpeg -y -loglevel error -framerate 20 -i "$($run.FullName)/v-%04d.png" -c:v libx264 -pix_fmt yuv420p -crf 20 $out
Get-ChildItem $run.FullName -Filter 'v-*.png' | Remove-Item -Force
"VIDEO $out"
