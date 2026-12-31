#!/usr/bin/env groovy

/**
 * Standard Pipeline for Platform Engineering
 * 
 * Platform engineers define the stages here.
 * App engineers can only customize via:
 * 1. Makefile targets (build, test, security-scan, package, deploy, etc.)
 * 2. Container images for each stage
 * 3. Simple configuration parameters
 */

// Only '-e NAME=VALUE' / '--env NAME=VALUE' are accepted; any other docker flag
// (--privileged, -u, -v, --mount, --cap-add, --pid, --network, ...) fails the pipeline.
def parseContainerArgs(String stageName, String containerArgs) {
    def containerEnv = [:]
    def tokens = containerArgs?.trim() ? (containerArgs.trim().split(/\s+/) as List) : []
    int i = 0
    while (i < tokens.size()) {
        String token = tokens[i]
        String assignment = null
        if (token == '-e' || token == '--env') {
            assignment = (i + 1 < tokens.size()) ? tokens[i + 1] : null
            i += 2
        } else if (token.startsWith('--env=')) {
            assignment = token.substring('--env='.length())
            i += 1
        } else {
            error("containerArgs for '${stageName}': '${token}' is not allowed; only '-e NAME=VALUE' is supported")
        }
        int eq = assignment ? assignment.indexOf('=') : -1
        if (eq <= 0) {
            error("containerArgs for '${stageName}': expected NAME=VALUE after '${token}'")
        }
        containerEnv[assignment.substring(0, eq)] = assignment.substring(eq + 1)
    }
    return containerEnv
}

// Run a Makefile target (if present) in an isolated per-job container
def runMakeTarget(String makeTarget, String image, Map containerEnv = [:]) {
    if (env.MAKEFILE_EXISTS != 'true') {
        return false
    }
    def hasTarget = sh(
        script: "grep -q '^${makeTarget}:' Makefile",
        returnStatus: true
    ) == 0
    if (!hasTarget) {
        return false
    }
    isolatedRun(command: "make ${makeTarget}", image: image, env: containerEnv)
    return true
}

// Execute a stage via its Makefile target in the stage's container (or the platform default image)
def executeStage(String stageName, String makeTarget, Map config) {
    def container = config.containers?.get(stageName) ?: config.buildImage
    def containerEnv = parseContainerArgs(stageName, config.containerArgs?.get(stageName) ?: '')
    
    echo "Running ${stageName} via Makefile target '${makeTarget}' in container: ${container ?: 'platform default'}"
    if (!runMakeTarget(makeTarget, container, containerEnv)) {
        echo "No '${makeTarget}' target in Makefile, skipping ${stageName}"
    }
}

def call(Map config = [:]) {
    // Required parameters
    def gitUrl = config.gitUrl ?: error("gitUrl is required")
    def gitBranch = config.gitBranch ?: 'main'
    
    // Optional: containers for each stage
    def containers = config.containers ?: [:]
    def containerArgs = config.containerArgs ?: [:]
    def buildImage = config.buildImage // null = platform default image (JDK 17 + Maven + make)
    
    // Fail fast on disallowed container flags
    containerArgs.each { stageName, args -> parseContainerArgs(stageName.toString(), args?.toString()) }
    
    pipeline {
        agent any
        
        stages {
            // PLATFORM STAGE 1: Setup
            stage('Setup') {
                steps {
                    script {
                        echo "=== Platform Pipeline Setup ==="
                        
                        // Check Makefile (make runs inside the isolated container, not on the agent)
                        env.MAKEFILE_EXISTS = fileExists('Makefile') ? 'true' : 'false'
                        
                        if (env.MAKEFILE_EXISTS == 'true') {
                            echo "✓ Makefile detected - targets run in isolated containers"
                        } else {
                            echo "⚠ No Makefile found - stages will be skipped"
                        }
                        
                        // Checkout code
                        echo "Checking out ${gitBranch} from ${gitUrl}"
                        git branch: gitBranch, url: gitUrl
                        
                        // Run post-checkout hook if exists
                        runMakeTarget('post-checkout', buildImage)
                    }
                }
            }
            
            // PLATFORM STAGE 2: Build
            stage('Build') {
                steps {
                    script {
                        echo "=== Build Stage ==="
                        executeStage('Build', 'build', config)
                    }
                }
            }
            
            // PLATFORM STAGE 3: Test
            stage('Test') {
                steps {
                    script {
                        echo "=== Test Stage ==="
                        executeStage('Test', 'test', config)
                    }
                }
            }
            
            // PLATFORM STAGE 4: Security Scan
            stage('Security Scan') {
                steps {
                    script {
                        echo "=== Security Scan Stage ==="
                        executeStage('Security', 'security-scan', config)
                    }
                }
            }
            
            // PLATFORM STAGE 5: Package
            stage('Package') {
                steps {
                    script {
                        echo "=== Package Stage ==="
                        executeStage('Package', 'package', config)
                        
                        // Archive artifacts
                        if (fileExists('target')) {
                            archiveArtifacts artifacts: '**/target/*.jar', allowEmptyArchive: true
                        }
                        if (fileExists('dist')) {
                            archiveArtifacts artifacts: 'dist/**/*', allowEmptyArchive: true
                        }
                    }
                }
            }
            
            // PLATFORM STAGE 6: Deploy (optional)
            stage('Deploy') {
                when {
                    expression { 
                        env.MAKEFILE_EXISTS == 'true' && 
                        sh(script: "grep -q '^deploy:' Makefile", returnStatus: true) == 0 
                    }
                }
                steps {
                    script {
                        echo "=== Deploy Stage ==="
                        executeStage('Deploy', 'deploy', config)
                    }
                }
            }
        }
        
        post {
            success {
                script {
                    echo "✓ Pipeline completed successfully!"
                    runMakeTarget('on-success', buildImage)
                }
            }
            failure {
                script {
                    echo "✗ Pipeline failed!"
                    runMakeTarget('on-failure', buildImage)
                }
            }
            always {
                script {
                    runMakeTarget('cleanup', buildImage)
                    cleanWs()
                }
            }
        }
    }
}
