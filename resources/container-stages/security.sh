#!/bin/bash
# Platform Security Scan Stage Script
# Runs inside container - all tools available
# Platform engineers control this
#
# Fails the build when a dependency has a known vulnerability with
# CVSS >= SECURITY_FAIL_CVSS (default 7) or, for npm, severity >= high.
# Set NVD_API_KEY (Jenkins credentials binding) to speed up NVD updates.

set -euo pipefail

DEPENDENCY_CHECK_VERSION="12.2.2"
FAIL_CVSS="${SECURITY_FAIL_CVSS:-7}"

echo "=== Platform Security Scan Stage ==="
echo "Running security scan in container..."

if [ -f "pom.xml" ]; then
    echo "Generating Maven dependency tree..."
    mvn -B dependency:tree > dependency-tree.txt

    echo "Running OWASP dependency-check (failBuildOnCVSS=${FAIL_CVSS})..."
    mvn -B "org.owasp:dependency-check-maven:${DEPENDENCY_CHECK_VERSION}:aggregate" \
        -DfailBuildOnCVSS="${FAIL_CVSS}" \
        -DnvdApiKeyEnvironmentVariable=NVD_API_KEY
elif [ -f "build.gradle" ] || [ -f "build.gradle.kts" ]; then
    if [ ! -x "./gradlew" ]; then
        echo "ERROR: Gradle project without executable ./gradlew - cannot run security scan"
        exit 1
    fi

    echo "Generating Gradle dependencies..."
    ./gradlew dependencies > dependency-tree.txt

    INIT_SCRIPT="$(mktemp --suffix=.gradle)"
    trap 'rm -f "$INIT_SCRIPT"' EXIT
    cat > "$INIT_SCRIPT" <<GRADLE
initscript {
    repositories { gradlePluginPortal() }
    dependencies { classpath 'org.owasp:dependency-check-gradle:${DEPENDENCY_CHECK_VERSION}' }
}
rootProject {
    afterEvaluate {
        if (!plugins.hasPlugin('org.owasp.dependencycheck')) {
            project.pluginManager.apply(org.owasp.dependencycheck.gradle.DependencyCheckPlugin)
        }
        project.dependencyCheck {
            skip = false
            failBuildOnCVSS = ${FAIL_CVSS}F
            nvd { apiKey = System.getenv('NVD_API_KEY') }
        }
    }
}
GRADLE

    echo "Running OWASP dependency-check (failBuildOnCVSS=${FAIL_CVSS})..."
    ./gradlew --init-script "$INIT_SCRIPT" :dependencyCheckAggregate
elif [ -f "package.json" ]; then
    echo "Running npm audit (audit-level=high)..."
    npm audit --audit-level=high
else
    echo "ERROR: No supported build file found (pom.xml, build.gradle, package.json) - cannot run security scan"
    exit 1
fi

echo "Security scan completed"
