/*
 * Copyright and licensing information for this source code can be found in
 * the NOTICE and LICENSE files distributed with this project.
 */

// Modifications Copyright 2017 - 2026 the TODAY authors.

package infra.validation.beanvalidation;

import org.hibernate.validator.HibernateValidatorConfiguration;
import org.hibernate.validator.bean.BeanHolder;
import org.hibernate.validator.spi.bean.BeanProvider;

import jakarta.validation.Configuration;

import infra.context.ApplicationContext;

/**
 * Isolates the Hibernate Validator 9.2 dependency from {@link LocalValidatorFactoryBean}.
 * Keeping this delegate at package level omits the 9.2-specific bean provider
 * implementation from the factory bean's class-file nest members.
 *
 * @author Juergen Hoeller
 * @since 1.0
 */
final class HibernateValidator92Delegate {

  private HibernateValidator92Delegate() {
  }

  static boolean adaptClassLoaderAndBeanProvider(Configuration<?> configuration, ApplicationContext context) {
    if (!(configuration instanceof HibernateValidatorConfiguration hvc)) {
      return false;
    }

    hvc.externalClassLoader(context.getClassLoader());
    hvc.beanProvider(new BeanProvider() {
      @Override
      public <T> BeanHolder<T> forType(Class<T> typeReference) {
        return BeanHolder.of(context.getBean(typeReference));
      }

      @Override
      public <T> BeanHolder<T> forTypeAndName(Class<T> typeReference, String nameReference) {
        return BeanHolder.of(context.getBean(nameReference, typeReference));
      }

      @Override
      public void close() {
      }
    });

    return true;
  }

}
