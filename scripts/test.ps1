<#
.SYNOPSIS
    Runs the FleetOps tests, by category, with or without a coverage report.

.DESCRIPTION
    Every test class carries one category tag: unit, integration, ui or architecture (see TestTagsTest).
    The script runs Maven with the matching profile from pom.xml, prints how many tests ran and the line
    coverage, and can open the JaCoCo report in the browser.

.PARAMETER Tag
    all (default), unit, integration, ui, architecture, or fast (unit + architecture).

.PARAMETER Coverage
    Runs "verify" instead of "test": writes target/site/jacoco/index.html. With Tag "all" the coverage minimums
    of NFR-20 are checked too; with a single category they are skipped, because a part of the suite cannot reach them.

.PARAMETER Open
    Opens the coverage report in the browser (implies -Coverage).

.PARAMETER Test
    Only the test classes or methods matching this surefire pattern, for example VoyageServiceStaleCopyTest
    or "VoyageService*Test#hold*". Combine with -Tag if you like.

.EXAMPLE
    .\scripts\test.ps1 -Tag fast
    .\scripts\test.ps1 -Tag unit -Open
    .\scripts\test.ps1 -Coverage
    .\scripts\test.ps1 -Test AuditLogTabTest
#>
param(
    [ValidateSet('all', 'unit', 'integration', 'ui', 'architecture', 'fast')]
    [string]$Tag = 'all',
    [switch]$Coverage,
    [switch]$Open,
    [string]$Test
)

$ErrorActionPreference = 'Stop'
$root = Split-Path -Parent $PSScriptRoot
Set-Location $root

# Maven: the project's wrapper first, then whatever is on the PATH.
$wrapper = Join-Path $root 'mvnw.cmd'
if (Test-Path $wrapper) {
    $maven = $wrapper
} elseif (Get-Command mvn -ErrorAction SilentlyContinue) {
    $maven = 'mvn'
} else {
    throw 'Maven was not found. Use mvnw.cmd from the project root or put mvn on the PATH.'
}

$withReport = $Coverage -or $Open
$goal = if ($withReport) { 'verify' } else { 'test' }
$arguments = @('-q', $goal)
if ($Tag -ne 'all') { $arguments += "-P$Tag" }
if ($Test) { $arguments += "-Dtest=$Test"; $arguments += '-Dsurefire.failIfNoSpecifiedTests=false' }

Write-Host "Running: $maven $($arguments -join ' ')" -ForegroundColor Cyan
Remove-Item -Recurse -Force (Join-Path $root 'target\surefire-reports') -ErrorAction SilentlyContinue
# The JVM writes harmless warnings to stderr (the JaCoCo agent does); Windows PowerShell 5.1 would stop on them.
$ErrorActionPreference = 'Continue'
& $maven @arguments
$exit = $LASTEXITCODE
$ErrorActionPreference = 'Stop'

# What ran.
$tests = 0; $failures = 0; $errors = 0; $skipped = 0
Get-ChildItem (Join-Path $root 'target\surefire-reports') -Filter 'TEST-*.xml' -ErrorAction SilentlyContinue | ForEach-Object {
    $head = (Get-Content $_.FullName -TotalCount 3) -join ' '
    if ($head -match 'tests="(\d+)" errors="(\d+)" skipped="(\d+)" failures="(\d+)"') {
        $tests += [int]$Matches[1]; $errors += [int]$Matches[2]; $skipped += [int]$Matches[3]; $failures += [int]$Matches[4]
    }
}
Write-Host ("Tests: {0} run, {1} failures, {2} errors, {3} skipped" -f $tests, $failures, $errors, $skipped)

# Line coverage from the JaCoCo CSV.
$csv = Join-Path $root 'target\site\jacoco\jacoco.csv'
if ($withReport -and (Test-Path $csv)) {
    $rows = Import-Csv $csv
    $covered = ($rows | Measure-Object -Property LINE_COVERED -Sum).Sum
    $missed = ($rows | Measure-Object -Property LINE_MISSED -Sum).Sum
    Write-Host ("Line coverage: {0:P1} ({1} of {2} lines)" -f ($covered / ($covered + $missed)), $covered, ($covered + $missed))
    $report = Join-Path $root 'target\site\jacoco\index.html'
    Write-Host "Report: $report"
    if ($Open) { Start-Process $report }
}

exit $exit
