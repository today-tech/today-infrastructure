/*
 * Copyright 2017 - 2027 the TODAY authors.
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

package infra.util;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Tests for {@link FeatureDetector}.
 *
 * @author <a href="https://github.com/TAKETODAY">海子 Yang</a>
 * @since 1.0
 */
class FeatureDetectorTests {

  @Test
  void coreFrameworkModulesArePresentOnTestClasspath() {
    assertThat(FeatureDetector.isPresent(Feature.APP)).isTrue();
    assertThat(FeatureDetector.isPresent(Feature.CONTEXT)).isTrue();
    assertThat(FeatureDetector.isPresent(Feature.BEANS)).isTrue();
  }

  @Test
  void detectionMatchesClassUtils() {
    assertDetected(Feature.APP, "infra.app.Application");
    assertDetected(Feature.CONTEXT, "infra.context.ApplicationContext");
    assertDetected(Feature.BEANS, "infra.beans.BeansException");
    assertDetected(Feature.AOP, "infra.aop.Advisor");
    assertDetected(Feature.EXPRESSION, "infra.expression.ExpressionParser");
    assertDetected(Feature.JDBC, "infra.jdbc.Query");
    assertDetected(Feature.TX, "infra.transaction.TransactionManager");
    assertDetected(Feature.HTTP, "infra.http.HttpMethod");
    assertDetected(Feature.WEB, "infra.web.ErrorResponse");
    assertDetected(Feature.WEB_MVC, "infra.web.ServerHttpExchange");
    assertDetected(Feature.WEB_REACTIVE, "infra.webclient.WebClient");
    assertDetected(Feature.WEBSOCKET, "infra.web.socket.WebSocketSession");
    assertDetected(Feature.HTTP_SERVICE, "infra.http.service.annotation.HttpExchange");
    assertDetected(Feature.REACTIVE_STREAMS, "org.reactivestreams.Publisher");
    assertDetected(Feature.REACTOR, "reactor.core.publisher.Flux");
    assertDetected(Feature.NETTY_BUFFER, "io.netty.buffer.ByteBuf");
    assertDetected(Feature.JAKARTA_VALIDATION, "jakarta.validation.Validator");
    assertDetected(Feature.JAKARTA_TRANSACTION, "jakarta.transaction.Transactional");
    assertDetected(Feature.HIKARI_CP, "com.zaxxer.hikari.HikariDataSource");
    assertDetected(Feature.MICROMETER_CORE, "io.micrometer.core.instrument.MeterRegistry");
    assertDetected(Feature.MICROMETER_OBSERVATION, "io.micrometer.observation.ObservationRegistry");
    assertDetected(Feature.MICROMETER_CONTEXT_PROPAGATION, "io.micrometer.context.ContextRegistry");
    assertDetected(Feature.JACKSON, "tools.jackson.databind.ObjectMapper");
    assertDetected(Feature.GSON, "com.google.gson.Gson");
    assertDetected(Feature.JAXB, "jakarta.xml.bind.Binder");
    assertDetected(Feature.SNAKEYAML, "org.yaml.snakeyaml.Yaml");
    assertDetected(Feature.ROME, "com.rometools.rome.feed.WireFeed");
    assertDetected(Feature.WEBJARS_LOCATOR, "org.webjars.WebJarAssetLocator");
    assertDetected(Feature.WEBJARS_LOCATOR_LITE, "org.webjars.WebJarVersionLocator");
    assertDetected(Feature.MOCKITO, "org.mockito.Mockito");
    assertDetected(Feature.ASPECTJ, "org.aspectj.lang.annotation.Aspect");
  }

  @Test
  void explicitClassLoaderDoesNotReadOrUpdateDefaultCache() {
    assertThat(FeatureDetector.isPresent(Feature.JAXB)).isTrue();
    assertThat(FeatureDetector.isMissing(Feature.JAXB, ClassLoader.getPlatformClassLoader())).isTrue();
    assertThat(FeatureDetector.isPresent(Feature.JAXB)).isTrue();
  }

  @Test
  void ofCreatesFeatureDescriptor() {
    Feature feature = Feature.of("com.example.DoesNotExist");
    assertThat(feature.indicatorClassName()).isEqualTo("com.example.DoesNotExist");
  }

  @Test
  void isPresentByFeatureMatchesClassName() {
    assertThat(FeatureDetector.isPresent(Feature.APP))
            .isEqualTo(ClassUtils.isPresent("infra.app.Application"));
    assertThat(FeatureDetector.isPresent(Feature.of("com.example.DoesNotExist"))).isFalse();
  }

  @Test
  void isPresentWithClassLoaderDelegatesToClassUtils() {
    assertThat(FeatureDetector.isPresent(Feature.APP, null))
            .isEqualTo(ClassUtils.isPresent("infra.app.Application"));
    assertThat(FeatureDetector.isPresent(Feature.of("com.example.DoesNotExist"), null)).isFalse();
  }

  @Test
  void isMissingIsTheInverseOfIsPresent() {
    assertThat(FeatureDetector.isMissing(Feature.APP)).isFalse();
    assertThat(FeatureDetector.isMissing(Feature.of("com.example.DoesNotExist"))).isTrue();
    assertThat(FeatureDetector.isMissing(Feature.APP)).isEqualTo(!FeatureDetector.isPresent(Feature.APP));
  }

  private static void assertDetected(Feature feature, String className) {
    assertThat(feature.indicatorClassName()).isEqualTo(className);
    assertThat(FeatureDetector.isPresent(feature)).isEqualTo(ClassUtils.isPresent(className));
  }

}
