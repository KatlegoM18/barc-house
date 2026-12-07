# Barc House: student accommodation website and residence portal

A public website and a secure residence portal for **Barc House**, student
accommodation with two residences (Irene and Karoo) in Kempenville,
Bellville, Cape Town. Built and maintained by **Katlego Mokgofa,
CornerStone TechDev**, and shared here with the owner's permission.

- **Website:** https://barchouse.co.za
- **Portal:** https://portal.barchouse.co.za
## Screenshots

| Website | Residence portal |
| --- | --- |
| ![Home page](docs/screenshots/home-hero.png) | ![Portal sign-in](docs/screenshots/portal-sign-in.png) |
| ![Residences](docs/screenshots/home-residences.png) | ![Management dashboard](docs/screenshots/portal-management-dashboard.png) |
| ![Karoo rooms](docs/screenshots/karoo-room-cards.png) | ![Application form](docs/screenshots/application-form.png) |

## What it does

**Public website** (static, hosted on Netlify)
- Pages for each residence: available rooms with photos and rent, a photo
  gallery with a full-screen viewer, amenities, 2027 prices and location
  with directions to nearby campuses.
- An online application form and enquiry forms, protected by Cloudflare
  Turnstile, a honeypot field and rate limits.
- Phone-friendly layout, page transitions, photo loading placeholders and a
  photo viewer that closes with the phone's back button.

**Residence portal** (Java / Spring Boot, self-hosted)
- **Management dashboard:** review applications and enquiries, approve
  applicants, check move-in documents, manage residents and maintenance
  requests.
- **Applicant flow:** an approved applicant gets a one-time setup link,
  uploads a 14-item move-in checklist (lease, IDs, proof of address and so
  on), and management accepts each document or sends it back with a note.
  After final approval the applicant becomes a resident and their documents
  move across.
- **Residents:** log maintenance requests with photos and follow their
  progress.

## Tech stack

| Part | Technology |
| --- | --- |
| Website | HTML, CSS, vanilla JavaScript; Netlify (hosting, headers, redirects) |
| Portal | Java 17+, Spring Boot 4, Spring Security, Spring Data JPA, Thymeleaf |
| Database | MySQL 8 |
| Server | Ubuntu 24.04 VPS, nginx (reverse proxy), Let's Encrypt (HTTPS), systemd |
| Spam protection | Cloudflare Turnstile |
| Tests | JUnit and Spring Boot test (MockMvc), against a separate test database |

## Security

Built for a system that stores residents' ID copies and bank statements, so
security and POPIA were part of the design from the start.

- **Sign-in:** BCrypt password hashing, lockout after 5 wrong attempts,
  forced password change after an administrator reset, and the same error
  whether or not a username exists.
- **Web protections:** CSRF protection on every portal form, a strict
  Content-Security-Policy on both the site and the portal, `Secure` and
  `HttpOnly` cookies, HSTS, and only the public website allowed to send
  forms to the portal (CORS).
- **Abuse limits:** per-visitor hourly limits in the portal, plus request
  rate limits on sign-in and the public forms in nginx.
- **Documents:** uploads checked by file type and by content, stored outside
  any public folder, and visible only to their owner and management.
- **Secrets:** database, email and Cloudflare credentials live only in the
  server's environment, never in this repository.
- **Server:** key-only SSH, a firewall that opens only SSH and the web ports,
  fail2ban, and automatic security updates.
- **Backups:** nightly encrypted backups of the database and documents,
  kept on the server and copied off-site, with tested restores.

## Project layout

```
BarcHouseWebsite/            the public website (source)
  index.html, pages/, css/, js/, images/
  BarcHouse-backend/         the residence portal (Spring Boot)
    src/main/java/...        controllers, services, entities, security
    src/main/resources/      settings and Thymeleaf templates
    src/test/java/...        automated tests
netlify-upload/_headers      security headers for the website
netlify-upload/_redirects    old address -> barchouse.co.za
update_rooms.py              updates every vacant-room listing in one step
```

## Running the portal locally

Needs Java 17+, MySQL 8 and a database called `barchouse`.

```bash
# settings come from environment variables, never from files
export DB_USERNAME=...       # a MySQL user limited to the barchouse database
export DB_PASSWORD=...
cd BarcHouseWebsite/BarcHouse-backend
./mvnw spring-boot:run       # then open http://localhost:8080/login
```

Optional: `TURNSTILE_SECRET_KEY`, `MAIL_USERNAME`, `MAIL_PASSWORD`,
`DONNA_EMAIL`, and for a hosted server `SECURE_COOKIES=true`,
`FORWARD_HEADERS=native`, `PORTAL_URL`, `DOCUMENTS_DIR`.

The website is static: open `BarcHouseWebsite/index.html`, or serve the
folder with any static server. On `localhost` its forms and login links
point at the local portal.

## Tests

```bash
cd BarcHouseWebsite/BarcHouse-backend
./mvnw test -Dtest=PasswordResetFlowTest,SecurityFixesTest,EmailAlertTest,SpamProtectionTest,ApplicantFlowTest,EnquiryTest,MaintenancePhotoTest,CsrfTest,SecurityReviewTest
```

43 tests covering sign-in and lockout, password resets, the applicant flow,
document and photo uploads, spam protection, CSRF and security headers. They
use a separate test database, never real data.

---

© 2026 Barc House. Shown with permission as a portfolio project by
CornerStone TechDev. Photos and content belong to Barc House.
