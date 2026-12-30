import io.jenkins.plugins.orka.OrkaCloud
import jenkins.model.Jenkins

// Removes the agent template with the given label from an Orka cloud. Agents already provisioned from it stay.
//
// params: cloud, label

OrkaCloud cloud = Jenkins.get().clouds.getByName(params.cloud)
if (cloud == null) {
    throw new IllegalStateException("No cloud named ${params.cloud}")
}

def templates = cloud.templates.findAll { it.labelString != params.label }

OrkaCloud replacement = new OrkaCloud(cloud.name, cloud.credentialsId, cloud.endpoint, cloud.instanceCapSetting,
    cloud.timeout, cloud.httpTimeout, cloud.useJenkinsProxySettings, cloud.ignoreSSLErrors,
    cloud.noDelayProvisioning, cloud.mappings, templates)

Jenkins.get().clouds.replace(cloud, replacement)
Jenkins.get().save()

println 'IT_RESULT:' + groovy.json.JsonOutput.toJson([labels: templates.collect { it.labelString }])
