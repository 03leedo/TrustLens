param(
    [string]$DataDir = "ml/datasets/cifake",
    [int]$Epochs = 10,
    [int]$FineTuneEpochs = 5,
    [int]$BatchSize = 32,
    [switch]$CopyToAndroid
)

$scriptPath = Join-Path $PSScriptRoot "train_cifake_mobilenetv2.py"
$argsList = @(
    $scriptPath,
    "--data-dir", $DataDir,
    "--epochs", $Epochs,
    "--fine-tune-epochs", $FineTuneEpochs,
    "--batch-size", $BatchSize
)

if ($CopyToAndroid) {
    $argsList += "--copy-to-android"
}

python @argsList
