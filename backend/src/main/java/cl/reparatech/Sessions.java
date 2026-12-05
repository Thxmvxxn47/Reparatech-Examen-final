package cl.reparatech;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.http.ResponseCookie;
import org.springframework.stereotype.Component;

@Component
public class Sessions {
    private static final String COOKIE = "rt_sesion";
    private static final Duration LIFETIME = Duration.ofHours(8);
    private static final String HEADER = encode("{\"alg\":\"HS256\",\"typ\":\"JWT\"}".getBytes(StandardCharsets.UTF_8));
    private final Map<String, Long> active = new ConcurrentHashMap<>();
    private final ObjectMapper json;
    private final byte[] secret = new byte[32];

    Sessions(ObjectMapper json) {
        this.json = json;
        new SecureRandom().nextBytes(secret);
    }

    void issue(HttpServletResponse response, Object userId) {
        try {
            long now = Instant.now().getEpochSecond();
            active.values().removeIf(exp -> exp <= now);
            long exp = now + LIFETIME.toSeconds();
            String jti = UUID.randomUUID().toString();
            String payload = encode(json.writeValueAsBytes(Map.of("sub", userId.toString(), "exp", exp, "jti", jti, "iat", now)));
            String unsigned = HEADER + "." + payload;
            active.put(jti, exp);
            setCookie(response, unsigned + "." + encode(sign(unsigned)), LIFETIME);
        } catch (IOException error) {
            throw new IllegalStateException("Error al iniciar sesión", error);
        }
    }

    String user(HttpServletRequest request) {
        return (String) claims(request).get("sub");
    }

    void remove(HttpServletRequest request, HttpServletResponse response) {
        if (claims(request).get("jti") instanceof String jti) active.remove(jti);
        setCookie(response, "", Duration.ZERO);
    }

    private Map<String, Object> claims(HttpServletRequest request) {
        if (request.getCookies() == null) return Map.of();
        for (var cookie : request.getCookies()) {
            if (!COOKIE.equals(cookie.getName())) continue;
            try {
                String[] parts = cookie.getValue().split("\\.");
                if (parts.length != 3 || !HEADER.equals(parts[0])) return Map.of();
                byte[] signature = Base64.getUrlDecoder().decode(parts[2]);
                if (!MessageDigest.isEqual(sign(parts[0] + "." + parts[1]), signature)) return Map.of();
                Map<String, Object> claims = json.readValue(Base64.getUrlDecoder().decode(parts[1]), new TypeReference<>() {});
                if (claims.get("jti") instanceof String id && active.getOrDefault(id, 0L) > Instant.now().getEpochSecond()) return claims;
            } catch (IOException | IllegalArgumentException error) {
                return Map.of();
            }
        }
        return Map.of();
    }

    private byte[] sign(String value) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(secret, "HmacSHA256"));
            return mac.doFinal(value.getBytes(StandardCharsets.UTF_8));
        } catch (GeneralSecurityException error) {
            throw new IllegalStateException("Error al firmar la sesión", error);
        }
    }

    private static String encode(byte[] bytes) {
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    private static void setCookie(HttpServletResponse response, String token, Duration age) {
        response.addHeader("Set-Cookie", ResponseCookie.from(COOKIE, token)
            .httpOnly(true).sameSite("Strict").path("/").maxAge(age).build().toString());
    }
}
