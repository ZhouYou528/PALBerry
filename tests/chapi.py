"""Desktop-only JSR 211 recorder. No real content handler or installer is launched."""
import subprocess

def compile_chapi(work,bins):
    classes={
      "ContentHandler":"""public interface ContentHandler {
          boolean hasType(String type);boolean hasSuffix(String suffix);
          boolean hasAction(String action);int getActionCount();String getID();
      }""",
      "ContentHandlerException":"""public class ContentHandlerException extends java.io.IOException {
          private final int reason;
          public ContentHandlerException(String text,int code){super(text);reason=code;}
          public int getErrorCode(){return reason;}
      }""",
      "Invocation":"""public class Invocation {
          final String url,type;
          String action,id; boolean response=true;
          public Invocation(String url,String type){this.url=url;this.type=type;}
          public void setAction(String action){this.action=action;}
          public void setID(String id){this.id=id;}
          public void setResponseRequired(boolean value){response=value;}
      }""",
      "Registry":"""public class Registry implements ContentHandler {
          static final String TYPE="text/vnd.sun.j2me.app-descriptor";
          static String mode(){return System.getProperty("test.handler","install");}
          static boolean mode(String test){return test.equals(mode());}
          public static Registry getRegistry(String name){
              if(!"palberrygame.PALBerry".equals(name))throw new AssertionError("wrong calling MIDlet");
              return new Registry();
          }
          public ContentHandler[] forType(String t){
              if(!TYPE.equals(t))throw new AssertionError("bad type");
              return hasType(t)?new ContentHandler[]{this}:new ContentHandler[0];
          }
          public ContentHandler[] forSuffix(String s){
              if(!".jad".equals(s))throw new AssertionError("bad suffix");
              if(mode("noSuffix"))throw new IllegalArgumentException();
              return hasSuffix(s)?new ContentHandler[]{this}:new ContentHandler[0];
          }
          public boolean hasType(String type){return !mode("none") && !mode("suffix") && TYPE.equals(type);}
          public boolean hasSuffix(String suffix){return mode("suffix") && ".jad".equals(suffix);}
          public boolean hasAction(String action){return !mode("default") && (mode("open")?"open":"install").equals(action);}
          public int getActionCount(){return mode("default")?0:1;}
          public String getID(){return "test.native.jad";}
          public boolean invoke(Invocation i)throws java.io.IOException{
              int calls=Integer.getInteger("test.invokes",0);
              System.setProperty("test.invokes",String.valueOf(calls+1));
              java.net.URI u=java.net.URI.create(i.url);
              if(!"http".equals(u.getScheme()) || !"127.0.0.1".equals(u.getHost()) ||
                 u.getPort()<20000 || u.getPort()>=32000 || !u.getPath().matches("/[a-f0-9]{32}/PALBerry[.]jad") ||
                 u.getRawQuery()!=null || u.getRawFragment()!=null || u.getRawUserInfo()!=null ||
                 i.response || !getID().equals(i.id) || (mode("suffix")?i.type!=null:!TYPE.equals(i.type)))
                  throw new AssertionError("bad invocation");
              if(mode("denied"))throw new SecurityException();
              if(mode("busy"))throw new ContentHandlerException("busy",4);
              if(mode("ambiguous"))throw new ContentHandlerException("multiple",3);
              if(mode("io"))throw new java.io.IOException("I/O");
              if(i.action==null?getActionCount()!=0 || i.id==null:!hasAction(i.action))
                  throw new ContentHandlerException("action",1);
              System.setProperty("test.request",i.url);
              System.setProperty("test.action",i.action==null?"default":i.action);
              return Boolean.getBoolean("test.requiresExit");
          }
      }"""
    }
    files=[]
    for name,source in classes.items():
        f=work/(name+'.java')
        f.write_text('package javax.microedition.content;'+source)
        files.append(str(f))
    subprocess.run(['java','-m','jdk.compiler/com.sun.tools.javac.Main','-d',bins,*files],check=True)
