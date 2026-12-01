.DEFAULT_GOAL := help

SHELL := /bin/sh

MVN ?= mvn
JAVA ?= java
NPM ?= npm
NPX ?= npx
POWERSHELL ?= powershell
PORT ?= 48080
TEST ?=
JAVA_ARGS ?=
WINDOWS_ARGS ?=
WINDOWS_JAR ?=
WINDOWS_TEMPLATE ?=
WINDOWS_OUTPUT ?=

FAT_JAR ?= $(lastword $(sort $(filter-out %-original.jar,$(wildcard target/mq-mebaysanization-*.jar))))

.PHONY: help version package build package-backend clean run dev-backend dev-frontend \
	broker test test-backend test-one frontend-typecheck frontend-build portability verify \
	windows windows-mac windows-template windows-native windows-repackage screenshots

##@ General

help: ## Show this categorized command reference
	@printf '%s\n' \
		'MQ mebaysanization - project commands' \
		'' \
		'Usage:' \
		'  make <target> [VARIABLE=value ...]' \
		'' \
		'Targets:'
	@awk 'BEGIN { FS = ":.*## " } \
		/^##@/ { printf "\n%s\n", substr($$0, 5); next } \
		/^[A-Za-z0-9_.-]+:.*## / { printf "  %-24s %s\n", $$1, $$2 }' $(MAKEFILE_LIST)
	@printf '%s\n' \
		'' \
		'Examples:' \
		'  make package' \
		'  make test-backend' \
		'  make test-one TEST=KafkaTopicAdminOperationsTest' \
		'  make run FAT_JAR=target/mq-mebaysanization-1.1.9.jar PORT=48080' \
		'  make windows-mac WINDOWS_ARGS="--build"' \
		'  make windows-template WINDOWS_ARGS="--jre-zip /path/to/temurin-jre.zip"' \
		'' \
		'Variables:' \
		'  MVN, JAVA, NPM, NPX, POWERSHELL  Override tool command paths if needed.' \
		'  TEST                        Fully qualified/simple JUnit selector used by test-one.' \
		'  JAVA_ARGS                   Extra JVM options passed by run.' \
		'  PORT                        Runtime/dev-server port; default 48080.' \
		'  FAT_JAR                     Auto-detected target/mq-mebaysanization-*.jar by default.' \
		'  WINDOWS_ARGS                Extra arguments for the Mac/from-scratch Windows scripts.' \
		'  WINDOWS_JAR                 Existing fat JAR for windows-repackage.' \
		'  WINDOWS_TEMPLATE            Existing -win.zip for windows-repackage.' \
		'  WINDOWS_OUTPUT              Output zip for windows-repackage.'

version: ## Print the version declared in pom.xml
	@$(MVN) -q -DforceStdout help:evaluate -Dexpression=project.version

##@ Build

package: ## Run backend tests, build the React UI, and create the executable JAR
	$(MVN) clean package

build: package ## Alias for package

package-backend: ## Package without running the frontend build
	$(MVN) -Pskip-frontend package

clean: ## Remove Maven and generated frontend build output
	$(MVN) clean
	rm -rf frontend/dist

frontend-typecheck: ## Type-check the React/TypeScript frontend
	cd frontend && $(NPX) tsc --noEmit

frontend-build: ## Type-check and build the React frontend
	cd frontend && $(NPM) run build

##@ Development

run: ## Run the newest built JAR (override with FAT_JAR=... or JAVA_ARGS=...)
	@jar="$(FAT_JAR)"; \
	if [ -z "$$jar" ]; then \
		echo "No JAR found. Run 'make package' first, or set FAT_JAR=path/to/app.jar."; \
		exit 1; \
	fi; \
	echo "Running $$jar on port $(PORT)"; \
	MQMANAGER_PORT="$(PORT)" exec $(JAVA) $(JAVA_ARGS) -jar "$$jar"

dev-backend: ## Run Spring Boot on the configured PORT without rebuilding the frontend
	MQMANAGER_PORT="$(PORT)" $(MVN) spring-boot:run

dev-frontend: ## Run the Vite dev server (proxies /api to the backend)
	cd frontend && $(NPM) run dev

broker: ## Build test classes and start the local ActiveMQ Classic broker
	$(MVN) -q -Pskip-frontend test-compile dependency:build-classpath \
		-Dmdep.outputFile=target/test-cp.txt -Dmdep.includeScope=test
	$(JAVA) -cp "target/classes:target/test-classes:$$(cat target/test-cp.txt)" \
		com.baysansoft.mqmanager.support.LocalBrokerLauncher

##@ Tests and verification

test: ## Run the full backend test suite without invoking Node
	$(MVN) test

test-backend: ## Run backend tests while explicitly skipping the frontend profile
	$(MVN) -Pskip-frontend test

test-one: ## Run one test selector from TEST (class, class#method, or pattern)
	@test -n "$(TEST)" || { \
		echo "TEST is required, for example: make test-one TEST=KafkaTopicAdminOperationsTest"; \
		exit 1; \
	}
	$(MVN) -Pskip-frontend test -Dtest="$(TEST)"

portability: ## Build if needed and verify dependency/JAR portability
	./scripts/verify-portability.sh

verify: ## Run the full package build, then the portability gate
	$(MVN) clean package
	./scripts/verify-portability.sh

##@ Windows packaging

windows: windows-mac ## Build the portable Windows package on the current macOS host

windows-mac: ## Generate/reuse a Windows package on macOS; pass flags with WINDOWS_ARGS
	./scripts/generate-windows-exe-mac.sh $(WINDOWS_ARGS)

windows-template: ## Generate a fresh Windows exe + JRE package without a prior template
	./scripts/generate-windows-template-mac.sh $(WINDOWS_ARGS)

windows-native: ## Generate a Windows app/installer with jpackage (Windows host only)
	$(POWERSHELL) -NoProfile -ExecutionPolicy Bypass \
		-File scripts/generate-windows-exe.ps1 $(WINDOWS_ARGS)

windows-repackage: ## Strictly repoint a prior template (requires WINDOWS_* paths)
	@jar="$(or $(WINDOWS_JAR),$(FAT_JAR))"; \
	if [ -z "$$jar" ] || [ ! -f "$$jar" ]; then \
		echo "Set WINDOWS_JAR=/path/to/mq-mebaysanization.jar (or run make package)."; \
		exit 1; \
	fi; \
	if [ -z "$(WINDOWS_TEMPLATE)" ] || [ ! -f "$(WINDOWS_TEMPLATE)" ]; then \
		echo "Set WINDOWS_TEMPLATE=/path/to/MQ-mebaysanization-*-win.zip."; \
		exit 1; \
	fi; \
	REQUIRE_EXE_PATCH=1 ./scripts/repackage-win.sh \
		"$$jar" "$(WINDOWS_TEMPLATE)" "$(WINDOWS_OUTPUT)"

##@ Utilities

screenshots: ## Capture/update the README UI screenshots
	./scripts/capture-screenshots.sh
