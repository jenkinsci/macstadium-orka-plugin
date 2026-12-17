package io.jenkins.plugins.orka;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;

import org.apache.commons.lang.StringUtils;
import org.junit.After;
import org.junit.Rule;
import org.junit.Test;
import org.jvnet.hudson.test.JenkinsRule;

import hudson.EnvVars;
import hudson.model.Descriptor.FormException;
import hudson.model.Label;
import hudson.model.Node.Mode;
import hudson.slaves.EnvironmentVariablesNodeProperty;
import hudson.slaves.NodeProperty;
import hudson.util.FormValidation;
import hudson.util.ListBoxModel;
import io.jenkins.plugins.orka.client.DeploymentResponse;
import io.jenkins.plugins.orka.client.EmulatorConfigResponse;
import io.jenkins.plugins.orka.client.EmulatorDeploymentResponse;
import io.jenkins.plugins.orka.client.HttpResponse;
import io.jenkins.plugins.orka.client.OrkaClient;
import io.jenkins.plugins.orka.client.OrkaEmulatorConfig;
import io.jenkins.plugins.orka.helpers.AdbKeyForwarding;
import io.jenkins.plugins.orka.helpers.FormValidator;
import io.jenkins.plugins.orka.helpers.OrkaClientFactory;
import jenkins.model.Jenkins;

public class AgentTemplateTest {
    private static final String ip = "127.0.0.1";
    private static final int sshPort = 2101;
    private static final String id = "vm-machine";
    private static final String adbPublicKey = "QAAAA" + StringUtils.repeat("A", 694) + "= jenkins@ci";
    private static final EmulatorConfigResponse clusterConfigs = new EmulatorConfigResponse(Arrays.asList(
            new OrkaEmulatorConfig("pixel9-api36", "android-36", "google_apis", "pixel_9"),
            new OrkaEmulatorConfig("pixel9-api36-play", "android-36", "google_apis_playstore", "pixel_9")), null);

    @Rule
    public JenkinsRule r = new JenkinsRule();

    @After
    public void resetFeatureFlag() {
        AdbKeyForwarding.setEnabled(false);
    }

    @Test
    public void when_provision_should_get_agents() throws IOException, FormException {
        AgentTemplate agentTemplate = this.getAgentTemplate();
        OrkaCloud cloud = this.getCloud();
        agentTemplate.setParent(cloud);

        OrkaProvisionedAgent provisionedAgent = agentTemplate.provision();

        assertEquals(agentTemplate.getLabelString(), provisionedAgent.getLabelString());
        assertEquals(agentTemplate.getMode(), provisionedAgent.getMode());
        assertEquals(agentTemplate.getNumExecutors(), provisionedAgent.getNumExecutors());
        assertEquals(agentTemplate.getRemoteFS(), provisionedAgent.getRemoteFS());
        assertEquals(agentTemplate.getVmCredentialsId(), provisionedAgent.getVmCredentialsId());
        assertEquals(ip, provisionedAgent.getHost());
        assertEquals(sshPort, provisionedAgent.getSshPort());
        assertEquals(id, provisionedAgent.getVmId());
        assertNull(provisionedAgent.getNodeProperties().get(EnvironmentVariablesNodeProperty.class));
        verify(cloud, never()).deployEmulator(any(), any(), any(), any(), any(), anyInt());
        verify(cloud, never()).getEmulator(any(), any());
        assertFalse(agentTemplate.getEmulatorBackoff().hasFailure());
    }

    @Test
    public void when_provision_with_emulators_should_attach_relay_variables() throws IOException, FormException {
        AgentTemplate agentTemplate = this.getAgentTemplate(Collections.singletonList(
                new EnvironmentVariablesNodeProperty(new EnvironmentVariablesNodeProperty.Entry("FOO", "bar"))));
        agentTemplate.setEmulators(Arrays.asList(new AndroidEmulatorTemplate("pixel9-api36"),
                new AndroidEmulatorTemplate("tablet-api35")));
        OrkaCloud cloud = this.getCloudWithRunningEmulators();
        agentTemplate.setParent(cloud);

        OrkaProvisionedAgent provisionedAgent = agentTemplate.provision();

        verify(cloud).deployEmulator(Constants.DEFAULT_NAMESPACE, id, "pixel9-api36", id + "-emu-1", null, 10);
        verify(cloud).deployEmulator(Constants.DEFAULT_NAMESPACE, id, "tablet-api35", id + "-emu-2", null, 10);

        List<EnvironmentVariablesNodeProperty> envProperties = provisionedAgent.getNodeProperties()
                .getAll(EnvironmentVariablesNodeProperty.class);
        assertEquals(1, envProperties.size());
        EnvVars env = envProperties.get(0).getEnvVars();
        assertEquals("bar", env.get("FOO"));
        assertEquals("2", env.get("ORKA_EMULATOR_COUNT"));
        assertEquals("192.168.64.1:15556", env.get("ORKA_EMULATOR_ADB"));
        assertEquals("192.168.64.1:15558", env.get("ORKA_EMULATOR_TABLET_API35_ADB"));

        // The template's own property must not pick up one agent's emulators.
        assertEquals(Collections.singleton("FOO"), agentTemplate.getNodeProperties()
                .get(EnvironmentVariablesNodeProperty.class).getEnvVars().keySet());
    }

    @Test
    public void when_key_forwarding_is_off_should_not_send_or_read_back_key() throws IOException, FormException {
        AgentTemplate agentTemplate = this.getAgentTemplate();
        agentTemplate.setEmulators(Collections.singletonList(new AndroidEmulatorTemplate("pixel9-api36-play")));
        agentTemplate.setAdbPublicKey(adbPublicKey);
        OrkaCloud cloud = this.getCloudWithRunningEmulators();
        agentTemplate.setParent(cloud);

        agentTemplate.provision();

        verify(cloud).deployEmulator(Constants.DEFAULT_NAMESPACE, id, "pixel9-api36-play", id + "-emu-1", null, 10);
        verify(cloud, never()).getEmulator(any(), any());
    }

    @Test
    public void when_key_forwarding_is_on_should_send_key_and_read_it_back() throws IOException, FormException {
        AdbKeyForwarding.setEnabled(true);
        AgentTemplate agentTemplate = this.getAgentTemplate();
        agentTemplate.setEmulators(Arrays.asList(new AndroidEmulatorTemplate("pixel9-api36-play"),
                new AndroidEmulatorTemplate("pixel9-api36")));
        agentTemplate.setAdbPublicKey(adbPublicKey);
        OrkaCloud cloud = this.getCloudWithRunningEmulators();
        when(cloud.getEmulator(any(), any())).thenAnswer(invocation -> this.getEmulatorWithKey(adbPublicKey));
        agentTemplate.setParent(cloud);

        agentTemplate.provision();

        verify(cloud).deployEmulator(Constants.DEFAULT_NAMESPACE, id, "pixel9-api36-play", id + "-emu-1",
                adbPublicKey, 10);
        verify(cloud).getEmulator(Constants.DEFAULT_NAMESPACE, id + "-emu-1");
        verify(cloud).getEmulator(Constants.DEFAULT_NAMESPACE, id + "-emu-2");
    }

    @Test
    public void when_key_forwarding_is_on_without_key_should_not_read_back() throws IOException, FormException {
        AdbKeyForwarding.setEnabled(true);
        AgentTemplate agentTemplate = this.getAgentTemplate();
        agentTemplate.setEmulators(Collections.singletonList(new AndroidEmulatorTemplate("pixel9-api36")));
        OrkaCloud cloud = this.getCloudWithRunningEmulators();
        agentTemplate.setParent(cloud);

        agentTemplate.provision();

        verify(cloud, never()).getEmulator(any(), any());
    }

    @Test
    public void when_cluster_drops_the_key_should_fail_and_delete_vm() throws IOException, FormException {
        AdbKeyForwarding.setEnabled(true);
        AgentTemplate agentTemplate = this.getAgentTemplate();
        agentTemplate.setEmulators(Arrays.asList(new AndroidEmulatorTemplate("pixel9-api36-play"),
                new AndroidEmulatorTemplate("pixel9-api36")));
        agentTemplate.setAdbPublicKey(adbPublicKey);
        OrkaCloud cloud = this.getCloudWithRunningEmulators();
        when(cloud.getEmulator(any(), any())).thenAnswer(invocation -> this.getEmulatorWithKey(null));
        agentTemplate.setParent(cloud);

        try {
            agentTemplate.provision();
            fail("Expected the provision to fail");
        } catch (IOException e) {
            assertTrue(e.getMessage().contains("need an Orka release with ADB key support"));
        }

        verify(cloud, times(1)).deployEmulator(any(), any(), any(), any(), any(), anyInt());
        verify(cloud).deleteFailedVM(id, Constants.DEFAULT_NAMESPACE);
        assertTrue(agentTemplate.getEmulatorBackoff().hasFailure());
    }

    @Test
    public void when_emulators_deploy_should_share_one_timeout() throws IOException, FormException {
        AtomicLong now = new AtomicLong(TimeUnit.DAYS.toMillis(1));
        AgentTemplate agentTemplate = this.getAgentTemplate();
        agentTemplate.setClock(now::get);
        agentTemplate.setEmulatorDeployTimeout(10);
        agentTemplate.setEmulators(Arrays.asList(new AndroidEmulatorTemplate("first"),
                new AndroidEmulatorTemplate("second"), new AndroidEmulatorTemplate("third")));
        OrkaCloud cloud = this.getCloud();
        // The first deploy takes six and a half minutes and the second three.
        when(cloud.deployEmulator(any(), any(), any(), any(), any(), anyInt())).thenAnswer(invocation -> {
            String config = invocation.getArgument(2);
            now.addAndGet("first".equals(config) ? TimeUnit.SECONDS.toMillis(390) : TimeUnit.MINUTES.toMillis(3));
            return new EmulatorDeploymentResponse(invocation.getArgument(3), "Running", "mini-arm-34",
                    "192.168.64.1", 15556, null);
        });
        agentTemplate.setParent(cloud);

        agentTemplate.provision();

        verify(cloud).deployEmulator(any(), any(), eq("first"), any(), any(), eq(10));
        verify(cloud).deployEmulator(any(), any(), eq("second"), any(), any(), eq(4));
        verify(cloud).deployEmulator(any(), any(), eq("third"), any(), any(), eq(1));
    }

    @Test
    public void when_timeout_runs_out_should_not_deploy_remaining_emulators() throws IOException, FormException {
        AtomicLong now = new AtomicLong(TimeUnit.DAYS.toMillis(1));
        AgentTemplate agentTemplate = this.getAgentTemplate();
        agentTemplate.setClock(now::get);
        agentTemplate.setEmulatorDeployTimeout(5);
        agentTemplate.setEmulators(Arrays.asList(new AndroidEmulatorTemplate("first"),
                new AndroidEmulatorTemplate("second")));
        OrkaCloud cloud = this.getCloud();
        when(cloud.deployEmulator(any(), any(), any(), any(), any(), anyInt())).thenAnswer(invocation -> {
            now.addAndGet(TimeUnit.MINUTES.toMillis(5));
            return new EmulatorDeploymentResponse(invocation.getArgument(3), "Running", "mini-arm-34",
                    "192.168.64.1", 15556, null);
        });
        agentTemplate.setParent(cloud);

        try {
            agentTemplate.provision();
            fail("Expected the provision to fail");
        } catch (IOException e) {
            assertTrue(e.getMessage().contains("5 minute emulator deploy timeout ran out"));
            assertTrue(e.getMessage().contains(id + "-emu-2"));
        }

        verify(cloud, times(1)).deployEmulator(any(), any(), any(), any(), any(), anyInt());
        verify(cloud).deleteFailedVM(id, Constants.DEFAULT_NAMESPACE);
    }

    @Test
    public void when_only_the_last_emulator_name_is_too_long_should_fail_before_deploying()
            throws IOException, FormException {
        // "-emu-9" still fits in 63 characters after a 57 character VM name, and "-emu-10" does not.
        String vmName = StringUtils.repeat("v", 57);
        AgentTemplate agentTemplate = this.getAgentTemplate();
        agentTemplate.setEmulators(Collections.nCopies(10, new AndroidEmulatorTemplate("pixel9-api36")));
        OrkaCloud cloud = this.getCloud();
        when(cloud.deployVM(any(), any(), any(), any(), any(), any(), any(), any(),
                any(), any(), any(), any(), any(), any(), any()))
                .thenReturn(new DeploymentResponse(ip, sshPort, vmName, null));
        agentTemplate.setParent(cloud);

        try {
            agentTemplate.provision();
            fail("Expected the provision to fail");
        } catch (IOException e) {
            assertTrue(e.getMessage().contains(vmName + "-emu-10"));
            assertTrue(e.getMessage().contains("longer than 63 characters"));
        }

        verify(cloud, never()).deployEmulator(any(), any(), any(), any(), any(), anyInt());
        verify(cloud).deleteFailedVM(vmName, Constants.DEFAULT_NAMESPACE);
    }

    @Test
    public void when_emulator_name_is_too_long_should_fail_before_deploying() throws IOException, FormException {
        String longVmName = StringUtils.repeat("v", 58);
        AgentTemplate agentTemplate = this.getAgentTemplate();
        agentTemplate.setEmulators(Collections.singletonList(new AndroidEmulatorTemplate("pixel9-api36")));
        OrkaCloud cloud = this.getCloud();
        when(cloud.deployVM(any(), any(), any(), any(), any(), any(), any(), any(),
                any(), any(), any(), any(), any(), any(), any()))
                .thenReturn(new DeploymentResponse(ip, sshPort, longVmName, null));
        agentTemplate.setParent(cloud);

        try {
            agentTemplate.provision();
            fail("Expected the provision to fail");
        } catch (IOException e) {
            assertTrue(e.getMessage().contains("longer than 63 characters"));
        }

        verify(cloud, never()).deployEmulator(any(), any(), any(), any(), any(), anyInt());
        verify(cloud).deleteFailedVM(longVmName, Constants.DEFAULT_NAMESPACE);
    }

    @Test
    public void when_emulator_deploy_fails_should_delete_vm() throws IOException, FormException {
        AgentTemplate agentTemplate = this.getAgentTemplate();
        agentTemplate.setEmulators(Collections.singletonList(new AndroidEmulatorTemplate("missing")));
        OrkaCloud cloud = this.getCloud();
        EmulatorDeploymentResponse failure = this.getFailedEmulatorDeployment("emulator config \"missing\" not found");
        when(cloud.deployEmulator(any(), any(), any(), any(), any(), anyInt())).thenReturn(failure);
        agentTemplate.setParent(cloud);

        try {
            agentTemplate.provision();
            fail("Expected the provision to fail");
        } catch (IOException e) {
            assertTrue(e.getMessage().contains("emulator config \"missing\" not found"));
        }

        // The failed VM was never a running instance, so the delete must not lower the running count.
        verify(cloud).deleteFailedVM(id, Constants.DEFAULT_NAMESPACE);
        verify(cloud, never()).deleteVM(any(), any());
    }

    @Test
    public void when_second_emulator_deploy_fails_should_delete_vm() throws IOException, FormException {
        AgentTemplate agentTemplate = this.getAgentTemplate();
        agentTemplate.setEmulators(Arrays.asList(new AndroidEmulatorTemplate("pixel9-api36"),
                new AndroidEmulatorTemplate("missing")));
        OrkaCloud cloud = this.getCloud();
        EmulatorDeploymentResponse failure = this.getFailedEmulatorDeployment("emulator config \"missing\" not found");
        when(cloud.deployEmulator(any(), any(), eq("pixel9-api36"), any(), any(), anyInt()))
                .thenReturn(new EmulatorDeploymentResponse(id + "-emu-1", "Running", "mini-arm-34", "192.168.64.1",
                        15556, null));
        when(cloud.deployEmulator(any(), any(), eq("missing"), any(), any(), anyInt())).thenReturn(failure);
        agentTemplate.setParent(cloud);

        try {
            agentTemplate.provision();
            fail("Expected the provision to fail");
        } catch (IOException e) {
            assertTrue(e.getMessage().contains(id + "-emu-2"));
        }

        // Deleting the VM also deletes the emulator that did start.
        verify(cloud).deleteFailedVM(id, Constants.DEFAULT_NAMESPACE);
        verify(cloud, never()).deleteVM(any(), any());
    }

    @Test
    public void when_emulator_has_no_relay_should_delete_vm() throws IOException, FormException {
        AgentTemplate agentTemplate = this.getAgentTemplate();
        agentTemplate.setEmulators(Collections.singletonList(new AndroidEmulatorTemplate("pixel9-api36")));
        OrkaCloud cloud = this.getCloud();
        when(cloud.deployEmulator(any(), any(), any(), any(), any(), anyInt()))
                .thenReturn(new EmulatorDeploymentResponse(id + "-emu-1", "Running", "mini-arm-34", null, 0, null));
        agentTemplate.setParent(cloud);

        try {
            agentTemplate.provision();
            fail("Expected the provision to fail");
        } catch (IOException e) {
            assertTrue(e.getMessage().contains("no ADB relay address"));
        }

        verify(cloud).deleteFailedVM(id, Constants.DEFAULT_NAMESPACE);
    }

    @Test
    public void when_emulator_deploys_fail_should_back_off_until_one_succeeds() throws IOException, FormException {
        AtomicLong now = new AtomicLong(TimeUnit.DAYS.toMillis(1));
        AgentTemplate agentTemplate = this.getAgentTemplate();
        agentTemplate.setClock(now::get);
        agentTemplate.setEmulators(Collections.singletonList(new AndroidEmulatorTemplate("pixel9-api36")));
        OrkaCloud cloud = this.getCloud();
        EmulatorDeploymentResponse failure = this.getFailedEmulatorDeployment("no node has capacity");
        when(cloud.deployEmulator(any(), any(), any(), any(), any(), anyInt())).thenReturn(failure);
        agentTemplate.setParent(cloud);

        this.provisionExpectingFailure(agentTemplate);
        assertTrue(agentTemplate.getEmulatorBackoff().isBackingOff());
        assertTrue(agentTemplate.getEmulatorBackoff().getLastFailure().contains("no node has capacity"));
        assertEquals(now.get() + TimeUnit.MINUTES.toMillis(1), agentTemplate.getEmulatorBackoff().getNextAttemptAt());

        now.addAndGet(TimeUnit.MINUTES.toMillis(1));
        assertFalse(agentTemplate.getEmulatorBackoff().isBackingOff());
        this.provisionExpectingFailure(agentTemplate);
        assertEquals(now.get() + TimeUnit.MINUTES.toMillis(2), agentTemplate.getEmulatorBackoff().getNextAttemptAt());

        now.addAndGet(TimeUnit.MINUTES.toMillis(2));
        when(cloud.deployEmulator(any(), any(), any(), any(), any(), anyInt())).thenReturn(
                new EmulatorDeploymentResponse(id + "-emu-1", "Running", "mini-arm-34", "192.168.64.1", 15556, null));
        agentTemplate.provision();
        assertFalse(agentTemplate.getEmulatorBackoff().hasFailure());
    }

    @Test
    public void when_the_api_rejects_the_emulator_should_wait_past_five_minutes() throws IOException, FormException {
        AtomicLong now = new AtomicLong(TimeUnit.DAYS.toMillis(1));
        AgentTemplate agentTemplate = this.getAgentTemplate();
        agentTemplate.setClock(now::get);
        agentTemplate.setEmulators(Collections.singletonList(new AndroidEmulatorTemplate("missing")));
        OrkaCloud cloud = this.getCloud();
        EmulatorDeploymentResponse failure = this.getFailedEmulatorDeployment("config \"missing\" not found", 404);
        when(cloud.deployEmulator(any(), any(), any(), any(), any(), anyInt())).thenReturn(failure);
        agentTemplate.setParent(cloud);

        assertEquals(Arrays.asList(1L, 2L, 4L, 8L, 16L), this.failProvisions(agentTemplate, now, 5));
    }

    @Test
    public void when_the_emulator_fails_to_start_should_wait_at_most_five_minutes()
            throws IOException, FormException {
        AtomicLong now = new AtomicLong(TimeUnit.DAYS.toMillis(1));
        AgentTemplate agentTemplate = this.getAgentTemplate();
        agentTemplate.setClock(now::get);
        agentTemplate.setEmulators(Collections.singletonList(new AndroidEmulatorTemplate("pixel9-api36")));
        OrkaCloud cloud = this.getCloud();
        EmulatorDeploymentResponse failure = this.getFailedEmulatorDeployment(
                "Internal error occurred: 0/3 nodes are available", 500);
        when(cloud.deployEmulator(any(), any(), any(), any(), any(), anyInt())).thenReturn(failure);
        agentTemplate.setParent(cloud);

        assertEquals(Arrays.asList(1L, 2L, 4L, 5L, 5L), this.failProvisions(agentTemplate, now, 5));
    }

    @Test
    public void when_the_emulator_timeout_runs_out_should_wait_at_most_five_minutes()
            throws IOException, FormException {
        AtomicLong now = new AtomicLong(TimeUnit.DAYS.toMillis(1));
        AgentTemplate agentTemplate = this.getAgentTemplate();
        agentTemplate.setClock(now::get);
        agentTemplate.setEmulatorDeployTimeout(5);
        agentTemplate.setEmulators(Arrays.asList(new AndroidEmulatorTemplate("first"),
                new AndroidEmulatorTemplate("second")));
        OrkaCloud cloud = this.getCloud();
        when(cloud.deployEmulator(any(), any(), any(), any(), any(), anyInt())).thenAnswer(invocation -> {
            now.addAndGet(TimeUnit.MINUTES.toMillis(5));
            return new EmulatorDeploymentResponse(invocation.getArgument(3), "Running", "mini-arm-34",
                    "192.168.64.1", 15556, null);
        });
        agentTemplate.setParent(cloud);

        assertEquals(Arrays.asList(1L, 2L, 4L, 5L, 5L), this.failProvisions(agentTemplate, now, 5));
    }

    @Test
    public void when_the_cluster_keeps_dropping_the_key_should_wait_past_five_minutes()
            throws IOException, FormException {
        AdbKeyForwarding.setEnabled(true);
        AtomicLong now = new AtomicLong(TimeUnit.DAYS.toMillis(1));
        AgentTemplate agentTemplate = this.getAgentTemplate();
        agentTemplate.setClock(now::get);
        agentTemplate.setEmulators(Collections.singletonList(new AndroidEmulatorTemplate("pixel9-api36-play")));
        agentTemplate.setAdbPublicKey(adbPublicKey);
        OrkaCloud cloud = this.getCloudWithRunningEmulators();
        when(cloud.getEmulator(any(), any())).thenAnswer(invocation -> this.getEmulatorWithKey(null));
        agentTemplate.setParent(cloud);

        assertEquals(Arrays.asList(1L, 2L, 4L, 8L), this.failProvisions(agentTemplate, now, 4));
    }

    @Test
    public void when_vm_deploy_fails_should_not_back_off() throws IOException, FormException {
        AgentTemplate agentTemplate = this.getAgentTemplate();
        agentTemplate.setEmulators(Collections.singletonList(new AndroidEmulatorTemplate("pixel9-api36")));
        OrkaCloud cloud = this.getCloud();
        when(cloud.deployVM(any(), any(), any(), any(), any(), any(), any(), any(),
                any(), any(), any(), any(), any(), any(), any())).thenThrow(new IOException("401"));
        agentTemplate.setParent(cloud);

        this.provisionExpectingFailure(agentTemplate);

        assertFalse(agentTemplate.getEmulatorBackoff().hasFailure());
    }

    @Test
    public void when_template_is_backing_off_cloud_should_not_provision() throws IOException {
        AgentTemplate agentTemplate = this.getAgentTemplate();
        OrkaCloud cloud = new OrkaCloud("cloud", "credentialsId", "endpoint", "2", 0, false, null,
                Collections.singletonList(agentTemplate));
        agentTemplate.getEmulatorBackoff().recordFailure(System.currentTimeMillis(), "no node has capacity", true);

        assertTrue(cloud.provision(Label.get("label"), 1).isEmpty());
        // Nothing was reserved for the skipped provision.
        assertEquals(2, cloud.getCapacityHandler().reserveCapacity(5, "test"));
    }

    @Test
    public void when_cloud_is_serialized_should_keep_emulator_settings() {
        AgentTemplate agentTemplate = this.getAgentTemplate();
        agentTemplate.setEmulators(Collections.singletonList(new AndroidEmulatorTemplate("pixel9-api36")));
        agentTemplate.setAdbPublicKey(adbPublicKey);
        agentTemplate.setEmulatorDeployTimeout(15);
        agentTemplate.getEmulatorBackoff().recordFailure(0, "failure", true);
        OrkaCloud cloud = new OrkaCloud("cloud", "credentialsId", "endpoint", null, 0, false, null,
                Collections.singletonList(agentTemplate));

        String xml = Jenkins.XSTREAM2.toXML(cloud);
        OrkaCloud reloaded = (OrkaCloud) Jenkins.XSTREAM2.fromXML(xml);
        AgentTemplate reloadedTemplate = reloaded.getTemplates().get(0);

        assertEquals("pixel9-api36", reloadedTemplate.getEmulators().get(0).getConfig());
        assertEquals(adbPublicKey, reloadedTemplate.getAdbPublicKey());
        assertEquals(15, reloadedTemplate.getEmulatorDeployTimeout());
        // Backoff state is not part of the saved configuration.
        assertFalse(xml.contains("Backoff"));
        assertFalse(reloadedTemplate.getEmulatorBackoff().hasFailure());
    }

    @Test
    public void when_loading_configuration_saved_by_2_11_should_load_unchanged() {
        String savedBy211 = "<io.jenkins.plugins.orka.OrkaCloud plugin=\"macstadium-orka@2.11\">"
                + "<name>orka</name><credentialsId>orka-token</credentialsId>"
                + "<endpoint>http://10.0.0.20</endpoint><instanceCap>3</instanceCap>"
                + "<instanceCapSetting>3</instanceCapSetting><timeout>600</timeout><httpTimeout>300</httpTimeout>"
                + "<useJenkinsProxySettings>false</useJenkinsProxySettings><ignoreSSLErrors>false</ignoreSSLErrors>"
                + "<noDelayProvisioning>true</noDelayProvisioning><mappings class=\"empty-list\"/><templates>"
                + "<io.jenkins.plugins.orka.AgentTemplate><vmCredentialsId>vm-ssh</vmCredentialsId>"
                + "<namePrefix>jenkins</namePrefix><image>sonoma-ci</image><cpu>3</cpu>"
                + "<namespace>orka-default</namespace><useNetBoost>true</useNetBoost>"
                + "<useLegacyIO>false</useLegacyIO><useGpuPassthrough>false</useGpuPassthrough>"
                + "<scheduler>default</scheduler><legacyConfigTagRequired>false</legacyConfigTagRequired>"
                + "<deploymentOption>orka3xOption</deploymentOption>"
                + "<orka3xInputMode>orka3xDirect</orka3xInputMode><numExecutors>1</numExecutors>"
                + "<mode>EXCLUSIVE</mode><remoteFS>/Users/admin</remoteFS><labelString>orka-mac</labelString>"
                + "<retentionStrategy class=\"io.jenkins.plugins.orka.IdleTimeCloudRetentionStrategy\">"
                + "<idleMinutes>30</idleMinutes></retentionStrategy><nodeProperties/>"
                + "<jvmOptions>-Xmx1g</jvmOptions><javaPath>/usr/bin/java</javaPath>"
                + "</io.jenkins.plugins.orka.AgentTemplate></templates></io.jenkins.plugins.orka.OrkaCloud>";

        OrkaCloud cloud = (OrkaCloud) Jenkins.XSTREAM2.fromXML(savedBy211);
        AgentTemplate template = cloud.getTemplates().get(0);

        assertEquals("jenkins", template.getNamePrefix());
        assertEquals("sonoma-ci", template.getImage());
        assertEquals("orka-mac", template.getLabelString());
        assertEquals("/usr/bin/java", template.getJavaPath());
        assertTrue(template.getEmulators().isEmpty());
        assertNull(template.getAdbPublicKey());
        assertFalse(template.getEmulatorBackoff().hasFailure());

        String savedAgain = Jenkins.XSTREAM2.toXML(cloud);
        assertFalse(savedAgain.contains("emulator"));
        assertFalse(savedAgain.contains("adbPublicKey"));
    }

    @Test
    public void when_template_has_no_emulator_settings_should_use_defaults() {
        AgentTemplate agentTemplate = this.getAgentTemplate();

        AgentTemplate reloaded = (AgentTemplate) Jenkins.XSTREAM2.fromXML(Jenkins.XSTREAM2.toXML(agentTemplate));

        assertTrue(reloaded.getEmulators().isEmpty());
        assertNull(reloaded.getAdbPublicKey());
        assertEquals(10, reloaded.getEmulatorDeployTimeout());
    }

    @Test
    public void when_checking_adb_public_key_should_accept_only_public_keys() {
        assertEquals(FormValidation.Kind.OK, FormValidator.doCheckAdbPublicKey("").kind);
        assertEquals(FormValidation.Kind.OK, FormValidator.doCheckAdbPublicKey(adbPublicKey).kind);
        assertEquals(FormValidation.Kind.OK, FormValidator.doCheckAdbPublicKey(" " + adbPublicKey + "\n").kind);
        assertEquals(FormValidation.Kind.OK,
                FormValidator.doCheckAdbPublicKey("QAAAA" + StringUtils.repeat("A", 694) + "=").kind);
        assertEquals(FormValidation.Kind.ERROR,
                FormValidator.doCheckAdbPublicKey("-----BEGIN PRIVATE KEY-----\nMIIE\n-----END PRIVATE KEY-----").kind);
        assertEquals(FormValidation.Kind.ERROR,
                FormValidator.doCheckAdbPublicKey("ssh-rsa AAAAB3NzaC1yc2E jenkins@ci").kind);
        assertEquals(FormValidation.Kind.ERROR,
                FormValidator.doCheckAdbPublicKey("QAAAA" + StringUtils.repeat("A", 693) + "= jenkins@ci").kind);
    }

    @Test
    public void when_key_forwarding_flag_changes_should_show_or_hide_the_key_field() {
        AgentTemplate.DescriptorImpl descriptor = (AgentTemplate.DescriptorImpl) r.jenkins
                .getDescriptorOrDie(AgentTemplate.class);

        assertFalse(descriptor.isAdbKeyForwardingEnabled());
        AdbKeyForwarding.setEnabled(true);
        assertTrue(descriptor.isAdbKeyForwardingEnabled());
    }

    @Test
    public void when_filling_emulator_configs_should_list_cluster_configs() throws IOException {
        OrkaClient client = mock(OrkaClient.class);
        when(client.getEmulatorConfigs()).thenReturn(new EmulatorConfigResponse(Arrays.asList(
                new OrkaEmulatorConfig("pixel9-api36", "android-36", "google_apis", "pixel_9"),
                new OrkaEmulatorConfig("tablet-api35", "android-35", "google_apis_playstore", null)), null));
        AndroidEmulatorTemplate.DescriptorImpl descriptor = this.getEmulatorDescriptor(client);

        ListBoxModel items = descriptor.doFillConfigItems(null, "endpoint", "credentials", false, false);

        assertEquals(Arrays.asList("pixel9-api36", "tablet-api35"),
                Arrays.asList(items.get(0).value, items.get(1).value));
        assertTrue(descriptor.doFillConfigItems(null, null, "credentials", false, false).isEmpty());
    }

    @Test
    public void when_filling_emulator_configs_fails_should_keep_the_saved_config() throws IOException {
        OrkaClient client = mock(OrkaClient.class);
        when(client.getEmulatorConfigs()).thenThrow(new IOException("Orka API is down"));
        AndroidEmulatorTemplate.DescriptorImpl descriptor = this.getEmulatorDescriptor(client);

        ListBoxModel items = descriptor.doFillConfigItems("pixel9-api36", "endpoint", "credentials", false, false);

        assertEquals(1, items.size());
        assertEquals("pixel9-api36", items.get(0).value);
        assertTrue(descriptor.doFillConfigItems(" ", "endpoint", "credentials", false, false).isEmpty());
    }

    @Test
    public void when_filling_emulator_configs_should_not_repeat_the_saved_config() throws IOException {
        OrkaClient client = mock(OrkaClient.class);
        when(client.getEmulatorConfigs()).thenReturn(new EmulatorConfigResponse(Arrays.asList(
                new OrkaEmulatorConfig("pixel9-api36", "android-36", "google_apis", "pixel_9")), null));
        AndroidEmulatorTemplate.DescriptorImpl descriptor = this.getEmulatorDescriptor(client);

        assertEquals(1, descriptor.doFillConfigItems("pixel9-api36", "endpoint", "credentials", false, false).size());
        ListBoxModel withRemoved = descriptor.doFillConfigItems("removed-config", "endpoint", "credentials", false,
                false);
        assertEquals(Arrays.asList("pixel9-api36", "removed-config"),
                Arrays.asList(withRemoved.get(0).value, withRemoved.get(1).value));
    }

    @Test
    public void when_checking_emulator_config_should_explain_an_empty_list() throws IOException {
        assertEquals(FormValidation.Kind.OK, this.checkEmulatorConfig("pixel9-api36", clusterConfigs).kind);
        assertEquals(FormValidation.Kind.OK, this.checkEmulatorConfig("", clusterConfigs).kind);

        FormValidation noConfigs = this.checkEmulatorConfig("", new EmulatorConfigResponse(null, null));
        assertEquals(FormValidation.Kind.ERROR, noConfigs.kind);
        assertTrue(noConfigs.getMessage().contains("orka3 emulator-config create"));

        EmulatorConfigResponse unsupported = mock(EmulatorConfigResponse.class);
        when(unsupported.isSuccessful()).thenReturn(false);
        when(unsupported.getMessage()).thenReturn("Android emulators require Orka 4.0.0 or later");
        FormValidation unsupportedCheck = this.checkEmulatorConfig("", unsupported);
        assertEquals(FormValidation.Kind.ERROR, unsupportedCheck.kind);
        assertTrue(unsupportedCheck.getMessage().contains("require Orka 4.0.0"));

        OrkaClient unreachable = mock(OrkaClient.class);
        when(unreachable.getEmulatorConfigs()).thenThrow(new IOException("Connection refused"));
        FormValidation unreachableCheck = this.getEmulatorDescriptor(unreachable).doCheckConfig("", null, null,
                "endpoint", "credentials", false, false);
        assertEquals(FormValidation.Kind.ERROR, unreachableCheck.kind);
        assertTrue(unreachableCheck.getMessage().contains("Connection refused"));

        // A config that is already chosen is not blamed for a lookup that fails.
        assertEquals(FormValidation.Kind.OK, this.getEmulatorDescriptor(unreachable).doCheckConfig("pixel9-api36",
                null, null, "endpoint", "credentials", false, false).kind);
        assertEquals(FormValidation.Kind.OK, this.checkEmulatorConfig("pixel9-api36", unsupported).kind);
    }

    @Test
    public void when_play_store_config_is_selected_should_warn_until_a_key_can_be_sent() throws IOException {
        FormValidation flagOff = this.checkEmulatorConfig("pixel9-api36-play", null, adbPublicKey, clusterConfigs);
        assertEquals(FormValidation.Kind.WARNING, flagOff.kind);
        assertTrue(flagOff.getMessage().contains("does not support yet"));
        assertEquals(FormValidation.Kind.OK, this.checkEmulatorConfig("pixel9-api36", clusterConfigs).kind);

        AdbKeyForwarding.setEnabled(true);

        FormValidation noKey = this.checkEmulatorConfig("pixel9-api36-play", null, " ", clusterConfigs);
        assertEquals(FormValidation.Kind.WARNING, noKey.kind);
        assertTrue(noKey.getMessage().contains("ADB Public Key"));
        assertEquals(FormValidation.Kind.OK,
                this.checkEmulatorConfig("pixel9-api36-play", null, adbPublicKey, clusterConfigs).kind);
        assertEquals(FormValidation.Kind.OK, this.checkEmulatorConfig("pixel9-api36", null, null, clusterConfigs).kind);
    }

    @Test
    public void when_name_prefix_is_too_long_for_emulator_names_should_report_an_error() throws IOException {
        assertEquals(FormValidation.Kind.OK, this.checkEmulatorConfig("pixel9-api36", StringUtils.repeat("p", 51),
                null, clusterConfigs).kind);

        FormValidation tooLong = this.checkEmulatorConfig("pixel9-api36", StringUtils.repeat("p", 52), null,
                clusterConfigs);
        assertEquals(FormValidation.Kind.ERROR, tooLong.kind);
        assertTrue(tooLong.getMessage().contains("at most 51"));
    }

    private void provisionExpectingFailure(AgentTemplate agentTemplate) throws FormException {
        try {
            agentTemplate.provision();
            fail("Expected the provision to fail");
        } catch (IOException e) {
            // Expected.
        }
    }

    // Fails the provision the given number of times, each as soon as the wait before it is over, and returns the
    // wait in minutes that followed each failure.
    private List<Long> failProvisions(AgentTemplate agentTemplate, AtomicLong now, int times) throws FormException {
        List<Long> waits = new ArrayList<>();
        for (int i = 0; i < times; i++) {
            this.provisionExpectingFailure(agentTemplate);
            long nextAttemptAt = agentTemplate.getEmulatorBackoff().getNextAttemptAt();
            waits.add(TimeUnit.MILLISECONDS.toMinutes(nextAttemptAt - now.get()));
            now.set(nextAttemptAt);
        }
        return waits;
    }

    private FormValidation checkEmulatorConfig(String value, EmulatorConfigResponse response) throws IOException {
        return this.checkEmulatorConfig(value, null, null, response);
    }

    private FormValidation checkEmulatorConfig(String value, String namePrefix, String key,
            EmulatorConfigResponse response) throws IOException {
        OrkaClient client = mock(OrkaClient.class);
        when(client.getEmulatorConfigs()).thenReturn(response);
        return this.getEmulatorDescriptor(client).doCheckConfig(value, namePrefix, key, "endpoint", "credentials",
                false, false);
    }

    private AndroidEmulatorTemplate.DescriptorImpl getEmulatorDescriptor(OrkaClient client) throws IOException {
        OrkaClientFactory clientFactory = mock(OrkaClientFactory.class);
        when(clientFactory.getOrkaClient(eq("endpoint"), eq("credentials"), anyBoolean(), anyBoolean()))
                .thenReturn(client);
        AndroidEmulatorTemplate.DescriptorImpl descriptor = (AndroidEmulatorTemplate.DescriptorImpl) r.jenkins
                .getDescriptorOrDie(AndroidEmulatorTemplate.class);
        descriptor.setClientFactory(clientFactory);
        return descriptor;
    }

    private EmulatorDeploymentResponse getFailedEmulatorDeployment(String message) {
        return this.getFailedEmulatorDeployment(message, 404);
    }

    private EmulatorDeploymentResponse getFailedEmulatorDeployment(String message, int httpCode) {
        EmulatorDeploymentResponse failure = mock(EmulatorDeploymentResponse.class);
        when(failure.isSuccessful()).thenReturn(false);
        when(failure.getHttpResponse()).thenReturn(new HttpResponse("{}", httpCode, false));
        when(failure.getMessage()).thenReturn(message);
        return failure;
    }

    private EmulatorDeploymentResponse getEmulatorWithKey(String key) {
        EmulatorDeploymentResponse emulator = mock(EmulatorDeploymentResponse.class);
        when(emulator.isSuccessful()).thenReturn(true);
        when(emulator.getAdbPublicKey()).thenReturn(key);
        return emulator;
    }

    private OrkaCloud getCloud() throws IOException {
        OrkaCloud cloud = mock(OrkaCloud.class);
        when(cloud.deployVM(any(), any(), any(), any(), any(), any(), any(), any(),
                any(), any(), any(), any(), any(), any(), any()))
                .thenReturn(new DeploymentResponse(ip, sshPort, id, null));
        when(cloud.getRealHost(anyString())).thenReturn(ip);
        return cloud;
    }

    private OrkaCloud getCloudWithRunningEmulators() throws IOException {
        OrkaCloud cloud = this.getCloud();
        when(cloud.deployEmulator(any(), any(), any(), any(), any(), anyInt())).thenAnswer(
                invocation -> new EmulatorDeploymentResponse(invocation.getArgument(3), "Running", "mini-arm-34",
                        "192.168.64.1", invocation.getArgument(3).toString().endsWith("1") ? 15556 : 15558, null));
        return cloud;
    }

    private AgentTemplate getAgentTemplate() {
        return this.getAgentTemplate(null);
    }

    private AgentTemplate getAgentTemplate(List<? extends NodeProperty<?>> nodeProperties) {
        return new AgentTemplate("vmCredentialsId", "orka3xOption", null, "baseImage", 12, null,
                Constants.DEFAULT_NAMESPACE, true, false, false, "default", null, null, null, null, null, false, 1500,
                2000, 100, null, null, 1, Mode.NORMAL, "remoteFS", "label", new IdleTimeCloudRetentionStrategy(5),
                nodeProperties, null, null);
    }
}
