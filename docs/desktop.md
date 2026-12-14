# Building without Docker or internet

For a machine with JDK 21+ and Maven 3.9+, but no Docker and no internet.

```bash
mvn -o verify -DskipITs
```

This runs formatting, unit tests, ArchUnit and the coverage check for every module. Use `mvn`, not
`./mvnw`: the wrapper downloads Maven on first use. Drop `-o` if a Maven mirror is available.

`-o` needs the dependencies already in `~/.m2`. To fill it on a connected machine, run the same
command there once without `-o`, then copy `~/.m2/repository`.

## What does not run there

| Part | Needs |
|---|---|
| Integration tests (`*IT`) | Docker (Testcontainers: PostgreSQL, RabbitMQ, Redis) |
| `docker compose up`, `scripts/smoke.sh` against it | Docker |
| The full application | A RabbitMQ broker, besides PostgreSQL and Redis |

`checkout-core` (domain and use cases) has no Spring, database or broker dependency, so it can be
built and tested alone:

```bash
mvn -o -pl checkout-core -am verify
```
