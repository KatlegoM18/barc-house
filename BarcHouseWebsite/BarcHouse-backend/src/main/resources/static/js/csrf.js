/*
 * CSRF protection for the portal's own requests.
 *
 * The backend puts a security code in the XSRF-TOKEN cookie. Other
 * websites can't read it, so a request that carries it must come from
 * a portal page. This adds it (as the X-XSRF-TOKEN header) to every
 * request a page sends to the portal that changes something.
 * Load it before the page's own scripts.
 */
(function () {

    const plainFetch = window.fetch;

    function csrfToken() {
        const match = document.cookie.match(/(?:^|;\s*)XSRF-TOKEN=([^;]+)/);
        return match ? decodeURIComponent(match[1]) : "";
    }

    window.fetch = function (resource, options) {

        options = Object.assign({}, options);

        const method = (options.method || (resource instanceof Request ? resource.method : "GET")).toUpperCase();
        const url = new URL(resource instanceof Request ? resource.url : String(resource), location.href);

        // Only our own changes; reading pages and data needs no code
        if (url.origin === location.origin && !["GET", "HEAD", "OPTIONS"].includes(method)) {

            const headers = new Headers(options.headers || (resource instanceof Request ? resource.headers : undefined));
            const token = csrfToken();

            if (token) headers.set("X-XSRF-TOKEN", token);

            options.headers = headers;
        }

        return plainFetch.call(this, resource, options);
    };
})();
