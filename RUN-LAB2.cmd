@echo off
rem  Double-click entry point for Laboratory 2.
rem  Real work lives in scripts\run-lab.cmd and is shared with later labs.
call "%~dp0scripts\run-lab.cmd" lab2 "LAB 2 - Domain model, DSL CRUD and DAO"
exit /b %errorlevel%
