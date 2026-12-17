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

package infra.app.logging.log4j2;

import org.apache.logging.log4j.Logger;
import org.apache.logging.log4j.core.config.DefaultConfiguration;
import org.apache.logging.log4j.util.PropertiesUtil;
import org.apache.logging.log4j.util.PropertySource;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInfo;
import org.junit.jupiter.api.extension.ExtendWith;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;
import java.util.Set;

import infra.app.logging.LoggingStartupContext;
import infra.app.logging.LoggingSystemProperty;
import infra.test.classpath.ClassPathExclusions;
import infra.test.classpath.resources.WithResource;
import infra.test.mock.env.MockEnvironment;
import infra.test.stdio.CapturedOutput;
import infra.test.stdio.OutputCaptureExtension;
import infra.test.util.ReflectionTestUtils;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Tests for {@link InfraProfileArbiter}.
 *
 * @author Phillip Webb
 */
@ExtendWith(OutputCaptureExtension.class)
@ClassPathExclusions("logback-*.jar")
class InfraProfileArbiterTests {

  private CapturedOutput output;

  private TestLog4J2LoggingSystem loggingSystem;

  private final MockEnvironment environment = new MockEnvironment();

  private final LoggingStartupContext initializationContext = new LoggingStartupContext(
          this.environment);

  private Logger logger;

  @BeforeEach
  void setup(CapturedOutput output, TestInfo testInfo) {
    this.output = output;
    this.loggingSystem = new TestLog4J2LoggingSystem(testInfo.getDisplayName());
    this.logger = this.loggingSystem.getLoggerContext().getLogger(getClass().getName());
    cleanUpPropertySources();
  }

  @AfterEach
  void cleanUp() {
    this.loggingSystem.cleanup();
    cleanUpPropertySources();
    for (LoggingSystemProperty property : LoggingSystemProperty.values()) {
      System.getProperties().remove(property.getEnvironmentVariableName());
    }
  }

  @SuppressWarnings("unchecked")
  private void cleanUpPropertySources() { // https://issues.apache.org/jira/browse/LOG4J2-3618
    PropertiesUtil properties = PropertiesUtil.getProperties();
    Object environment = ReflectionTestUtils.getField(properties, "environment");
    assertThat(environment).isNotNull();
    Set<PropertySource> sources = (Set<PropertySource>) ReflectionTestUtils.getField(environment, "sources");
    assertThat(sources).isNotNull();
    sources.removeIf((candidate) -> candidate instanceof InfraEnvironmentPropertySource
            || candidate instanceof InfraLog4j2PropertySource);
  }

  @Test
  void programmaticallyConfiguredProfileDoesNotMatchWithoutAnInfraEnvironment() {
    var builder = InfraProfileArbiter.newBuilder().setName("production");
    var loggerContext = this.loggingSystem.getLoggerContext();
    loggerContext.removeObject(Log4J2LoggingSystem.ENVIRONMENT_KEY);
    ReflectionTestUtils.setField(builder, "loggerContext", loggerContext);
    ReflectionTestUtils.setField(builder, "configuration", new DefaultConfiguration());

    assertThat(builder.build().isCondition()).isFalse();
  }

  @Test
  @WithProductionProfileXmlResource
  void profileActive() {
    this.environment.setActiveProfiles("production");
    initialize("production-profile.xml");
    this.logger.trace("Hello");
    assertThat(this.output).contains("Hello");
  }

  @Test
  @WithMultiProfileNamesXmlResource
  void multipleNamesFirstProfileActive() {
    this.environment.setActiveProfiles("production");
    initialize("multi-profile-names.xml");
    this.logger.trace("Hello");
    assertThat(this.output).contains("Hello");
  }

  @Test
  @WithMultiProfileNamesXmlResource
  void multipleNamesSecondProfileActive() {
    this.environment.setActiveProfiles("test");
    initialize("multi-profile-names.xml");
    this.logger.trace("Hello");
    assertThat(this.output).contains("Hello");
  }

  @Test
  @WithProductionProfileXmlResource
  void profileNotActive() {
    initialize("production-profile.xml");
    this.logger.trace("Hello");
    assertThat(this.output).doesNotContain("Hello");
  }

  @Test
  @WithProfileExpressionXmlResource
  void profileExpressionMatchFirst() {
    this.environment.setActiveProfiles("production");
    initialize("profile-expression.xml");
    this.logger.trace("Hello");
    assertThat(this.output).contains("Hello");
  }

  @Test
  @WithProfileExpressionXmlResource
  void profileExpressionMatchSecond() {
    this.environment.setActiveProfiles("test");
    initialize("profile-expression.xml");
    this.logger.trace("Hello");
    assertThat(this.output).contains("Hello");
  }

  @Test
  @WithProfileExpressionXmlResource
  void profileExpressionNoMatch() {
    this.environment.setActiveProfiles("development");
    initialize("profile-expression.xml");
    this.logger.trace("Hello");
    assertThat(this.output).doesNotContain("Hello");
  }

  private void initialize(String config) {
    this.environment.setProperty("logging.log4j2.config.override", "classpath:" + config);
    this.loggingSystem.initialize(this.initializationContext, null, null);
  }

  @Target(ElementType.METHOD)
  @Retention(RetentionPolicy.RUNTIME)
  @WithResource(name = "multi-profile-names.xml", content = """
          <?xml version="1.0" encoding="UTF-8"?>
          <Configuration>
              <Loggers>
                <InfraProfile name="production, test">
                <Logger name="infra.app.logging.log4j2" level="TRACE" />
              </InfraProfile>
            </Loggers>
          </Configuration>
          """)
  private @interface WithMultiProfileNamesXmlResource {

  }

  @Target(ElementType.METHOD)
  @Retention(RetentionPolicy.RUNTIME)
  @WithResource(name = "profile-expression.xml", content = """
          <?xml version="1.0" encoding="UTF-8"?>
          <Configuration>
              <Loggers>
                <InfraProfile name="production | test">
                <Logger name="infra.app.logging.log4j2" level="TRACE" />
              </InfraProfile>
            </Loggers>
          </Configuration>
          """)
  private @interface WithProfileExpressionXmlResource {

  }

  @Target(ElementType.METHOD)
  @Retention(RetentionPolicy.RUNTIME)
  @WithResource(name = "production-profile.xml", content = """
          <?xml version="1.0" encoding="UTF-8"?>
          <Configuration>
              <Loggers>
                <InfraProfile name="production">
                <Logger name="infra.app.logging.log4j2" level="TRACE" />
              </InfraProfile>
            </Loggers>
          </Configuration>
          """)
  private @interface WithProductionProfileXmlResource {

  }

}
