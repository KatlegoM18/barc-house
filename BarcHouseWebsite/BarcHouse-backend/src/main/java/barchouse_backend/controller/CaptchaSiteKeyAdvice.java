package barchouse_backend.controller;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.bind.annotation.ModelAttribute;

/**
 * Gives every portal page the public Turnstile site key, so the
 * sign-up and forgot password forms can show the "I'm human" check.
 */
@ControllerAdvice
public class CaptchaSiteKeyAdvice {

    private final String siteKey;

    public CaptchaSiteKeyAdvice(@Value("${barchouse.captcha.site-key}") String siteKey) {
        this.siteKey = siteKey;
    }

    @ModelAttribute("captchaSiteKey")
    public String captchaSiteKey() {
        return siteKey;
    }
}
