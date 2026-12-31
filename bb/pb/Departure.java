package pb;

/**
 * One bounded, cosmetic walk after a conversation. The VM completes the real
 * script (including state changes) before saving. No live cursor, file access
 * or extra copy of the world is needed while the player is walking.
 */
final class Departure {
    static final int STEP_MS=42;
    // DOS field coordinates are 11 bits each. Only three-stride walkers use this.
    private final int[] poses=new int[512];
    private int count,index;
    private long due;
    int actor;

    void clear(){actor=count=index=0;due=0;}
    void begin(Journey game,int id){
        clear();actor=id;sample(game);
    }
    void sample(Journey game){
        if(actor==0)return;
        // On an unexpectedly long route keep the committed final pose.
        if(count==poses.length){clear();return;}
        poses[count++]=game.f.nx[actor] | game.f.ny[actor]<<11 |
                (game.face[actor]&3)<<22 | (game.autoStep[actor]&3)<<24;
    }
    int x(){return poses[index]&2047;}
    int y(){return (poses[index]>>11)&2047;}
    int face(){return (poses[index]>>22)&3;}
    int step(){return poses[index]>>24;}
    long next(long now){return due==0?now:due;}
    boolean update(long now,int px,int py){
        if(actor==0 || now<due)return false;
        if(due==0){due=now+STEP_MS;return true;}
        // Advance using elapsed time, with no catch-up loop after a pause.
        long steps=1+(now-due)/STEP_MS;
        if(steps>=count-index){clear();return true;}
        index+=(int)steps;due+=steps*STEP_MS;
        if(Math.abs(px-x())>208 || y()<py-160 || y()>py+160)clear();
        return true;
    }
}
