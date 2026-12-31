package pb;

/** OS 7 also accepts byte positioning through its native Seekable interface. */
final class NativeClip extends ScoreClip implements net.rim.device.api.io.Seekable {
    // Keep the platform type out of the portable worker's verifier.
    static ScoreClip create(ScoreBank bank,int track,boolean title,AudioLog log)throws java.io.IOException{
        return new NativeClip(bank,track,title,log);
    }
    NativeClip(ScoreBank bank,int track,boolean title,AudioLog log)throws java.io.IOException{
        super(bank,track,title,log);
    }
}
