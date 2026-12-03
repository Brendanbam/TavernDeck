param(
    [string]$RepoUrl = "https://github.com/Brendanbam/TavernDeck.git"
)
git init
git branch -M main
git add .
git commit -m "Initial commit: TavernDeck Android + GitHub Actions APK builder"
git remote remove origin 2>$null
git remote add origin $RepoUrl
git push -u origin main
Write-Host "Pushed! Open Actions or Releases on GitHub to download TavernDeck-debug.apk."
