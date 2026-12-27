import java.util.*;
import java.nio.file.*;
import java.util.jar.*;
import java.util.stream.*;
/** Check for duplicate app identities, runtime linkage and resource collisions. */
public final class Peers {
    public static void main(String[] args) throws Exception {
        if(args.length<2)throw new IllegalArgumentException("Pass two or more JAD paths");
        HashSet<String> names=new HashSet<>(),modules=new HashSet<>(),resources=new HashSet<>();
        for(String arg:args){
            Path file=Path.of(arg);
            Properties jad=new Properties();
            try(var s=Files.newInputStream(file)){jad.load(s);}
            String id=jad.getProperty("MIDlet-Name");
            String mod=jad.getProperty("RIM-COD-Module-Name");
            if(!names.add(id)||!modules.add(mod))throw new AssertionError("Duplicate application or module name");
            Path jar=file.resolveSibling(jad.getProperty("MIDlet-Jar-URL"));
            Path cod=file.resolveSibling(jad.getProperty("RIM-COD-URL"));
            if(!cod.getFileName().toString().equals(mod+".cod")||
                Files.size(cod)!=Integer.parseInt(jad.getProperty("RIM-COD-Size")))throw new AssertionError("COD identity");
            String entry=jad.getProperty("MIDlet-1").split(",")[2];
            String prefix=entry.substring(0,entry.lastIndexOf('.')+1);
            try(JarFile j=new JarFile(jar.toFile())){
                if(!id.equals(j.getManifest().getMainAttributes().getValue("MIDlet-Name")))throw new AssertionError("Manifest mismatch");
                for(JarEntry f:Collections.list(j.entries())){
                    if(!f.isDirectory()&&!f.getName().startsWith("META-INF/")&&!resources.add(f.getName()))
                        throw new AssertionError("Shared class or resource: "+f.getName());
                }
            }
            Class<?> c=Class.forName(entry,false,Peers.class.getClassLoader());
            if(!Files.isSameFile(Path.of(c.getProtectionDomain().getCodeSource().getLocation().toURI()),jar))
                throw new AssertionError("Incorrect entry loaded");
            Class<?> sample=Class.forName(prefix+"Sample");
            sample.getMethod("check").invoke(sample.getConstructor().newInstance());
            Class<?> k=Class.forName(prefix+"Kernel");
            Object x=k.getMethod("javaRun",int.class,int.class).invoke(null,5730,700);
            Object y=k.getMethod("translatedRun",int.class,int.class).invoke(null,5730,700);
            if(!x.equals(y))throw new AssertionError("probe mismatch");
            System.out.println("OK  "+mod+"  "+entry+"  class origin, ZIP self-test and CPU probe");
        }
        System.out.println("OK  "+modules.size()+" JARs on one JVM. Distinct suite names, module names, classes and resources.");
        System.out.println("Desktop check only. It does not test the phone installer or reboot behavior.");
    }
}
