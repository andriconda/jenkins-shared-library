#!/usr/bin/env groovy

/**
 * Runs a shell command in a throwaway container that can only see this job's workspace.
 *
 * - Only the workspace is bind-mounted (no Docker socket, no $HOME, no other workspaces,
 *   no --volumes-from).
 * - Runs as the agent's uid/gid with all capabilities dropped and no-new-privileges.
 * - HOME and the Maven local repository live inside the workspace
 *   (-Dmaven.repo.local=$WORKSPACE/.m2/repository), so nothing is shared between jobs.
 * - Extra container flags are not accepted; only validated environment variables.
 *
 * The Docker host must be able to bind-mount the agent workspace at the same path.
 */

import groovy.transform.Field

@Field static final String IMAGE_REF_PATTERN = /^[A-Za-z0-9][A-Za-z0-9._\/:@-]*$/
@Field static final String ENV_NAME_PATTERN = /^[A-Za-z_][A-Za-z0-9_]*$/
@Field static final List<String> RESERVED_ENV = ['HOME', 'MAVEN_OPTS', 'WORKSPACE', 'ISOLATED_IMAGE']
@Field static final List<String> PASSTHROUGH_ENV = [
    'BUILD_NUMBER', 'BUILD_ID', 'BUILD_URL', 'JOB_NAME', 'BRANCH_NAME',
    'CHANGE_ID', 'GIT_COMMIT', 'GIT_BRANCH'
]
@Field static final String RUN_DIR = '.isolated-run'

def call(Map args = [:]) {
    String command = args.command
    if (!command) {
        error('isolatedRun: command is required')
    }

    String image = args.image ?: defaultImage()
    if (!(image ==~ IMAGE_REF_PATTERN)) {
        error("isolatedRun: invalid image reference '${image}'")
    }

    Map extraEnv = args.env ?: [:]
    extraEnv.each { name, value ->
        String n = name.toString()
        if (!(n ==~ ENV_NAME_PATTERN) || RESERVED_ENV.contains(n)) {
            error("isolatedRun: environment variable name '${n}' is not allowed")
        }
        if (value.toString().contains('\n')) {
            error("isolatedRun: value of environment variable '${n}' must not contain newlines")
        }
    }

    List<String> envNames = PASSTHROUGH_ENV + extraEnv.keySet().collect { it.toString() }
    List<String> envBindings = extraEnv.collect { k, v -> "${k}=${v}".toString() }
    envBindings << "ISOLATED_IMAGE=${image}".toString()

    // Recreate the run dir so a symlink planted by an earlier hook cannot redirect these writes.
    sh "rm -rf ${RUN_DIR}"
    writeFile file: "${RUN_DIR}/command.sh", text: "set -e\n${command}\n"
    writeFile file: "${RUN_DIR}/env.list", text: envNames.join('\n') + '\n'

    try {
        withEnv(envBindings) {
            sh '''
                set -eu
                ws="$(pwd -P)"
                docker run --rm \
                    --user "$(id -u):$(id -g)" \
                    --cap-drop ALL \
                    --security-opt no-new-privileges \
                    --env-file "$ws/.isolated-run/env.list" \
                    -e HOME="$ws/.isolated-run/home" \
                    -e MAVEN_OPTS="-Dmaven.repo.local=$ws/.m2/repository" \
                    -e WORKSPACE="$ws" \
                    -v "$ws:$ws" \
                    -w "$ws" \
                    "$ISOLATED_IMAGE" \
                    sh -c 'if [ ! -f .isolated-run/command.sh ]; then echo "isolatedRun: workspace is not visible in the container; the Docker host must bind-mount the agent workspace at the same path" >&2; exit 125; fi; mkdir -p "$HOME"; exec sh .isolated-run/command.sh'
            '''
        }
    } finally {
        sh "rm -f ${RUN_DIR}/command.sh ${RUN_DIR}/env.list"
    }
}

// Builds (once per agent, cached by Dockerfile hash) the platform default image from
// resources/isolated-runner/Dockerfile and returns its tag.
def defaultImage() {
    def dockerfile = libraryResource 'isolated-runner/Dockerfile'
    sh "rm -rf ${RUN_DIR}"
    writeFile file: "${RUN_DIR}/Dockerfile", text: dockerfile
    return sh(
        script: '''
            set -eu
            tag="jenkins-shared-library/isolated-runner:$(sha256sum .isolated-run/Dockerfile | cut -c1-16)"
            if ! docker image inspect "$tag" >/dev/null 2>&1; then
                docker build -t "$tag" - < .isolated-run/Dockerfile >&2
            fi
            rm -f .isolated-run/Dockerfile
            echo "$tag"
        ''',
        returnStdout: true
    ).trim()
}
