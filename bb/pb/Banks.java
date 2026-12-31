package pb;

/** Stable logical bank IDs. Both ZIP and extracted directories use this catalog.
 * Intro and audio banks are optional. MKF offsets remain original logical IDs. */
final class Banks {
    static final int MAP=0,GOP=1,PAT=2,MGO=3,SSS=4,RGM=5,MESSAGE=6,
        FONT_NAMES=7,FONT_BITS=8,WORDS=9,DATA=10,BALL=11;
    static final String[] NAMES={"MAP.MKF","GOP.MKF","PAT.MKF","MGO.MKF","SSS.MKF",
            "RGM.MKF","M.MSG","WOR16.ASC","WOR16.FON","WORD.DAT","DATA.MKF","BALL.MKF","FBP.MKF","RNG.MKF","PBHQ.DAT","VOC.MKF","F.MKF","ABC.MKF","FIRE.MKF"};
    static final int[] LIMIT={4096,16384,64,4096,2048,2048,1024,32,256,128,256,512,2048,8192,0,3072,1024,4096,4096};
    static final int FBP=12,RNG=13,SCORE=14,VOC=15,FIGHTERS=16,ENEMIES=17,SPELLS=18;
    static boolean grouped(int id){return id<=RGM || id>=DATA;}
    static boolean keep(int id,int entry){
        // Pages 0..37 include the original combat backdrops.
        return true;
    }
}
