package fixture.security;

import com.nimbusds.jose.JOSEException;
import com.nimbusds.jose.JOSEObjectType;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.factories.DefaultJWSSignerFactory;
import com.nimbusds.jose.jwk.Curve;
import com.nimbusds.jose.jwk.ECKey;
import com.nimbusds.jose.jwk.JWK;
import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.RSAKey;
import com.nimbusds.jose.jwk.gen.ECKeyGenerator;
import com.nimbusds.jose.jwk.gen.OctetSequenceKeyGenerator;
import com.nimbusds.jose.jwk.gen.RSAKeyGenerator;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.PlainJWT;
import com.nimbusds.jwt.SignedJWT;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Date;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;

public final class TestIssuer implements AutoCloseable {
    public static final String ISSUER = "https://keycloak.test/realms/comms";
    private final HttpServer jwks;
    private final AtomicInteger requests = new AtomicInteger();
    private final RSAKey current;
    private final RSAKey next;
    private final ECKey ec;
    private volatile boolean rotated;

    public TestIssuer() throws IOException, JOSEException {
        current = new RSAKeyGenerator(2048).keyID("rsa-1").generate();
        next = new RSAKeyGenerator(2048).keyID("rsa-2").generate();
        ec = new ECKeyGenerator(Curve.P_256).keyID("ec-1").generate();
        jwks = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        jwks.createContext("/certs", exchange -> {
            try (exchange) {
                requests.incrementAndGet();
                var keys = new JWKSet(rotated ? List.of(current, next, ec) : List.of(current, ec));
                byte[] json = keys.toPublicJWKSet().toString().getBytes(StandardCharsets.UTF_8);
                exchange.getResponseHeaders().set("Content-Type", "application/json");
                exchange.sendResponseHeaders(200, json.length);
                exchange.getResponseBody().write(json);
            }
        });
        jwks.start();
    }

    public String jwkSetUri() {
        return "http://127.0.0.1:" + jwks.getAddress().getPort() + "/certs";
    }

    public int jwksRequests() {
        return requests.get();
    }

    public void rotate() {
        rotated = true;
    }

    public String token(Consumer<JWTClaimsSet.Builder> change) {
        return token(JWSAlgorithm.RS256, rotated ? next : current, change);
    }

    public String token(JWSAlgorithm algorithm, JWK key, Consumer<JWTClaimsSet.Builder> change) {
        return sign(algorithm, key, JOSEObjectType.JWT, claims(change));
    }

    public String withHeaderType(String type) {
        return sign(JWSAlgorithm.RS256, current, new JOSEObjectType(type), claims(c -> {}));
    }

    public String wrongAlgorithm(JWSAlgorithm algorithm) throws JOSEException {
        JWK key =
                switch (algorithm.getName()) {
                    case "ES256" -> ec;
                    case "HS256" ->
                        new OctetSequenceKeyGenerator(256)
                                .keyID(current.getKeyID())
                                .generate();
                    default -> current;
                };
        return token(algorithm, key, c -> {});
    }

    public String unsigned(Consumer<JWTClaimsSet.Builder> change) {
        return new PlainJWT(claims(change)).serialize();
    }

    private static String sign(JWSAlgorithm algorithm, JWK key, JOSEObjectType type, JWTClaimsSet claims) {
        var header = new JWSHeader.Builder(algorithm)
                .keyID(key.getKeyID())
                .type(type)
                .build();
        var jwt = new SignedJWT(header, claims);
        try {
            jwt.sign(new DefaultJWSSignerFactory().createJWSSigner(key, algorithm));
            return jwt.serialize();
        } catch (JOSEException e) {
            throw new IllegalStateException(e);
        }
    }

    private static JWTClaimsSet claims(Consumer<JWTClaimsSet.Builder> change) {
        var now = Instant.now();
        var claims = new JWTClaimsSet.Builder()
                .issuer(ISSUER)
                .audience("comms-api")
                .subject("user-1")
                .issueTime(Date.from(now))
                .expirationTime(Date.from(now.plusSeconds(300)))
                .claim("typ", "Bearer")
                .claim("email", "user@example.test")
                .claim("email_verified", true)
                .claim("name", "Test User");
        change.accept(claims);
        return claims.build();
    }

    @Override
    public void close() {
        jwks.stop(0);
    }
}
