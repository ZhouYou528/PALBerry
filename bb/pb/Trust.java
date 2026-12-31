package pb;
import java.io.*;
import bbl21.bc.asn1.*;
import bbl21.bc.asn1.x509.*;
import bbl21.bc.crypto.*;
import bbl21.bc.crypto.digests.*;
import bbl21.bc.crypto.signers.*;
import bbl21.bc.crypto.util.PublicKeyFactory;
import bbl21.bc.util.Arrays;

/** Strict, narrow TLS server profile. No trust on first use and no certificate prompts.
 * Accept a leaf directly signed by a shipped authority or by one issuing CA below it.
 * More complex paths, unfamiliar critical extensions and name constraints fail closed.
 */
final class Trust {
    private static void require(boolean ok,String what)throws IOException{
        if(!ok)throw new IOException(what);
    }
    private static void dates(Certificate c)throws IOException{
        long now=System.currentTimeMillis();
        require(now>=c.getStartDate().getDate().getTime() && now<=c.getEndDate().getDate().getTime(),"Check date");
    }
    private static void usage(Certificate c,boolean ca)throws IOException{
        dates(c);
        Extensions ext=c.getTBSCertificate().getExtensions();
        require(ext!=null && ext.getExtension(Extension.nameConstraints)==null,"Certificate constraints");
        ASN1ObjectIdentifier[] ids=ext.getCriticalExtensionOIDs();
        for(int i=0;i<ids.length;i++){
            ASN1ObjectIdentifier a=ids[i];
            require(a.equals(Extension.basicConstraints)||a.equals(Extension.keyUsage)||
                a.equals(Extension.extendedKeyUsage)||a.equals(Extension.subjectAlternativeName),"Certificate extension");
        }
        BasicConstraints limits=BasicConstraints.fromExtensions(ext);
        require((limits!=null && limits.isCA())==ca,"Certificate role");
        KeyUsage k=KeyUsage.fromExtensions(ext);
        require(k!=null && k.hasUsages(ca?KeyUsage.keyCertSign:KeyUsage.digitalSignature),"Key usage");
        ExtendedKeyUsage e=ExtendedKeyUsage.fromExtensions(ext);
        require(e==null?ca:e.hasKeyPurposeId(KeyPurposeId.id_kp_serverAuth),"Server usage");
    }
    private static boolean matches(Certificate c,String host){
        Extensions ext=c.getTBSCertificate().getExtensions();
        GeneralNames names=GeneralNames.fromExtensions(ext,Extension.subjectAlternativeName);
        if(names==null)return false;
        GeneralName[] list=names.getNames();
        for(int i=0;i<list.length;i++)if(list[i].getTagNo()==GeneralName.dNSName){
            String n=DERIA5String.getInstance(list[i].getName()).getString().toLowerCase();
            if(n.equals(host)||n.equals("*"+host.substring(host.indexOf('.'))))return true;
        }
        return false;
    }
    private static boolean same(byte[] a,byte[] b){return Arrays.areEqual(a,b);}
    private static boolean signed(Certificate c,Certificate parent)throws IOException{
        if(!same(c.getIssuer().getEncoded("DER"),parent.getSubject().getEncoded("DER")))return false;
        require(c.getSignatureAlgorithm().equals(c.getTBSCertificate().getSignature()),"Signature ID");
        String oid=c.getSignatureAlgorithm().getAlgorithm().getId();
        Signer verifier;
        if("1.2.840.113549.1.1.11".equals(oid))verifier=new RSADigestSigner(new SHA256Digest());
        else if("1.2.840.113549.1.1.12".equals(oid))verifier=new RSADigestSigner(new SHA384Digest());
        else if("1.2.840.10045.4.3.2".equals(oid))verifier=new DSADigestSigner(new ECDSASigner(),new SHA256Digest());
        else if("1.2.840.10045.4.3.3".equals(oid))verifier=new DSADigestSigner(new ECDSASigner(),new SHA384Digest());
        else throw new IOException("Certificate algorithm");
        verifier.init(false,PublicKeyFactory.createKey(parent.getSubjectPublicKeyInfo()));
        byte[] tbs=c.getTBSCertificate().getEncoded("DER");
        verifier.update(tbs,0,tbs.length);
        return verifier.verifySignature(c.getSignature().getBytes());
    }
    static void check(bbl21.bc.crypto.tls.Certificate chain,String host)throws IOException{
        require(chain!=null && !chain.isEmpty() && chain.getLength()<=5,"Certificate chain");
        Certificate leaf=chain.getCertificateAt(0);usage(leaf,false);
        require(matches(leaf,host),"Certificate host");
        Certificate issuer=chain.getLength()>1?chain.getCertificateAt(1):null;
        InputStream input=Trust.class.getResourceAsStream(BuildInfo.ROOTS);
        require(input!=null,"Missing roots");
        DataInputStream in=new DataInputStream(input);
        try{
            int hi;
            while((hi=in.read())!=-1){
                byte[] raw=new byte[hi*256+in.readUnsignedByte()];
                in.readFully(raw);
                Certificate anchor=Certificate.getInstance(raw);
                if(signed(leaf,anchor)){dates(anchor);return;}
                if(issuer!=null && signed(issuer,anchor)){
                    dates(anchor);usage(issuer,true);
                    require(signed(leaf,issuer),"Certificate signature");
                    return;
                }
            }
        }finally{in.close();}
        throw new IOException("Unknown issuer");
    }
}
