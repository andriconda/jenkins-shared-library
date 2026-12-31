# Security Scan Stage

## Behavior

`Makefile` fails closed: a scanner error or a finding at or above the threshold fails the stage and the pipeline.

| Project type | Scan | Fails when |
|---|---|---|
| Maven (`pom.xml`) | `org.owasp:dependency-check-maven:12.1.0:check` (no pom change needed) | any dependency CVSS >= 7, or the scan errors |
| Gradle (`build.gradle`) | `./gradlew dependencyCheckAnalyze`, with `failBuildOnCVSS` forced to 7 by an init script | the OWASP plugin is missing, any dependency CVSS >= 7, or the scan errors |
| Node.js (`package.json`) | `npm audit --audit-level=high` | any high/critical advisory |
| Anything else | none | always (no supported build file) |

The Maven plugin version and the CVSS threshold (Maven and Gradle) are the `DEPENDENCY_CHECK_VERSION` and `FAIL_ON_CVSS` variables in `Makefile`.
Provide an NVD API key on the agent (e.g. via `nvdApiServerId` in Maven `settings.xml`) to speed up NVD updates.

## Configuring Security Scanning in Apps

### For Maven Projects:

Optional — the stage runs the plugin without this. To run it in local builds too, add to `pom.xml`:

```xml
<build>
    <plugins>
        <plugin>
            <groupId>org.owasp</groupId>
            <artifactId>dependency-check-maven</artifactId>
            <version>12.1.0</version>
            <executions>
                <execution>
                    <goals>
                        <goal>check</goal>
                    </goals>
                </execution>
            </executions>
        </plugin>
    </plugins>
</build>
```

### For Gradle Projects:

Add to `build.gradle`:

```groovy
plugins {
    id 'org.owasp.dependencycheck' version '12.1.0'
}

dependencyCheck {
    failBuildOnCVSS = 7
}
```

### For Node.js Projects:

No configuration needed - `npm audit` is built-in.
