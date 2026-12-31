#!/usr/bin/env groovy

/**
 * Makefile-Based Pipeline
 * 
 * MANDATORY STAGES: Use Makefiles from shared library repo (platform controlled)
 * OPTIONAL HOOKS: Use Makefiles from app repo (before-* and after-* targets)
 * 
 * Platform engineers control: Makefile in shared library
 * App engineers control: before-build, after-build, etc. in app repo Makefile
 */

// Helper to run an app Makefile hook in an isolated per-job container
def runAppHook(String target, String buildImage) {
    isolatedRun(command: "make ${target}", image: buildImage)
}

// Helper to run platform stage from shared library Makefile in an isolated per-job container
def runPlatformStage(String stageName, String buildImage) {
    // Load Makefile from shared library resources
    def makefileContent = libraryResource "stages/${stageName.toLowerCase()}/Makefile"
    
    // Write to temporary file (remove first so a symlink from the app repo cannot redirect the write)
    sh "rm -f .platform-${stageName}.mk"
    writeFile file: ".platform-${stageName}.mk", text: makefileContent
    
    // Execute
    isolatedRun(command: "make -f .platform-${stageName}.mk run", image: buildImage)
    
    // Cleanup
    sh "rm -f .platform-${stageName}.mk"
}

def call(Map config = [:]) {
    // Required parameters
    def gitUrl = config.gitUrl ?: error("gitUrl is required")
    def gitBranch = config.gitBranch ?: 'main'
    
    // Optional: image for hooks and platform stages (needs make + toolchain); null = platform default
    def buildImage = config.buildImage
    
    pipeline {
        agent any
        
        stages {
            stage('Setup') {
                steps {
                    script {
                        echo "=== Makefile-Based Pipeline Setup ==="
                        
                        // Checkout application code
                        echo "Checking out ${gitBranch} from ${gitUrl}"
                        git branch: gitBranch, url: gitUrl
                        
                        // Check if app has Makefile for hooks
                        env.APP_MAKEFILE_EXISTS = fileExists('Makefile') ? 'true' : 'false'
                        
                        if (env.APP_MAKEFILE_EXISTS == 'true') {
                            echo "✓ App Makefile found - before/after hooks available"
                        } else {
                            echo "ℹ No app Makefile - no before/after hooks"
                        }
                    }
                }
            }
            
            stage('Before Build') {
                when {
                    expression { 
                        env.APP_MAKEFILE_EXISTS == 'true' &&
                        sh(script: 'grep -q "^before-build:" Makefile', returnStatus: true) == 0
                    }
                }
                steps {
                    script {
                        echo "=== Before Build Hook (App) ==="
                        runAppHook('before-build', buildImage)
                    }
                }
            }
            
            stage('Build') {
                steps {
                    script {
                        echo "=== Build Stage (Platform Mandatory) ==="
                        runPlatformStage('Build', buildImage)
                    }
                }
            }
            
            stage('After Build') {
                when {
                    expression { 
                        env.APP_MAKEFILE_EXISTS == 'true' &&
                        sh(script: 'grep -q "^after-build:" Makefile', returnStatus: true) == 0
                    }
                }
                steps {
                    script {
                        echo "=== After Build Hook (App) ==="
                        runAppHook('after-build', buildImage)
                    }
                }
            }
            
            stage('Before Test') {
                when {
                    expression { 
                        env.APP_MAKEFILE_EXISTS == 'true' &&
                        sh(script: 'grep -q "^before-test:" Makefile', returnStatus: true) == 0
                    }
                }
                steps {
                    script {
                        echo "=== Before Test Hook (App) ==="
                        runAppHook('before-test', buildImage)
                    }
                }
            }
            
            stage('Test') {
                steps {
                    script {
                        echo "=== Test Stage (Platform Mandatory) ==="
                        runPlatformStage('Test', buildImage)
                    }
                }
            }
            
            stage('After Test') {
                when {
                    expression { 
                        env.APP_MAKEFILE_EXISTS == 'true' &&
                        sh(script: 'grep -q "^after-test:" Makefile', returnStatus: true) == 0
                    }
                }
                steps {
                    script {
                        echo "=== After Test Hook (App) ==="
                        runAppHook('after-test', buildImage)
                    }
                }
            }
            
            stage('Before Security') {
                when {
                    expression { 
                        env.APP_MAKEFILE_EXISTS == 'true' &&
                        sh(script: 'grep -q "^before-security:" Makefile', returnStatus: true) == 0
                    }
                }
                steps {
                    script {
                        echo "=== Before Security Hook (App) ==="
                        runAppHook('before-security', buildImage)
                    }
                }
            }
            
            stage('Security Scan') {
                steps {
                    script {
                        echo "=== Security Scan Stage (Platform Mandatory) ==="
                        runPlatformStage('Security', buildImage)
                    }
                }
            }
            
            stage('After Security') {
                when {
                    expression { 
                        env.APP_MAKEFILE_EXISTS == 'true' &&
                        sh(script: 'grep -q "^after-security:" Makefile', returnStatus: true) == 0
                    }
                }
                steps {
                    script {
                        echo "=== After Security Hook (App) ==="
                        runAppHook('after-security', buildImage)
                    }
                }
            }
            
            stage('Before Package') {
                when {
                    expression { 
                        env.APP_MAKEFILE_EXISTS == 'true' &&
                        sh(script: 'grep -q "^before-package:" Makefile', returnStatus: true) == 0
                    }
                }
                steps {
                    script {
                        echo "=== Before Package Hook (App) ==="
                        runAppHook('before-package', buildImage)
                    }
                }
            }
            
            stage('Package') {
                steps {
                    script {
                        echo "=== Package Stage (Platform Mandatory) ==="
                        runPlatformStage('Package', buildImage)
                    }
                }
            }
            
            stage('After Package') {
                when {
                    expression { 
                        env.APP_MAKEFILE_EXISTS == 'true' &&
                        sh(script: 'grep -q "^after-package:" Makefile', returnStatus: true) == 0
                    }
                }
                steps {
                    script {
                        echo "=== After Package Hook (App) ==="
                        runAppHook('after-package', buildImage)
                    }
                }
            }
            
            stage('Archive') {
                steps {
                    script {
                        echo "=== Archiving Artifacts ==="
                        // Archive common artifact patterns
                        if (fileExists('target')) {
                            archiveArtifacts artifacts: '**/target/*.jar', allowEmptyArchive: true
                            archiveArtifacts artifacts: '**/target/*.war', allowEmptyArchive: true
                        }
                        if (fileExists('build/libs')) {
                            archiveArtifacts artifacts: 'build/libs/*.jar', allowEmptyArchive: true
                        }
                        if (fileExists('dist')) {
                            archiveArtifacts artifacts: 'dist/**/*', allowEmptyArchive: true
                        }
                    }
                }
            }
        }
        
        post {
            success {
                script {
                    echo "✓ Pipeline completed successfully!"
                }
            }
            failure {
                script {
                    echo "✗ Pipeline failed!"
                }
            }
            always {
                script {
                    cleanWs()
                }
            }
        }
    }
}
