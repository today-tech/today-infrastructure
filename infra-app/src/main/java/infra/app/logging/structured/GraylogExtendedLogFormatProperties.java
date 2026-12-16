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
import infra.context.properties.bind.BindableRuntimeHintsRegistrar;
import infra.context.properties.bind.Binder;
import infra.core.env.ConfigurableEnvironment;
import infra.core.env.Environment;
import infra.util.StringUtils;

/**
 * Properties for Graylog Extended Log Format structured logging.
 *
 * @param host the application name
 * @param service service details
 * @author Samuel Lissner
 * @author Phillip Webb
 * @since 1.0
 */
public record GraylogExtendedLogFormatProperties(@Nullable String host, Service service) {

  static final GraylogExtendedLogFormatProperties NONE = new GraylogExtendedLogFormatProperties(null, null);

  public GraylogExtendedLogFormatProperties(@Nullable String host, @Nullable Service service) {
    this.host = host;
    this.service = (service != null) ? service : Service.NONE;
  }

  GraylogExtendedLogFormatProperties withDefaults(Environment environment) {
    String configuredHost = withFallbackProperty(environment, this.host, "logging.structured.gelf.service.name");
    String name = withFallbackProperty(environment, configuredHost, "app.name");
    Service service = this.service.withDefaults(environment);
    return new GraylogExtendedLogFormatProperties(name, service);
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
    members.add("host", this::host).whenHasLength();
    this.service.jsonMembers(members);
  }

  /**
   * Return a new {@link GraylogExtendedLogFormatProperties} from bound from properties
   * in the given {@link Environment}.
   *
   * @param environment the source environment
   * @return a new {@link GraylogExtendedLogFormatProperties} instance
   */
  public static GraylogExtendedLogFormatProperties get(Environment environment) {
    if (!(environment instanceof ConfigurableEnvironment configurable)) {
      return NONE.withDefaults(environment);
    }
    return Binder.get(configurable)
            .bind("logging.structured.gelf", GraylogExtendedLogFormatProperties.class)
            .orElse(NONE)
            .withDefaults(environment);
  }

  /**
   * Service details.
   *
   * @param version the version of the application
   */
  public record Service(@Nullable String version) {

    static final Service NONE = new Service(null);

    Service withDefaults(Environment environment) {
      String version = withFallbackProperty(environment, this.version, "app.version");
      return new Service(version);
    }

    void jsonMembers(JsonWriter.Members<?> members) {
      members.add("_service_version", this::version).whenHasLength();
    }

  }

  static class GraylogExtendedLogFormatPropertiesRuntimeHints implements RuntimeHintsRegistrar {

    @Override
    public void registerHints(RuntimeHints hints, @Nullable ClassLoader classLoader) {
      BindableRuntimeHintsRegistrar.forTypes(GraylogExtendedLogFormatProperties.class)
              .registerHints(hints, classLoader);
    }

  }

}
