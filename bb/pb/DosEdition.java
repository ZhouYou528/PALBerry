package pb;
import java.io.IOException;

/** Supported DOS event layout. Translated text can use the same game rules.
 * Register new episode profiles explicitly before allowing a different script to execute. */
final class DosEdition extends Edition {
    static final String SAVES="PB.DOS1.";
    private DosEdition(){super(SAVES,Yj1Codec.INSTANCE,13,12,60);}
    static DosEdition match(byte[][] tables)throws IOException{
        if(Bundle.checksum(tables[0])!=0xa3f75a92 || Bundle.checksum(tables[1])!=0x765cd4f1 ||
           Bundle.checksum(tables[2])!=0x1633d89c || Bundle.checksum(tables[4])!=0x4d178ac4)
            throw new IOException("Unrecognized DOS script set");
        return new DosEdition();
    }
    void validate(byte[][][] banks)throws IOException{
        byte[][] data=banks[Banks.DATA],actors=banks[Banks.MGO];
        if(data==null || data.length<=9 || data[3]==null || data[3].length<900 || data[0]==null || data[1]==null || data[2]==null || data[4]==null ||
           data[9]==null || data[9].length<144 || actors.length<3 || actors[2]==null ||
           banks[Banks.WORDS][0].length<90)throw new IOException("Incomplete DOS resources");
    }
    Story story(Journey game){return new Story(game,new InnEpisode());}
}
