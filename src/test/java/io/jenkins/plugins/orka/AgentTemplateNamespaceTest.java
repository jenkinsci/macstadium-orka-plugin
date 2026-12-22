package io.jenkins.plugins.orka;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotSame;

import java.util.Arrays;
import java.util.List;

import org.junit.ClassRule;
import org.junit.Test;
import org.jvnet.hudson.test.JenkinsRule;

import hudson.model.Node.Mode;

public class AgentTemplateNamespaceTest {
    private static final String customNamespace = "orka-jenkins";
    private static final String anotherNamespace = "orka-other";

    @ClassRule
    public static JenkinsRule r = new JenkinsRule();

    @Test
    public void when_template_has_namespace_should_return_it() {
        assertEquals(customNamespace, this.getAgentTemplate(customNamespace).getNamespace());
    }

    @Test
    public void when_cloud_config_roundtrip_should_keep_template_namespaces() throws Exception {
        OrkaCloud cloud = new OrkaCloud("namespace-roundtrip-cloud", "credentialsId", "endpoint", null, 0, false,
                null, Arrays.asList(this.getAgentTemplate(customNamespace), this.getAgentTemplate(anotherNamespace),
                        this.getAgentTemplate(Constants.DEFAULT_NAMESPACE)));
        r.jenkins.clouds.add(cloud);
        try {
            r.configRoundtrip();

            OrkaCloud reloaded = (OrkaCloud) r.jenkins.getCloud("namespace-roundtrip-cloud");
            List<? extends AgentTemplate> templates = reloaded.getTemplates();
            assertNotSame(cloud, reloaded);
            assertEquals(3, templates.size());
            assertEquals(customNamespace, templates.get(0).getNamespace());
            assertEquals(anotherNamespace, templates.get(1).getNamespace());
            assertEquals(Constants.DEFAULT_NAMESPACE, templates.get(2).getNamespace());
        } finally {
            r.jenkins.clouds.clear();
        }
    }

    private AgentTemplate getAgentTemplate(String namespace) {
        return new AgentTemplate("vmCredentialsId", "orka3xOption", null, "baseImage", 12, null, namespace, true,
                false, false, "default", null, null, null, null, null, false, 1500, 2000, 100, null, null, 1,
                Mode.NORMAL, "remoteFS", "label", new IdleTimeCloudRetentionStrategy(5), null, null, null);
    }
}
