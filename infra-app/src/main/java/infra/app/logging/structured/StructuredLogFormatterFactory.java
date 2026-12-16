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

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.function.Consumer;

import infra.app.json.JsonWriter.Members;
import infra.app.logging.StackTracePrinter;
import infra.app.logging.structured.StructuredLoggingJsonProperties.Context;
import infra.core.GenericTypeResolver;
import infra.core.env.Environment;
import infra.util.Assert;
import infra.util.ClassUtils;
import infra.util.InfraStrategies;
import infra.util.InfraStrategies.ArgumentResolver;
import infra.util.Instantiator;
import infra.util.Instantiator.AvailableParameters;
import infra.util.Instantiator.FailureHandler;

/**
 * Factory that can be used to create a fully instantiated {@link StructuredLogFormatter}
 * for either a {@link CommonStructuredLogFormat#getId() common format} or a
 * fully-qualified class name.
 *
 * @param <E> the log event type
 * @author Moritz Halbritter
 * @author Phillip Webb
 * @author <a href="https://github.com/TAKETODAY">海子 Yang</a>
 * @see StructuredLogFormatter
 * @since 1.0
 */
public class StructuredLogFormatterFactory<E> {

  private static final FailureHandler failureHandler = (type, implementationName, failure) -> {
    if (!(failure instanceof ClassNotFoundException)) {
      throw new IllegalArgumentException(
              "Unable to instantiate " + implementationName + " [" + type.getName() + "]", failure);
    }
  };

  private final InfraStrategies factoriesLoader;

  private final Class<E> logEventType;

  private final Instantiator<?> instantiator;

  private final CommonFormatters<E> commonFormatters;

  /**
   * Create a new {@link StructuredLogFormatterFactory} instance.
   *
   * @param logEventType the log event type
   * @param environment the Infra {@link Environment}
   * @param availableParameters callback used to configure available parameters for the
   * specific logging system
   * @param commonFormatters callback used to define supported common formatters
   */
  public StructuredLogFormatterFactory(Class<E> logEventType, Environment environment,
          @Nullable Consumer<AvailableParameters> availableParameters,
          Consumer<CommonFormatters<E>> commonFormatters) {
    this(InfraStrategies.forDefaultResourceLocation(), logEventType, environment, availableParameters,
            commonFormatters);
  }

  StructuredLogFormatterFactory(InfraStrategies factoriesLoader, Class<E> logEventType, Environment environment,
          @Nullable Consumer<AvailableParameters> availableParameters,
          Consumer<CommonFormatters<E>> commonFormatters) {
    StructuredLoggingJsonProperties properties = StructuredLoggingJsonProperties.get(environment);
    this.factoriesLoader = factoriesLoader;
    this.logEventType = logEventType;
    this.instantiator = new Instantiator<>(Object.class, (allAvailableParameters) -> {
      allAvailableParameters.add(Environment.class, environment);
      allAvailableParameters.add(ContextPairs.class, type -> getContextPairs(properties));
      allAvailableParameters.add(StackTracePrinter.class, type -> getStackTracePrinter(properties, environment));
      allAvailableParameters.add(StructuredLoggingJsonMembersCustomizer.class, new JsonMembersCustomizerBuilder(properties).build());
      allAvailableParameters.add(StructuredLoggingJsonMembersCustomizer.Builder.class, new JsonMembersCustomizerBuilder(properties));
      if (availableParameters != null) {
        availableParameters.accept(allAvailableParameters);
      }
    }, failureHandler);
    this.commonFormatters = new CommonFormatters<>();
    commonFormatters.accept(this.commonFormatters);
  }

  private @Nullable StackTracePrinter getStackTracePrinter(@Nullable StructuredLoggingJsonProperties properties,
          Environment environment) {
    return (properties != null && properties.stackTrace() != null)
            ? properties.stackTrace().createPrinter(environment) : null;
  }

  private ContextPairs getContextPairs(@Nullable StructuredLoggingJsonProperties properties) {
    Context contextProperties = properties != null ? properties.context() : null;
    contextProperties = contextProperties != null ? contextProperties : new Context(true, null);
    return new ContextPairs(contextProperties.include(), contextProperties.prefix());
  }

  /**
   * Get a new {@link StructuredLogFormatter} instance for the specified format.
   *
   * @param format the format requested (either a {@link CommonStructuredLogFormat} ID
   * or a fully-qualified class name)
   * @return a new {@link StructuredLogFormatter} instance
   * @throws IllegalArgumentException if the format is unknown
   */
  public StructuredLogFormatter<E> get(String format) {
    StructuredLogFormatter<E> formatter = this.commonFormatters.get(this.instantiator, format);
    formatter = formatter != null ? formatter : getUsingClassName(format);
    if (formatter != null) {
      return formatter;
    }
    throw new IllegalArgumentException(
            "Unknown format '%s'. Values can be a valid fully-qualified class name or one of the common formats: %s"
                    .formatted(format, this.commonFormatters.getCommonNames()));
  }

  @SuppressWarnings("unchecked")
  private @Nullable StructuredLogFormatter<E> getUsingClassName(String className) {
    Class<?> formatterType;
    try {
      formatterType = ClassUtils.forName(className);
    }
    catch (ClassNotFoundException ex) {
      return null;
    }
    Assert.state(StructuredLogFormatter.class.isAssignableFrom(formatterType),
            () -> "'%s' is not a StructuredLogFormatter".formatted(className));
    checkTypeArgument(formatterType);
    List<?> formatters = this.instantiator.instantiateTypes(List.of(formatterType));
    return formatters.isEmpty() ? null : (StructuredLogFormatter<E>) formatters.get(0);
  }

  private void checkTypeArgument(Class<?> formatterType) {
    Class<?> typeArgument = GenericTypeResolver.resolveTypeArgument(formatterType,
            StructuredLogFormatter.class);
    Assert.state(this.logEventType.equals(typeArgument),
            () -> "Type argument of %s must be %s but was %s".formatted(formatterType.getName(),
                    this.logEventType.getName(), (typeArgument != null) ? typeArgument.getName() : "null"));

  }

  /**
   * Callback used for configure the {@link CommonFormatterFactory} to use for a given
   * {@link CommonStructuredLogFormat}.
   *
   * @param <E> the log event type
   */
  public static class CommonFormatters<E> {

    private final Map<CommonStructuredLogFormat, CommonFormatterFactory<E>> factories = new TreeMap<>();

    /**
     * Add the factory that should be used for the given
     * {@link CommonStructuredLogFormat}.
     *
     * @param format the common structured log format
     * @param factory the factory to use
     */
    public void add(CommonStructuredLogFormat format, CommonFormatterFactory<E> factory) {
      this.factories.put(format, factory);
    }

    Collection<String> getCommonNames() {
      return this.factories.keySet().stream().map(CommonStructuredLogFormat::getId).toList();
    }

    @Nullable StructuredLogFormatter<E> get(Instantiator<?> instantiator, String format) {
      CommonStructuredLogFormat commonFormat = CommonStructuredLogFormat.forId(format);
      CommonFormatterFactory<E> factory = commonFormat != null ? this.factories.get(commonFormat) : null;
      return (factory != null) ? factory.createFormatter(instantiator) : null;
    }

  }

  /**
   * Factory used to create a {@link StructuredLogFormatter} for a given
   * {@link CommonStructuredLogFormat}.
   *
   * @param <E> the log event type
   */
  @FunctionalInterface
  public interface CommonFormatterFactory<E> {

    /**
     * Create the {@link StructuredLogFormatter} instance.
     *
     * @param instantiator instantiator that can be used to obtain arguments
     * @return a new {@link StructuredLogFormatter} instance
     */
    StructuredLogFormatter<E> createFormatter(Instantiator<?> instantiator);

  }

  /**
   * {@link StructuredLoggingJsonMembersCustomizer.Builder} implementation.
   */
  private final class JsonMembersCustomizerBuilder implements StructuredLoggingJsonMembersCustomizer.Builder<E> {

    private final @Nullable StructuredLoggingJsonProperties properties;

    private boolean nested;

    JsonMembersCustomizerBuilder(@Nullable StructuredLoggingJsonProperties properties) {
      this.properties = properties;
    }

    @Override
    public JsonMembersCustomizerBuilder nested(boolean nested) {
      this.nested = nested;
      return this;
    }

    @Override
    public StructuredLoggingJsonMembersCustomizer<E> build() {
      boolean nested = this.nested;
      return (members) -> {
        List<StructuredLoggingJsonMembersCustomizer<?>> customizers = new ArrayList<>();
        if (this.properties != null) {
          customizers.add(new StructuredLoggingJsonPropertiesJsonMembersCustomizer(
                  StructuredLogFormatterFactory.this.instantiator, this.properties, nested));
        }
        customizers.addAll(loadStructuredLoggingJsonMembersCustomizers());
        invokeCustomizers(members, customizers);
      };
    }

    @SuppressWarnings({ "unchecked", "rawtypes" })
    private List<StructuredLoggingJsonMembersCustomizer<?>> loadStructuredLoggingJsonMembersCustomizers() {
      return (List) StructuredLogFormatterFactory.this.factoriesLoader.load(
              StructuredLoggingJsonMembersCustomizer.class,
              ArgumentResolver.from(StructuredLogFormatterFactory.this.instantiator::getArg));
    }

    @SuppressWarnings("unchecked")
    private void invokeCustomizers(Members<E> members,
            List<StructuredLoggingJsonMembersCustomizer<?>> customizers) {
      for (StructuredLoggingJsonMembersCustomizer<?> customizer : customizers) {
        ((StructuredLoggingJsonMembersCustomizer<E>) customizer).customize(members);
      }
    }

  }

}
