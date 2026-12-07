package barchouse_backend;

import org.springframework.boot.webmvc.test.autoconfigure.MockMvcBuilderCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;

/**
 * In the tests, every request carries a valid CSRF code, the way the
 * portal pages send one (js/csrf.js and the hidden form fields).
 * CsrfTest checks that requests WITHOUT one are refused.
 */
@Configuration
class CsrfTestDefaults {

    @Bean
    MockMvcBuilderCustomizer csrfOnEveryRequest() {
        return builder -> builder.defaultRequest(get("/").with(csrf()));
    }
}
