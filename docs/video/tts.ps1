Add-Type -AssemblyName System.Speech
$s = New-Object System.Speech.Synthesis.SpeechSynthesizer
$s.SelectVoice('Microsoft Hortense Desktop')
$s.Rate = 1
$dir = Join-Path $PSScriptRoot 'audio'
Get-Content (Join-Path $PSScriptRoot 'narration.txt') -Encoding UTF8 | ForEach-Object {
  if ($_ -match '^(\w+)\|(.+)$') {
    $s.SetOutputToWaveFile((Join-Path $dir ($Matches[1] + '.wav')))
    $s.Speak($Matches[2])
    $s.SetOutputToNull()
  }
}
