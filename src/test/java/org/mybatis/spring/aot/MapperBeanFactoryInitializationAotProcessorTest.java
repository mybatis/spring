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

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.aot.hint.predicate.RuntimeHintsPredicates.proxies;
import static org.springframework.aot.hint.predicate.RuntimeHintsPredicates.reflection;
import static org.springframework.aot.hint.predicate.RuntimeHintsPredicates.resource;

import java.util.List;

import org.apache.ibatis.annotations.DeleteProvider;
import org.apache.ibatis.annotations.InsertProvider;
import org.apache.ibatis.annotations.SelectProvider;
import org.apache.ibatis.annotations.UpdateProvider;
import org.junit.jupiter.api.Test;
import org.mybatis.spring.mapper.MapperFactoryBean;
import org.springframework.aot.generate.DefaultGenerationContext;
import org.springframework.aot.generate.GeneratedFiles;
import org.springframework.aot.generate.InMemoryGeneratedFiles;
import org.springframework.aot.generate.NameGenerator;
import org.springframework.beans.factory.FactoryBean;
import org.springframework.beans.factory.support.RootBeanDefinition;
import org.springframework.context.aot.ApplicationContextAotGenerator;
import org.springframework.context.support.GenericApplicationContext;
import org.springframework.javapoet.ClassName;

class MapperBeanFactoryInitializationAotProcessorTest {

  @Test
  void registersMapperHintsAndPreservesTheFactoryTargetTypeInGeneratedDefinitions() throws Exception {
    try (var context = new GenericApplicationContext()) {
      var definition = new RootBeanDefinition(MapperFactoryBean.class);
      definition.getConstructorArgumentValues().addGenericArgumentValue(ExampleMapper.class);
      definition.setAttribute(FactoryBean.OBJECT_TYPE_ATTRIBUTE, ExampleMapper.class);
      context.registerBeanDefinition("exampleMapper", definition);
      var genericDefinition = new RootBeanDefinition(MapperFactoryBean.class);
      genericDefinition.setAttribute(FactoryBean.OBJECT_TYPE_ATTRIBUTE, GenericOnlyMapper.class);
      genericDefinition.getConstructorArgumentValues().addGenericArgumentValue(GenericOnlyMapper.class);
      context.registerBeanDefinition("genericMapper", genericDefinition);
      context.registerBeanDefinition("unrelated", new RootBeanDefinition(String.class));

      var files = new InMemoryGeneratedFiles();
      var generation = new DefaultGenerationContext(
          new NameGenerator(ClassName.get("org.mybatis.spring.aot", "MapperAotTests")), files);
      new ApplicationContextAotGenerator().processAheadOfTime(context, generation);
      generation.writeGeneratedContent();

      var hints = generation.getRuntimeHints();
      assertThat(proxies().forInterfaces(ExampleMapper.class).test(hints)).isTrue();
      assertThat(reflection().onType(ExampleMapper.class).test(hints)).isTrue();
      assertThat(reflection().onType(ExampleRecord.class).test(hints)).isTrue();
      assertThat(reflection().onFieldAccess(ExampleRecord.class, "name").test(hints)).isTrue();
      assertThat(reflection().onType(GenericOnlyRecord.class).test(hints)).isTrue();
      assertThat(reflection().onType(SqlProvider.class).test(hints)).isTrue();
      assertThat(resource().forResource(ExampleMapper.class.getName().replace('.', '/') + ".xml").test(hints)).isTrue();

      var source = new StringBuilder();
      for (String path : files.getGeneratedFiles(GeneratedFiles.Kind.SOURCE).keySet()) {
        source.append(files.getGeneratedFileContent(GeneratedFiles.Kind.SOURCE, path));
      }
      assertThat(source.toString()).contains("forClassWithGenerics", "ExampleMapper");
    }
  }

  @Test
  void supportsMapperInterfaceProvidedAsAPropertyWithoutInstantiatingTheFactory() {
    var factory = new org.springframework.beans.factory.support.DefaultListableBeanFactory();
    var definition = new RootBeanDefinition(MapperFactoryBean.class);
    definition.getPropertyValues().add("mapperInterface", ExampleMapper.class);
    factory.registerBeanDefinition("exampleMapper", definition);
    var contribution = new MapperBeanFactoryInitializationAotProcessor().processAheadOfTime(factory);
    assertThat(contribution).isNotNull();
    assertThat(factory.containsSingleton("exampleMapper")).isFalse();
    assertThat(factory.getType("exampleMapper", false)).isEqualTo(ExampleMapper.class);
  }

  @Test
  void preservesGenericCustomFactoryTypesAndResolvesInheritedMapperMethods() {
    var factory = new org.springframework.beans.factory.support.DefaultListableBeanFactory();
    var definition = new RootBeanDefinition(CustomMapperFactoryBean.class);
    definition.setAttribute(FactoryBean.OBJECT_TYPE_ATTRIBUTE, GenericOnlyMapper.class);
    factory.registerBeanDefinition("customMapper", definition);
    var contribution = new MapperBeanFactoryInitializationAotProcessor().processAheadOfTime(factory);
    assertThat(contribution).isNotNull();
    assertThat(factory.getType("customMapper", false)).isEqualTo(GenericOnlyMapper.class);
    assertThat(factory.containsSingleton("customMapper")).isFalse();
  }

  @Test
  void ignoresUnrelatedBeans() {
    var factory = new org.springframework.beans.factory.support.DefaultListableBeanFactory();
    factory.registerBeanDefinition("unrelated", new RootBeanDefinition(String.class));
    assertThat(new MapperBeanFactoryInitializationAotProcessor().processAheadOfTime(factory)).isNull();
  }

  static class CustomMapperFactoryBean<T> extends MapperFactoryBean<T> {
  }

  interface GenericOnlyMapper extends GenericMapper<GenericOnlyRecord> {
  }

  record GenericOnlyRecord(String value) {
  }

  interface GenericMapper<T> {
    List<T> find(T example);
  }

  interface ExampleMapper extends GenericMapper<ExampleRecord> {
    @SelectProvider(type = SqlProvider.class, method = "select")
    ExampleRecord select();

    @InsertProvider(value = SqlProvider.class, method = "insert")
    int insert(ExampleRecord value);

    @UpdateProvider(type = SqlProvider.class, method = "insert")
    int update(ExampleRecord value);

    @DeleteProvider(type = SqlProvider.class, method = "insert")
    int delete(ExampleRecord value);
  }

  record ExampleRecord(String name) {
  }

  static class SqlProvider {
    public static String select() {
      return "select 1";
    }

    public static String insert() {
      return "insert into example values (1)";
    }
  }
}
