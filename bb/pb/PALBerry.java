package pb;
import javax.microedition.lcdui.Display;
import javax.microedition.midlet.MIDlet;

public final class PALBerry extends MIDlet {
    private Bench bench;
    public void startApp(){
        if(bench==null) bench=new Bench(this);
        Display display=Display.getDisplay(this);
        if(display.getCurrent()!=bench) display.setCurrent(bench);
        bench.activate(true);
    }
    public void pauseApp(){if(bench!=null)bench.activate(false);}
    public void destroyApp(boolean unconditional){if(bench!=null)bench.stopNow();}
    boolean foreground(){return bench!=null && bench.foreground();}
    void exit(){destroyApp(true);notifyDestroyed();}
}
