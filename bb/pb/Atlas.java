package pb;
import java.io.*;
import java.util.Enumeration;
import javax.microedition.io.Connector;
import javax.microedition.io.file.FileConnection;
import javax.microedition.lcdui.*;

/** Offline map browser. Open only a completed local import, never a network resource. */
final class Atlas {
    private final String dir;
    private final byte[] palette;
    private MapData data;
    private Image[] frames;
    private int x,y,id;
    private static FileConnection open(String s)throws IOException{
        return (FileConnection)Connector.open(s,Connector.READ);
    }
    private static String latest()throws IOException{
        FileConnection base=open(DeviceFiles.ROOT);
        int best=0;
        try{
            if(base.exists()){
                Enumeration items=base.list();
                while(items.hasMoreElements()){
                    String n=(String)items.nextElement();
                    if(n.endsWith("/"))n=n.substring(0,n.length()-1);
                    if(!n.startsWith("Data") || n.length()>7)continue;
                    int d;
                    try{d=Integer.parseInt(n.substring(4));}catch(NumberFormatException e){continue;}
                    if(d<=best || !n.equals("Data"+d))continue;
                    FileConnection ready=open(DeviceFiles.ROOT+n+"/READY.TXT");
                    try{if(ready.exists() && !ready.isDirectory())best=d;}finally{ready.close();}
                }
            }
        }finally{base.close();}
        if(best==0)throw new IOException("Import PAL_DOS.zip with I first");
        return DeviceFiles.ROOT+"Data"+best+"/";
    }
    private byte[] get(String name,int id)throws IOException{
        FileConnection f=open(dir+name+".MKF");
        try{
            long size=f.fileSize();
            InputStream in=f.openInputStream();
            try{return MapData.chunk(in,id,size);}finally{in.close();}
        }finally{f.close();}
    }
    Atlas()throws IOException{
        dir=latest(); palette=get("PAT",0);load(1);
    }
    void load(int number)throws IOException{
        MapData next=new MapData(get("MAP",number),get("GOP",number),palette);
        frames=new Image[next.frames];data=next;id=number;
        x=864;y=924;
    }
    private void step(int delta)throws IOException{
        int next=id;
        do{next=(next-1+delta+225)%225+1;}while(next==168 || next==171);
        load(next);
    }
    boolean key(int k)throws IOException{
        if(k=='M')return false;
        if(k=='N')step(1);
        if(k=='B')step(-1);
        if(k=='A')x=Math.max(0,x-32);
        if(k=='D')x=Math.min(1728,x+32);
        if(k=='W')y=Math.max(0,y-24);
        if(k=='S')y=Math.min(1848,y+24);
        return true;
    }
    void paint(Graphics g,int w,int h)throws IOException{
        int left=(w-640)/2,top=(h-400)/2;
        g.setClip(0,0,w,h);
        g.setColor(0x091525);g.fillRect(0,0,w,h);
        g.setClip(left,top,640,400);
        try{
            for(int plane=0;plane<2;plane++){
                for(int row=y/8-1;row<=(y+208)/8;row++){
                    int dy=row*8-8-y;
                    for(int col=x/32-1;col<=(x+352)/32;col++){
                        int dx=col*32+16*(row&1)-16-x;
                        if(dx<=-32 || dx>=320 || dy<=-16 || dy>=200)continue;
                        int v=data.tile(col,row>>1,row&1,plane);
                        if(v<0 || v>=frames.length){
                            if(plane>0)continue;
                            v=0;
                        }
                        if(frames[v]==null)frames[v]=Image.createRGBImage(data.bitmap(v),64,32,true);
                        g.drawImage(frames[v],left+2*dx,top+2*dy,Graphics.TOP|Graphics.LEFT);
                    }
                }
            }
        }finally{g.setClip(0,0,w,h);}
        int gap=(top-g.getFont().getHeight())/2;
        g.setColor(0x74eed7);
        g.drawString("MAP   "+id+"      /      "+x+", "+y,14,gap,Graphics.TOP|Graphics.LEFT);
        g.setColor(0xeff4ff);
        g.drawString("WASD  Pan     B / N  Map     M  Back",14,h-top+gap,Graphics.TOP|Graphics.LEFT);
    }
}
