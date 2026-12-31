# Platform Security Scan Stage
# This is controlled by platform engineers
# App engineers CANNOT modify this
# Fails closed: any scanner error or finding at/above the threshold fails `make run`

.PHONY: run

DEPENDENCY_CHECK_VERSION ?= 12.1.0
FAIL_ON_CVSS ?= 7

run:
	@echo "=== Platform Security Scan Stage ==="
	@echo "Running security scans..."
	@set -e; \
	if [ -f "pom.xml" ]; then \
		echo "Running OWASP dependency-check (fail on CVSS >= $(FAIL_ON_CVSS))..."; \
		mvn -B org.owasp:dependency-check-maven:$(DEPENDENCY_CHECK_VERSION):check -DfailBuildOnCVSS=$(FAIL_ON_CVSS); \
		mvn -B dependency:tree > dependency-tree.txt; \
	elif [ -f "build.gradle" ]; then \
		echo "Running Gradle OWASP dependency-check (fail on CVSS >= $(FAIL_ON_CVSS))..."; \
		init=$$(mktemp); trap 'rm -f "$$init"' EXIT; \
		printf '%s\n' "gradle.projectsEvaluated { gradle.rootProject.allprojects { p -> p.plugins.withId('org.owasp.dependencycheck') { p.dependencyCheck.failBuildOnCVSS = $(FAIL_ON_CVSS) } } }" > "$$init"; \
		./gradlew --init-script "$$init" dependencyCheckAnalyze; \
	elif [ -f "package.json" ]; then \
		echo "Running npm audit..."; \
		npm audit --audit-level=high; \
	else \
		echo "ERROR: No supported build file found (pom.xml, build.gradle, package.json)"; \
		exit 1; \
	fi
	@echo "Security scan completed successfully"
