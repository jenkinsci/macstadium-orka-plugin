import jenkins.model.Jenkins

// Counts the agents that the provisioner of a label has asked a cloud for and that have not joined yet.
//
// params: label

def label = Jenkins.get().getLabel(params.label)
int pending = label == null ? 0 : label.nodeProvisioner.pendingLaunches.size()

println 'IT_RESULT:' + groovy.json.JsonOutput.toJson([pending: pending])
