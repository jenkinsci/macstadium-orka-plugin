import jenkins.model.Jenkins

// Reports the settings an agent got from its template.
//
// params: name

def node = Jenkins.get().getNode(params.name)
if (node == null) {
    throw new IllegalStateException("No agent named ${params.name}")
}

println 'IT_RESULT:' + groovy.json.JsonOutput.toJson([
    numExecutors     : node.numExecutors,
    remoteFS         : node.remoteFS,
    mode             : node.mode.name(),
    labelString      : node.labelString,
    retentionStrategy: node.retentionStrategy.class.simpleName,
    idleMinutes      : node.retentionStrategy.idleMinutes,
    namespace        : node.namespace,
])
