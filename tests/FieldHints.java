import javax.microedition.lcdui.Image;

/** Inspect the shipped GameCanvas, including script ticks with no dialogue box. */
final class FieldHints extends HarborTest {
    static final boolean audit="true".equals(System.getenv("PB_CHECK_HINTS"));
    private static final int[] pixels=new int[260];
    private static Image frame;
    private static int pages,gaps,choices,effects;

    // The field command occupies the middle of the top strip. The location,
    // skip prompt, bottom controls and original game art are outside this area.
    static boolean hasCommand()throws Exception{
        // Don't append a timing sample per script tick to the benchmark list.
        paint.invoke(play(),screen,640,480);
        if(frame==null)frame=lcd();
        for(int y=3;y<37;y++){
            frame.getRGB(pixels,0,260,200,y,260,1);
            for(int p:pixels)if(p!=pixels[0])return true;
        }
        return false;
    }
    static void locked()throws Exception{
        if(hasCommand())throw new AssertionError("field hint in scene "+val("scene")+
            " at pc="+stat("pc")+" talk="+(prop("talk")!=null)+" note="+prop("note"));
    }
    static void inspect(int mode)throws Exception{
        // Battle commands, temporary messages and volume have their own text.
        if(mode==7 || prop("volumeText")!=null || !prop("note").equals(""))return;
        locked();
        if(prop("talk")!=null)pages++;
        else if(mode!=0)choices++;
        else if(Commands.n(get(story,"effects"),"mode")!=0)effects++;
        else gaps++;
    }
    static void report(){
        System.out.println("PASS script HUD pages="+pages+" gaps="+gaps+" modal="+choices+" effects="+effects);
    }
    // A quest hint also makes the strip nonempty. Compare the expected text
    // with the same font on a separate surface, and check the actual marker.
    static void pickupHint(String label)throws Exception{
        require(hasCommand(),"missing "+label);
        Object art=prop("art");
        Image target=Image.createImage(100,34);
        var g=target.getGraphics();
        g.setFont(screen.getFont());
        int green=Commands.n(art,"GREEN");
        Sweep.method(art,"label",javax.microedition.lcdui.Graphics.class,String.class,
            int.class,int.class,int.class).invoke(art,g,label,2,2,green);
        int lit=0;
        for(int y=0;y<34;y++){
            frame.getRGB(pixels,0,100,200,3+y,100,1);
            target.getRGB(pixels,100,100,0,y,100,1);
            for(int i=0;i<100;i++){
                boolean ink=(pixels[i]&0xffffff)==green;
                require(ink==((pixels[100+i]&0xffffff)==green),"unexpected pickup label");
                if(ink)lit++;
            }
        }
        require(lit>0,"empty glyphs");
        int x=2*(vector("nx")[5]-Commands.n(prop("map"),"x"));
        int y=40+2*(vector("ny")[5]-Commands.n(prop("map"),"y"))-25;
        frame.getRGB(pixels,0,5,x-2,y-2,5,5);
        for(int i=0;i<25;i++)require((pixels[i]&0xffffff)==0xffffff,"missing marker");
    }
    static void opening()throws Exception{
        init();
        Sweep.method(story,"reset").invoke(story);
        Sweep.method(story,"wake").invoke(story);
        int item=vector("loot")[5],lines=0,pauses=0;
        require(item>0 && Commands.count(item)==0,"room item");
        for(int n=0;stat("pc")!=0;n++){
            require(n<2000,"opening stalled");
            int pc=stat("pc");
            Object talk=prop("talk");
            locked();
            send('P');
            require(stat("pc")==pc && prop("talk")==talk && Commands.count(item)==0,"P in script");
            if(talk!=null){lines++;send(' ');}
            else{
                pauses++;
                clock=Math.max(clock,(long)next.invoke(story,clock));
                tick.invoke(story,clock);
            }
        }
        require(lines==23 && pauses>0 && stat("part")==1,"opening coverage");
        enter.invoke(play(),1,1280,288,0);
        pickupHint("拾取");
        // Return to the exact spot where the opening used to leak the P hint.
        enter.invoke(play(),1,1312,288,0);
        pickupHint("P  拾取");
        send('P');
        require(stat("who")==5 && stat("pc")!=0,"pickup after dialogue");
        finish(0);
        require(Commands.count(item)==1,"first pickup");
        send('P');
        require(stat("pc")==0 && Commands.count(item)==1,"duplicate pickup");
        System.out.println("PASS opening pages="+lines+" pauses="+pauses+" P restored once");
    }
}
