/*
 * Copyright 2010-2027 the original author or authors.
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *    https://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package org.mybatis.spring.aot;

import java.lang.annotation.Annotation;
import java.lang.reflect.GenericArrayType;
import java.lang.reflect.ParameterizedType;
import java.lang.reflect.Type;
import java.lang.reflect.WildcardType;
import java.util.HashSet;
import java.util.Set;

import org.apache.ibatis.annotations.DeleteProvider;
import org.apache.ibatis.annotations.InsertProvider;
import org.apache.ibatis.annotations.SelectProvider;
import org.apache.ibatis.annotations.UpdateProvider;
import org.apache.ibatis.reflection.TypeParameterResolver;
import org.mybatis.spring.mapper.MapperFactoryBean;
import org.springframework.aot.hint.MemberCategory;
import org.springframework.aot.hint.RuntimeHints;
import org.springframework.beans.factory.BeanFactory;
import org.springframework.beans.factory.BeanIsNotAFactoryException;
import org.springframework.beans.factory.FactoryBean;
import org.springframework.beans.factory.aot.BeanFactoryInitializationAotContribution;
import org.springframework.beans.factory.aot.BeanFactoryInitializationAotProcessor;
import org.springframework.beans.factory.config.ConfigurableListableBeanFactory;
import org.springframework.beans.factory.config.TypedStringValue;
import org.springframework.beans.factory.support.RootBeanDefinition;
import org.springframework.core.ResolvableType;
import org.springframework.util.ClassUtils;

/**
 * Registers the mapper types needed by MyBatis when Spring generates an AOT application.
 */
public class MapperBeanFactoryInitializationAotProcessor implements BeanFactoryInitializationAotProcessor {

  @Override
  public BeanFactoryInitializationAotContribution processAheadOfTime(ConfigurableListableBeanFactory beanFactory) {
    Set<Class<?>> mappers = new HashSet<>();
    for (String name : beanFactory.getBeanDefinitionNames()) {
      RootBeanDefinition definition = (RootBeanDefinition) beanFactory.getMergedBeanDefinition(name);
      if (definition.isAbstract()) {
        continue;
      }
      Class<?> factoryType;
      try {
        factoryType = beanFactory.getType(BeanFactory.FACTORY_BEAN_PREFIX + name, false);
      } catch (BeanIsNotAFactoryException ex) {
        continue;
      }
      if (factoryType == null || !MapperFactoryBean.class.isAssignableFrom(factoryType)) {
        continue;
      }
      Class<?> mapper = findMapperInterface(definition, beanFactory.getBeanClassLoader());
      if (mapper != null && mapper.isInterface()) {
        mappers.add(mapper);
        // The object type attribute is not copied into generated bean definitions.
        // Preserve the generic target type for type lookups without instantiating the factory.
        if (factoryType.getTypeParameters().length == 1) {
          ResolvableType targetType = ResolvableType.forClassWithGenerics(factoryType, mapper);
          if (targetType.as(MapperFactoryBean.class).getGeneric(0).resolve() == mapper) {
            definition.setTargetType(targetType);
          }
        }
      }
    }
    return mappers.isEmpty() ? null
        : (context, code) -> mappers.forEach(mapper -> registerMapper(context.getRuntimeHints(), mapper));
  }

  private Class<?> findMapperInterface(RootBeanDefinition definition, ClassLoader classLoader) {
    Object value = definition.getAttribute(FactoryBean.OBJECT_TYPE_ATTRIBUTE);
    if (value == null) {
      value = definition.getPropertyValues().get("mapperInterface");
    }
    if (value == null && definition.hasConstructorArgumentValues()) {
      var arguments = definition.getConstructorArgumentValues();
      var indexed = arguments.getIndexedArgumentValues().get(0);
      if (indexed != null) {
        value = indexed.getValue();
      } else if (!arguments.getGenericArgumentValues().isEmpty()) {
        value = arguments.getGenericArgumentValues().get(0).getValue();
      }
    }
    if (value instanceof TypedStringValue typed) {
      value = typed.getValue();
    }
    if (value instanceof Class<?> type) {
      return type;
    }
    if (value instanceof String name) {
      try {
        return ClassUtils.forName(name, classLoader);
      } catch (ClassNotFoundException ex) {
        throw new IllegalStateException("Cannot resolve mapper interface " + name, ex);
      }
    }
    return definition.getResolvableType().as(MapperFactoryBean.class).getGeneric(0).resolve();
  }

  private void registerMapper(RuntimeHints hints, Class<?> mapper) {
    hints.reflection().registerType(mapper, MemberCategory.INVOKE_PUBLIC_METHODS);
    hints.proxies().registerJdkProxy(mapper);
    hints.resources().registerPattern(mapper.getName().replace('.', '/') + ".xml");

    Set<Type> registered = new HashSet<>();
    for (var method : mapper.getMethods()) {
      registerType(hints, TypeParameterResolver.resolveReturnType(method, mapper), registered);
      for (Type type : TypeParameterResolver.resolveParamTypes(method, mapper)) {
        registerType(hints, type, registered);
      }
      registerProviders(hints, method.getAnnotationsByType(SelectProvider.class), registered);
      registerProviders(hints, method.getAnnotationsByType(InsertProvider.class), registered);
      registerProviders(hints, method.getAnnotationsByType(UpdateProvider.class), registered);
      registerProviders(hints, method.getAnnotationsByType(DeleteProvider.class), registered);
    }
  }

  private void registerProviders(RuntimeHints hints, Annotation[] annotations, Set<Type> registered) {
    for (Annotation annotation : annotations) {
      Class<?> value;
      Class<?> type;
      if (annotation instanceof SelectProvider provider) {
        value = provider.value();
        type = provider.type();
      } else if (annotation instanceof InsertProvider provider) {
        value = provider.value();
        type = provider.type();
      } else if (annotation instanceof UpdateProvider provider) {
        value = provider.value();
        type = provider.type();
      } else if (annotation instanceof DeleteProvider provider) {
        value = provider.value();
        type = provider.type();
      } else {
        continue;
      }
      registerType(hints, value, registered);
      registerType(hints, type, registered);
    }
  }

  private void registerType(RuntimeHints hints, Type type, Set<Type> registered) {
    if (type == null || !registered.add(type)) {
      return;
    }
    if (type instanceof Class<?> clazz) {
      if (clazz.isArray()) {
        registerType(hints, clazz.getComponentType(), registered);
      } else if (!clazz.isPrimitive() && !clazz.getName().startsWith("java.") && clazz != Void.class) {
        hints.reflection().registerType(clazz, MemberCategory.INVOKE_DECLARED_CONSTRUCTORS,
            MemberCategory.INVOKE_PUBLIC_METHODS, MemberCategory.INVOKE_DECLARED_METHODS,
            MemberCategory.ACCESS_DECLARED_FIELDS);
      }
    } else if (type instanceof ParameterizedType parameterized) {
      registerType(hints, parameterized.getRawType(), registered);
      for (Type argument : parameterized.getActualTypeArguments()) {
        registerType(hints, argument, registered);
      }
    } else if (type instanceof GenericArrayType array) {
      registerType(hints, array.getGenericComponentType(), registered);
    } else if (type instanceof WildcardType wildcard) {
      for (Type bound : wildcard.getUpperBounds()) {
        registerType(hints, bound, registered);
      }
      for (Type bound : wildcard.getLowerBounds()) {
        registerType(hints, bound, registered);
      }
    }
  }
}
