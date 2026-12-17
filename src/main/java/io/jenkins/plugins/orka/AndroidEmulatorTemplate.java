package io.jenkins.plugins.orka;

import com.google.common.annotations.VisibleForTesting;

import hudson.Extension;
import hudson.RelativePath;
import hudson.Util;
import hudson.model.AbstractDescribableImpl;
import hudson.model.Descriptor;
import hudson.util.FormValidation;
import hudson.util.ListBoxModel;
import io.jenkins.plugins.orka.helpers.FormValidator;
import io.jenkins.plugins.orka.helpers.OrkaClientFactory;
import io.jenkins.plugins.orka.helpers.OrkaInfoHelper;

import jenkins.model.Jenkins;

import org.kohsuke.stapler.DataBoundConstructor;
import org.kohsuke.stapler.QueryParameter;
import org.kohsuke.stapler.verb.POST;

public class AndroidEmulatorTemplate extends AbstractDescribableImpl<AndroidEmulatorTemplate> {
    private final String config;

    @DataBoundConstructor
    public AndroidEmulatorTemplate(String config) {
        this.config = Util.fixEmptyAndTrim(config);
    }

    public String getConfig() {
        return this.config;
    }

    @Override
    public String toString() {
        return "AndroidEmulatorTemplate [config=" + config + "]";
    }

    @Extension
    public static final class DescriptorImpl extends Descriptor<AndroidEmulatorTemplate> {
        private OrkaInfoHelper infoHelper = new OrkaInfoHelper(new OrkaClientFactory());
        private FormValidator formValidator = new FormValidator(new OrkaClientFactory());

        @VisibleForTesting
        void setClientFactory(OrkaClientFactory clientFactory) {
            this.infoHelper = new OrkaInfoHelper(clientFactory);
            this.formValidator = new FormValidator(clientFactory);
        }

        @Override
        public String getDisplayName() {
            return "Android Emulator";
        }

        @POST
        public ListBoxModel doFillConfigItems(@QueryParameter String config,
                @QueryParameter @RelativePath("../..") String endpoint,
                @QueryParameter @RelativePath("../..") String credentialsId,
                @QueryParameter @RelativePath("../..") Boolean useJenkinsProxySettings,
                @QueryParameter @RelativePath("../..") Boolean ignoreSSLErrors) {

            Jenkins.get().checkPermission(Jenkins.ADMINISTER);
            ListBoxModel model = this.infoHelper.doFillEmulatorConfigItems(endpoint, credentialsId,
                    Boolean.TRUE.equals(useJenkinsProxySettings), Boolean.TRUE.equals(ignoreSSLErrors));
            // The lookup returns nothing when the Orka API cannot be reached. Without the saved value in the
            // list, the select would post nothing and saving the page would clear the config.
            String saved = Util.fixEmptyAndTrim(config);
            if (saved != null && model.stream().noneMatch(option -> saved.equals(option.value))) {
                model.add(saved);
            }
            return model;
        }

        @POST
        public FormValidation doCheckConfig(@QueryParameter String value,
                @QueryParameter @RelativePath("..") String namePrefix,
                @QueryParameter @RelativePath("..") String adbPublicKey,
                @QueryParameter @RelativePath("../..") String endpoint,
                @QueryParameter @RelativePath("../..") String credentialsId,
                @QueryParameter @RelativePath("../..") Boolean useJenkinsProxySettings,
                @QueryParameter @RelativePath("../..") Boolean ignoreSSLErrors) {

            return this.formValidator.doCheckEmulatorConfig(value, namePrefix, adbPublicKey, endpoint,
                    credentialsId, Boolean.TRUE.equals(useJenkinsProxySettings),
                    Boolean.TRUE.equals(ignoreSSLErrors));
        }
    }
}
