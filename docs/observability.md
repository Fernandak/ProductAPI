# Observability boundary (PA-07)

DEC-013, refs #3. Spring Boot Actuator, Micrometer Observation/Tracing and Feign Micrometer integration, managed by the existing Boot/Cloud BOMs. W3C trace context propagation connects incoming HTTP and outgoing Feign requests. Sampling defaults to 10% of new root traces; synthetic tests use 100%. Log correlation is provided by the tracing framework. No automatic OTLP export; no management HTTP endpoints exposed by default. Baggage disabled; no token/body/header capture deliberately configured. Trace identifiers are correlation metadata, not identity or authorization.

Custom counter `product.upstream.failures` uses only bounded status and boolean `mutation_outcome_unknown` labels. Never use product IDs, URLs, payloads, tokens or arbitrary client strings as metric dimensions. The counter records mapped upstream failures; it is not a count of all HTTP errors. Standard server/client observations complement it. No remote collector, alerting service or production traffic is used in tests.

Operator follow-up: review collector ownership, TLS, access control, sampling, retention and telemetry contents before enabling export or exposing any management endpoint. No collector deployment or external export authorized in this increment. Recommended alert signals: sustained upstream 5xx/timeout rate, latency percentiles, ambiguous mutation count; establish thresholds from real workload measurements rather than inventing an SLO.

References: https://docs.spring.io/spring-boot/4.0/reference/actuator/tracing.html and https://docs.spring.io/spring-boot/4.0/reference/actuator/observability.html.

Initial CI found two OpenTelemetry 1.55.0 advisory IDs (GHSA-ccrj-gw8r-854m and GHSA-rcgg-9c38-7xpx). Override the Boot-managed OpenTelemetry BOM to 1.67.0 (fixed floors 1.67.0 and 1.62.0 respectively), re-run dependency inventory and compatibility tests. See https://osv.dev/vulnerability/GHSA-ccrj-gw8r-854m and https://osv.dev/vulnerability/GHSA-rcgg-9c38-7xpx. Initial MockMvc trace assertion failed; use a real loopback server to exercise the production filter chain, preserving the same propagation assertion. No weakening of test criteria.
