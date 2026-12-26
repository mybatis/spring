/*
 * Copyright 2010-2026 the original author or authors.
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
package org.mybatis.spring;

import static org.assertj.core.api.Assertions.assertThat;

import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.embedded.EmbeddedDatabaseBuilder;
import org.springframework.jdbc.datasource.embedded.EmbeddedDatabaseType;
import org.springframework.transaction.support.DefaultTransactionDefinition;

class SavepointCacheTest {

  @Test
  void clearLocalCacheAfterSavepointRollback() throws Exception {
    var database = new EmbeddedDatabaseBuilder().generateUniqueName(true).setType(EmbeddedDatabaseType.HSQL).build();
    try {
      var jdbc = new JdbcTemplate(database);
      jdbc.execute("create table sample (id integer primary key, amount integer)");
      jdbc.update("insert into sample (id, amount) values (1, 10)");

      var factoryBean = new SqlSessionFactoryBean();
      factoryBean.setDataSource(database);
      var factory = factoryBean.getObject();
      factory.getConfiguration().addMapper(SampleMapper.class);
      var template = new SqlSessionTemplate(factory);
      var mapper = template.getMapper(SampleMapper.class);
      var manager = new DataSourceTransactionManager(database);
      var status = manager.getTransaction(new DefaultTransactionDefinition());
      try {
        assertThat(mapper.amount()).isEqualTo(10);
        Object savepoint = status.createSavepoint();
        mapper.updateAmount();
        assertThat(mapper.amount()).isEqualTo(20);

        status.rollbackToSavepoint(savepoint);
        assertThat(jdbc.queryForObject("select amount from sample where id = 1", Integer.class)).isEqualTo(10);
        assertThat(mapper.amount()).isEqualTo(20);

        template.clearCache();
        assertThat(mapper.amount()).isEqualTo(10);
        status.releaseSavepoint(savepoint);
      } finally {
        manager.rollback(status);
      }
    } finally {
      database.shutdown();
    }
  }

  interface SampleMapper {
    @Select("select amount from sample where id = 1")
    int amount();

    @Update("update sample set amount = 20 where id = 1")
    void updateAmount();
  }
}
