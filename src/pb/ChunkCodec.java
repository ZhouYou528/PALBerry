package pb;
import java.io.IOException;

/** MKF entry codec selected by the edition, independent of ZIP compression. */
interface ChunkCodec {
    byte[] decode(byte[] input)throws IOException;
}
