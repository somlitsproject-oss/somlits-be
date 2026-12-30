# SOMLITS back end

Gives out every SOMLITS number (owner, premises, permit and so on) and checks check digits.

| Folder | What it is |
|---|---|
| `id-service` | the service, port 8081 |
| `auth-service` | sign-in (SMS code, PIN, tokens) and roles, port 8082 |
| `settings-service` | settings, offices and code lists, port 8083 |
| `audit-service` | who did what, sealed and checkable, port 8084 |
| `common` | shared code: security, errors, audit outbox |
| `common-test` | test support and the local dev setup; never part of the production jar |

Needs JDK 21. Test: `./mvnw -B verify`.

Run locally: in IntelliJ pick **1 ID service** and press play (the class is `IdDevServer`, not `IdApplication`).
Then open http://localhost:8081/swagger-ui.html, click **Authorize** and paste the ADMIN token from the run window.

For sign-in, pick **2 Auth service**. SMS codes appear in the run window; the test owner phone is
+252610000001. Without the settings service it uses the built-in default rules.

For settings, pick **3 Settings service**. It starts with sample regions and districts.

**4 Audit service** receives the entries the other services send; `All services` starts all four.

The keys in `common-test` are for local testing only.
