import com.cloudbees.plugins.credentials.CredentialsScope
import com.cloudbees.plugins.credentials.SystemCredentialsProvider
import com.cloudbees.plugins.credentials.domains.Domain
import com.cloudbees.plugins.credentials.impl.UsernamePasswordCredentialsImpl
import hudson.security.FullControlOnceLoggedInAuthorizationStrategy
import hudson.security.HudsonPrivateSecurityRealm
import hudson.util.Secret
import io.jenkins.plugins.orka.OrkaCloud
import jenkins.model.Jenkins
import org.jenkinsci.plugins.plaincredentials.impl.StringCredentialsImpl

// Prepares a fresh Jenkins for the integration tests: an admin user, the Orka token and VM SSH credentials,
// and an Orka cloud with no agent templates. Each test adds the templates it needs through the script console.

Map<String, String> env = System.getenv()

String adminUser = env['JENKINS_USER'] ?: 'admin'
String adminPassword = env['JENKINS_PASSWORD'] ?: 'admin'
String orkaEndpoint = env['ORKA_ENDPOINT']
String orkaToken = env['ORKA_TOKEN']
boolean ignoreSSLErrors = (env['ORKA_IGNORE_SSL_ERRORS'] ?: 'false') in ['true', '1']
String sshUsername = env['VM_SSH_USER'] ?: 'admin'
String sshPassword = env['VM_SSH_PASSWORD'] ?: 'admin'

String cloudName = 'it-orka-cloud'
String orkaCredentialsId = 'it-orka-token'
String vmCredentialsId = 'it-vm-ssh'

if (!orkaEndpoint || !orkaToken) {
    throw new IllegalStateException('ORKA_ENDPOINT and ORKA_TOKEN must be set for the Jenkins container')
}

Jenkins jenkins = Jenkins.get()

if (jenkins.clouds.getByName(cloudName) != null) {
    println("Skipping setup: cloud ${cloudName} already exists.")
    return
}

HudsonPrivateSecurityRealm realm = new HudsonPrivateSecurityRealm(false)
realm.createAccount(adminUser, adminPassword)
jenkins.setSecurityRealm(realm)

FullControlOnceLoggedInAuthorizationStrategy authorization = new FullControlOnceLoggedInAuthorizationStrategy()
authorization.setAllowAnonymousRead(false)
jenkins.setAuthorizationStrategy(authorization)

// Builds must run on Orka agents only.
jenkins.setNumExecutors(0)

def store = SystemCredentialsProvider.getInstance().getStore()
store.addCredentials(Domain.global(), new StringCredentialsImpl(CredentialsScope.GLOBAL, orkaCredentialsId,
    'Orka service account token', Secret.fromString(orkaToken)))
store.addCredentials(Domain.global(), new UsernamePasswordCredentialsImpl(CredentialsScope.GLOBAL, vmCredentialsId,
    'VM SSH credentials', sshUsername, sshPassword))

OrkaCloud cloud = new OrkaCloud(
    cloudName,          // name
    orkaCredentialsId,  // credentialsId
    orkaEndpoint,       // endpoint
    '',                 // instanceCapSetting: no cap
    600,                // timeout, seconds
    300,                // httpTimeout, seconds
    false,              // useJenkinsProxySettings
    ignoreSSLErrors,    // ignoreSSLErrors
    true,               // noDelayProvisioning: provision as soon as a build is queued
    [],                 // mappings
    [])                 // templates

jenkins.clouds.add(cloud)
jenkins.save()

println("Created cloud ${cloudName} for ${orkaEndpoint}.")
