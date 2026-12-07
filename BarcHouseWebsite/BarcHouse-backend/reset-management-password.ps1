# Emergency reset for a forgotten MANAGEMENT password.
#
# Run from this folder in PowerShell:
#     .\reset-management-password.ps1 USERNAME
#
# It prints a temporary password once. Give it to that person; they'll
# choose a new password when they sign in. The portal itself can keep
# running while you do this.

param([Parameter(Mandatory = $true)][string]$Username)

# Database login from the Windows user settings (set up 22 October)
if (-not $env:DB_PASSWORD) { $env:DB_PASSWORD = [Environment]::GetEnvironmentVariable("DB_PASSWORD", "User") }
if (-not $env:DB_USERNAME) { $env:DB_USERNAME = [Environment]::GetEnvironmentVariable("DB_USERNAME", "User") }

Set-Location $PSScriptRoot

.\mvnw.cmd -q spring-boot:run "-Dspring-boot.run.arguments=--reset-management-password=$Username --server.port=0 --server.address=127.0.0.1 --spring.main.banner-mode=off --logging.level.root=WARN --spring.jpa.show-sql=false"
