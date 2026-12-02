@echo off
rem  Double-click entry point for Laboratory 1.
rem  Real work lives in scripts\run-lab.cmd and is shared with later labs.
call "%~dp0scripts\run-lab.cmd" run "LAB 1 - Kotlin application and PostgreSQL"
exit /b %errorlevel%
