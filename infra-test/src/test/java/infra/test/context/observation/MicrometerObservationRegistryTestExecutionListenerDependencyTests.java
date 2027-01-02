/*
 * Copyright and licensing information for this source code can be found in
 * the NOTICE and LICENSE files distributed with this project.
 */

// Modifications Copyright 2017 - 2027 the TODAY authors.

package infra.test.context.observation;

import org.junit.jupiter.api.Test;

import infra.test.classpath.ClassPathExclusions;
import infra.test.context.TestExecutionListener;
import infra.test.context.support.DependencyInjectionTestExecutionListener;
import infra.test.context.util.TestContextFactoriesUtils;

import static org.assertj.core.api.Assertions.assertThat;

class MicrometerObservationRegistryTestExecutionListenerDependencyTests {

  @Test
  @ClassPathExclusions("context-propagation-*.jar")
  void skipsListenerWithoutContextPropagation() {
    assertListenerSkipped();
  }

  @Test
  @ClassPathExclusions("micrometer-observation-*.jar")
  void skipsListenerWithoutObservation() {
    assertListenerSkipped();
  }

  private static void assertListenerSkipped() {
    assertThat(TestContextFactoriesUtils.loadFactoryImplementations(TestExecutionListener.class))
            .extracting(listener -> listener.getClass().getName())
            .contains(DependencyInjectionTestExecutionListener.class.getName())
            .doesNotContain("infra.test.context.observation.MicrometerObservationRegistryTestExecutionListener");
  }

}
