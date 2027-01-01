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

// Modifications Copyright 2017 - 2027 the TODAY authors.

package infra.context.properties;

import infra.context.ApplicationContext;
import infra.util.ClassUtils;
import infra.util.Feature;
import infra.util.FeatureDetector;
import infra.validation.Errors;
import infra.validation.MessageInterpolatorFactory;
import infra.validation.Validator;
import infra.validation.annotation.Validated;
import infra.validation.beanvalidation.LocalValidatorFactoryBean;

/**
 * Validator that supports configuration classes annotated with
 * {@link Validated @Validated}.
 *
 * @author <a href="https://github.com/TAKETODAY">Harry Yang</a>
 * @author Phillip Webb
 * @since 1.0
 */
final class ConfigurationPropertiesJsr303Validator implements Validator {

  private final Delegate delegate;

  private final Class<?> validatedType;

  ConfigurationPropertiesJsr303Validator(ApplicationContext applicationContext, Class<?> validatedType) {
    this.delegate = new Delegate(applicationContext);
    this.validatedType = validatedType;
  }

  @Override
  public boolean supports(Class<?> type) {
    return this.validatedType.equals(type) && this.delegate.supports(type);
  }

  @Override
  public void validate(Object target, Errors errors) {
    this.delegate.validate(target, errors);
  }

  static boolean isJsr303Present(ApplicationContext applicationContext) {
    ClassLoader classLoader = applicationContext.getClassLoader();
    return FeatureDetector.isPresent(Feature.JAKARTA_VALIDATION, classLoader)
            && ClassUtils.isPresent("jakarta.validation.ValidatorFactory", classLoader)
            && ClassUtils.isPresent("jakarta.validation.bootstrap.GenericBootstrap", classLoader);
  }

  private static class Delegate extends LocalValidatorFactoryBean {

    Delegate(ApplicationContext applicationContext) {
      setApplicationContext(applicationContext);
      setMessageInterpolator(new MessageInterpolatorFactory(applicationContext).get());
      afterPropertiesSet();
    }

  }

}
