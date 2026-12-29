# SOMLITS back end: id service

Gives out every SOMLITS number (owner, premises, permit and so on) and checks check digits.

| Folder | What it is |
|---|---|
| `id-service` | the service, port 8081 |
| `common` | shared code: security, errors, audit outbox |
| `common-test` | test support and the local dev setup; never part of the production jar |

Needs JDK 21. Test: `./mvnw -B verify`.

Run locally: in IntelliJ pick **1 ID service** and press play (the class is `IdDevServer`, not `IdApplication`).
Then open http://localhost:8081/swagger-ui.html, click **Authorize** and paste the ADMIN token from the run window.

The keys in `common-test` are for local testing only.
