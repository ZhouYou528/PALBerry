import java.io.*;
import java.nio.file.*;
import java.util.Map;
import java.awt.image.BufferedImage;
import javax.imageio.ImageIO;
import org.microemu.*;
import org.microemu.device.*;
import org.microemu.device.j2se.*;
import org.microemu.app.Headless;
import org.microemu.cldc.file.FileSystem;

public class Emu {
    static DisplayAccess display;
    static Path base=Path.of(System.getProperty("user.home")).toAbsolutePath();
    static void snap(String filename) throws Exception {
        J2SEMutableImage img=(J2SEMutableImage)DeviceFactory.getDevice().getDeviceDisplay().getDisplayImage();
        // Capture the existing J2SE framebuffer, without an extra full-screen RGB buffer.
        BufferedImage shot=(BufferedImage)img.getImage();
        ImageIO.write(shot,"png",base.resolve(filename+".png").toFile());
        System.out.println("Frame: "+filename+" "+img.getWidth()+"x"+img.getHeight());
    }
    static void key(char c)throws Exception{
        display.keyPressed(c);display.keyReleased(c);
        Thread.sleep(300);
    }
    static void test()throws Exception {
        Path card=base.resolve("store/home/user/PALBerry");
        Files.createDirectories(card);
        Files.writeString(card.resolve("Report1.txt"),"synthetic older report");
        Files.createDirectories(card.resolve("Data1"));
        Files.writeString(card.resolve("Data1/READY.TXT"),"existing data");
        Headless.main(new String[]{"--resizableDevice","640","480","--rms","memory",Path.of(System.getProperty("pb.jad")).toUri().toString()});
        new FileSystem().registerImplementation(Map.of("fsRoot",base.toString()+"/"));
        Thread.sleep(1600);
        MIDletAccess m=MIDletBridge.getMIDletAccess();
        System.out.println("MIDlet: "+m.midlet);
        if(!m.midlet.getClass().getName().equals(System.getProperty("pb.entry")))
            throw new IOException("Unexpected MIDlet class");
        display=m.getDisplayAccess();
        snap("start");
        pb.PixelTest.run();
        key('h');snap("more");key('p');key('w');key('d');snap("sail");
        key('f');snap("fleet");key(' ');key('s');key('a');snap("local");
        m.pauseApp();Thread.sleep(230);m.startApp();Thread.sleep(350);
        snap("resumed");key('p');
        key('h');key('b'); Thread.sleep(1800);
        snap("cpu");
        key('s'); snap("internal");
        if(!Files.isRegularFile(card.resolve("Report2.txt")))throw new IOException("No first report");
        Files.copy(base.resolve("good.zip"),card.resolve("PAL_DOS.zip"));
        key('i');Thread.sleep(1000);snap("import");
        key('i');Thread.sleep(800);
        Files.copy(base.resolve("bad.zip"),card.resolve("PAL_DOS.zip"),StandardCopyOption.REPLACE_EXISTING);
        key('i');Thread.sleep(600);snap("error");
        key('h');snap("help");key('h');
        key('h');key('v');key(' '); key('f');Thread.sleep(1300);snap("one");
        m.pauseApp();Thread.sleep(250);m.startApp();Thread.sleep(1400);
        System.out.println("after pause: "+display.getCurrent()+" "+display.getCurrent().isShown());
        key('s');Thread.sleep(600);snap("after");
        key('a');Thread.sleep(600);m.pauseApp();Thread.sleep(450);m.startApp();Thread.sleep(400);
        if(Files.exists(card.resolve("Report4.txt")))throw new IOException("Partial report saved");
        key('a');
        for(int i=0; i<120 && !Files.exists(card.resolve("Report4.txt")); i++)Thread.sleep(300);
        Thread.sleep(600);snap("auto");
        key('r');snap("back");
        key('r');snap("reopened");
        if(Files.mismatch(base.resolve("auto.png"),base.resolve("reopened.png"))>=0)
            throw new IOException("Result view changed");
        // Make the target a regular file in our temporary emulator home.
        // Confirm a failed save leaves the completed benchmark available.
        Path old=base.resolve("previous");
        Files.move(card,old);
        Files.writeString(card,"preserve me");
        key('a');Thread.sleep(22400);snap("blocked");
        if(!Files.readString(card).equals("preserve me"))throw new IOException("Storage conflict");
        Files.move(card,base.resolve("untouched"));
        Files.move(old,card);
        key('s');Thread.sleep(500);snap("retried");key('q');
        System.out.println(Files.readString(card.resolve("Report2.txt")));
        System.out.println(Files.readString(card.resolve("Report3.txt")));
    }
    public static void main(String[] args){
        try{test();System.exit(0);}catch(Throwable e){e.printStackTrace();System.exit(1);}
    }
}
