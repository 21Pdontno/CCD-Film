"""Create a portable Windows x64 app from the compiled, verified components."""
from pathlib import Path
import os,shutil,subprocess,sys,zipfile
root=Path(__file__).resolve().parents[1]
build=root/'desktop/build'
dest=Path(sys.argv[1]).resolve()
raw=Path(os.environ["LIBRAW_WIN"])
dest.mkdir(parents=True,exist_ok=True)
product=dest/'CCD-Film'
if product.exists(): raise SystemExit("Choose a new destination; existing installations are preserved.")
subprocess.run(['jpackage','--type','app-image','--input',str(build/'bundle'),'--dest',str(dest),
    '--name','CCD-Film','--icon',str(root/'desktop/ccd.ico'),'--main-jar','CCD-Film-Windows.jar','--main-class','DesktopKt',
    '--java-options','-Dccd.home=$APPDIR','--java-options','-Djava.library.path=$APPDIR/native',
    '--java-options','-Dccd.data=$APPDIR/../Data','--java-options','-Dccd.output=$APPDIR/../Pictures/CCD-Film',
    '--java-options','-Xmx3g','--java-options','-Dfile.encoding=UTF-8',
    '--add-modules','java.desktop,java.logging,java.management,java.naming,jdk.unsupported,jdk.charsets,jdk.localedata,java.sql,java.xml,java.prefs'],check=True)
native=product/'app/native'
native.mkdir()
for name in ('libraw.dll','lx3mfilm.dll'):
    shutil.copy2(build/'native'/name,native)
with zipfile.ZipFile(next((build/'bundle').glob('skiko-awt-runtime-windows*.jar'))) as z:
    for name in ['skiko-windows-x64.dll','icudtl.dat']: z.extract(name,native)
shutil.copytree(build/'ccd-bridge',product/'app/ccd-bridge')
for name in ('LICENSE.CDDL','LICENSE.LGPL','COPYRIGHT'):
    shutil.copy2(raw/name,product)
shutil.copy2(root/'THIRD_PARTY_NOTICES.md',product)
if (root/'desktop/README.md').exists(): shutil.copy2(root/'desktop/README.md',product)
if (root/'docs/MCP使用说明.md').exists(): shutil.copy2(root/'docs/MCP使用说明.md',product)
mcp_cmd = product/'ccd-film-mcp.cmd'
# jpackage strips bin/java.exe from app-image runtimes; copy the matching console launcher (~45 KB)
# so ccd-film-mcp.cmd runs headlessly over pure stdio pipes without flashing a console in GUI mode.
java_home = os.environ.get('JAVA_HOME')
if java_home:
    java_exe = Path(java_home)/'bin/java.exe'
    if java_exe.is_file():
        shutil.copy2(java_exe, product/'runtime/bin/java.exe')
mcp_cmd.write_text(
    '@echo off\r\n'
    'setlocal\r\n'
    'set "ROOT=%~dp0"\r\n'
    'if "%ROOT:~-1%"=="\\" set "ROOT=%ROOT:~0,-1%"\r\n'
    'set "APPDIR=%ROOT%\\app"\r\n'
    'set "PATH=%APPDIR%\\native;%PATH%"\r\n'
    '"%ROOT%\\runtime\\bin\\java.exe" -Xmx3g -Dfile.encoding=UTF-8 '
    '-Dccd.home="%APPDIR%" -Djava.library.path="%APPDIR%\\native" '
    '-Dccd.data="%ROOT%\\Data" -Dccd.output="%ROOT%\\Pictures\\CCD-Film" '
    '-cp "%APPDIR%\\*" McpServerKt %*\r\n',
    encoding='utf-8'
)
(product/'mcp-config.example.json').write_text(
    '{\n'
    '  "mcpServers": {\n'
    '    "ccd-film": {\n'
    '      "command": "' + str(mcp_cmd).replace('\\', '\\\\') + '",\n'
    '      "args": []\n'
    '    }\n'
    '  }\n'
    '}\n',
    encoding='utf-8'
)
licenses=product/'licenses'
site=Path(os.environ['BRIDGE_ENV'])/'Lib/site-packages'
for module in ('pillow','pillow_heif','mediapipe','pywin32'):
    source=next(site.glob(module+'-*.dist-info/licenses'))
    shutil.copytree(source,licenses/module)
python_home=next(line.split('=',1)[1].strip() for line in (site.parents[1]/'pyvenv.cfg').read_text().splitlines() if line.startswith('home ='))
shutil.copy2(Path(python_home)/'LICENSE.txt',licenses/'Python.txt')
print(product/'CCD-Film.exe')
