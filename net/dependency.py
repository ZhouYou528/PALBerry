"""Compile the pinned BiliBerry Java ME transport with the same BC version.
Only use its standard transport, never its media, account or beta modules.
"""
import sys,os,hashlib,subprocess
from pathlib import Path
COMMIT='6c9086b5ac5b6c392bf657787d963e6d88b6e30f'
def dependency(deps,build,api,fetch):
    root=Path(os.environ.get('PB_TLS',deps/'BiliBerry')).resolve()
    if not root.is_dir() and fetch:
        subprocess.run(['git','clone','--no-checkout','https://github.com/ZhouYou528/BiliBerry.git',root],check=True)
        subprocess.run(['git','-C',root,'checkout','--detach',COMMIT],check=True)
    if not root.is_dir():sys.exit('Missing BiliBerry transport. Set PB_TLS or use --fetch.')
    sources=['vendor','client_layout','transport','profiles','hello_layout','hello_steps']
    h=hashlib.sha256()
    for n in sources:h.update((root/'tools'/(n+'.py')).read_bytes())
    if h.hexdigest()!='1547954863b123e9c36f5cc52ea61b7d9c2f66e9bfb19eb18fbace94258032e7':sys.exit('Use BiliBerry '+COMMIT)
    sys.path.insert(0,str(root/'tools'))
    from vendor import vendor
    def compile(*args,cwd=None):
        subprocess.run(['java','-jar',deps/'ecj-3.32.0.jar','-nowarn','-source','1.4','-target','1.4','-encoding','UTF-8',
                        '-bootclasspath',api,'-d',cwd/'classes','@sources.list'],cwd=cwd,check=True)
    return vendor(root,Path('/'),api,compile,build,False)
