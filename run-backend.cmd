@echo off
setlocal
cd /d "%~dp0"
REM Load the already-saved Windows User environment into this fresh backend process.
REM Neither the API key nor other credentials are written to disk or printed.
powershell.exe -NoProfile -Command "$ErrorActionPreference='Stop'; $vars=@('OPENAI_API_KEY','AI_GRADING_MODEL','AI_GRADING_ENABLED','AI_GRADING_APPROVED_DIR'); foreach($name in $vars){$value=[Environment]::GetEnvironmentVariable($name,'User'); if(-not [string]::IsNullOrWhiteSpace($value)){[Environment]::SetEnvironmentVariable($name,$value,'Process')}}; if([string]::IsNullOrWhiteSpace($env:OPENAI_API_KEY)){Write-Error 'OPENAI_API_KEY is not saved in your Windows User environment.'; exit 1}; if([string]::IsNullOrWhiteSpace($env:AI_GRADING_MODEL)){Write-Error 'AI_GRADING_MODEL is not configured.'; exit 1}; if($env:AI_GRADING_ENABLED -ne 'true'){Write-Error 'AI_GRADING_ENABLED must be true to use AI grading.'; exit 1}; Write-Output ('AI configuration loaded. keyPresent=True, model='+$env:AI_GRADING_MODEL+', enabled='+$env:AI_GRADING_ENABLED); if('%~1' -eq '--check'){exit 0}; & mvn.cmd -f backend/pom.xml spring-boot:run; exit $LASTEXITCODE"
exit /b %ERRORLEVEL%
