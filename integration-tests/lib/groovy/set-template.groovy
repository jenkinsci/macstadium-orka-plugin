import hudson.model.Node.Mode
import io.jenkins.plugins.orka.AgentTemplate
import io.jenkins.plugins.orka.AndroidEmulatorTemplate
import io.jenkins.plugins.orka.IdleTimeCloudRetentionStrategy
import io.jenkins.plugins.orka.OrkaCloud
import io.jenkins.plugins.orka.RunOnceCloudRetentionStrategy
import jenkins.model.Jenkins

// Adds an agent template to an Orka cloud, in place of any template with the same label. The cloud's template
// list is final, so the cloud is replaced by a copy. Every case uses its own label, which gives it a template
// with no failures recorded against it.
//
// params:
//   cloud, label, namePrefix, vmCredentialsId, namespace, image, cpu, memory, remoteFS, javaPath
//   retention               'idle' (default) or 'runOnce'
//   idleMinutes             default 30
//   emulators               emulator config names, default none
//   adbPublicKey            default none
//   emulatorDeployTimeout   minutes, default the plugin's

OrkaCloud cloud = Jenkins.get().clouds.getByName(params.cloud)
if (cloud == null) {
    throw new IllegalStateException("No cloud named ${params.cloud}")
}

int idleMinutes = (params.idleMinutes ?: 30) as int
def retention = params.retention == 'runOnce'
    ? new RunOnceCloudRetentionStrategy(idleMinutes)
    : new IdleTimeCloudRetentionStrategy(idleMinutes)

AgentTemplate template = new AgentTemplate(
    params.vmCredentialsId,     // vmCredentialsId
    'orka3xOption',             // deploymentOption
    params.namePrefix,          // namePrefix
    params.image,               // image
    params.cpu as int,          // cpu
    params.memory,              // memory
    params.namespace,           // namespace
    true,                       // useNetBoost, the form default
    false,                      // useLegacyIO
    false,                      // useGpuPassthrough
    null,                       // scheduler
    null,                       // tag
    false,                      // tagRequired
    null,                       // config
    null,                       // legacyConfigScheduler
    null,                       // legacyConfigTag
    false,                      // legacyConfigTagRequired
    null,                       // displayWidth
    null,                       // displayHeight
    null,                       // displayDpi
    'orka3xDirect',             // orka3xInputMode
    null,                       // orka3xVmConfig
    1,                          // numExecutors
    Mode.EXCLUSIVE,             // mode
    params.remoteFS,            // remoteFS
    params.label,               // labelString
    retention,                  // retentionStrategy
    [],                         // nodeProperties
    null,                       // jvmOptions
    params.javaPath ?: null)    // javaPath

if (params.emulators) {
    template.setEmulators(params.emulators.collect { new AndroidEmulatorTemplate(it) })
}
if (params.adbPublicKey) {
    template.setAdbPublicKey(params.adbPublicKey)
}
if (params.emulatorDeployTimeout) {
    template.setEmulatorDeployTimeout(params.emulatorDeployTimeout as int)
}

def templates = cloud.templates.findAll { it.labelString != params.label } + [template]

OrkaCloud replacement = new OrkaCloud(cloud.name, cloud.credentialsId, cloud.endpoint, cloud.instanceCapSetting,
    cloud.timeout, cloud.httpTimeout, cloud.useJenkinsProxySettings, cloud.ignoreSSLErrors,
    cloud.noDelayProvisioning, cloud.mappings, templates)

Jenkins.get().clouds.replace(cloud, replacement)
Jenkins.get().save()

println 'IT_RESULT:' + groovy.json.JsonOutput.toJson([labels: templates.collect { it.labelString }])
