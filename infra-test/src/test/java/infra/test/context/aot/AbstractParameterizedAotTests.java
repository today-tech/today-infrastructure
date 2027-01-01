/*
 * Copyright and licensing information for this source code can be found in
 * the NOTICE and LICENSE files distributed with this project.
 */

// Modifications Copyright 2017 - 2027 the TODAY authors.

package infra.test.context.aot;

import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import infra.beans.factory.annotation.Autowired;
import infra.context.ApplicationContext;
import infra.context.annotation.Configuration;
import infra.test.context.junit.jupiter.JUnitConfig;

import static org.assertj.core.api.Assertions.assertThat;

@JUnitConfig(AbstractParameterizedAotTests.Config.class)
abstract class AbstractParameterizedAotTests {

  @Configuration(proxyBeanMethods = false)
  static class Config {
  }

  @Nested
  class InheritedTests {

    @Test
    void inherited(@Autowired ApplicationContext context) {
      assertThat(context.getBean(Config.class)).isNotNull();
    }
  }

  @Nested
  abstract class AbstractNestedTests {
  }

}
