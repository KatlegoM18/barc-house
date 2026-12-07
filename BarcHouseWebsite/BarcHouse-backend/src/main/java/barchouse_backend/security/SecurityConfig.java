package barchouse_backend.security;

import barchouse_backend.service.LoginAttemptService;
import barchouse_backend.service.PasswordService;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.LockedException;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.access.intercept.AuthorizationFilter;
import org.springframework.security.web.csrf.CookieCsrfTokenRepository;
import org.springframework.security.web.header.writers.ReferrerPolicyHeaderWriter;
import org.springframework.security.web.servlet.util.matcher.PathPatternRequestMatcher;

@Configuration
public class SecurityConfig {

    // Where portal pages may load things from:
    //  - our own server ('self')
    //  - Google Fonts and Font Awesome (cdnjs) for fonts and icons
    //  - Cloudflare for the "I'm human" check (script and its frame)
    //  - blob: for the maintenance photo preview before it's sent
    static final String CONTENT_SECURITY_POLICY = String.join("; ",
            "default-src 'self'",
            "script-src 'self' 'unsafe-inline' https://challenges.cloudflare.com",
            "style-src 'self' 'unsafe-inline' https://fonts.googleapis.com https://cdnjs.cloudflare.com",
            "font-src 'self' data: https://fonts.gstatic.com https://cdnjs.cloudflare.com",
            "img-src 'self' data: blob:",
            "connect-src 'self'",
            "frame-src https://challenges.cloudflare.com",
            "frame-ancestors 'none'",
            "form-action 'self'",
            "base-uri 'self'",
            "object-src 'none'");

    @Bean
    public PasswordEncoder passwordEncoder() {

        return new BCryptPasswordEncoder();
    }


    @Bean
    public SecurityFilterChain securityFilterChain(
            HttpSecurity http,
            PasswordService passwordService,
            LoginAttemptService loginAttemptService) throws Exception {

        http

            // ==========================================
            // CSRF
            // ==========================================

            // Stops other websites from making a signed-in person's
            // browser change things (approve, delete, upload...).
            // Portal pages send the code from the XSRF-TOKEN cookie
            // (js/csrf.js for scripts, a hidden field for forms).
            //
            // The public website's application and enquiry forms are
            // left out: they're sent from a different site that can't
            // read the cookie, need no sign-in, and are protected by
            // the Cloudflare check, the honeypot and visitor limits.
            .csrf(csrf -> csrf
                .csrfTokenRepository(CookieCsrfTokenRepository.withHttpOnlyFalse())
                .csrfTokenRequestHandler(new SpaCsrfTokenRequestHandler())
                .ignoringRequestMatchers(
                        PathPatternRequestMatcher.withDefaults().matcher(HttpMethod.POST, "/api/applications"),
                        PathPatternRequestMatcher.withDefaults().matcher(HttpMethod.POST, "/api/enquiries")
                )
            )


            // ==========================================
            // BROWSER SAFETY HEADERS
            // Content-Security-Policy: the browser may only load
            // scripts, styles, fonts and frames from these places,
            // so a script slipped in from anywhere else won't run.
            // ('unsafe-inline' is needed because the pages keep
            // their scripts and onclick handlers inside the HTML.)
            // ==========================================

            .headers(headers -> headers
                .contentSecurityPolicy(csp -> csp.policyDirectives(CONTENT_SECURITY_POLICY))
                .referrerPolicy(referrer -> referrer.policy(
                        ReferrerPolicyHeaderWriter.ReferrerPolicy.STRICT_ORIGIN_WHEN_CROSS_ORIGIN))
                .frameOptions(frame -> frame.deny())
            )


            // ==========================================
            // CORS
            // ==========================================

            .cors(cors -> {})


            // ==========================================
            // AUTHORIZATION
            // ==========================================

            .authorizeHttpRequests(auth -> auth

                // ------------------------------------------
                // PUBLIC IMAGES AND STYLES (favicon / logo /
                // portal stylesheet, needed on the login page)
                // ------------------------------------------

                .requestMatchers(
                        "/images/**",
                        "/css/**",
                        "/js/**"
                ).permitAll()


                // Spring's error page, so a refused request (e.g. no
                // CSRF code) gets a plain "Forbidden" answer rather
                // than a redirect to the sign-in page
                .requestMatchers(
                        "/error"
                ).permitAll()


                // ------------------------------------------
                // PUBLIC APPLICATION SUBMISSION
                // ------------------------------------------

                .requestMatchers(
                        HttpMethod.POST,
                        "/api/applications",
                        "/api/enquiries"
                ).permitAll()


                // ------------------------------------------
                // LOGIN AND REGISTRATION
                // ------------------------------------------

                .requestMatchers(
                        "/login",
                        "/register",
                        "/forgot-password",
                        "/applicant/setup",
                        "/api/auth/**"
                ).permitAll()


                // ------------------------------------------
                // PROSPECTIVE APPLICANTS (document checklist)
                // ------------------------------------------

                .requestMatchers(
                        "/api/applicant/**"
                ).hasRole("APPLICANT")


                // ------------------------------------------
                // APPLICATION MANAGEMENT
                // MANAGEMENT ONLY
                // ------------------------------------------

                .requestMatchers(
                        "/api/applications",
                        "/api/applications/**"
                ).hasRole("MANAGEMENT")


                // ------------------------------------------
                // MANAGEMENT
                // ------------------------------------------

                .requestMatchers(
                        "/api/management/**"
                ).hasRole("MANAGEMENT")


                // ------------------------------------------
                // RESIDENT
                // ------------------------------------------

                .requestMatchers(
                        "/api/resident/**"
                ).hasRole("RESIDENT")


                .requestMatchers(
                        "/api/maintenance/my"
                ).hasRole("RESIDENT")


                .requestMatchers(
                        "/api/maintenance"
                ).hasRole("RESIDENT")


                // A request's photo: the resident who sent it or
                // management (checked again in the controller)
                .requestMatchers(
                        HttpMethod.GET,
                        "/api/maintenance/*/photo"
                ).hasAnyRole("RESIDENT", "MANAGEMENT")


                // The rest of maintenance (delete a request, the
                // new-request page) is for residents only
                .requestMatchers(
                        "/api/maintenance/**",
                        "/maintenance"
                ).hasRole("RESIDENT")


                // Downloads: signed in; each document is checked
                // against who is asking (DocumentService.canView)
                .requestMatchers(
                        "/api/documents/**"
                ).authenticated()


                // ------------------------------------------
                // EVERYTHING ELSE
                // ------------------------------------------

                .anyRequest().authenticated()
            )


            // ==========================================
            // FORM LOGIN
            // ==========================================

            .formLogin(form -> form

                .loginPage("/login")

                .loginProcessingUrl("/login")

                // Right password: clear the wrong-password count, then
                // always go to the portal home (stops Chrome DevTools
                // requests hijacking the redirect)
                .successHandler((request, response, authentication) -> {
                    loginAttemptService.recordSuccess(authentication.getName());
                    response.sendRedirect("/");
                })

                // Wrong password: count it. The 5th in a row locks the
                // account for 15 minutes (LoginAttemptService).
                .failureHandler((request, response, exception) -> {

                    boolean locked = exception instanceof LockedException;

                    if (exception instanceof BadCredentialsException) {
                        locked = loginAttemptService.recordFailure(
                                request.getParameter("username"));
                    }

                    response.sendRedirect(locked ? "/login?locked" : "/login?error");
                })

                .permitAll()
            )


            // ==========================================
            // TEMPORARY PASSWORD
            // Residents signed in with a temporary password
            // must choose a new one before anything else.
            // ==========================================

            .addFilterAfter(
                new PasswordChangeRequiredFilter(passwordService),
                AuthorizationFilter.class
            );


        return http.build();
    }
}