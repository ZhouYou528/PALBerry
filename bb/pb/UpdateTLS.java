package pb;

import java.io.*;
import java.util.Hashtable;
import java.util.Vector;
import bbl21.bc.crypto.tls.*;
import bbl21.bc.asn1.sec.BiliTlsCurves;
import bbl21.bc.crypto.prng.ThreadedSeedGenerator;
import bbl21.me.security.SecureRandom;

/** TLS 1.2 to the release origin only. No redirects or browser security changes. */
final class UpdateTLS extends DefaultTlsClient implements TlsAuthentication, BiliTlsCurves.Progress {
    static final String HOST="palberry.berry-slug-3696.chatgpt.site";
    String issue;
    public void mark(String name){}
    public ProtocolVersion getMinimumVersion(){return ProtocolVersion.TLSv12;}
    public int[] getCipherSuites(){
        return new int[] {CipherSuite.TLS_ECDHE_ECDSA_WITH_AES_128_GCM_SHA256,
                          CipherSuite.TLS_ECDHE_ECDSA_WITH_AES_256_GCM_SHA384,
                          CipherSuite.TLS_ECDHE_RSA_WITH_AES_128_GCM_SHA256,
                          CipherSuite.TLS_ECDHE_RSA_WITH_AES_256_GCM_SHA384};
    }
    public Hashtable getClientExtensions() throws IOException {
        mark("T11 extensions");
        Hashtable extensions=TlsExtensionsUtils.ensureExtensionsInitialised(super.getClientExtensions());
        mark("T12 SNI");
        Vector names=new Vector();
        names.addElement(new ServerName(NameType.host_name, HOST));
        TlsExtensionsUtils.addServerNameExtension(extensions,new ServerNameList(names));
        return extensions;
    }
    public TlsAuthentication getAuthentication(){return this;}
    public TlsCredentials getClientCredentials(CertificateRequest request){return null;}
    public void notifyServerCertificate(Certificate chain) throws IOException {
        issue="Certificate";
        try{Trust.check(chain,HOST);}
        catch(IOException e){issue=e.getMessage();throw e;}
        issue=null;
    }
    static SecureRandom entropy() {
        SecureRandom random=SecureRandom.getInstance("SHA256PRNG");
        random.setSeed(new ThreadedSeedGenerator().generateSeed(32,false));
        return random;
    }
    BBClient openProtocol(InputStream in,OutputStream out,SecureRandom random){
        mark("T08.0 base");
        BBBase.bbLoadBase(this);
        BBClient.bbLoadClient(this);
        return new BBClient(in,out,random,this);
    }
    BBClient connect(InputStream in, OutputStream out,SecureRandom random) throws IOException {
        BBTlsUtils.getDefaultSupportedSignatureAlgorithms();
        TlsECCUtils.getParametersForNamedCurve(NamedCurve.secp256r1);
        BBClient session=openProtocol(in,out,random);
        session.connect(this);
        return session;
    }
}
