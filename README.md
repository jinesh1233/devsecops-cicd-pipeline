# End-to-End CI/CD Pipeline with DevSecOps

A complete, runnable DevSecOps pipeline for a small Java app: **Jenkins** builds and
tests it with **Maven**, **SonarQube** checks code quality, **Trivy** scans the Docker
image for vulnerabilities, the image is pushed to **Nexus** (or any registry), deployed
to **Kubernetes**, and monitored with **Prometheus + Grafana**.

Built by **Jinesh Kumar Behera** as a hands-on DevSecOps portfolio project.

## What it does

| Stage | Tool | What happens |
|---|---|---|
| Checkout | Git / Jenkins | Pulls this repo |
| Build | Maven (JDK 17) | `mvn clean package` |
| Test | JUnit 5 + JaCoCo | Unit tests, coverage report, results published in Jenkins |
| Code quality | SonarQube | Static analysis + Quality Gate (pipeline aborts if it fails) |
| Image build | Docker | Multi-stage build: Maven → slim JRE, non-root user, healthcheck |
| Security scan | Trivy | Fails the build on fixable HIGH/CRITICAL image vulnerabilities |
| Publish | Nexus / registry | `docker push <registry>/devsecops-demo-app:<build-number>` |
| Deploy | Kubernetes | `kubectl apply` + rollout status check |
| Monitor | Prometheus + Grafana | Scrapes the app's `/metrics`, dashboard provisioned automatically |

The app itself is intentionally tiny (JDK HTTP server, zero runtime dependencies):
`GET /` greeting, `GET /health` for probes, `GET /metrics` in Prometheus format.

## Architecture

```
 Developer
    |  git push
    v
 +-------------------+        +------------------+
 |      Jenkins      |------->|    SonarQube     |  code quality + Quality Gate
 |  (Jenkinsfile)    |        +------------------+
 |                   |
 |  build -> test    |        +------------------+
 |  -> scan -> push -|------->|  Nexus Registry  |  Docker image storage
 |  -> deploy        |        +------------------+
 +---------+---------+
           | kubectl apply
           v
 +-------------------+        +------------------+        +------------------+
 |    Kubernetes     |<-------|    Prometheus    |------->|     Grafana      |
 | Deployment+Service| scrape |  (/metrics)      | query  |    dashboard     |
 |  2 replicas       |        +------------------+        +------------------+
 +-------------------+
   Trivy runs inside the pipeline, before the push, and can stop the release.
```

## Project layout

```
.
├── pom.xml                     # Maven build (Java 17, JUnit 5, JaCoCo, Sonar props)
├── src/main/java/.../App.java  # HTTP app: /, /health, /metrics
├── src/test/java/.../AppTest.java
├── Dockerfile                  # multi-stage, non-root, HEALTHCHECK
├── Jenkinsfile                 # declarative pipeline (all stages above)
├── docker-compose.yml          # local Jenkins + SonarQube + Nexus (+ monitoring)
├── k8s/
│   ├── deployment.yaml         # 2 replicas, limits, probes, non-root securityContext
│   └── service.yaml            # ClusterIP service
├── monitoring/
│   ├── prometheus.yml          # scrape config for the app
│   └── grafana/                # provisioning + dashboard JSON
└── scripts/local-check.sh      # build + test + image scan without Jenkins
```

## Prerequisites

- JDK 17 and Maven 3.9+ (only for running the app without Docker)
- Docker + Docker Compose (for the local stack and image builds)
- Optional: `kubectl` + a cluster (minikube / kind / k3s) for the deploy stage
- Optional: Trivy CLI for local image scans

## Run locally (no Jenkins)

```bash
# 1. Build, test, package
mvn clean test package
java -jar target/app.jar            # http://localhost:8080  (/health, /metrics)

# 2. Or with Docker
docker build -t devsecops-demo-app:local .
docker run --rm -p 8080:8080 devsecops-demo-app:local
curl localhost:8080/health
curl localhost:8080/metrics

# 3. Everything in one go (build + tests + Trivy if installed)
bash scripts/local-check.sh
```

## Run the full local stack (Jenkins + SonarQube + Nexus)

```bash
docker compose up -d                          # Jenkins, SonarQube, Nexus
docker compose --profile monitoring up -d     # + app, Prometheus, Grafana
```

| Service | URL | First login |
|---|---|---|
| Jenkins | http://localhost:8081 | initial admin password from container logs |
| SonarQube | http://localhost:9000 | `admin` / `admin` (change immediately) |
| Nexus | http://localhost:8082 | `admin` / password in `/nexus-data/admin.password` |
| App | http://localhost:8080 | — |
| Prometheus | http://localhost:9090 | — |
| Grafana | http://localhost:3000 | `admin` / `CHANGE_ME_grafana_password` (change it in compose) |

Notes: on Linux, SonarQube may need `sudo sysctl -w vm.max_map_count=524288`.
In Nexus, create a **Docker (hosted)** repository with HTTP connector port `8083`
so images can be pushed to `localhost:8083`.

## Set up the Jenkins pipeline

1. **Plugins:** Pipeline, Git, SonarQube Scanner, Docker Pipeline, Kubernetes CLI.
2. **Tools** (Manage Jenkins → Tools): JDK 17 named `jdk17`, Maven named `maven3`
   (or edit the `tools` block in the `Jenkinsfile` to match your names).
   The agent also needs Docker, Trivy and `kubectl` available on PATH.
3. **SonarQube server** (Manage Jenkins → System → SonarQube servers): name it
   `sonarqube`, URL `http://sonarqube:9000` (compose network) or your Sonar host.
   In SonarQube, add a webhook to `http://<jenkins>/sonarqube-webhook/` so the
   Quality Gate stage can complete.
4. **Credentials** (Manage Jenkins → Credentials) — create exactly these IDs:
   - `nexus-credentials` — Username/password for Nexus / your registry
   - `sonar-token` — Secret text, a SonarQube user token
   - `kubeconfig` — Secret file, kubeconfig for your cluster
5. **Job:** New Item → Pipeline → "Pipeline script from SCM" → this Git repo,
   script path `Jenkinsfile`. Then **Build Now**.

## What you must fill in (placeholders)

Search the repo for `CHANGE_ME` — every placeholder is marked:

| Placeholder | Where | Replace with |
|---|---|---|
| `CHANGE_ME_REGISTRY` | `Jenkinsfile`, `k8s/deployment.yaml` | e.g. `localhost:8083` (Nexus) or `docker.io/<username>` |
| `jdk17` / `maven3` | `Jenkinsfile` tools block | Your Jenkins tool installation names |
| `sonarqube` | `Jenkinsfile` `SONAR_SERVER` | Your SonarQube server name in Jenkins |
| `nexus-credentials`, `sonar-token`, `kubeconfig` | Jenkins credentials store | Real credentials (never commit them) |
| `CHANGE_ME_grafana_password` | `docker-compose.yml` | A local-only password of your choice |

## Deploy to Kubernetes manually

```bash
# Build + push first, then point deployment.yaml at your image (or let Jenkins do it)
kubectl create namespace devsecops-demo
kubectl apply -f k8s/deployment.yaml -f k8s/service.yaml
kubectl rollout status deployment/devsecops-demo-app -n devsecops-demo
kubectl port-forward -n devsecops-demo svc/devsecops-demo-app 8080:80
curl localhost:8080/health
```

## Monitoring

`monitoring/prometheus.yml` scrapes `app:8080/metrics` every 15s (change the target
to `localhost:8080` if Prometheus runs on your host). Grafana is provisioned from
`monitoring/grafana/` with a Prometheus datasource and a "DevSecOps Demo App"
dashboard (app up, requests/sec, total requests, uptime) — no manual import needed
when using the compose profile.

## Security notes

- **No secrets in this repo.** All passwords/tokens are placeholders or Jenkins
  credential IDs; real values live only in the Jenkins credentials store.
- Container runs as non-root (UID 10001), Kubernetes drops all capabilities,
  forbids privilege escalation, and uses a read-only root filesystem.
- Trivy gates the release on fixable HIGH/CRITICAL vulnerabilities; SonarQube's
  Quality Gate gates code quality. Either can stop the pipeline.
- The compose file mounts the host Docker socket into Jenkins for local learning
  only — that is effectively root on the host. Never do this in production;
  use a dedicated build agent instead.
- Change every default password (SonarQube, Nexus, Grafana) before exposing
  any of these services beyond localhost.
