package pb;

/** Histogram includes all timed frames in both passes, including scheduling. */
public final class FrameStats {
    private final int[] bins=new int[1002];
    private int frames,slow,max;
    private long prep,paint,flush,span,area,draws;
    private int columns,edgeCount,edgeMax,edgeMiss,over33;
    private long edgeMs;
    public void refill(int n,int ms){
        if(n<=0)return;
        columns+=n; edgeCount++; edgeMs+=ms;
        if(ms>50)edgeMiss++;
        edgeMax=Math.max(edgeMax,ms);
    }
    public void record(int a,int b,int c,int total,int pixels,int calls){
        if(a<0||b<0||c<0||a+b+c>total||total<0)throw new IllegalArgumentException("Invalid clock");
        frames++;prep+=a;paint+=b;flush+=c;span+=total;area+=pixels;draws+=calls;
        if(total>50)slow++;
        if(total>33)over33++;
        max=Math.max(max,total);
        bins[Math.min(1001,total)]++;
    }
    public int p95(){
        int n=0;
        for(int i=0;i<bins.length;i++){
            n+=bins[i];
            if(n*100L>=frames*95L)return i;
        }
        return 1001;
    }
    public int count(){return frames;}
    static String decimal(long n,long d){
        if(d==0)return "--";
        long v=(n*10+d/2)/d;
        return (v/10)+"."+(v%10);
    }
    public String fps(){return decimal(1000L*frames,span);}
    public String tail(){return p95()==1001?">1000":""+p95();}
    public String report(String label){
        if(frames==0)return label+" skipped\r\n";
        return label+" frames="+frames+" elapsed_ms="+span+" mean_fps="+fps()
            +" p95_ms="+tail()+" max_ms="+max+" over50="+slow+" over33="+over33+"\r\n"
            +"  avg_ms prep="+decimal(prep,frames)+" paint="+decimal(paint,frames)
            +" flush="+decimal(flush,frames)+" other="+decimal(span-prep-paint-flush,frames)
            +" pixels_flushed="+decimal(area,frames)+" background_calls="+decimal(draws,frames)+"\r\n"
            +"  columns="+columns+" refill_frames="+edgeCount+" refill_avg_ms="+decimal(edgeMs,edgeCount)
            +" refill_max_ms="+edgeMax+" refill_over50="+edgeMiss+"\r\n";
    }
}
