"""Test real JAR, in isolated temporary storage. Substitute only the BB zip API on desktop."""
import os,sys,zipfile,subprocess,tempfile,shutil
from pathlib import Path
from run import DEPS,build,buildjava,descriptor,jar,VERSION
source=Path(sys.argv[1]).resolve()
cp=os.pathsep.join(map(str,[DEPS/'microemulator-2.0.4.jar',DEPS/'microemu-jsr-75-2.0.4.jar']))
with tempfile.TemporaryDirectory(dir=build) as d:
    home=Path(d)
    bins=home/'tests'
    base=home/'store/home/user/PALBerry';base.mkdir(parents=True)
    shutil.copyfile(source,base/'PAL_DOS.zip')
    buildjava(bins,cp+os.pathsep+str(jar),['tests/Emu.java','tests/PixelTest.java','tests/Maps.java','tests/Field.java','tests/Sweep.java','tests/BootTest.java','tests/Manager.java'])
    (home/'CRC32.java').write_text("""package net.rim.device.api.util;
    public class CRC32 {
        static final int[] t=new int[256];
        static {for(int i=0;i<256;i++){
            int k=i;for(int j=0;j<8;j++)k=(k>>>1)^((k&1)==1?0xedb88320:0);t[i]=k;
        }}
        public static int update(int x,byte[] b,int pos,int n){
            for(int i=0;i<n;i++)x=t[(x^b[i+pos])&255]^(x>>>8);
            return x;
        }
    }""")
    (home/'ZLibInputStream.java').write_text("""package net.rim.device.api.compress;
    import java.io.*;
    import java.util.zip.*;
    public class ZLibInputStream extends InflaterInputStream {
        public ZLibInputStream(InputStream s,boolean raw,int len){super(s,new Inflater(raw),len);}
        public int read(byte[] b,int off,int n)throws IOException{
            if("damaged".equals(System.getProperty("test.boot")))throw new IOException("native error");
            if("read".equals(System.getProperty("test.boot")) && !slow){
                try{Thread.sleep(55);}catch(Exception ignore){} slow=true;
            }
            return super.read(b,off,n);
        }
        boolean slow;
        public void close()throws IOException{super.close();inf.end();}
    }""")
    subprocess.run(['java','-m','jdk.compiler/com.sun.tools.javac.Main','-d',bins,*home.glob('*.java')],check=True)
    # Bump the suite version in copies of the JAD and manifest only.
    target=home/'upgrade';target.mkdir()
    next_version='8.0.0'
    newer=target/descriptor.name
    newer.write_bytes(descriptor.read_bytes().replace(VERSION.encode(),next_version.encode()))
    with zipfile.ZipFile(jar) as old, zipfile.ZipFile(target/jar.name,'w') as new:
        for info in old.infolist():
            b=old.read(info)
            if info.filename=='META-INF/MANIFEST.MF':b=b.replace(VERSION.encode(),next_version.encode())
            new.writestr(info,b)
    initial=home/'initial';initial.mkdir()
    shutil.copy2(descriptor,initial/descriptor.name);shutil.copy2(jar,initial/jar.name)
    for root in (initial,target):
        with zipfile.ZipFile(root/jar.name,'a') as temp:
            for stub in (bins/'net').rglob('*.class'):temp.write(stub,stub.relative_to(bins))
    for mode in ['write','read','damaged','changed']:
        if mode=='changed':
            # A different ZIP with compatible words and different metadata should rebuild.
            with zipfile.ZipFile(source) as z, zipfile.ZipFile(base/'PAL_DOS.zip','w') as out:
                for i in z.infolist():
                    b=z.read(i)
                    if i.filename.endswith('WORD.DAT'):b=b+b' '*10
                    out.writestr(i,b)
        jad=initial/descriptor.name if mode=='write' else newer
        subprocess.run(['java','-Xmx'+str(int(os.getenv('PB_HEAP_MB',48)))+'m','-Dpb.diskRms='+os.getenv('PB_DISK_RMS','false'),'-Djava.awt.headless=true','-Duser.home='+d,
          '-Dtest.boot='+mode,'-Dpb.jad='+str(jad),'-cp',os.pathsep.join([str(bins),cp,str(jad.parent/jar.name)]),'BootTest'],check=True,timeout=65)
