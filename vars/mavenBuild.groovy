#!/usr/bin/env groovy

// Helper function to run Makefile hooks in an isolated per-job container
def runMakefileHook(String hookName, String buildImage) {
    // Check if the target exists in Makefile
    def hasTarget = sh(
        script: "grep -q '^${hookName}:' Makefile",
        returnStatus: true
    ) == 0
    
    if (hasTarget) {
        echo "Running ${hookName} hook from Makefile"
        isolatedRun(command: "make ${hookName}", image: buildImage)
    }
}

def call(Map config = [:]) {
    def gitUrl = config.gitUrl ?: ''
    def gitBranch = config.gitBranch ?: 'main'
    def mavenGoals = config.mavenGoals ?: 'clean package'
    def skipTests = config.skipTests ?: true
    def buildImage = config.buildImage // null = platform default image (JDK 17 + Maven + make)
    def cleanCache = config.cleanCache ?: true
    def customStages = config.customStages ?: [:] // Map of stage name to make target
    
    pipeline {
        agent any
        
        stages {
            stage('Setup Hooks') {
                steps {
                    script {
                        // Hooks run in an isolated container that provides make, so only the Makefile is required
                        env.MAKEFILE_EXISTS = fileExists('Makefile') ? 'true' : 'false'
                        
                        if (env.MAKEFILE_EXISTS == 'true') {
                            echo "Makefile detected. Hooks will be executed in an isolated container if targets exist."
                        }
                    }
                }
            }
            
            stage('Before Checkout') {
                when {
                    expression { env.MAKEFILE_EXISTS == 'true' }
                }
                steps {
                    script {
                        runMakefileHook('before-checkout', buildImage)
                    }
                }
            }
            
            stage('Checkout') {
                steps {
                    script {
                        echo "Checking out ${gitBranch} from ${gitUrl}"
                        git branch: gitBranch, url: gitUrl
                    }
                }
            }
            
            stage('After Checkout') {
                when {
                    expression { env.MAKEFILE_EXISTS == 'true' }
                }
                steps {
                    script {
                        runMakefileHook('after-checkout', buildImage)
                    }
                }
            }
            
            stage('Before Clean Cache') {
                when {
                    expression { cleanCache == true && env.MAKEFILE_EXISTS == 'true' }
                }
                steps {
                    script {
                        runMakefileHook('before-clean', buildImage)
                    }
                }
            }
            
            stage('Clean Cache') {
                when {
                    expression { cleanCache == true }
                }
                steps {
                    script {
                        echo "Cleaning build artifacts and per-job Maven cache"
                        // Runs in the isolated container so a planted symlink cannot reach host paths
                        isolatedRun(command: '''
                            # Remove target directory
                            if [ -d "target" ]; then
                                echo "Removing target directory..."
                                rm -rf target
                            fi
                            
                            # Remove this job's Maven repository to force fresh downloads
                            if [ -d ".m2/repository" ]; then
                                echo "Cleaning Maven cache..."
                                rm -rf .m2/repository
                            fi
                        ''', image: buildImage)
                    }
                }
            }
            
            stage('After Clean Cache') {
                when {
                    expression { cleanCache == true && env.MAKEFILE_EXISTS == 'true' }
                }
                steps {
                    script {
                        runMakefileHook('after-clean', buildImage)
                    }
                }
            }
            
            stage('Before Build') {
                when {
                    expression { env.MAKEFILE_EXISTS == 'true' }
                }
                steps {
                    script {
                        runMakefileHook('before-build', buildImage)
                    }
                }
            }
            
            stage('Build') {
                steps {
                    script {
                        def mvnCommand = "mvn -B"
                        if (skipTests) {
                            mvnCommand += " -DskipTests"
                        }
                        mvnCommand += " ${mavenGoals}"
                        
                        echo "Executing: ${mvnCommand}"
                        isolatedRun(command: mvnCommand, image: buildImage)
                    }
                }
            }
            
            stage('After Build') {
                when {
                    expression { env.MAKEFILE_EXISTS == 'true' }
                }
                steps {
                    script {
                        runMakefileHook('after-build', buildImage)
                    }
                }
            }
            
            stage('Before Archive') {
                when {
                    expression { env.MAKEFILE_EXISTS == 'true' }
                }
                steps {
                    script {
                        runMakefileHook('before-archive', buildImage)
                    }
                }
            }
            
            stage('Archive') {
                steps {
                    script {
                        echo "Archiving artifacts"
                        archiveArtifacts artifacts: '**/target/*.jar', allowEmptyArchive: true
                    }
                }
            }
            
            stage('After Archive') {
                when {
                    expression { env.MAKEFILE_EXISTS == 'true' }
                }
                steps {
                    script {
                        runMakefileHook('after-archive', buildImage)
                    }
                }
            }
        }
        
        post {
            success {
                echo "Build completed successfully!"
            }
            failure {
                echo "Build failed!"
            }
            always {
                cleanWs()
            }
        }
    }
}
