package pb;
import javax.microedition.lcdui.Graphics;
import javax.microedition.lcdui.Image;

/** A rolling cache with one extra 16-pixel logical column for sub-tile pans. */
final class Terrain {
    static final int WIDTH=336;
    private final Scene scene;
    private final byte[] source;
    private final Image ring;
    private final Graphics canvas;
    private final int[] buffer=new int[32*400];
    private final int[] tags=new int[WIDTH/8];
    private int step;

    Terrain(Scene scene,byte[] source) {
        this.scene=scene;this.source=source;
        ring=Image.createImage(WIDTH*2,400);
        canvas=ring.getGraphics();
        clear();
    }
    void clear(){
        step=0;
        for(int i=0;i<tags.length;i++)tags[i]=-1;
    }
    // Each slot is labelled by absolute world column. On a jump, the old
    // labels prevent stale scenery. The synthetic source repeats every 320.
    int move(int offset,int stride){
        if(step!=stride){clear();step=stride;}
        int added=0,slots=WIDTH/step;
        int last=(offset+319)/step;
        for(int i=offset/step;i<=last;i++){
            int slot=i%slots;
            if(tags[slot]==i)continue;
            scene.column(source,(i*step)%320,step,buffer);
            canvas.drawRGB(buffer,0,step*2,slot*step*2,0,step*2,400,false);
            tags[slot]=i;added++;
        }
        return added;
    }
    int paint(Graphics out,int x,int y,int offset){
        int shift=offset%WIDTH;
        out.drawImage(ring,x-shift*2,y,Graphics.TOP|Graphics.LEFT);
        if(shift<=WIDTH-320)return 1;
        out.drawImage(ring,x+2*(WIDTH-shift),y,Graphics.TOP|Graphics.LEFT);
        return 2;
    }
}
