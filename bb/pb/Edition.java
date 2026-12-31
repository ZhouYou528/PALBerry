package pb;
import java.io.IOException;

/** Match the data, not the name of a ZIP. Keep save identities independent of build versions. */
abstract class Edition {
    final ChunkCodec codec;
    final String savePrefix;
    final int sceneLimit,objectSize,menuPage;
    Edition(String saves,ChunkCodec format,int scenes,int bytes,int page){
        savePrefix=saves;codec=format;sceneLimit=scenes;objectSize=bytes;menuPage=page;
    }
    abstract void validate(byte[][][] banks)throws IOException;
    abstract Story story(Journey game);
    FieldData field(byte[][] tables,byte[] text)throws IOException{
        return new FieldData(tables,text,sceneLimit,savePrefix);
    }
    private static int signature(byte[][] chunks)throws IOException{
        if(chunks!=null)for(int i=0;i<chunks.length;i++)
            if(chunks[i]!=null && chunks[i].length>=4)return MapData.integer(chunks[i],0);
        throw new IOException("Empty graphics bank");
    }
    static Edition detect(byte[][] maps,byte[][] actors,byte[][] tables)throws IOException{
        if(tables==null || tables.length<5)throw new IOException("Missing SSS tables");
        for(int i=0;i<5;i++)if(tables[i]==null)throw new IOException("Empty SSS table");
        boolean mapDos=signature(maps)==0x315f4a59,actorDos=signature(actors)==0x315f4a59;
        if(mapDos!=actorDos)throw new IOException("Mixed graphics formats");
        int size=tables[2].length;
        if(!mapDos){
            if(size%14==0)throw new IOException("Win95-like data unsupported");
            throw new IOException("Unknown graphics format");
        }
        if(size%12!=0)throw new IOException("Unknown DOS object size");
        return DosEdition.match(tables);
    }
}
