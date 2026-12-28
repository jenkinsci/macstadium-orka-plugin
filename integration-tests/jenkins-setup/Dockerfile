ARG JENKINS_TAG=2.580.3-lts-jdk21
FROM jenkins/jenkins:${JENKINS_TAG}

# Skip the setup wizard. init-cloud.groovy creates the admin user.
ENV JAVA_OPTS="-Djenkins.install.runSetupWizard=false"

COPY plugins.txt /usr/share/jenkins/ref/plugins.txt
RUN jenkins-plugin-cli --plugin-file /usr/share/jenkins/ref/plugins.txt

# The plugin under test, built from this repository by start-jenkins.sh. Jenkins copies it into its home on
# start.
COPY macstadium-orka.hpi /usr/share/jenkins/ref/plugins/macstadium-orka.jpi

COPY init-cloud.groovy /usr/share/jenkins/ref/init.groovy.d/init-cloud.groovy
