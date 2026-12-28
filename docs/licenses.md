# Licences

ArchStudio is [MIT](../LICENSE). Everything it needs to run is free and open source. This page is a practical summary, not legal advice.

## What goes in the images

| Component | Licence |
|---|---|
| Angular, Foblex Flow, dagre, marked | MIT |
| PrimeNG 21.1.10 community, PrimeIcons 7.0.0, PrimeUIX themes 2.0.3 | MIT |
| ECharts, RxJS | Apache-2.0 (ZRender: BSD-3-Clause) |
| DOMPurify | MPL-2.0 or Apache-2.0, used under Apache-2.0 |
| Archivo and JetBrains Mono fonts | OFL-1.1 |
| Spring, Spring AI, Hibernate ORM, HikariCP, MapStruct, Jackson, Tomcat, springdoc, Swagger UI, Flyway community | Apache-2.0 |
| PostgreSQL JDBC | BSD-2-Clause |
| Logback | EPL-2.0 or LGPL-2.1 |
| AspectJ weaver | EPL-2.0 |
| Jakarta APIs, JAXB | EPL-2.0 or EDL-1.0 |
| Eclipse Temurin (Java) | GPL-2.0 with Classpath Exception |
| nginx | BSD-2-Clause |
| PostgreSQL | PostgreSQL License |
| Alpine packages, such as BusyBox | Several, including GPL-2.0 |

Used only to develop, not distributed: Playwright (Apache-2.0), axe-core (MPL-2.0), Testcontainers, JUnit, ArchUnit, Trivy.

Optional, installed by the person: Ollama (MIT) and Qwen3 (Apache-2.0).

## Keep PrimeNG where it is

PrimeNG, PrimeIcons and `@primeuix/themes` are pinned to exact versions. Later major versions changed their licence. Read it before updating.

## If you distribute it

- **Source code:** keep `LICENSE`.
- **Images:** keep the notices that are inside them. The licences of the JavaScript are at `/3rdpartylicenses.txt` of the running application, and those of the Java libraries are inside each `.jar`.
- **GPL and EPL parts** (Java, BusyBox, AspectJ) were not modified. Whoever publishes an image must also offer their source, which is what the projects of the base images publish.
- **Fonts** may be distributed with the application but not sold separately.
