# One-time GitHub repo setup: squash-only + main branch protection.
# Usage:
#   $env:GITHUB_TOKEN = "ghp_xxx"   # needs repo admin; never commit
#   pwsh ./scripts/setup-github.ps1 -Repo "Stonerxx/SADCampusMate" -Branch "main"
# Note: branch protection is a GitHub repo setting and requires admin permission.

param(
    [string]$Repo = "Stonerxx/SADCampusMate",
    [string]$Branch = "main",
    [string]$Token = $env:GITHUB_TOKEN
)

$ErrorActionPreference = "Stop"

if ([string]::IsNullOrWhiteSpace($Token)) {
    throw "Missing GITHUB_TOKEN (repo admin required). Set the env var and retry."
}

$headers = @{
    Authorization          = "Bearer $Token"
    Accept                 = "application/vnd.github+json"
    "X-GitHub-Api-Version" = "2022-11-28"
    "User-Agent"           = "campusmate-setup"
}

function Invoke-GitHub {
    param(
        [Parameter(Mandatory = $true)][string]$Method,
        [Parameter(Mandatory = $true)][string]$Uri,
        $Body
    )
    $params = @{
        Method      = $Method
        Uri         = $Uri
        Headers     = $headers
        ContentType = "application/json"
    }
    if ($null -ne $Body) {
        $params.Body = ($Body | ConvertTo-Json -Depth 10)
    }
    Invoke-RestMethod @params
}

Write-Host "[1/3] Checking repo and permission ..."
$repoInfo = Invoke-GitHub -Method Get -Uri "https://api.github.com/repos/$Repo"
Write-Host "      repo=$($repoInfo.full_name) default_branch=$($repoInfo.default_branch)"
if (-not $repoInfo.permissions -or -not $repoInfo.permissions.admin) {
    Write-Warning "Token may lack admin permission; branch protection may return 403."
}

Write-Host "[2/3] Setting merge strategy: squash-only, auto-delete head branch ..."
$repoBody = @{
    allow_squash_merge     = $true
    allow_merge_commit     = $false
    allow_rebase_merge     = $false
    delete_branch_on_merge = $true
}
Invoke-GitHub -Method Patch -Uri "https://api.github.com/repos/$Repo" -Body $repoBody | Out-Null
Write-Host "      OK"

Write-Host "[3/3] Protecting branch $Branch ..."
# No required status checks yet. Add 'build' after CI lands.
$protection = @{
    required_status_checks           = $null
    enforce_admins                   = $true
    required_pull_request_reviews    = @{
        dismiss_stale_reviews           = $true
        require_code_owner_reviews      = $false
        required_approving_review_count = 1
    }
    restrictions                     = $null
    required_linear_history          = $true
    allow_force_pushes               = $false
    allow_deletions                  = $false
    required_conversation_resolution = $true
    block_creations                  = $false
    lock_branch                      = $false
    allow_fork_syncing               = $false
}
Invoke-GitHub -Method Put -Uri "https://api.github.com/repos/$Repo/branches/$Branch/protection" -Body $protection | Out-Null
Write-Host "      OK"

Write-Host ""
Write-Host "Done. Verify: https://github.com/$Repo/settings/branches"
Write-Host "Notes:"
Write-Host "  - Private repos may need GitHub Pro for branch protection; public repos do not."
Write-Host "  - enforce_admins means admins must use PRs too."
Write-Host "  - No CI check is required yet; add 'build' after the backend skeleton lands."
