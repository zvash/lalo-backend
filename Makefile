# Local development (TRD 14.10). Recipe lines must start with a TAB.
.DEFAULT_GOAL := help
MVNW := ./mvnw

# make token USER=mehmet -> mehmet@acme.test;  make token USER=gus@globex.test -> as written
TOKEN_USER = $(if $(findstring @,$(USER)),$(USER),$(USER)@acme.test)

.PHONY: help up run down reset ps logs token watch load seed smoke reindex tools test isolation verify test-times it openapi test-ps test-clean format docs

help: ## Show the targets
	@grep -E '^[a-z-]+:.*## ' $(MAKEFILE_LIST) | awk -F':.*## ' '{printf "  %-10s %s\n", $$1, $$2}'

# Read only the product name. Never execute .env as a shell script.
with-product-name = PRODUCT_NAME="$$(sed -n 's/^PRODUCT_NAME=//p' .env 2>/dev/null)" && export PRODUCT_NAME
.PHONY: check-env
check-env:
	@test -e .env || cp .env.example .env
	@$(with-product-name) && test -n "$$PRODUCT_NAME" || { echo "Copy .env.example to .env and set PRODUCT_NAME." >&2; exit 1; }

up: check-env ## Start the services and wait until they are ready
	@$(with-product-name) && docker compose up -d --build --wait

.PHONY: demo demo-down
demo: check-env ## Build and start the demo, then create sample data
	@$(with-product-name) && bash dev/demo.sh
	@$(MAKE) -s seed >/dev/null 2>&1 || { echo "Sample setup failed. Run make seed for details." >&2; exit 1; }
	@if test -t 1; then \
		echo "Open http://127.0.0.1:3000"; \
		jq -r '.users[] | select(.credentials[]?.type == "password") | .username' dev/keycloak/import/comms-realm.json; \
		echo "See the local password in dev/keycloak/import/comms-realm.json."; \
	else echo "Demo ready. See the sample accounts in dev/keycloak/import/comms-realm.json."; fi

demo-down: ## Stop the demo and keep its data volumes
	docker compose --profile demo down

run: check-env ## Start the Backend with the profile "local"
	@$(with-product-name) && $(MVNW) spring-boot:run -Dspring-boot.run.profiles=local

down: ## Stop and remove the containers; keep the data volumes
	docker compose down

reset: ## Delete ALL local data. Next start: empty schemas, realms imported again
	docker compose down -v

ps: ## Show the state of the services
	docker compose ps

logs: ## Follow the logs (all services, or: make logs S=keycloak)
	docker compose logs -f $(S)

token: ## Print an access token: make token USER=mehmet
	@test "$(origin USER)" = "command line" || { echo "Usage: make token USER=<name>" >&2; exit 1; }
	@curl -sf http://localhost:8180/realms/comms/protocol/openid-connect/token \
		-d grant_type=password -d client_id=comms-dev-cli \
		--data-urlencode username=$(TOKEN_USER) -d password=Local-dev-pass-1 | jq -r .access_token

seed: ## Create sample data (large data: make seed SIZE=large)
	@SIZE="$(SIZE)" dev/seed/seed.sh

reindex: ## Rebuild the search indexes without downtime (one: make reindex INDEX=messages)
	@bash dev/reindex.sh $(INDEX)

tools: ## Start OpenSearch Dashboards on http://localhost:5601
	docker compose --profile tools up -d --wait opensearch-dashboards

test: ## Run unit and architecture tests without Docker
	bash dev/check-names.sh
	$(MVNW) test

verify: ## Run all tests, including OpenAPI drift and compatibility checks
	$(MVNW) verify

test-times: ## Show the most expensive Spring context starts in Failsafe reports
	@python3 dev/test-times.py

it: ## Run one integration test class with make it T=DatabaseSetupIT
	@test -n "$(strip $(T))" || { echo "Usage: make it T=<TestClassIT>" >&2; exit 1; }
	$(MVNW) verify -Dit.test="$(strip $(T))" -Dtest=none -Dsurefire.failIfNoSpecifiedTests=false

openapi: ## Regenerate api/openapi.json without changing the released contract
	$(MVNW) verify -Dit.test=OpenApiContractIT -Dtest=none -Dsurefire.failIfNoSpecifiedTests=false -Dcomms.openapi.update=true

test-ps: ## List the Testcontainers containers (not the compose ones)
	docker ps -a --filter label=org.testcontainers=true

test-clean: ## Remove all Testcontainers containers, for example reused test databases
	@ids=$$(docker ps -aq --filter label=org.testcontainers=true); \
	if [ -n "$$ids" ]; then docker rm -f $$ids; else echo "No test containers."; fi

format: ## Format the code (Spotless, Palantir Java Format)
	$(MVNW) spotless:apply

docs: ## Write the module diagrams and canvases to target/spring-modulith-docs
	$(MVNW) test -Dtest=DocumentationTests

isolation: ## Run tenant and conversation isolation checks
	@mkdir -p target && touch target/isolation-start
	$(MVNW) verify -Dgroups=isolation -DfailIfNoTests=true
	@bash dev/isolation/check-reports.sh target/isolation-start

load: ## Run k6 with SCRIPT=dm (default), SCRIPT=group or make load PROFILE=local SCRIPT=search. Staging is P6 only.
	@load/run.sh "$$PROFILE" "$${SCRIPT:-dm}"

watch: ## Watch loopback events with make watch USER=ines
	@test "$(origin USER)" = "command line" || { echo "Usage: make watch USER=ines" >&2; exit 1; }
	@bash dev/watch.sh

smoke: check-env ## Check F1, F2, F3, F4, F5, F6, F7 and ID-05 against a running stack (TRD 14.10)
	@$(with-product-name) && $(MVNW) -Psmoke test-compile failsafe:integration-test failsafe:verify
