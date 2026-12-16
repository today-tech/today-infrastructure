/*
 * Copyright 2012-present the original author or authors.
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      https://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

// Modifications Copyright 2017 - 2026 the TODAY authors.

package infra.app.logging.structured;

import org.jspecify.annotations.Nullable;

import infra.aot.hint.RuntimeHints;
import infra.aot.hint.RuntimeHintsRegistrar;
import infra.app.json.JsonWriter;
import infra.app.json.JsonWriter.Members;
import infra.context.properties.bind.BindableRuntimeHintsRegistrar;
import infra.context.properties.bind.Binder;
import infra.core.env.ConfigurableEnvironment;
import infra.core.env.Environment;
import infra.util.StringUtils;

/**
 * Properties for Elastic Common Schema structured logging.
 *
 * @param service service details
 * @author Moritz Halbritter
 * @author Phillip Webb
 * @since 1.0
 */
public record ElasticCommonSchemaProperties(Service service) {

  public ElasticCommonSchemaProperties(@Nullable Service service) {
    this.service = (service != null) ? service : Service.NONE;
  }

  static final ElasticCommonSchemaProperties NONE = new ElasticCommonSchemaProperties(Service.NONE);

  ElasticCommonSchemaProperties withDefaults(Environment environment) {
    Service service = this.service.withDefaults(environment);
    return new ElasticCommonSchemaProperties(service);
  }

  static @Nullable String withFallbackProperty(Environment environment, @Nullable String value, String property) {
    return StringUtils.isEmpty(value) ? environment.getProperty(property) : value;
  }

  /**
   * Add {@link JsonWriter} members for the service.
   *
   * @param members the members to add to
   */
  public void jsonMembers(JsonWriter.Members<?> members) {
    this.service.jsonMembers(members);
  }

  /**
   * Return a new {@link ElasticCommonSchemaProperties} from bound from properties in
   * the given {@link Environment}.
   *
   * @param environment the source environment
   * @return a new {@link ElasticCommonSchemaProperties} instance
   */
  public static ElasticCommonSchemaProperties get(Environment environment) {
    if (!(environment instanceof ConfigurableEnvironment configurable)) {
      return NONE.withDefaults(environment);
    }
    return Binder.get(configurable)
            .bind("logging.structured.ecs", ElasticCommonSchemaProperties.class)
            .orElse(NONE)
            .withDefaults(environment);
  }

  /**
   * Service details.
   *
   * @param name the application name
   * @param version the version of the application
   * @param environment the name of the environment the application is running in
   * @param nodeName the name of the node the application is running on
   */
  public record Service(@Nullable String name, @Nullable String version, @Nullable String environment,
          @Nullable String nodeName) {

    static final Service NONE = new Service(null, null, null, null);

    void jsonMembers(Members<?> members) {
      members.add("service").whenNot((instance) -> isEmpty()).usingMembers((service) -> {
        service.add("name", this::name).whenHasLength();
        service.add("version", this::version).whenHasLength();
        service.add("environment", this::environment).whenHasLength();
        service.add("node", this::nodeName).whenHasLength().usingMembers((node) -> node.add("name"));
      });
    }

    private boolean isEmpty() {
      return StringUtils.isEmpty(this.name) && StringUtils.isEmpty(this.version)
              && StringUtils.isEmpty(this.environment) && StringUtils.isEmpty(this.nodeName);
    }

    Service withDefaults(Environment environment) {
      String name = withFallbackProperty(environment, this.name, "app.name");
      String version = withFallbackProperty(environment, this.version, "app.version");
      return new Service(name, version, this.environment, this.nodeName);
    }

  }

  static class ElasticCommonSchemaPropertiesRuntimeHints implements RuntimeHintsRegistrar {

    @Override
    public void registerHints(RuntimeHints hints, @Nullable ClassLoader classLoader) {
      BindableRuntimeHintsRegistrar.forTypes(ElasticCommonSchemaProperties.class)
              .registerHints(hints, classLoader);
    }

  }

}
