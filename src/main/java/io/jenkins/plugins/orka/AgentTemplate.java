package io.jenkins.plugins.orka;

import com.cloudbees.plugins.credentials.common.StandardCredentials;
import com.google.common.annotations.VisibleForTesting;

import hudson.Extension;
import hudson.RelativePath;
import hudson.Util;
import hudson.model.Describable;
import hudson.model.Descriptor;
import hudson.model.Descriptor.FormException;
import hudson.model.Label;
import hudson.model.Node.Mode;
import hudson.model.Saveable;
import hudson.model.labels.LabelAtom;
import hudson.slaves.EnvironmentVariablesNodeProperty;
import hudson.slaves.NodeProperty;
import hudson.slaves.NodePropertyDescriptor;
import hudson.slaves.RetentionStrategy;
import hudson.util.DescribableList;
import hudson.util.FormValidation;
import hudson.util.ListBoxModel;
import io.jenkins.plugins.orka.client.DeploymentResponse;
import io.jenkins.plugins.orka.client.EmulatorDeploymentResponse;
import io.jenkins.plugins.orka.helpers.AdbKeyForwarding;
import io.jenkins.plugins.orka.helpers.AndroidEmulatorEnvironment;
import io.jenkins.plugins.orka.helpers.CredentialsHelper;
import io.jenkins.plugins.orka.helpers.FormValidator;
import io.jenkins.plugins.orka.helpers.OrkaClientFactory;
import io.jenkins.plugins.orka.helpers.OrkaInfoHelper;
import io.jenkins.plugins.orka.helpers.OrkaRetentionStrategy;
import io.jenkins.plugins.orka.helpers.ProvisioningBackoff;
import io.jenkins.plugins.orka.helpers.Utils;
import io.jenkins.plugins.orka.helpers.VMNameGenerator;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import java.util.function.LongSupplier;
import java.util.logging.Logger;

import jenkins.model.Jenkins;

import org.apache.commons.lang.StringUtils;
import org.kohsuke.stapler.DataBoundConstructor;
import org.kohsuke.stapler.DataBoundSetter;
import org.kohsuke.stapler.QueryParameter;
import org.kohsuke.stapler.verb.POST;

public class AgentTemplate implements Describable<AgentTemplate> {
    private static final Logger logger = Logger.getLogger(AgentTemplate.class.getName());
    private static final String orka3xOption = "orka3xOption";
    private static final String orka2xOption = "orka2xOption";
    private static final String orka3xDirectOption = "orka3xDirect";
    private static final String orka3xVmConfigOption = "orka3xVmConfig";
    private static final int defaultEmulatorDeployTimeout = 10;
    private String vmCredentialsId;

    private String namePrefix;
    private String image;
    private Integer cpu;
    private String memory;
    private String namespace;
    private boolean useNetBoost;
    private boolean useLegacyIO;
    private boolean useGpuPassthrough;
    private String scheduler;
    private String config;
    private String tag;
    private Boolean tagRequired;
    private Integer displayWidth;
    private Integer displayHeight;
    private Integer displayDpi;

    private String legacyConfigScheduler;
    private String legacyConfigTag;
    private Boolean legacyConfigTagRequired;

    private String deploymentOption;
    private String orka3xInputMode;
    private String orka3xVmConfig;

    private int numExecutors;
    private Mode mode;
    private String remoteFS;
    private String labelString;

    private RetentionStrategy<?> retentionStrategy;

    private DescribableList<NodeProperty<?>, NodePropertyDescriptor> nodeProperties;
    private String jvmOptions;
    private String javaPath;

    private List<AndroidEmulatorTemplate> emulators;
    private String adbPublicKey;
    private Integer emulatorDeployTimeout;

    private transient OrkaCloud parent;
    private transient ProvisioningBackoff emulatorBackoff;
    private transient LongSupplier clock;

    private transient String vm;
    private transient String baseImage;
    private transient int numCPUs;
    private transient boolean createNewVMConfig;

    @Deprecated
    public AgentTemplate(String vmCredentialsId, String vm, boolean createNewVMConfig, String configName,
            String baseImage, int numCPUs, boolean useNetBoost, boolean useLegacyIO,boolean useGpuPassthrough, 
            int numExecutors,String remoteFS, Mode mode, String labelString, String namePrefix, 
            RetentionStrategy<?> retentionStrategy, OrkaVerificationStrategy verificationStrategy, 
            List<? extends NodeProperty<?>> nodeProperties, String jvmOptions, String scheduler, 
            String memory, boolean overwriteTag, String tag,Boolean tagRequired) {

        this(vmCredentialsId, createNewVMConfig ? orka3xOption : orka2xOption, namePrefix, baseImage, numCPUs, memory,
                Constants.DEFAULT_NAMESPACE, useNetBoost,
                useLegacyIO,
                useGpuPassthrough,
                scheduler,
                tag,
                tagRequired,
                vm,
                scheduler,
                tag,
                tagRequired,
                numExecutors, mode, remoteFS, labelString, retentionStrategy,
                nodeProperties, jvmOptions);
    }

    @Deprecated
    public AgentTemplate(String vmCredentialsId, String deploymentOption, String namePrefix, String image, 
            int cpu, String memory, String namespace, boolean useNetBoost, boolean useLegacyIO, 
            boolean useGpuPassthrough, String scheduler, String tag, Boolean tagRequired, 
            String config, String legacyConfigScheduler, String legacyConfigTag, 
            boolean legacyConfigTagRequired, int numExecutors, Mode mode, String remoteFS,
            String labelString, RetentionStrategy<?> retentionStrategy, 
            List<? extends NodeProperty<?>> nodeProperties, String jvmOptions) {

        this(vmCredentialsId, deploymentOption, namePrefix, image, cpu, memory, namespace, useNetBoost, useLegacyIO, 
            useGpuPassthrough, scheduler, tag, tagRequired, config, legacyConfigScheduler, legacyConfigTag, 
            legacyConfigTagRequired, null, null, null, numExecutors, mode, remoteFS, labelString, retentionStrategy, 
            nodeProperties, jvmOptions);
    }

    @Deprecated
    public AgentTemplate(String vmCredentialsId, String deploymentOption, String namePrefix, String image,
            int cpu, String memory, String namespace, boolean useNetBoost, boolean useLegacyIO,
            boolean useGpuPassthrough, String scheduler, String tag, Boolean tagRequired,
            String config, String legacyConfigScheduler, String legacyConfigTag,
            boolean legacyConfigTagRequired, Integer displayWidth, Integer displayHeight, Integer displayDpi,
            int numExecutors, Mode mode, String remoteFS,
            String labelString, RetentionStrategy<?> retentionStrategy,
            List<? extends NodeProperty<?>> nodeProperties, String jvmOptions) {

        this(vmCredentialsId, deploymentOption, namePrefix, image, cpu, memory, namespace, useNetBoost,
                useLegacyIO, useGpuPassthrough, scheduler, tag, tagRequired, config, legacyConfigScheduler,
                legacyConfigTag, legacyConfigTagRequired, displayWidth, displayHeight, displayDpi,
                null, null,
                numExecutors, mode, remoteFS, labelString, retentionStrategy, nodeProperties, jvmOptions);
    }

    @Deprecated
    public AgentTemplate(String vmCredentialsId, String deploymentOption, String namePrefix, String image,
            int cpu, String memory, String namespace, boolean useNetBoost, boolean useLegacyIO,
            boolean useGpuPassthrough, String scheduler, String tag, Boolean tagRequired,
            String config, String legacyConfigScheduler, String legacyConfigTag,
            boolean legacyConfigTagRequired, Integer displayWidth, Integer displayHeight, Integer displayDpi,
            String orka3xInputMode, String orka3xVmConfig,
            int numExecutors, Mode mode, String remoteFS,
            String labelString, RetentionStrategy<?> retentionStrategy,
            List<? extends NodeProperty<?>> nodeProperties, String jvmOptions) {

        this(vmCredentialsId, deploymentOption, namePrefix, image, cpu, memory, namespace, useNetBoost,
                useLegacyIO, useGpuPassthrough, scheduler, tag, tagRequired, config, legacyConfigScheduler,
                legacyConfigTag, legacyConfigTagRequired, displayWidth, displayHeight, displayDpi,
                orka3xInputMode, orka3xVmConfig,
                numExecutors, mode, remoteFS, labelString, retentionStrategy, nodeProperties, jvmOptions, null);
    }

    @DataBoundConstructor
    public AgentTemplate(String vmCredentialsId, String deploymentOption, String namePrefix, String image,
            int cpu, String memory, String namespace, boolean useNetBoost, boolean useLegacyIO,
            boolean useGpuPassthrough, String scheduler, String tag, Boolean tagRequired,
            String config, String legacyConfigScheduler, String legacyConfigTag,
            boolean legacyConfigTagRequired, Integer displayWidth, Integer displayHeight, Integer displayDpi,
            String orka3xInputMode, String orka3xVmConfig,
            int numExecutors, Mode mode, String remoteFS,
            String labelString, RetentionStrategy<?> retentionStrategy,
            List<? extends NodeProperty<?>> nodeProperties, String jvmOptions,
            String javaPath) {

        this.vmCredentialsId = vmCredentialsId;
        this.namePrefix = namePrefix;
        this.namespace = namespace;
        this.labelString = labelString;
        this.numExecutors = numExecutors;
        this.mode = mode;
        this.remoteFS = remoteFS;
        this.retentionStrategy = retentionStrategy;
        this.nodeProperties = new DescribableList<>(Saveable.NOOP, Util.fixNull(nodeProperties));
        this.jvmOptions = jvmOptions;
        this.javaPath = Util.fixEmptyAndTrim(javaPath);
        this.deploymentOption = deploymentOption;

        this.config = config;
        this.legacyConfigScheduler = legacyConfigScheduler;
        this.legacyConfigTag = legacyConfigTag;
        this.legacyConfigTagRequired = legacyConfigTagRequired;

        this.image = image;
        this.cpu = cpu;
        this.memory = memory;
        this.useNetBoost = useNetBoost;
        this.useLegacyIO = useLegacyIO;
        this.useGpuPassthrough = useGpuPassthrough;
        this.scheduler = scheduler;
        this.tag = tag;
        this.tagRequired = tagRequired;
        this.displayWidth = displayWidth;
        this.displayHeight = displayHeight;
        this.displayDpi = displayDpi;
        this.orka3xInputMode = orka3xInputMode;
        this.orka3xVmConfig = orka3xVmConfig;
    }

    public String getOrkaCredentialsId() {
        return this.parent.getCredentialsId();
    }

    public String getOrkaEndpoint() {
        return this.parent.getEndpoint();
    }

    public String getVmCredentialsId() {
        return this.vmCredentialsId;
    }

    public String getConfig() {
        return this.config;
    }

    public String getImage() {
        return this.image;
    }

    public Integer getCpu() {
        return this.cpu;
    }

    public String getMemory() {
        return this.memory;
    }

    public boolean isUseNetBoost() {
        return this.useNetBoost;
    }

    public boolean isUseLegacyIO() {
        return this.useLegacyIO;
    }

    public boolean isUseGpuPassthrough() {
        return this.useGpuPassthrough;
    }

    public String getScheduler() {
        return this.scheduler;
    }

    public Integer getDisplayWidth() {
        return this.displayWidth;
    }

    public Integer getDisplayHeight() {
        return this.displayHeight;
    }

    public Integer getDisplayDpi() {
        return this.displayDpi;
    }

    public String getTag() {
        return this.tag;
    }

    public Boolean getTagRequired() {
        return this.tagRequired;
    }

    public String getLabelString() {
        return this.labelString;
    }

    public Set<LabelAtom> getLabelSet() {
        return Label.parse(this.getLabelString());
    }

    public String getNamespace() {
        return this.namespace;
    }

    public String getNamePrefix() {
        return this.namePrefix;
    }

    public int getNumExecutors() {
        return this.numExecutors;
    }

    public Mode getMode() {
        return this.mode;
    }

    public String getRemoteFS() {
        return this.remoteFS;
    }

    public String getJvmOptions() {
        return this.jvmOptions;
    }

    public String getJavaPath() {
        return this.javaPath;
    }

    public String getDeploymentOption() {
        return this.deploymentOption;
    }

    public String getOrka3xInputMode() {
        return this.orka3xInputMode;
    }

    public String getOrka3xVmConfig() {
        return this.orka3xVmConfig;
    }

    public String getLegacyConfigScheduler() {
        return this.legacyConfigScheduler;
    }

    public String getLegacyConfigTag() {
        return this.legacyConfigTag;
    }

    public Boolean getLegacyConfigTagRequired() {
        return this.legacyConfigTagRequired;
    }

    public RetentionStrategy<?> getRetentionStrategy() {
        return this.retentionStrategy;
    }

    public DescribableList<NodeProperty<?>, NodePropertyDescriptor> getNodeProperties() {
        return Objects.requireNonNull(this.nodeProperties);
    }

    public List<AndroidEmulatorTemplate> getEmulators() {
        return this.emulators != null ? Collections.unmodifiableList(this.emulators) : Collections.emptyList();
    }

    @DataBoundSetter
    public void setEmulators(List<AndroidEmulatorTemplate> emulators) {
        this.emulators = emulators != null ? new ArrayList<>(emulators) : null;
    }

    public String getAdbPublicKey() {
        return this.adbPublicKey;
    }

    @DataBoundSetter
    public void setAdbPublicKey(String adbPublicKey) {
        this.adbPublicKey = Util.fixEmptyAndTrim(adbPublicKey);
    }

    public int getEmulatorDeployTimeout() {
        return this.emulatorDeployTimeout != null && this.emulatorDeployTimeout > 0 ? this.emulatorDeployTimeout
                : defaultEmulatorDeployTimeout;
    }

    @DataBoundSetter
    public void setEmulatorDeployTimeout(Integer emulatorDeployTimeout) {
        this.emulatorDeployTimeout = emulatorDeployTimeout;
    }

    public Descriptor<AgentTemplate> getDescriptor() {
        return Jenkins.get().getDescriptor(getClass());
    }

    public OrkaProvisionedAgent provision() throws IOException, FormException {
        long startedAt = this.currentTimeMillis();
        String name = VMNameGenerator.generateName(this.namePrefix);
        logger.fine("Deploying VM for label " + this.labelString + " with name " + name);

        DeploymentResponse response;
        try {
            response = this.deployVM(name);
        } catch (Exception e) {
            logger.warning("Exception while deploying VM with name " + name + ". Deleting VM.");
            this.parent.deleteFailedVM(name, this.namespace);
            throw e;
        }

        try {
            logger.fine("Result deploying VM with label " + this.labelString + " with name " + name + ":");
            logger.fine(response.toString());

            if (!response.isSuccessful()) {
                logger.warning("Deploying VM failed with: " + Utils.getErrorMessage(response));
                return null;
            }

            String host = this.parent.getRealHost(response.getIP());
            String vmId = response.getName();
            List<AndroidEmulatorEnvironment.Emulator> emulators = this.deployEmulatorsWithBackoff(vmId, startedAt);

            return new OrkaProvisionedAgent(this.parent.getDisplayName(), vmId, response.getIP(), host,
                    response.getSSH(), this.namespace, this.vmCredentialsId, this.numExecutors, this.remoteFS,
                    this.mode, this.labelString, this.retentionStrategy, this.getAgentNodeProperties(emulators),
                    this.jvmOptions, this.javaPath);
        } catch (Exception e) {
            logger.warning("Exception while creating provisioned agent. Deleting VM.");
            this.parent.deleteFailedVM(response.getName(), this.namespace);

            throw e;
        }
    }

    private DeploymentResponse deployVM(String name) throws IOException {
        if (StringUtils.equals(deploymentOption, orka2xOption)) {
            logger.fine("Using Orka 2x deployment");
            return this.parent.deployVM(this.namespace, this.namePrefix, this.config, null, null, 
                    null, this.legacyConfigScheduler, this.legacyConfigTag, 
                    this.legacyConfigTagRequired, this.useNetBoost, this.useLegacyIO, this.useGpuPassthrough);
        }
        if (StringUtils.equals(orka3xInputMode, orka3xVmConfigOption)) {
            logger.fine("Using Orka 3x deployment with VM config " + this.orka3xVmConfig);
            return this.parent.deployVM(this.namespace, name, this.orka3xVmConfig, null,
                    null, null, this.scheduler, this.tag, this.tagRequired,
                    this.useNetBoost, this.useLegacyIO, this.useGpuPassthrough,
                    this.displayWidth, this.displayHeight, this.displayDpi);
        }
        logger.fine("Using Orka 3x deployment for name " + name);
        return this.parent.deployVM(this.namespace, name, null, this.image,
                this.cpu, this.memory, this.scheduler, this.tag, this.tagRequired, this.useNetBoost,
                this.useLegacyIO, this.useGpuPassthrough, this.displayWidth, this.displayHeight, this.displayDpi);
    }

    // An emulator failure makes the template wait before it provisions again, so a config that cannot start does
    // not deploy and delete a VM on every provisioning cycle. A failure that may clear on its own, such as a node
    // short on capacity, gets a shorter longest wait, so builds do not sit in the queue long after it clears.
    private List<AndroidEmulatorEnvironment.Emulator> deployEmulatorsWithBackoff(String vmName, long startedAt)
            throws IOException {
        if (this.getEmulators().isEmpty()) {
            return Collections.emptyList();
        }

        try {
            List<AndroidEmulatorEnvironment.Emulator> deployed = this.deployEmulators(vmName);
            this.getEmulatorBackoff().recordSuccess();
            return deployed;
        } catch (IOException | RuntimeException e) {
            boolean permanent = e instanceof EmulatorDeployException && ((EmulatorDeployException) e).isPermanent();
            this.getEmulatorBackoff().recordFailure(startedAt, e.getMessage(), permanent);
            throw e;
        }
    }

    // Deploys the template's emulators one at a time, paired with the VM, within one timeout for all of them. A
    // failure throws, and the caller's VM delete cascades to every emulator already deployed, because the VM owns
    // them.
    private List<AndroidEmulatorEnvironment.Emulator> deployEmulators(String vmName) throws IOException {
        List<AndroidEmulatorEnvironment.Emulator> deployed = new ArrayList<>();
        List<AndroidEmulatorTemplate> templates = this.getEmulators();
        String key = AdbKeyForwarding.isEnabled() ? this.adbPublicKey : null;
        int timeoutMinutes = this.getEmulatorDeployTimeout();
        long deadline = this.currentTimeMillis() + TimeUnit.MINUTES.toMillis(timeoutMinutes);

        // The last name is the longest, so checking it first fails before any emulator is deployed.
        String lastName = AndroidEmulatorEnvironment.getEmulatorName(vmName, templates.size());
        if (lastName.length() > AndroidEmulatorEnvironment.MAX_NAME_LENGTH) {
            throw new EmulatorDeployException(String.format(
                    "Emulator name %s is longer than %d characters. Shorten the template's name prefix.",
                    lastName, AndroidEmulatorEnvironment.MAX_NAME_LENGTH), true);
        }

        for (int i = 0; i < templates.size(); i++) {
            String emulatorConfig = templates.get(i).getConfig();
            String emulatorName = AndroidEmulatorEnvironment.getEmulatorName(vmName, i + 1);

            long remainingMillis = deadline - this.currentTimeMillis();
            if (remainingMillis <= 0) {
                throw new EmulatorDeployException(String.format(
                        "The %d minute emulator deploy timeout ran out before emulator %s with config %s for VM %s "
                                + "could be deployed",
                        timeoutMinutes, emulatorName, emulatorConfig, vmName), false);
            }
            // The API takes whole minutes, so a deploy gets the minutes left rounded up. Rounding down would
            // turn a last half minute into zero, which the API reads as its own default.
            int remainingMinutes = (int) ((remainingMillis + TimeUnit.MINUTES.toMillis(1) - 1)
                    / TimeUnit.MINUTES.toMillis(1));
            logger.fine(String.format("Deploying emulator %s with config %s for VM %s with %d minutes left",
                    emulatorName, emulatorConfig, vmName, remainingMinutes));

            EmulatorDeploymentResponse response = this.parent.deployEmulator(this.namespace, vmName, emulatorConfig,
                    emulatorName, key, remainingMinutes);
            logger.fine(String.valueOf(response));

            if (!response.isSuccessful()) {
                throw new EmulatorDeployException(
                        String.format("Deploying emulator %s with config %s for VM %s failed with: %s", emulatorName,
                                emulatorConfig, vmName, Utils.getErrorMessage(response)),
                        EmulatorDeployException.isPermanentStatus(response.getHttpResponse().getCode()));
            }
            if (StringUtils.isBlank(response.getRelayIP()) || response.getRelayPort() == 0) {
                throw new EmulatorDeployException(String.format(
                        "Emulator %s for VM %s is running but has no ADB relay address", response.getName(), vmName),
                        false);
            }
            if (key != null) {
                this.verifyAdbPublicKey(response.getName(), vmName);
            }

            deployed.add(new AndroidEmulatorEnvironment.Emulator(response.getName(), emulatorConfig,
                    response.getRelayIP(), response.getRelayPort()));
        }

        return deployed;
    }

    // Clusters without adb key support accept a deploy with a key, drop the key and still report success. The
    // emulator then refuses every adb connection, so read it back and fail here, where the reason can be given.
    private void verifyAdbPublicKey(String emulatorName, String vmName) throws IOException {
        EmulatorDeploymentResponse emulator = this.parent.getEmulator(this.namespace, emulatorName);
        if (!emulator.isSuccessful()) {
            throw new EmulatorDeployException(
                    String.format("Reading back emulator %s for VM %s failed with: %s", emulatorName, vmName,
                            Utils.getErrorMessage(emulator)),
                    EmulatorDeployException.isPermanentStatus(emulator.getHttpResponse().getCode()));
        }
        if (StringUtils.isBlank(emulator.getAdbPublicKey())) {
            throw new EmulatorDeployException(
                    String.format("Emulator %s for VM %s did not keep the template's ADB public key. %s",
                            emulatorName, vmName, AndroidEmulatorEnvironment.ADB_KEY_UNSUPPORTED),
                    true);
        }
    }

    // The relay address is only routable from the node, so it is passed through without address mapping.
    private List<? extends NodeProperty<?>> getAgentNodeProperties(
            List<AndroidEmulatorEnvironment.Emulator> emulators) {
        if (emulators.isEmpty()) {
            return this.nodeProperties;
        }

        List<NodeProperty<?>> properties = new ArrayList<>();
        List<EnvironmentVariablesNodeProperty.Entry> entries = new ArrayList<>();
        for (NodeProperty<?> property : this.nodeProperties) {
            if (property instanceof EnvironmentVariablesNodeProperty) {
                ((EnvironmentVariablesNodeProperty) property).getEnvVars()
                        .forEach((key, value) -> entries.add(new EnvironmentVariablesNodeProperty.Entry(key, value)));
            } else {
                properties.add(property);
            }
        }
        for (Map.Entry<String, String> variable : AndroidEmulatorEnvironment.build(emulators).entrySet()) {
            entries.add(new EnvironmentVariablesNodeProperty.Entry(variable.getKey(), variable.getValue()));
        }
        properties.add(new EnvironmentVariablesNodeProperty(entries));

        return properties;
    }

    void setParent(OrkaCloud parent) {
        this.parent = parent;
    }

    // Kept in memory only: saving the cloud's configuration or restarting Jenkins starts each template afresh.
    public synchronized ProvisioningBackoff getEmulatorBackoff() {
        if (this.emulatorBackoff == null) {
            this.emulatorBackoff = new ProvisioningBackoff(this::currentTimeMillis);
        }
        return this.emulatorBackoff;
    }

    @VisibleForTesting
    void setClock(LongSupplier clock) {
        this.clock = clock;
    }

    private long currentTimeMillis() {
        return this.clock != null ? this.clock.getAsLong() : System.currentTimeMillis();
    }

    protected Object readResolve() {
        if (this.retentionStrategy == null) {
            this.retentionStrategy = new IdleTimeCloudRetentionStrategy(30);
        }
        if (this.nodeProperties == null) {
            this.nodeProperties = new DescribableList<>(Saveable.NOOP, Collections.emptyList());
        }
        if (StringUtils.isBlank(this.namespace)) {
            this.namespace = Constants.DEFAULT_NAMESPACE;
        }
        if (this.createNewVMConfig && StringUtils.isNotBlank(this.baseImage)) {
            this.image = this.baseImage;
            this.cpu = this.numCPUs;
        }
        if (!this.createNewVMConfig && StringUtils.isNotBlank(vm)) {
            this.config = this.vm;
            this.legacyConfigTagRequired = tagRequired;
            this.legacyConfigTag = tag;
            this.legacyConfigScheduler = scheduler;
            this.deploymentOption = orka2xOption;
        }
        if (StringUtils.isBlank(this.orka3xInputMode)) {
            this.orka3xInputMode = orka3xDirectOption;
        }

        return this;
    }

    @Extension
    public static final class DescriptorImpl extends Descriptor<AgentTemplate> {
        private OrkaClientFactory clientFactory = new OrkaClientFactory();
        private FormValidator formValidator = new FormValidator(this.clientFactory);
        private OrkaInfoHelper infoHelper = new OrkaInfoHelper(this.clientFactory);

        @VisibleForTesting
        void setclientFactory(OrkaClientFactory clientFactory) {
            this.clientFactory = clientFactory;
            this.formValidator = new FormValidator(this.clientFactory);
            this.infoHelper = new OrkaInfoHelper(this.clientFactory);
        }

        @POST
        public FormValidation doCheckImage(@QueryParameter String value,
                @QueryParameter @RelativePath("..") String endpoint,
                @QueryParameter @RelativePath("..") String credentialsId,
                @QueryParameter @RelativePath("..") Boolean useJenkinsProxySettings,
                @QueryParameter @RelativePath("..") Boolean ignoreSSLErrors) {
            return this.formValidator.doCheckImage(endpoint, credentialsId, useJenkinsProxySettings,
                    ignoreSSLErrors, value);
        }

        @POST
        public FormValidation doCheckMemory(@QueryParameter String value) {
            return this.formValidator.doCheckMemory(value);
        }

        @POST
        public FormValidation doCheckDisplayWidth(@QueryParameter String value) {
            return this.formValidator.doCheckDisplayWidth(value);
        }

        @POST
        public FormValidation doCheckDisplayHeight(@QueryParameter String value) {
            return this.formValidator.doCheckDisplayHeight(value);
        }

        @POST
        public FormValidation doCheckDisplayDpi(@QueryParameter String value) {
            return this.formValidator.doCheckDisplayDpi(value);
        }   

        public boolean isAdbKeyForwardingEnabled() {
            return AdbKeyForwarding.isEnabled();
        }

        @POST
        public FormValidation doCheckAdbPublicKey(@QueryParameter String value) {
            return FormValidator.doCheckAdbPublicKey(value);
        }

        @POST
        public FormValidation doCheckEmulatorDeployTimeout(@QueryParameter String value) {
            return FormValidator.doCheckEmulatorDeployTimeout(value);
        }

        @POST
        public FormValidation doCheckJavaPath(@QueryParameter String value) {
            return FormValidator.doCheckJavaPath(value);
        }

        @POST
        public FormValidation doCheckNumExecutors(@QueryParameter String value) {
            return FormValidation.validatePositiveInteger(value);
        }

        @POST
        public FormValidation doCheckNamespace(@QueryParameter @RelativePath("..") String endpoint,
                @QueryParameter @RelativePath("..") String credentialsId,
                @QueryParameter @RelativePath("..") Boolean useJenkinsProxySettings,
                @QueryParameter @RelativePath("..") Boolean ignoreSSLErrors, @QueryParameter String value) {
            return this.formValidator.doCheckNamespace(endpoint, credentialsId, useJenkinsProxySettings,
                    ignoreSSLErrors, value);
        }

        public ListBoxModel doFillVmCredentialsIdItems() {
            Jenkins.get().checkPermission(Jenkins.ADMINISTER);
            return CredentialsHelper.getCredentials(StandardCredentials.class);
        }

        public ListBoxModel doFillSchedulerItems() {
            return this.infoHelper.doFillSchedulerItems();
        }

        @POST
        public ListBoxModel doFillConfigItems(@QueryParameter @RelativePath("..") String endpoint,
                @QueryParameter @RelativePath("..") String credentialsId,
                @QueryParameter @RelativePath("..") Boolean useJenkinsProxySettings,
                @QueryParameter @RelativePath("..") Boolean ignoreSSLErrors) {

            Jenkins.get().checkPermission(Jenkins.ADMINISTER);
            return this.infoHelper.doFillVmItems(endpoint, credentialsId, useJenkinsProxySettings, ignoreSSLErrors);
        }

        public static List<Descriptor<RetentionStrategy<?>>> getRetentionStrategyDescriptors() {
            return OrkaRetentionStrategy.getRetentionStrategyDescriptors();
        }

        public List<NodePropertyDescriptor> getNodePropertyDescriptors() {
            return NodePropertyDescriptor.for_(NodeProperty.all(), OrkaProvisionedAgent.class);
        }

        public String getDefaultNamespace() {
            return Constants.DEFAULT_NAMESPACE;
        }

        public String getOrka2xOption() {
            return AgentTemplate.orka2xOption;
        }

        public String getOrka3xOption() {
            return AgentTemplate.orka3xOption;
        }

        public String getOrka3xDirectOption() {
            return AgentTemplate.orka3xDirectOption;
        }

        public String getOrka3xVmConfigOption() {
            return AgentTemplate.orka3xVmConfigOption;
        }

        @POST
        public ListBoxModel doFillOrka3xVmConfigItems(
                @QueryParameter @RelativePath("..") String endpoint,
                @QueryParameter @RelativePath("..") String credentialsId,
                @QueryParameter @RelativePath("..") Boolean useJenkinsProxySettings,
                @QueryParameter @RelativePath("..") Boolean ignoreSSLErrors) {
            Jenkins.get().checkPermission(Jenkins.ADMINISTER);
            return this.infoHelper.doFillVmItems(endpoint, credentialsId, useJenkinsProxySettings, ignoreSSLErrors);
        }
    }

    @Override
    public String toString() {
        return "AgentTemplate [namePrefix=" + namePrefix + ", image=" + image + ", cpu=" + cpu + ", memory=" + memory
                + ", namespace=" + namespace + ", useNetBoost=" + useNetBoost + ", useGpuPassthrough="
                + useGpuPassthrough + ", scheduler=" + scheduler + ", config=" + config + ", tag=" + tag
                + ", tagRequired=" + tagRequired + ", displayWidth=" + displayWidth + ", displayHeight=" + displayHeight
                + ", displayDpi=" + displayDpi + ", legacyConfigScheduler=" + legacyConfigScheduler
                + ", legacyConfigTag=" + legacyConfigTag + ", legacyConfigTagRequired=" + legacyConfigTagRequired
                + ", deploymentOption=" + deploymentOption + ", orka3xInputMode=" + orka3xInputMode
                + ", orka3xVmConfig=" + orka3xVmConfig + ", numExecutors=" + numExecutors + ", mode=" + mode
                + ", remoteFS=" + remoteFS + ", labelString=" + labelString + ", retentionStrategy=" + retentionStrategy
                + ", emulators=" + emulators + ", hasAdbPublicKey=" + (adbPublicKey != null)
                + ", emulatorDeployTimeout=" + emulatorDeployTimeout + "]";
    }
}
