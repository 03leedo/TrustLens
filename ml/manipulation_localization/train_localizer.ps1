param(
    [ValidateSet("prepare", "train", "export", "all")]
    [string]$Step = "all",
    [string]$RunName = "",
    [int]$MaxPerSourceLabel = 0,
    [int]$Epochs = 8,
    [int]$FineTuneEpochs = 3,
    [int]$BatchSize = 16,
    [ValidateSet("float32", "dynamic")]
    [string]$Quantization = "dynamic"
)

$ErrorActionPreference = "Stop"
$ScriptDir = Split-Path -Parent $MyInvocation.MyCommand.Path
$ProjectRoot = Resolve-Path (Join-Path $ScriptDir "..\..")
$VenvPython = Join-Path $ProjectRoot ".venv_ml\Scripts\python.exe"
$Python = if (Test-Path $VenvPython) { $VenvPython } else { "python" }

function Invoke-Step {
    param([string[]]$Arguments)
    & $Python @Arguments
    if ($LASTEXITCODE -ne 0) { throw "Python step failed: $($Arguments -join ' ')" }
}

function Invoke-Prepare {
    $Arguments = @((Join-Path $ScriptDir "prepare_dataset.py"))
    if ($MaxPerSourceLabel -gt 0) {
        $Arguments += @("--max-per-source-label", "$MaxPerSourceLabel")
    }
    Invoke-Step $Arguments
}

function Invoke-Train {
    $Arguments = @(
        (Join-Path $ScriptDir "train_localizer.py"),
        "--epochs", "$Epochs",
        "--fine-tune-epochs", "$FineTuneEpochs",
        "--batch-size", "$BatchSize"
    )
    if ($RunName.Trim().Length -gt 0) { $Arguments += @("--run-name", $RunName) }
    Invoke-Step $Arguments
}

function Invoke-Export {
    Invoke-Step @((Join-Path $ScriptDir "export_tflite.py"), "--quantization", $Quantization)
}

switch ($Step) {
    "prepare" { Invoke-Prepare }
    "train" { Invoke-Train }
    "export" { Invoke-Export }
    "all" { Invoke-Prepare; Invoke-Train; Invoke-Export }
}

