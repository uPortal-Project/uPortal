/**
 * Licensed to Apereo under one or more contributor license agreements. See the NOTICE file
 * distributed with this work for additional information regarding copyright ownership. Apereo
 * licenses this file to you under the Apache License, Version 2.0 (the "License"); you may not use
 * this file except in compliance with the License. You may obtain a copy of the License at the
 * following location:
 *
 * <p>http://www.apache.org/licenses/LICENSE-2.0
 *
 * <p>Unless required by applicable law or agreed to in writing, software distributed under the
 * License is distributed on an "AS IS" BASIS, WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either
 * express or implied. See the License for the specific language governing permissions and
 * limitations under the License.
 */
package org.apereo.portal.spring.context.support;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.stream.Collectors;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.springframework.beans.BeansException;
import org.springframework.beans.factory.BeanInitializationException;
import org.springframework.beans.factory.config.ConfigurableListableBeanFactory;
import org.springframework.context.support.PropertySourcesPlaceholderConfigurer;
import org.springframework.core.env.MutablePropertySources;
import org.springframework.core.env.PropertiesPropertySource;
import org.springframework.core.env.PropertyResolver;
import org.springframework.core.env.PropertySourcesPropertyResolver;
import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.Resource;
import org.springframework.util.CollectionUtils;

/**
 * Custom extension of {@link PropertySourcesPlaceholderConfigurer} that serves these purposes:
 *
 * <ul>
 *   <li>Override postProcessing to provide access to "local" properties before bean post-processing
 *       has completed
 *   <li>Force configuration setting ignoreResourceNotFound=true and (safely) ignore noisy WARNings
 *       in the log concerning missing properties files that are optional
 *   <li>Provide support for encrypted property values, see {@link PropertyEncryptor}
 *   <li>Read properties from a directory with one file for each, as Kubernetes and Docker mount
 *       secrets
 * </ul>
 */
@Slf4j
public class PortalPropertySourcesPlaceholderConfigurer
        extends PropertySourcesPlaceholderConfigurer {

    public static final String EXTENDED_PROPERTIES_SOURCE = "extendedPropertiesSource";
    public static final String JAYSYPT_ENCRYPTION_KEY_VARIABLE = "UP_JASYPT_KEY";
    public static final String SECRETS_DIRECTORY_VARIABLE = "UP_SECRETS_DIR";
    public static final String CLUSTER_ENV_VARIABLE = "UP_CLUSTER";
    public static final String CLUSTER_JVM_VARIABLE = "cluster";

    private PropertyResolver propertyResolver;
    private String[] localPropertyNames = {};

    public PortalPropertySourcesPlaceholderConfigurer() {
        /*
         * We rely on this config for our optional properties files
         */
        super.setIgnoreResourceNotFound(true);
    }

    @Override
    public void setIgnoreResourceNotFound(boolean value) {
        if (value == false) {
            final String msg =
                    "Instances of PortalPropertySourcesPlaceholderConfigurer "
                            + "are always ignoreResourceNotFound=true";
            throw new UnsupportedOperationException(msg);
        }
    }

    /**
     * uPortal defines some properties files in its primaryPropertyPlaceholderConfigurer bean that
     * are considered (and documented) optional. The parent class
     * (PropertySourcesPlaceholderConfigurer) will operate properly without them, but puts a
     * significant number of WARN messages into the log. These are noisy, and could lead a new
     * adopter to think that something's wrong. This method removes absent properties files from the
     * collection.
     */
    @Override
    public void setLocations(Resource... locations) {
        final List<Resource> list = new ArrayList<>();
        for (Resource r : locations) {
            if (r.exists()) {
                list.add(r);
            } else {
                // In our case this event is worth a DEBUG note.
                log.debug(
                        "The following Resource was not present (it may be "
                                + "optional, or it's absence may lead to issues):  ",
                        r);
            }
        }
        super.setLocations(list.toArray(new Resource[0]));
    }

    /**
     * Override the postProcessing. The default PropertySourcesPlaceholderConfigurer does not inject
     * local properties into the Environment object. It builds a local list of properties files and
     * then uses a transient Resolver to resolve the @Value annotations. That means that you are
     * unable to get to "local" properties (eg. portal.properties) after bean post-processing has
     * completed unless you are going to re-parse those file. This is similar to what
     * PropertiesManager does, but it uses all the property files configured, not just
     * portal.properties.
     *
     * <p>If we upgrade to spring 4, there are better/more efficient solutions available. I'm not
     * aware of better solutions for spring 3.x.
     *
     * @param beanFactory the bean factory
     * @throws BeansException if an error occurs while loading properties or wiring up beans
     */
    @Override
    public void postProcessBeanFactory(ConfigurableListableBeanFactory beanFactory)
            throws BeansException {
        if (propertyResolver == null) {
            try {
                MutablePropertySources sources = new MutablePropertySources();
                PropertiesPropertySource localPropertySource =
                        new PropertiesPropertySource(EXTENDED_PROPERTIES_SOURCE, mergeProperties());
                sources.addLast(localPropertySource);
                localPropertyNames = localPropertySource.getPropertyNames();

                propertyResolver = new PropertySourcesPropertyResolver(sources);

            } catch (IOException e) {
                throw new BeanInitializationException("Could not load properties", e);
            }
        }

        super.postProcessBeanFactory(beanFactory);
    }

    /**
     * Get a property resolver that can read local properties.
     *
     * @return a property resolver that can be used to dynamically read the merged property values
     *     configured in applicationContext.xml
     */
    public PropertyResolver getPropertyResolver() {
        return propertyResolver;
    }

    /**
     * The local properties whose names start with a prefix, for settings that a site adds under
     * names of its own.
     *
     * @return the resolved values by the rest of the name
     */
    public Map<String, String> getPropertiesStartingWith(String prefix) {
        final Map<String, String> result = new TreeMap<>();
        for (String name : localPropertyNames) {
            if (name.startsWith(prefix)) {
                result.put(
                        name.substring(prefix.length()),
                        propertyResolver.getRequiredProperty(name));
            }
        }
        return result;
    }

    /**
     * Override PropertiesLoaderSupport.mergeProperties in order to allow encrypted property values
     * at rest. The key is in an environment variable, UP_JASYPT_KEY, whose name predates 6.0.
     */
    @Override
    protected Properties mergeProperties() throws IOException {
        return mergeProperties(
                System.getenv(JAYSYPT_ENCRYPTION_KEY_VARIABLE),
                System.getenv(SECRETS_DIRECTORY_VARIABLE));
    }

    /* package-private for testing */ Properties mergeProperties(
            String encryptionKey, String secretsDirectory) throws IOException {

        Properties result = super.mergeProperties();
        honorClusterOverrides(result);
        final Properties secrets = new Properties();
        if (StringUtils.isNotBlank(secretsDirectory)) {
            secrets.putAll(readSecrets(new FileSystemResource(secretsDirectory)));
            log.info(
                    "Properties read from {}:  {}",
                    secretsDirectory,
                    new TreeSet<>(secrets.keySet()));
            // A file replaces the value of a properties file, also of one for this cluster
            honorClusterOverrides(secrets);
            result.putAll(secrets);
        }
        if (encryptionKey != null) {
            log.info("Support for encrypted property values ENABLED");
            result = new EncryptedProperties(result, encryptionKey);
        } else {
            log.info(
                    "Support for encrypted property values DISABLED;  "
                            + "specify environment variable {} to use this feature",
                    JAYSYPT_ENCRYPTION_KEY_VARIABLE);
        }
        for (String name : secrets.stringPropertyNames()) {
            result.setProperty(name, SecretFiles.literal(name, result.getProperty(name)));
        }
        return result;
    }

    private static Properties readSecrets(Resource directory) throws IOException {
        return SecretFiles.read(directory.getFile().toPath());
    }

    public static void honorClusterOverrides(Properties properties) {
        String cluster = System.getenv(CLUSTER_ENV_VARIABLE);
        if (cluster == null || cluster.length() == 0) {
            cluster = System.getProperty(CLUSTER_JVM_VARIABLE, "");
        }
        honorClusterOverrides(cluster, properties);
    }

    // This class is mainly here because JUnit/Mockito/PowerMock cannot mock System.class
    public static void honorClusterOverrides(String cluster, Properties properties) {
        assert (properties != null);

        if (cluster != null && cluster.length() > 0) {
            log.info("Cluster prefix filtering for {}", cluster);
            final String clusterPrefix = cluster + ".";
            final Map<String, Object> clusterEntries =
                    properties.entrySet().stream()
                            .filter(e -> e.getKey().toString().startsWith(clusterPrefix))
                            .collect(
                                    Collectors.toMap(
                                            e ->
                                                    e.getKey()
                                                            .toString()
                                                            .substring(clusterPrefix.length()),
                                            e -> e.getValue()));
            final Properties clusterProps = new Properties();
            clusterProps.putAll(clusterEntries);
            CollectionUtils.mergePropertiesIntoMap(clusterProps, properties);
        }
    }
}
