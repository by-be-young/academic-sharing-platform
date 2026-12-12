# scholar-service

Scholar and claim service, listening on loopback port 8082 by default. It provides scholar portal reads and the claim application, evidence, review, appeal, and grant flows. Health check: `/actuator/health`.

Configuration is in `src/main/resources/application.yml`. Compose MySQL is the default runtime database; set `ASP_DB_URL`, `ASP_DB_USER`, and `ASP_DB_PASSWORD` to override it. Evidence files use the private local directory configured by `ASP_STORAGE_ROOT`.

From the repository root, build the image with:

```powershell
docker build -f services/scholar-service/Dockerfile -t scholaris/scholar-service:local services
```

Claim routes follow `contracts/openapi/scholar.openapi.yaml`; sample responses for pages 05–08 are in [页面05-08响应样例](./docs/页面05-08响应样例.md). The claim schema helper under `src/main/resources/db/claim-schema.sql` is used by tests; production MySQL schema changes remain governed by the database baseline and review process.
