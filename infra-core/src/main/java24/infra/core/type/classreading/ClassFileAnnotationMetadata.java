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

package infra.core.type.classreading;

import org.jspecify.annotations.Nullable;

import java.lang.classfile.AccessFlags;
import java.lang.classfile.Attributes;
import java.lang.classfile.ClassModel;
import java.lang.classfile.MethodModel;
import java.lang.classfile.attribute.InnerClassInfo;
import java.lang.classfile.attribute.InnerClassesAttribute;
import java.lang.classfile.constantpool.ClassEntry;
import java.lang.constant.ClassDesc;
import java.lang.reflect.AccessFlag;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

import infra.core.annotation.MergedAnnotations;
import infra.core.type.AnnotationMetadata;
import infra.core.type.MethodMetadata;
import infra.util.ClassUtils;
import infra.util.StringUtils;

/**
 * {@link AnnotationMetadata} implementation that leverages
 * the {@link java.lang.classfile.ClassFile} API.
 *
 * @author Brian Clozel
 * @author Juergen Hoeller
 * @author <a href="https://github.com/TAKETODAY">海子 Yang</a>
 * @since 1.0
 */
final class ClassFileAnnotationMetadata implements AnnotationMetadata {

  private final String className;

  private final AccessFlags accessFlags;

  private final @Nullable String enclosingClassName;

  private final @Nullable String superClassName;

  private final boolean independentInnerClass;

  private final Set<String> interfaceNames;

  private final Set<String> memberClassNames;

  private final Set<MethodMetadata> declaredMethods;

  private final MergedAnnotations mergedAnnotations;

  private @Nullable Set<String> annotationTypes;

  ClassFileAnnotationMetadata(String className, AccessFlags accessFlags, @Nullable String enclosingClassName,
          @Nullable String superClassName, boolean independentInnerClass, Set<String> interfaceNames,
          Set<String> memberClassNames, Set<MethodMetadata> declaredMethods, MergedAnnotations mergedAnnotations) {

    this.className = className;
    this.accessFlags = accessFlags;
    this.enclosingClassName = enclosingClassName;
    this.superClassName = (!className.endsWith(ClassUtils.PACKAGE_INFO_SUFFIX) ? superClassName : null);
    this.independentInnerClass = independentInnerClass;
    this.interfaceNames = interfaceNames;
    this.memberClassNames = memberClassNames;
    this.declaredMethods = declaredMethods;
    this.mergedAnnotations = mergedAnnotations;
  }

  @Override
  public String getClassName() {
    return this.className;
  }

  @Override
  public boolean isInterface() {
    return this.accessFlags.has(AccessFlag.INTERFACE);
  }

  @Override
  public boolean isAnnotation() {
    return this.accessFlags.has(AccessFlag.ANNOTATION);
  }

  @Override
  public boolean isAbstract() {
    return this.accessFlags.has(AccessFlag.ABSTRACT);
  }

  @Override
  public boolean isFinal() {
    return this.accessFlags.has(AccessFlag.FINAL);
  }

  @Override
  public boolean isIndependent() {
    return (this.enclosingClassName == null || this.independentInnerClass);
  }

  @Override
  public @Nullable String getEnclosingClassName() {
    return this.enclosingClassName;
  }

  @Override
  public @Nullable String getSuperClassName() {
    return this.superClassName;
  }

  @Override
  public String[] getInterfaceNames() {
    return StringUtils.toStringArray(this.interfaceNames);
  }

  @Override
  public String[] getMemberClassNames() {
    return StringUtils.toStringArray(this.memberClassNames);
  }

  @Override
  public MergedAnnotations getAnnotations() {
    return this.mergedAnnotations;
  }

  @Override
  public Set<String> getAnnotationTypes() {
    Set<String> annotationTypes = this.annotationTypes;
    if (annotationTypes == null) {
      annotationTypes = Collections.unmodifiableSet(AnnotationMetadata.super.getAnnotationTypes());
      this.annotationTypes = annotationTypes;
    }
    return annotationTypes;
  }

  @Override
  public Set<MethodMetadata> getAnnotatedMethods(String annotationName) {
    Set<MethodMetadata> result = new LinkedHashSet<>(4);
    for (MethodMetadata annotatedMethod : this.declaredMethods) {
      if (annotatedMethod.isAnnotated(annotationName)) {
        result.add(annotatedMethod);
      }
    }
    return Collections.unmodifiableSet(result);
  }

  @Override
  public Set<MethodMetadata> getDeclaredMethods() {
    return Collections.unmodifiableSet(this.declaredMethods);
  }

  @Override
  public boolean equals(@Nullable Object other) {
    return (this == other || (other instanceof ClassFileAnnotationMetadata that &&
            this.className.equals(that.className)));
  }

  @Override
  public int hashCode() {
    return this.className.hashCode();
  }

  @Override
  public String toString() {
    return this.className;
  }

  static ClassFileAnnotationMetadata of(ClassModel classModel, @Nullable ClassLoader classLoader) {
    Builder builder = new Builder(classLoader);
    ClassEntry thisClass = classModel.thisClass();
    String currentClassName = thisClass.name().stringValue();
    builder.classEntry(thisClass);
    builder.accessFlags(classModel.flags());
    var superClass = classModel.superclass();
    if (superClass.isPresent()) {
      builder.superClass(superClass.get());
    }
    builder.interfaces(classModel.interfaces());
    if (classModel.findAttribute(Attributes.nestHost()).isPresent()) {
      builder.enclosingClassFromNestHost(thisClass);
    }
    var innerClasses = classModel.findAttribute(Attributes.innerClasses());
    if (innerClasses.isPresent()) {
      builder.nestMembers(currentClassName, innerClasses.get());
    }
    var annotations = classModel.findAttribute(Attributes.runtimeVisibleAnnotations());
    if (annotations.isPresent()) {
      builder.mergedAnnotations(ClassFileAnnotationDelegate.createMergedAnnotations(
              ClassUtils.convertResourcePathToClassName(currentClassName), annotations.get(), classLoader));
    }
    for (MethodModel method : classModel.methods()) {
      builder.method(method);
    }
    return builder.build();
  }

  static String resolveTypeName(ClassDesc type) {
    if (type.isPrimitive()) {
      return type.displayName();
    }
    ClassDesc effectiveType = type;
    while (effectiveType.isArray()) {
      effectiveType = effectiveType.componentType();
    }
    String packageName = effectiveType.packageName();
    return (packageName.isEmpty() ? type.displayName() : packageName + "." + type.displayName());
  }

  static class Builder {

    private final @Nullable ClassLoader classLoader;

    private String className;

    private AccessFlags accessFlags;

    private Set<AccessFlag> innerAccessFlags;

    private @Nullable String enclosingClassName;

    private @Nullable String superClassName;

    private Set<String> interfaceNames = new LinkedHashSet<>(4);

    private Set<String> memberClassNames = new LinkedHashSet<>(4);

    private Set<MethodMetadata> declaredMethods = new LinkedHashSet<>(4);

    private MergedAnnotations mergedAnnotations = MergedAnnotations.valueOf(Collections.emptyList());

    public Builder(@Nullable ClassLoader classLoader) {
      this.classLoader = classLoader;
    }

    void classEntry(ClassEntry classEntry) {
      this.className = ClassUtils.convertResourcePathToClassName(classEntry.name().stringValue());
    }

    void accessFlags(AccessFlags accessFlags) {
      this.accessFlags = accessFlags;
    }

    void enclosingClassFromNestHost(ClassEntry thisClass) {
      if (this.enclosingClassName != null) {
        return;
      }
      String thisClassName = thisClass.name().stringValue();
      int currentClassIndex = thisClassName.lastIndexOf('$');
      if (currentClassIndex > 0) {
        this.enclosingClassName = ClassUtils.convertResourcePathToClassName(
                thisClassName.substring(0, currentClassIndex));
      }
    }

    void superClass(ClassEntry superClass) {
      this.superClassName = ClassUtils.convertResourcePathToClassName(
              superClass.name().stringValue());
    }

    void interfaces(List<ClassEntry> interfaces) {
      for (ClassEntry entry : interfaces) {
        this.interfaceNames.add(ClassUtils.convertResourcePathToClassName(entry.name().stringValue()));
      }
    }

    void nestMembers(String currentClassName, InnerClassesAttribute innerClasses) {
      for (InnerClassInfo classInfo : innerClasses.classes()) {
        String innerClassName = classInfo.innerClass().name().stringValue();
        if (currentClassName.equals(innerClassName)) {
          // the current class is an inner class
          this.innerAccessFlags = classInfo.flags();
          classInfo.outerClass().ifPresent(outerClass ->
                  this.enclosingClassName = ClassUtils.convertResourcePathToClassName(outerClass.name().stringValue()));
        }
        classInfo.outerClass().ifPresent(outerClass -> {
          if (outerClass.name().stringValue().equals(currentClassName)) {
            // collecting data about actual inner classes
            this.memberClassNames.add(ClassUtils.convertResourcePathToClassName(innerClassName));
          }
        });
      }
    }

    void mergedAnnotations(MergedAnnotations mergedAnnotations) {
      this.mergedAnnotations = mergedAnnotations;
    }

    void method(MethodModel method) {
      // Skip synthetic methods, constructors and static initializers before parsing them.
      if (!method.flags().has(AccessFlag.SYNTHETIC) && !method.methodName().equalsString("<init>") &&
              !method.methodName().equalsString("<clinit>")) {
        this.declaredMethods.add(ClassFileMethodMetadata.of(method, this.className, this.classLoader));
      }
    }

    ClassFileAnnotationMetadata build() {
      boolean independentInnerClass = (this.enclosingClassName != null) &&
              this.innerAccessFlags.contains(AccessFlag.STATIC);
      return new ClassFileAnnotationMetadata(this.className, this.accessFlags, this.enclosingClassName,
              this.superClassName, independentInnerClass, this.interfaceNames, this.memberClassNames,
              this.declaredMethods, this.mergedAnnotations);
    }
  }

}
