// End-to-End CI/CD Pipeline with DevSecOps
// Prerequisites on the Jenkins controller/agent (see README.md):
//   Plugins: Pipeline, Git, SonarQube Scanner, Docker Pipeline, Kubernetes CLI
//   Tools:   JDK 17, Maven 3.9, Docker, Trivy, kubectl (names below must match
//            Manage Jenkins -> Tools, or remove the `tools` block if preinstalled)
//   Credentials (IDs are placeholders - create these in Jenkins, never commit secrets):
//     nexus-credentials   Username/password for Nexus / container registry
//     sonar-token         Secret text: SonarQube analysis token
//     kubeconfig          Secret file: kubeconfig for the target cluster
pipeline {
    agent any

    tools {
        jdk 'jdk17'        // CHANGE_ME: name of your JDK 17 install in Jenkins Tools
        maven 'maven3'     // CHANGE_ME: name of your Maven install in Jenkins Tools
    }

    environment {
        APP_NAME      = 'devsecops-demo-app'
        // CHANGE_ME: your registry, e.g. localhost:8083 (Nexus docker repo)
        //            or docker.io/<your-username>
        REGISTRY      = 'CHANGE_ME_REGISTRY'
        IMAGE         = "${REGISTRY}/${APP_NAME}"
        IMAGE_TAG     = "${env.BUILD_NUMBER}"
        // CHANGE_ME: SonarQube server name configured in
        // Manage Jenkins -> System -> SonarQube servers
        SONAR_SERVER  = 'sonarqube'
        K8S_NAMESPACE = 'devsecops-demo'
    }

    options {
        timestamps()
        timeout(time: 30, unit: 'MINUTES')
        buildDiscarder(logRotator(numToKeepStr: '10'))
    }

    stages {
        stage('Checkout') {
            steps {
                checkout scm
            }
        }

        stage('Build') {
            steps {
                sh 'mvn -B clean package -DskipTests'
            }
        }

        stage('Test') {
            steps {
                sh 'mvn -B test'
            }
            post {
                always {
                    junit 'target/surefire-reports/*.xml'
                }
            }
        }

        stage('SonarQube Analysis') {
            steps {
                withSonarQubeEnv("${SONAR_SERVER}") {
                    withCredentials([string(credentialsId: 'sonar-token', variable: 'SONAR_TOKEN')]) {
                        sh '''
                            mvn -B sonar:sonar \
                              -Dsonar.projectKey=${APP_NAME} \
                              -Dsonar.token=${SONAR_TOKEN}
                        '''
                    }
                }
            }
        }

        stage('Quality Gate') {
            steps {
                // Requires the SonarQube webhook -> Jenkins (/sonarqube-webhook/)
                timeout(time: 5, unit: 'MINUTES') {
                    waitForQualityGate abortPipeline: true
                }
            }
        }

        stage('Docker Build') {
            steps {
                sh "docker build -t ${IMAGE}:${IMAGE_TAG} -t ${IMAGE}:latest ."
            }
        }

        stage('Trivy Scan') {
            steps {
                // Fail the build on fixable HIGH/CRITICAL vulnerabilities.
                // Remove --exit-code 1 (or lower severity) while you are learning.
                sh '''
                    trivy image --severity HIGH,CRITICAL --ignore-unfixed \
                        --exit-code 1 --format table ${IMAGE}:${IMAGE_TAG}
                '''
            }
        }

        stage('Push to Nexus / Registry') {
            steps {
                withCredentials([usernamePassword(
                        credentialsId: 'nexus-credentials',
                        usernameVariable: 'REGISTRY_USER',
                        passwordVariable: 'REGISTRY_PASS')]) {
                    sh '''
                        echo "${REGISTRY_PASS}" | docker login ${REGISTRY} \
                            -u "${REGISTRY_USER}" --password-stdin
                        docker push ${IMAGE}:${IMAGE_TAG}
                        docker push ${IMAGE}:latest
                        docker logout ${REGISTRY}
                    '''
                }
            }
        }

        stage('Deploy to Kubernetes') {
            steps {
                withCredentials([file(credentialsId: 'kubeconfig', variable: 'KUBECONFIG_FILE')]) {
                    sh '''
                        export KUBECONFIG=${KUBECONFIG_FILE}
                        kubectl create namespace ${K8S_NAMESPACE} \
                            --dry-run=client -o yaml | kubectl apply -f -
                        # Point the Deployment at the image built in this run.
                        sed -i "s|CHANGE_ME_REGISTRY/devsecops-demo-app:latest|${IMAGE}:${IMAGE_TAG}|" \
                            k8s/deployment.yaml
                        kubectl apply -n ${K8S_NAMESPACE} -f k8s/deployment.yaml
                        kubectl apply -n ${K8S_NAMESPACE} -f k8s/service.yaml
                        kubectl rollout status deployment/${APP_NAME} \
                            -n ${K8S_NAMESPACE} --timeout=120s
                    '''
                }
            }
        }
    }

    post {
        always {
            sh "docker rmi ${IMAGE}:${IMAGE_TAG} ${IMAGE}:latest || true"
        }
        success {
            echo "Pipeline succeeded: ${IMAGE}:${IMAGE_TAG} deployed to ${K8S_NAMESPACE}"
        }
        failure {
            echo 'Pipeline failed - check the stage logs above (tests, quality gate, or Trivy).'
        }
    }
}
