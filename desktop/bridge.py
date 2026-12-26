"""Local Windows adapters. No network, no writes to a connected camera."""
import json, sys, os, time
from pathlib import Path

def faces(model):
    from landmarks import detect
    from PIL import Image
    import io
    return detect(model,Image.open(io.BytesIO(sys.stdin.buffer.read())).convert("RGB"))

def portable(action, args):
    # The Shell namespace is backed by the Windows Portable Devices driver (PTP/MTP).
    import win32com.client
    shell=win32com.client.Dispatch("Shell.Application")
    devices=[i for i in shell.NameSpace(17).Items() if i.IsFolder and
             not i.IsFileSystem and ('usb#' in i.Path.lower() or 'wpd' in i.Path.lower())]
    if action=='devices': return [i.Name for i in devices]
    device=next(d for d in devices if d.Name==args[0])
    if action=='list':
        files=[]
        def visit(folder,parts):
            if len(parts)>24: return
            items=list(folder.Items())
            dcim=[i for i in items if i.IsFolder and i.Name.casefold()=="dcim"]
            for item in dcim or items:
                if item.IsFolder:
                    visit(item.GetFolder,parts+[item.Name])
                else:
                    name=item.ExtendedProperty("System.FileName") or item.Name
                    files.append([parts+[name],int(item.ExtendedProperty("System.Size") or 0)])
        visit(device.GetFolder,[])
        return files
    parts=json.loads(sys.stdin.buffer.read())
    folder=device.GetFolder
    for part in parts[:-1]:
        folder=next(i.GetFolder for i in folder.Items() if i.IsFolder and i.Name==part)
    item=next(i for i in folder.Items() if not i.IsFolder and
              (i.ExtendedProperty("System.FileName") or i.Name)==parts[-1])
    dest=Path(args[1]).resolve()
    if not dest.is_dir() or any(dest.iterdir()): raise ValueError("Expected empty staging directory")
    size=int(item.ExtendedProperty("System.Size") or 0)
    shell.NameSpace(str(dest)).CopyHere(item,4|16|512|1024)
    stable=0
    last=0
    for _ in range(600):
        files=list(dest.iterdir())
        if len(files)==1 and files[0].is_file() and files[0].name.casefold()==parts[-1].casefold():
            n=files[0].stat().st_size
            stable=stable+1 if n and n==last and (not size or n==size) else 0
            last=n
            if stable>=5: return n
        time.sleep(.15)
    raise TimeoutError("Camera transfer incomplete")

def raster(source, output, max_dim):
    from PIL import Image, ImageOps
    from pillow_heif import register_heif_opener
    register_heif_opener()
    with Image.open(source) as im:
        if int(max_dim)>0:
            im.thumbnail((int(max_dim),int(max_dim)))
        ImageOps.exif_transpose(im).convert("RGB").save(output,format="PNG")
    return True

if __name__=='__main__':
    action=sys.argv[1]
    if action=='face': result=faces(sys.argv[2])
    elif action=='raster': result=raster(*sys.argv[2:])
    elif action in ('devices','list','copy'): result=portable(action,sys.argv[2:])
    else: raise ValueError(action)
    print(json.dumps(result,ensure_ascii=True))
