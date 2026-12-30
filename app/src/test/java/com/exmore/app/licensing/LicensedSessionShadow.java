package com.exmore.app.licensing;

import android.content.Context;
import com.exmore.app.BuildConfig;
import java.nio.charset.StandardCharsets;
import java.security.KeyPairGenerator;
import java.security.Signature;
import java.security.spec.ECGenParameterSpec;
import java.util.Map;
import org.json.JSONObject;
import org.robolectric.annotation.Implementation;
import org.robolectric.annotation.Implements;

/**
 * Opt-in JVM fixture for feature tests acting as an already licensed user.
 * No change to application code, trust keys, Android storage, Firebase or device attestation.
 * The test-only identity and freshly signed lease pass the real parser and verification
 * policy; the unshadowed production boundary is covered separately.
 */
@Implements(className = "com.exmore.app.ExMoreLicenseRuntime", isInAndroidSdk = false)
public class LicensedSessionShadow {
    private LeaseGate gate;
    private LeaseGate.Anchor anchor;
    private LeaseGate.Binding binding;

    private synchronized void initialize(Context c) throws Exception {
        if (gate != null) return;
        var gen = KeyPairGenerator.getInstance("EC");
        gen.initialize(new ECGenParameterSpec("secp256r1"));
        var keys = gen.generateKeyPair();
        String uid = "synthetic-ui-fixture", device = "a".repeat(64), challenge = "C".repeat(32);
        long issued = 1800000000000L;
        String header = new JSONObject().put("alg","ES256").put("typ","APPCORE-LEASE").put("kid","fixture").toString();
        String claims = new JSONObject().put("schema",1).put("app","exmore").put("uid",uid)
                .put("deviceId",device).put("licenseId","L".repeat(32)).put("challengeId",challenge)
                .put("tier","full").put("version",BuildConfig.VERSION_CODE).put("issuedAt",issued)
                .put("expiresAt",issued+86400000L).put("licenseExpiresAt",issued+86400000L)
                .put("revision",1).toString();
        String input = LicenseDisplayInfoTest.b64(header.getBytes(StandardCharsets.UTF_8)) + "." +
                LicenseDisplayInfoTest.b64(claims.getBytes(StandardCharsets.UTF_8));
        Signature signature = Signature.getInstance("SHA256withECDSA");
        signature.initSign(keys.getPrivate());
        signature.update(input.getBytes(StandardCharsets.US_ASCII));
        String token = input+"."+LicenseDisplayInfoTest.b64(LicenseDisplayInfoTest.derToRaw(signature.sign()));
        var newGate = new LeaseGate(Map.of("fixture",keys.getPublic()),new AndroidLeaseSupport(c));
        var newBinding = new LeaseGate.Binding("exmore",uid,device,BuildConfig.VERSION_CODE);
        anchor = newGate.acceptFresh(token,challenge,newBinding,new LeaseGate.Clock(1,100),new LeaseGate.Clock(1,200));
        binding = newBinding;
        gate = newGate;
    }

    @Implementation
    public synchronized boolean active(Context context) {
        try {
            initialize(context);
            return LicenseAccessPolicy.decide(true,gate.check(anchor,binding,new LeaseGate.Clock(1,200)),
                    LicenseAccessPolicy.Remote.UNAVAILABLE) == LicenseAccessPolicy.Decision.ALLOW;
        } catch (Exception failure) {
            throw new AssertionError("Synthetic licensed-session fixture must verify",failure);
        }
    }
}
