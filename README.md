# Jenkins Shared Library

A collection of reusable Jenkins pipeline functions for common CI/CD tasks.

## Available Functions

### mavenBuild

Builds Maven-based projects with configurable options.

**Usage:**

```groovy
@Library('jenkins-shared-library') _

mavenBuild(
    gitUrl: 'https://github.com/your-org/your-repo.git',
    gitBranch: 'main',
    mavenGoals: 'clean package',
    skipTests: true,
    cleanCache: true
)
```

**Parameters:**

| Parameter | Type | Default | Description |
|-----------|------|---------|-------------|
| `gitUrl` | String | (required) | Git repository URL |
| `gitBranch` | String | `'main'` | Git branch to checkout |
| `mavenGoals` | String | `'clean package'` | Maven goals to execute |
| `skipTests` | Boolean | `true` | Skip tests during build |
| `buildImage` | String | platform default | Image for hooks and the Maven build (must provide `make`); default is built from `resources/isolated-runner/Dockerfile` |
| `cleanCache` | Boolean | `true` | Clean build artifacts and the job's Maven cache before build |

`mavenTool` is no longer used: Maven comes from `buildImage`.

## Isolated execution (`isolatedRun`)

`mavenBuild`, `makefilePipeline` and `standardPipeline` run every Makefile hook, platform stage and Maven build through `isolatedRun`, never directly on the agent:

- A throwaway `docker run --rm` container that mounts **only the job workspace** (no Docker socket, no `$HOME`, no other workspaces, no `--volumes-from`).
- Runs as the agent's uid/gid with `--cap-drop ALL` and `no-new-privileges`.
- `HOME` and the Maven repository are per job: `-Dmaven.repo.local=$WORKSPACE/.m2/repository`, removed by `cleanWs()`.
- App config cannot pass docker flags. `standardPipeline`'s `containerArgs` only accepts `-e NAME=VALUE`; anything else (`--privileged`, `-u`, `-v`, `--mount`, `--cap-add`, `--pid`, `--network`, ...) fails the pipeline.

Agents need the Docker CLI, and the Docker host must be able to bind-mount the agent workspace at the same path (see `DOCKER_IN_JENKINS.md`).

## Setup in Jenkins

1. Go to **Manage Jenkins** → **System**
2. Scroll to **Global Pipeline Libraries**
3. Click **Add** and configure:
   - **Name**: `jenkins-shared-library`
   - **Default version**: `main`
   - **Retrieval method**: Modern SCM → Git
   - **Project Repository**: `https://github.com/andriconda/jenkins-shared-library.git`
4. Save

## Features

- ✅ Automatic cache cleaning before builds
- ✅ Configurable Maven goals
- ✅ Test skipping option
- ✅ Artifact archiving
- ✅ Workspace cleanup
- ✅ Build status notifications
- ✅ **Custom stage injection via Makefile hooks**

## Custom Stages via Makefile

Projects can inject custom stages into the pipeline by creating a `Makefile` with hook targets that run before and after each pipeline stage.

### Available Hooks

The pipeline supports hooks before and after every stage:

| Hook | When It Runs |
|------|-------------|
| `before-checkout` | Before git checkout |
| `after-checkout` | After git checkout |
| `before-clean` | Before cache cleaning |
| `after-clean` | After cache cleaning |
| `before-build` | Before Maven build |
| `after-build` | After Maven build |
| `before-archive` | Before artifact archiving |
| `after-archive` | After artifact archiving |

### Example Makefile

```makefile
.PHONY: before-build after-build

before-build:
	@echo "Validating environment..."
	@java -version
	@mvn -version

after-build:
	@echo "Running tests and security scans..."
	@make test
	@make security-scan

test:
	@mvn test

security-scan:
	@mvn dependency:tree
```

### Benefits

- **Standardized**: All projects use the same Makefile interface
- **Flexible**: Each project defines its own custom logic
- **Granular Control**: Hook into any stage (before or after)
- **Optional**: Hooks only run if targets exist
- **No Jenkinsfile changes**: Customize without modifying pipeline code

## Contributing

To add new shared library functions:
1. Create a new `.groovy` file in the `vars/` directory
2. Add corresponding `.txt` documentation file
3. Update this README

## Directory Structure

```
jenkins-shared-library/
├── README.md
├── vars/
│   ├── mavenBuild.groovy   # Maven build pipeline
│   ├── mavenBuild.txt      # Documentation
│   └── isolatedRun.groovy  # Runs a command in a per-job container
└── resources/
    └── isolated-runner/Dockerfile  # Default isolatedRun image
```
