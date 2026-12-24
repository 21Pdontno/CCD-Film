@echo off
setlocal
if not defined LIBRAW_WIN exit /b 2
if defined VC_DEV call "%VC_DEV%" -arch=x64 -host_arch=x64 >nul
if not exist desktop\build\native mkdir desktop\build\native
pushd desktop\build\native
set "SRC=..\..\..\app\src\main\cpp"
cl /nologo /utf-8 /std:c++17 /EHsc /O2 /MD /LD /DNOMINMAX /I"%JAVA_HOME%\include" /I"%JAVA_HOME%\include\win32" /I"%LIBRAW_WIN%" /I..\..\native "%SRC%\film_engine.cpp" "%SRC%\jni_bridge.cpp" "%SRC%\third_party\smol-cube\smol_cube.cpp" "%LIBRAW_WIN%\lib\libraw.lib" /Fe:lx3mfilm.dll
if errorlevel 1 exit /b 1
copy /y "%LIBRAW_WIN%\bin\libraw.dll" .
popd
