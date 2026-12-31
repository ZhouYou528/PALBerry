import java.lang.reflect.Method;
import java.util.Random;
import org.microemu.MIDletBridge;
import javax.microedition.lcdui.Image;
import javax.microedition.lcdui.Graphics;

/** Exercise the shipped classes without sending thousands of synthetic key repeats.
 * Run only after returning home so the canvas no longer updates the field instance. */
public class Sweep extends Field {
    static Method method(Object obj,String name,Class<?>... args)throws Exception{
        Method m=obj.getClass().getDeclaredMethod(name,args);
        m.setAccessible(true);return m;
    }
    static void run()throws Exception{
        key('m');
        require(!(boolean)get(bench,"playing"),"must be home for sweep");
        // Paint to the actual game canvas. Keep the menu animation off that canvas.
        MIDletBridge.getMIDletAccess().pauseApp();
        Thread.sleep(200);
        Object p=play(), f=prop("f");
        Method enter=method(p,"enter",int.class,int.class,int.class,int.class);
        Method through=method(p,"through",int.class);
        Method first=method(f,"first",int.class);
        Method visible=method(f,"visible",int.class);
        Method input=method(p,"key",int.class,boolean.class);
        Method tick=method(p,"tick",long.class);
        Method paint=method(p,"paint",Graphics.class,int.class,int.class);
        Method act=method(p,"use");
        Method obj=method(f,"obj",int.class,int.class);
        int[] target=(int[])get(f,"portal"),xx=(int[])get(f,"arrivalX"),yy=(int[])get(f,"arrivalY");
        int[] nx=(int[])get(f,"nx"),ny=(int[])get(f,"ny");
        int[] loot=(int[])get(f,"loot");
        Graphics g=(Graphics)get(bench,"graph");
        int doors=0,pg=0,count=0,picks=0,painted=0,events=0;
        long sim=System.currentTimeMillis();
        int scenes=(int)get(f,"lastScene");
        Object actors=prop("actors"), palette=get(prop("map"),"data");
        Method image=method(actors,"image",palette.getClass(),int.class,int.class);
        int frameCount=0;
        java.util.Set<Integer> seen=new java.util.HashSet<>();
        for(int i=1;i<(int)first.invoke(f,scenes+1);i++){
            if(!(boolean)visible.invoke(f,i))continue;
            int ref=(int)obj.invoke(f,i,8);
            if(ref==0 || !seen.add(ref))continue;
            require(image.invoke(actors,palette,ref,0)!=null,"actor "+ref);
            int[] tags=(int[])get(actors,"tag");
            for(int t=0;t<tags.length;t++){
                if(tags[t]!=ref)continue;
                Image[] frames=((Image[][])get(actors,"frames"))[t];
                for(int frame=0;frame<frames.length;frame++){
                    require(image.invoke(actors,palette,ref,frame)!=null,"missing actor frame");
                    require((int)get(actors,"pixels")<=262144,"sprite memory bound");
                    frameCount++;
                }
                break;
            }
        }
        System.out.println("OK visible sprites="+seen.size()+" frames="+frameCount);
        Method near=method(f,"nearby",int.class,int.class,int.class,int.class,boolean.class);
        Method blocked=method(palette,"blocked",int.class,int.class);
        int stances=0;
        for(int x=1072;x<=1296;x+=16)for(int y=1560;y<=1672;y+=8){
            if((boolean)blocked.invoke(palette,x,y))continue;
            int d=Math.min(Math.abs(x-nx[110])+2*Math.abs(y-ny[110]),Math.abs(x-nx[111])+2*Math.abs(y-ny[111]));
            if(d>96)continue;
            for(int dir=0;dir<4;dir++){
                int pick=(int)near.invoke(f,4,x,y,dir,true);
                require(pick==110||pick==111,"no pickup at "+x+","+y);
                if(d<=64){
                    pick=(int)near.invoke(f,4,x,y,dir,false);
                    require(pick==110||pick==111,"space missed at "+x+","+y+" facing "+dir+" got "+pick);
                }
            }
            stances++;
        }
        require((int)near.invoke(f,4,1072,1032,2,true)==0,"cannot take remotely");
        require((int)near.invoke(f,4,1216,896,0,false)==95,"inn entrance from photo");
        System.out.println("OK fruit area tiles="+stances+" with four directions, inn threshold");
        // Reproduce the blocked cellar trigger, then use the alternative A shortcut.
        enter.invoke(p,1,720,680,1);
        paint.invoke(p,g,640,480);
        ((javax.microedition.lcdui.game.GameCanvas)bench).flushGraphics();
        snap("cellar");
        input.invoke(p,(int)'A',false);
        for(int j=0;j<15;j++)tick.invoke(p,sim+=200);
        check(1,656,616);
        input.invoke(p,(int)'A',false);
        require((int)get(prop("story"),"pc")!=0,"walk into hatch");
        int dark=0;
        for(int j=0;j<80 && (int)get(prop("story"),"pc")!=0;j++){
            tick.invoke(p,sim+=300);paint.invoke(p,g,640,480);
            if((boolean)get(prop("story"),"blackout"))dark++;
        }
        check(1,1344,288);
        require(dark==1 && (int)get(prop("story"),"part")==0,"hatch black frame and unchanged trial");
        System.out.println("OK cellar A shortcut, black transition and bedroom");
        for(int s=1;s<=scenes;s++){
            int start=(int)first.invoke(f,s),limit=(int)first.invoke(f,s+1);
            for(int i=start;i<limit;i++){
                if(!(boolean)visible.invoke(f,i))continue;
                enter.invoke(p,s,nx[i],ny[i],2);
                paint.invoke(p,g,640,480);
                painted++;events++;
                if(target[i]<0){
                    through.invoke(p,i);
                    for(int j=0;j<20;j++)tick.invoke(p,sim+=200);
                    require(val("climb")==0,"stair completion");
                }else if(target[i]>0){
                    through.invoke(p,i);
                    require(val("scene")==s && val("fade")==1,"door deferred");
                    for(int j=1;j<=16;j++){
                        tick.invoke(p,sim+=80);
                        require(val("fade")==j%16,"door fade phase "+j);
                        if(j==8)require(val("scene")==s,"wait until black");
                        if(j==9)check(target[i],xx[i],yy[i]);
                        if(doors==0){
                            paint.invoke(p,g,640,480);
                            if(j==4 || j==8 || j==12 || j==16){
                                ((javax.microedition.lcdui.game.GameCanvas)bench).flushGraphics();
                                snap("fade"+j);
                            }
                        }
                    }
                    check(target[i],xx[i],yy[i]);paint.invoke(p,g,640,480);painted++;doors++;
                }else if((int)obj.invoke(f,i,4)!=0){
                    act.invoke(p);
                    if((int)get(prop("story"),"pc")!=0){
                        input.invoke(p,(int)'X',false);tick.invoke(p,sim+=200);
                        if(s==6 && i>=151 && i<=166){
                            for(int n=0;n<15;n++)tick.invoke(p,sim+=60);
                            require((int)get(get(prop("story"),"ui"),"mode")==7,"manual encounter");
                            paint.invoke(p,g,640,480);
                            // X cancels a command. Finish the real battle before
                            // checking the next event, including its return fade.
                            input.invoke(p,(int)'R',false);
                            for(int t=0;t<3000;t++){
                                Object script=prop("story");
                                if((int)get(script,"pc")==0 && val("returnFade")==0 && !(boolean)prop("battlePresented"))break;
                                if(prop("talk")!=null)input.invoke(p,(int)' ',false);
                                tick.invoke(p,sim+=150);
                            }
                        }
                        if(i==198){
                            require((int)get(get(prop("story"),"ui"),"mode")==0x26,"merchant requires input after skip");
                            paint.invoke(p,g,640,480);
                            input.invoke(p,(int)'X',false);tick.invoke(p,sim+=200);
                        }
                        // The return to the field may outlast skip by several ticks.
                        for(int k=0;k<3000;k++){
                            Object script=prop("story");
                            if((int)get(script,"pc")==0 && val("returnFade")==0 && !(boolean)prop("battlePresented"))break;
                            int mode=(int)get(get(script,"ui"),"mode");
                            if(prop("talk")!=null)input.invoke(p,(int)' ',false);
                            else if(mode==7 && k%50==0)input.invoke(p,(int)'R',false);
                            else if(mode!=0 && mode!=7)input.invoke(p,(int)'X',false);
                            tick.invoke(p,sim+=150);
                        }
                        require((int)get(prop("story"),"pc")==0,"side event stuck scene="+s+" event="+i+" pc="+get(prop("story"),"pc")+" mode="+get(get(prop("story"),"ui"),"mode")+" fade="+val("fade"));
                    }
                    if(prop("talk")==null)continue;
                    int id=val("current");
                    if(loot[id]!=0)picks++;
                    int pages=0;
                    while(prop("talk")!=null){
                        paint.invoke(p,g,640,480);painted++;pages++;pg++;
                        require(pages<130,"unbounded dialog");
                        act.invoke(p);
                    }
                    count++;
                }
            }
        }
        System.out.println("Sweep: scenes="+scenes+" visible="+events+" portals="+doors+" dialogs="+count+" pages="+pg+" pickups="+picks);
        require(doors>=30 && pg>=20 && picks>=1,"coverage");
        input.invoke(p,(int)'F',false);
        int types=(int)get(prop("art"),"size");
        require(types>10,"inventory test data");
        for(int j=0;j<types;j++){
            require(val("pick")==j,"bag index");paint.invoke(p,g,640,480);
            input.invoke(p,(int)'D',false);
        }
        require(val("pick")==0,"bag wrap");
        System.out.println("OK bag item types="+types);
        input.invoke(p,(int)'X',false);
        Random r=new Random(Integer.getInteger("pb.seed",9900));
        int steps=Integer.getInteger("pb.steps",2500);
        int moved=0;
        for(int k=0;k<steps;k++){
            if(k%50==0)input.invoke(p,(int)'T',false);
            int old=val("x");
            input.invoke(p,(int)"WASD".charAt(r.nextInt(4)),false);
            if(val("x")!=old)moved++;
            for(int j=0;j<4;j++){
                if((boolean)tick.invoke(p,sim+=80)){paint.invoke(p,g,640,480);painted++;}
            }
            require(val("x")>=0 && val("x")<2048 && val("y")>=0 && val("y")<2048,"bounds");
        }
        require(moved>steps/3,"too few steps");
        MIDletBridge.getMIDletAccess().startApp();
        System.out.println("OK randomized walk: inputs="+steps+" moved="+moved+" drawn="+painted);
    }
}
