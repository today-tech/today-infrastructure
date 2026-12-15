/*
 * Copyright 2002-present the original author or authors.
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

package infra.web.bind.support;

import org.jspecify.annotations.Nullable;

import infra.beans.PropertyEditorRegistrar;
import infra.core.conversion.ConversionService;
import infra.util.Assert;
import infra.validation.BindingErrorProcessor;
import infra.validation.DataBinder;
import infra.validation.MessageCodesResolver;
import infra.validation.Validator;
import infra.web.bind.WebDataBinder;

/**
 * Convenient {@link WebBindingInitializer} for declarative configuration
 * in a Infra application context. Allows for reusing pre-configured
 * initializers with multiple controller/handlers.
 *
 * @author Juergen Hoeller
 * @author <a href="https://github.com/TAKETODAY">Harry Yang</a>
 * @see #setDirectFieldAccess
 * @see #setMessageCodesResolver
 * @see #setBindingErrorProcessor
 * @see #setValidator(Validator)
 * @see #setConversionService(ConversionService)
 * @see #setPropertyEditorRegistrar
 * @since 1.0
 */
public class ConfigurableWebBindingInitializer implements WebBindingInitializer {

  private boolean autoGrowNestedPaths = true;

  private @Nullable Integer maxNestedPathDepth;

  private boolean directFieldAccess = false;

  @Nullable
  private Boolean declarativeBinding;

  @Nullable
  private MessageCodesResolver messageCodesResolver;

  @Nullable
  private BindingErrorProcessor bindingErrorProcessor;

  @Nullable
  private Validator validator;

  @Nullable
  private ConversionService conversionService;

  private PropertyEditorRegistrar @Nullable [] propertyEditorRegistrars;

  /**
   * Set whether a binder should attempt to "auto-grow" a nested path that contains a null value.
   * <p>If "true", a null path location will be populated with a default object value and traversed
   * instead of resulting in an exception. This flag also enables auto-growth of collection elements
   * when accessing an out-of-bounds index.
   * <p>Default is "true" on a standard DataBinder. This feature is supported
   * for bean property access (DataBinder's default mode) and field access.
   *
   * @see DataBinder#initBeanPropertyAccess()
   * @see DataBinder#initDirectFieldAccess()
   * @see DataBinder#setAutoGrowNestedPaths
   */
  public void setAutoGrowNestedPaths(boolean autoGrowNestedPaths) {
    this.autoGrowNestedPaths = autoGrowNestedPaths;
  }

  /**
   * Return whether a binder should attempt to "auto-grow" a nested path that contains a null value.
   */
  public boolean isAutoGrowNestedPaths() {
    return this.autoGrowNestedPaths;
  }

  /**
   * Configure the maximum depth of property paths supplied for web binding.
   * By default, the binder retains its own limit, typically
   * {@link WebDataBinder#DEFAULT_MAX_NESTED_PATH_DEPTH}.
   *
   * @param maxNestedPathDepth the non-negative maximum depth
   * @see DataBinder#setMaxNestedPathDepth(int)
   * @since 1.0
   */
  public void setMaxNestedPathDepth(int maxNestedPathDepth) {
    Assert.isTrue(maxNestedPathDepth >= 0, "'maxNestedPathDepth' must not be negative");
    this.maxNestedPathDepth = maxNestedPathDepth;
  }

  /**
   * Return the configured property path depth or the default for web data binding.
   *
   * @since 1.0
   */
  public int getMaxNestedPathDepth() {
    return this.maxNestedPathDepth != null ? this.maxNestedPathDepth : WebDataBinder.DEFAULT_MAX_NESTED_PATH_DEPTH;
  }

  /**
   * Set whether to use direct field access instead of bean property access.
   * <p>Default is {@code false}, using bean property access.
   * Switch this to {@code true} to bind to fields regardless of their visibility
   * and bypass setter methods.
   * <p><b>NOTE: This is an advanced option for trusted scenarios.</b>
   * Do not use direct field access for data binding from untrusted sources.
   *
   * @see DataBinder#initDirectFieldAccess()
   * @see DataBinder#initBeanPropertyAccess()
   */
  public final void setDirectFieldAccess(boolean directFieldAccess) {
    this.directFieldAccess = directFieldAccess;
  }

  /**
   * Return whether to use direct field access instead of bean property access.
   */
  public boolean isDirectFieldAccess() {
    return this.directFieldAccess;
  }

  /**
   * Set whether to bind only fields intended for binding as described in
   * {@link DataBinder#setDeclarativeBinding}.
   */
  public void setDeclarativeBinding(boolean declarativeBinding) {
    this.declarativeBinding = declarativeBinding;
  }

  /**
   * Return whether to bind only fields intended for binding.
   */
  public boolean isDeclarativeBinding() {
    return (this.declarativeBinding != null ? this.declarativeBinding : false);
  }

  /**
   * Set the strategy to use for resolving errors into message codes.
   * Applies the given strategy to all data binders used by this controller.
   * <p>Default is {@code null}, i.e. using the default strategy of
   * the data binder.
   *
   * @see DataBinder#setMessageCodesResolver
   */
  public final void setMessageCodesResolver(@Nullable MessageCodesResolver messageCodesResolver) {
    this.messageCodesResolver = messageCodesResolver;
  }

  /**
   * Return the strategy to use for resolving errors into message codes.
   */
  @Nullable
  public final MessageCodesResolver getMessageCodesResolver() {
    return this.messageCodesResolver;
  }

  /**
   * Set the strategy to use for processing binding errors, that is,
   * required field errors and {@code PropertyAccessException}s.
   * <p>Default is {@code null}, that is, using the default strategy
   * of the data binder.
   *
   * @see DataBinder#setBindingErrorProcessor
   */
  public final void setBindingErrorProcessor(@Nullable BindingErrorProcessor bindingErrorProcessor) {
    this.bindingErrorProcessor = bindingErrorProcessor;
  }

  /**
   * Return the strategy to use for processing binding errors.
   */
  @Nullable
  public final BindingErrorProcessor getBindingErrorProcessor() {
    return this.bindingErrorProcessor;
  }

  /**
   * Set the Validator to apply after each binding step.
   */
  public final void setValidator(@Nullable Validator validator) {
    this.validator = validator;
  }

  /**
   * Return the Validator to apply after each binding step, if any.
   */
  @Nullable
  public final Validator getValidator() {
    return this.validator;
  }

  /**
   * Specify a ConversionService which will apply to every DataBinder.
   */
  public final void setConversionService(@Nullable ConversionService conversionService) {
    this.conversionService = conversionService;
  }

  /**
   * Return the ConversionService which will apply to every DataBinder.
   */
  @Nullable
  public final ConversionService getConversionService() {
    return this.conversionService;
  }

  /**
   * Specify a single PropertyEditorRegistrar to be applied to every DataBinder.
   */
  public final void setPropertyEditorRegistrar(PropertyEditorRegistrar propertyEditorRegistrar) {
    this.propertyEditorRegistrars = new PropertyEditorRegistrar[] { propertyEditorRegistrar };
  }

  /**
   * Specify multiple PropertyEditorRegistrars to be applied to every DataBinder.
   */
  public final void setPropertyEditorRegistrars(PropertyEditorRegistrar @Nullable [] propertyEditorRegistrars) {
    this.propertyEditorRegistrars = propertyEditorRegistrars;
  }

  /**
   * Return the PropertyEditorRegistrars to be applied to every DataBinder.
   */
  public final PropertyEditorRegistrar @Nullable [] getPropertyEditorRegistrars() {
    return this.propertyEditorRegistrars;
  }

  @Override
  public void initBinder(WebDataBinder binder) {
    binder.setAutoGrowNestedPaths(autoGrowNestedPaths);
    if (this.maxNestedPathDepth != null) {
      binder.setMaxNestedPathDepth(this.maxNestedPathDepth);
    }
    if (directFieldAccess) {
      binder.initDirectFieldAccess();
    }
    if (declarativeBinding != null) {
      binder.setDeclarativeBinding(declarativeBinding);
    }
    if (messageCodesResolver != null) {
      binder.setMessageCodesResolver(messageCodesResolver);
    }
    if (bindingErrorProcessor != null) {
      binder.setBindingErrorProcessor(bindingErrorProcessor);
    }
    if (validator != null) {
      Class<?> type = getTargetType(binder);
      if (type != null && validator.supports(type)) {
        binder.setValidator(validator);
      }
    }
    if (conversionService != null) {
      binder.setConversionService(conversionService);
    }
    if (propertyEditorRegistrars != null) {
      for (PropertyEditorRegistrar propertyEditorRegistrar : propertyEditorRegistrars) {
        propertyEditorRegistrar.registerCustomEditors(binder);
      }
    }
  }

  @Nullable
  private static Class<?> getTargetType(WebDataBinder binder) {
    Class<?> type = null;
    if (binder.getTarget() != null) {
      type = binder.getTarget().getClass();
    }
    else if (binder.getTargetType() != null) {
      type = binder.getTargetType().resolve();
    }
    return type;
  }

}
