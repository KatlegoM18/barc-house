package barchouse_backend.service;

import jakarta.annotation.PostConstruct;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Service;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.client.RestClient;

import java.util.Map;

/**
 * Checks Cloudflare Turnstile tokens ("I'm human" checks) with Cloudflare.
 *
 * The secret key comes from the TURNSTILE_SECRET_KEY environment variable.
 * Until it's set, Cloudflare's published TEST secret is used, which accepts
 * every token, so the forms work while testing. A warning is logged at
 * start-up as a reminder.
 */
@Service
public class CaptchaService {

    private static final Logger log = LoggerFactory.getLogger(CaptchaService.class);

    private static final String VERIFY_URL =
            "https://challenges.cloudflare.com/turnstile/v0/siteverify";

    // Cloudflare's documented test secret: every token passes
    public static final String TEST_SECRET = "1x0000000000000000000000000000000AA";

    private final String secretKey;

    private final RestClient restClient = RestClient.create();


    public CaptchaService(@Value("${barchouse.captcha.secret-key}") String secretKey) {
        this.secretKey = secretKey;
    }


    @PostConstruct
    void warnIfTestKey() {
        if (TEST_SECRET.equals(secretKey)) {
            log.warn("Spam protection is using Cloudflare's TEST key, which lets every "
                    + "check pass. Set TURNSTILE_SECRET_KEY (and the site key) before going live.");
        }
    }


    // ==========================================
    // CHECK A TOKEN
    // ==========================================

    // True only if Cloudflare confirms the token. Missing tokens, rejected
    // tokens and network problems all count as "not verified".
    public boolean verify(String token, String visitorIp) {

        if (token == null || token.isBlank() || token.length() > 2048) {
            return false;
        }

        try {

            MultiValueMap<String, String> form = new LinkedMultiValueMap<>();
            form.add("secret", secretKey);
            form.add("response", token);
            if (visitorIp != null) {
                form.add("remoteip", visitorIp);
            }

            Map<?, ?> result = restClient.post()
                    .uri(VERIFY_URL)
                    .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                    .body(form)
                    .retrieve()
                    .body(Map.class);

            boolean success = result != null && Boolean.TRUE.equals(result.get("success"));

            if (!success) {
                log.info("CAPTCHA rejected: {}", result == null ? "no reply" : result.get("error-codes"));
            }

            return success;

        } catch (Exception e) {

            log.error("CAPTCHA check with Cloudflare failed: {}", e.getMessage());
            return false;
        }
    }
}
