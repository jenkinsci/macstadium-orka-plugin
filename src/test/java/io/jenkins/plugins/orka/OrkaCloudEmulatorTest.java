package io.jenkins.plugins.orka;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.io.IOException;
import java.util.Collections;
import java.util.List;

import org.junit.Rule;
import org.junit.Test;
import org.jvnet.hudson.test.JenkinsRule;
import org.mockito.ArgumentCaptor;

import hudson.model.AdministrativeMonitor;
import hudson.model.Node.Mode;
import io.jenkins.plugins.orka.client.DeletionResponse;
import io.jenkins.plugins.orka.client.EmulatorDeploymentResponse;
import io.jenkins.plugins.orka.client.OrkaClient;

public class OrkaCloudEmulatorTest {
    @Rule
    public JenkinsRule r = new JenkinsRule();

    @Test
    public void when_deleting_a_failed_vm_should_keep_the_running_count() throws IOException {
        OrkaClient client = this.getDeletingClient();
        OrkaCloud cloud = this.getCloudWithOneRunningInstance(client);

        cloud.deleteFailedVM("vm-abcde", Constants.DEFAULT_NAMESPACE);

        verify(client).deleteVM("vm-abcde", Constants.DEFAULT_NAMESPACE);
        // The cap is two and one instance is still running, so only one more fits.
        assertEquals(1, cloud.getCapacityHandler().reserveCapacity(5, "test"));
    }

    @Test
    public void when_deleting_an_agent_vm_should_lower_the_running_count() throws IOException {
        OrkaClient client = this.getDeletingClient();
        OrkaCloud cloud = this.getCloudWithOneRunningInstance(client);

        cloud.deleteVM("vm-abcde", Constants.DEFAULT_NAMESPACE);

        assertEquals(2, cloud.getCapacityHandler().reserveCapacity(5, "test"));
    }

    @Test
    public void when_deploying_an_emulator_http_timeout_should_outlast_the_deploy() throws IOException {
        OrkaClient client = mock(OrkaClient.class);
        when(client.deployEmulator(any(), any(), any(), any(), any(), any()))
                .thenReturn(new EmulatorDeploymentResponse("vm-abcde-emu-1", "Running", "node", "192.168.64.1",
                        15556, null));
        OrkaCloud cloud = this.getCloud(client, Collections.emptyList());

        cloud.deployEmulator(Constants.DEFAULT_NAMESPACE, "vm-abcde", "pixel9-api36", "vm-abcde-emu-1", null, 7);
        cloud.deployEmulator(Constants.DEFAULT_NAMESPACE, "vm-abcde", "pixel9-api36", "vm-abcde-emu-2", null, 1);

        verify(client).deployEmulator(Constants.DEFAULT_NAMESPACE, "vm-abcde", "pixel9-api36", "vm-abcde-emu-1",
                null, 7);
        ArgumentCaptor<Integer> httpTimeouts = ArgumentCaptor.forClass(Integer.class);
        verify(cloud, org.mockito.Mockito.times(2)).getClient(httpTimeouts.capture());
        assertTrue(httpTimeouts.getAllValues().get(0) > 7 * 60);
        // A short deploy still gets at least the cloud's HTTP timeout.
        assertEquals(cloud.getHttpTimeout(), httpTimeouts.getAllValues().get(1).intValue());
    }

    @Test
    public void when_a_template_failed_to_deploy_emulators_monitor_should_show_it() throws IOException {
        AgentTemplate template = new AgentTemplate("vmCredentialsId", "orka3xOption", null, "baseImage", 12, null,
                Constants.DEFAULT_NAMESPACE, true, false, false, "default", null, null, null, null, null, false, 1500,
                2000, 100, null, null, 1, Mode.NORMAL, "remoteFS", "orka-android",
                new IdleTimeCloudRetentionStrategy(5), null, null, null);
        OrkaCloud cloud = new OrkaCloud("lab", "credentialsId", "endpoint", "2", 0, false, null,
                Collections.singletonList(template));
        r.jenkins.clouds.add(cloud);
        EmulatorProvisioningMonitor monitor = AdministrativeMonitor.all().get(EmulatorProvisioningMonitor.class);

        assertFalse(monitor.isActivated());

        template.getEmulatorBackoff().recordFailure(System.currentTimeMillis(), "no node has capacity", true);

        assertTrue(monitor.isActivated());
        List<EmulatorProvisioningMonitor.Failure> failures = monitor.getFailures();
        assertEquals(1, failures.size());
        assertEquals("lab", failures.get(0).getCloudName());
        assertEquals("orka-android", failures.get(0).getLabel());
        assertEquals("no node has capacity", failures.get(0).getMessage());
        assertEquals(1, failures.get(0).getCount());
        assertTrue(failures.get(0).isBackingOff());

        template.getEmulatorBackoff().recordSuccess();

        assertFalse(monitor.isActivated());
    }

    private OrkaClient getDeletingClient() throws IOException {
        OrkaClient client = mock(OrkaClient.class);
        when(client.deleteVM(any(), any())).thenReturn(new DeletionResponse(null));
        return client;
    }

    private OrkaCloud getCloudWithOneRunningInstance(OrkaClient client) throws IOException {
        OrkaCloud cloud = this.getCloud(client, Collections.emptyList());
        assertEquals(1, cloud.getCapacityHandler().reserveCapacity(1, "test"));
        cloud.getCapacityHandler().addRunningInstance();
        return cloud;
    }

    private OrkaCloud getCloud(OrkaClient client, List<AgentTemplate> templates) throws IOException {
        OrkaCloud cloud = spy(new OrkaCloud("cloud", "credentialsId", "endpoint", "2", 0, false, null, templates));
        doReturn(client).when(cloud).getClient(anyInt());
        return cloud;
    }
}
