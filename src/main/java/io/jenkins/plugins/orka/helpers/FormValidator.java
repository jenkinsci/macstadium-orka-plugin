package io.jenkins.plugins.orka.helpers;

import hudson.util.FormValidation;
import io.jenkins.plugins.orka.client.EmulatorConfigResponse;
import io.jenkins.plugins.orka.client.HealthCheckResponse;
import io.jenkins.plugins.orka.client.NodeResponse;
import io.jenkins.plugins.orka.client.OrkaClient;
import io.jenkins.plugins.orka.helpers.ImageRegexOCI;

import java.io.IOException;
import java.util.logging.Level;
import java.util.logging.Logger;
import java.util.regex.Pattern;

import jenkins.model.Jenkins;

import org.apache.commons.lang.StringUtils;

public class FormValidator {

    private static String InvalidImageError = 
            "Invalid image name. Image must be an OCI reference or present on Orka SAN Storage.";

    private static final Logger logger = Logger.getLogger(FormValidator.class.getName());
    private static final int minDisplayWidth = 320;
    private static final int maxDisplayWidth = 3840;
    private static final int minDisplayHeight = 480;
    private static final int maxDisplayHeight = 2160;
    private static final int minDisplayDpi = 60;
    private static final int maxDisplayDpi = 320;
    // Mirrors the AndroidEmulatorInstance CRD's validation of spec.adbPublicKey.
    private static final int maxAdbPublicKeyLength = 1024;
    private static final Pattern adbPublicKeyPattern = Pattern
            .compile("^QAAAA[A-Za-z0-9+/]{694}=( [A-Za-z0-9@._+-]{1,256})?$");

    private OrkaClientFactory clientFactory;

    public FormValidator(OrkaClientFactory clientFactory) {
        this.clientFactory = clientFactory;
    }

    public FormValidation doCheckConfigName(String configName, String orkaEndpoint, String orkaCredentialsId,
            boolean useJenkinsProxySettings, boolean ignoreSSLErrors, boolean createNewVMConfig) {
        Jenkins.get().checkPermission(Jenkins.ADMINISTER);

        if (createNewVMConfig) {
            try {
                if (StringUtils.isNotBlank(orkaEndpoint) && orkaCredentialsId != null) {
                    OrkaClient client = this.clientFactory.getOrkaClient(orkaEndpoint,
                            orkaCredentialsId, useJenkinsProxySettings, ignoreSSLErrors);
                    boolean alreadyInUse = client.getVMConfigs().getConfigs().stream()
                            .anyMatch(vmc -> vmc.getName().equalsIgnoreCase(configName));
                    if (alreadyInUse) {
                        return FormValidation.error("Configuration name is already in use");
                    }
                }
            } catch (Exception e) {
                logger.log(Level.WARNING, "Exception in doCheckConfigName", e);
            }
        }

        return FormValidation.ok();
    }

    public FormValidation doCheckImage(String orkaEndpoint, String orkaCredentialsId,
            boolean useJenkinsProxySettings, boolean ignoreSSLErrors, String image) {
        Jenkins.get().checkPermission(Jenkins.ADMINISTER);

        try {
            if (StringUtils.isBlank(image)) {
                return FormValidation.ok();
            }

            if (ImageRegexOCI.isValidOCI(image)) {
                return FormValidation.ok();
            }

            if (StringUtils.isNotBlank(orkaEndpoint) && orkaCredentialsId != null) {
                OrkaClient client = this.clientFactory.getOrkaClient(orkaEndpoint,
                        orkaCredentialsId, useJenkinsProxySettings, ignoreSSLErrors);

                boolean exists = client.getImages().getImages().stream()
                        .anyMatch(i -> i.getName().equalsIgnoreCase(image));
                if (exists) {
                    return FormValidation.ok();
                }
            }
        } catch (Exception e) {
            logger.log(Level.WARNING, "Exeption in doCheckImage", e);
        }
        return FormValidation.error(InvalidImageError);
    }

    public FormValidation doCheckMemory(String memory) {
        Jenkins.get().checkPermission(Jenkins.ADMINISTER);

        try {
            if (StringUtils.isBlank(memory) || StringUtils.equals(memory, "auto")) {
                return FormValidation.ok();
            }
            if (Float.parseFloat(memory) <= 0) {
                return FormValidation.error("Memory should be greater than 0");
            }
            return FormValidation.ok();
        } catch (Exception e) {
            logger.log(Level.WARNING, "Exception in doCheckMemory", e);
        }

        return FormValidation.error("Memory should be greater than 0");
    }

    public FormValidation doCheckDisplayWidth(String displayWidth) {
        Jenkins.get().checkPermission(Jenkins.ADMINISTER);

        try {
            if (StringUtils.isBlank(displayWidth)) {
                return FormValidation.ok();
            }
            Integer width = Integer.parseInt(displayWidth);

            if (width != 0 && (width < minDisplayWidth || width > maxDisplayWidth)) {
                return FormValidation.error(String.format(
                        "Display width shoud be 0 or between %d and %d", minDisplayWidth, maxDisplayWidth));
            }
            return FormValidation.ok();
        } catch (Exception e) {
            logger.log(Level.WARNING, "Exception in doCheckDisplayWidth", e);
        }

        return FormValidation.ok();
    }

    public FormValidation doCheckDisplayHeight(String displayHeight) {
        Jenkins.get().checkPermission(Jenkins.ADMINISTER);

        try {
            if (StringUtils.isBlank(displayHeight)) {
                return FormValidation.ok();
            }
            Integer height = Integer.parseInt(displayHeight);

            if (height != 0 && (height < minDisplayHeight || height > maxDisplayHeight)) {
                return FormValidation.error(String.format(
                        "Display height shoud be 0 or between %d and %d", minDisplayHeight, maxDisplayHeight));
            }
            return FormValidation.ok();
        } catch (Exception e) {
            logger.log(Level.WARNING, "Exception in doCheckDisplayHeight", e);
        }

        return FormValidation.ok();
    }

    public FormValidation doCheckDisplayDpi(String displayDpi) {
        Jenkins.get().checkPermission(Jenkins.ADMINISTER);

        try {
            if (StringUtils.isBlank(displayDpi)) {
                return FormValidation.ok();
            }
            Integer dpi = Integer.parseInt(displayDpi);

            if (dpi != 0 && (dpi < minDisplayDpi || dpi > maxDisplayDpi)) {
                return FormValidation.error(String.format(
                        "Display dpi shoud be 0 or between %d and %d", minDisplayDpi, maxDisplayDpi));
            }
            return FormValidation.ok();
        } catch (Exception e) {
            logger.log(Level.WARNING, "Exception in doCheckDisplayDpi", e);
        }

        return FormValidation.ok();
    }

    public static FormValidation doCheckJavaPath(String javaPath) {
        Jenkins.get().checkPermission(Jenkins.ADMINISTER);

        String path = StringUtils.trimToEmpty(javaPath);
        if (path.isEmpty() || path.startsWith("${")) {
            return FormValidation.ok();
        }
        if (!path.startsWith("/")) {
            return FormValidation.warning("Java path should be an absolute path");
        }
        if (path.matches(".*\\s.*")) {
            return FormValidation.warning(
                    "Java path contains whitespace. It is passed to the agent start command unquoted");
        }
        return FormValidation.ok();
    }

    public static FormValidation doCheckAdbPublicKey(String adbPublicKey) {
        Jenkins.get().checkPermission(Jenkins.ADMINISTER);

        String key = StringUtils.trimToEmpty(adbPublicKey);
        if (key.isEmpty() || (key.length() <= maxAdbPublicKeyLength && adbPublicKeyPattern.matcher(key).matches())) {
            return FormValidation.ok();
        }
        return FormValidation.error(
                "ADB public key must be the contents of an adb public key file, such as ~/.android/adbkey.pub");
    }

    public static FormValidation doCheckEmulatorDeployTimeout(String emulatorDeployTimeout) {
        Jenkins.get().checkPermission(Jenkins.ADMINISTER);

        if (StringUtils.isBlank(emulatorDeployTimeout)) {
            return FormValidation.ok();
        }
        return FormValidation.validatePositiveInteger(emulatorDeployTimeout);
    }

    // The emulator config can only be picked from the cluster's list, and the dropdown selects the first config
    // without validating again. A blank value is an error only when there is nothing to pick, so say why.
    public FormValidation doCheckEmulatorConfig(String config, String endpoint, String credentialsId,
            boolean useJenkinsProxySettings, boolean ignoreSSLErrors) {
        Jenkins.get().checkPermission(Jenkins.ADMINISTER);

        if (StringUtils.isNotBlank(config) || StringUtils.isBlank(endpoint) || StringUtils.isBlank(credentialsId)) {
            return FormValidation.ok();
        }

        try {
            OrkaClient client = this.clientFactory.getOrkaClient(endpoint, credentialsId, useJenkinsProxySettings,
                    ignoreSSLErrors);
            EmulatorConfigResponse response = client.getEmulatorConfigs();
            if (!response.isSuccessful()) {
                return FormValidation.error("Could not list emulator configs: " + response.getMessage());
            }
            if (response.getConfigs().isEmpty()) {
                return FormValidation.error(
                        "The cluster has no Android emulator configs. Create one with orka emulator-config create.");
            }
        } catch (Exception e) {
            logger.log(Level.WARNING, "Exception in doCheckEmulatorConfig", e);
            return FormValidation.error("Could not list emulator configs: " + e.getMessage());
        }

        return FormValidation.ok();
    }

    public FormValidation doCheckNamespace(String endpoint, String credentialsId, boolean useJenkinsProxySettings,
            boolean ignoreSSLErrors, String namespace) {
        Jenkins.get().checkPermission(Jenkins.ADMINISTER);

        if (StringUtils.startsWith(namespace, "orka-")) {
            try {
                if (StringUtils.isNotBlank(endpoint) && StringUtils.isNotBlank(credentialsId)) {
                    OrkaClient client = this.clientFactory.getOrkaClient(endpoint,
                            credentialsId, useJenkinsProxySettings, ignoreSSLErrors);
                    NodeResponse response = client.getNodes(namespace);
                    if (!response.getHttpResponse().getIsSuccessful()) {
                        if (response.getHttpResponse().getCode() == 403) {
                            return FormValidation.error(String.format(
                                    "The user or service account does not have access to namespace: %s", namespace));
                        }
                        logger.fine(String.format("Check namespace failed with %s", response.getMessage()));
                    }

                }
            } catch (Exception e) {
                logger.log(Level.WARNING, "Exception in doCheckNamespace", e);
            }

            return FormValidation.ok();
        }

        return FormValidation.error("Namespace must start with 'orka-'");
    }

    public FormValidation doTestConnection(String credentialsId, String endpoint, boolean useJenkinsProxySettings,
            boolean ignoreSSLErrors)
            throws IOException {

        Jenkins.get().checkPermission(Jenkins.ADMINISTER);

        try {
            HealthCheckResponse response = new OrkaClientFactory()
                    .getOrkaClient(endpoint, credentialsId, useJenkinsProxySettings,
                            ignoreSSLErrors)
                    .getHealthCheck();
            if (!response.isSuccessful()) {
                return failedConnection(Utils.getErrorMessage(response));
            }
        } catch (IOException e) {
            return failedConnection(e.getMessage());
        }

        return FormValidation.ok("Connection Successful");
    }

    private static FormValidation failedConnection(String message) {
        return FormValidation.error("Connection failed with: " + message);
    }
}
