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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.times;

import java.sql.SQLException;

import org.apache.ibatis.exceptions.PersistenceException;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.springframework.jdbc.BadSqlGrammarException;
import org.springframework.jdbc.UncategorizedSQLException;
import org.springframework.jdbc.support.SQLExceptionTranslator;
import org.springframework.jdbc.support.SQLStateSQLExceptionTranslator;

class MyBatisExceptionTranslatorTest {

  @Test
  void shouldNonPersistenceExceptionBeTranslatedToNull() {
    var sqlExceptionTranslator = Mockito.mock(SQLExceptionTranslator.class);
    var translator = new MyBatisExceptionTranslator(() -> sqlExceptionTranslator, false);
    var e = translator.translateExceptionIfPossible(new RuntimeException());
    assertNull(e);
    Mockito.verifyNoInteractions(sqlExceptionTranslator);
  }

  @Test
  void shouldSqlExceptionBeTranslatedToUncategorizedSqlException() {
    var msg = "Error!";
    var sqlException = new SQLException(msg);
    var sqlExceptionTranslator = Mockito.mock(SQLExceptionTranslator.class);
    var translator = new MyBatisExceptionTranslator(() -> sqlExceptionTranslator, false);
    var e = translator.translateExceptionIfPossible(new PersistenceException(sqlException));
    assertTrue(e instanceof UncategorizedSQLException);
    Mockito.verify(sqlExceptionTranslator, times(1)).translate(SQLException.class.getName() + ": " + msg + "\n", null,
        sqlException);
  }

  @Test
  void shouldNestedSqlExceptionPreserveParentMessage() {
    var msg = "Error querying database. The error may exist in BlogMapper.xml.";
    var sqlException = new SQLException("Bad SQL", "42000");
    var translator = new MyBatisExceptionTranslator(SQLStateSQLExceptionTranslator::new, false);
    var e = translator.translateExceptionIfPossible(
        new PersistenceException(msg, new PersistenceException("Inner error!", sqlException)));
    assertTrue(e instanceof BadSqlGrammarException);
    assertTrue(e.getMessage().startsWith(msg));
    assertSame(sqlException, e.getCause());
  }

  @Test
  void shouldNestedSqlExceptionFallbackPreserveParentMessage() {
    var msg = "Error querying database. The error may exist in BlogMapper.xml.";
    var sqlException = new SQLException("Driver error");
    var translator = new MyBatisExceptionTranslator(SQLStateSQLExceptionTranslator::new, false);
    var e = translator.translateExceptionIfPossible(
        new PersistenceException(msg, new PersistenceException("Inner error!", sqlException)));
    assertTrue(e instanceof UncategorizedSQLException);
    assertTrue(e.getMessage().startsWith(msg));
    assertSame(sqlException, e.getCause());
  }

  @Test
  void shouldNestedSqlExceptionUseChildMessageWhenParentMessageIsNull() {
    var msg = "Inner error!";
    var sqlException = new SQLException("Bad SQL", "42000");
    var translator = new MyBatisExceptionTranslator(SQLStateSQLExceptionTranslator::new, false);
    var e = translator
        .translateExceptionIfPossible(new PersistenceException(null, new PersistenceException(msg, sqlException)));
    assertTrue(e instanceof BadSqlGrammarException);
    assertTrue(e.getMessage().startsWith(msg));
    assertSame(sqlException, e.getCause());
  }

  @Test
  void shouldPersistenceExceptionBeTranslatedToMyBatisSystemException() {
    var msg = "Error!";
    var sqlExceptionTranslator = Mockito.mock(SQLExceptionTranslator.class);
    var translator = new MyBatisExceptionTranslator(() -> sqlExceptionTranslator, false);
    var e = translator.translateExceptionIfPossible(new PersistenceException(msg));
    assertTrue(e instanceof MyBatisSystemException);
    assertEquals(msg, e.getMessage());
  }

  @Test
  void shouldNestedPersistenceExceptionReportsMsgOfParentException() {
    var msg = "Error!";
    var sqlExceptionTranslator = Mockito.mock(SQLExceptionTranslator.class);
    var translator = new MyBatisExceptionTranslator(() -> sqlExceptionTranslator, false);
    var e = translator
        .translateExceptionIfPossible(new PersistenceException(msg, new PersistenceException("Inner error!")));
    assertTrue(e instanceof MyBatisSystemException);
    assertEquals(msg, e.getMessage());
  }

  @Test
  void shouldNestedPersistenceExceptionReportsMsgOfChildExceptionIfParentsMsgIsNull() {
    var msg = "Error!";
    var sqlExceptionTranslator = Mockito.mock(SQLExceptionTranslator.class);
    var translator = new MyBatisExceptionTranslator(() -> sqlExceptionTranslator, false);
    var e = translator.translateExceptionIfPossible(new PersistenceException(null, new PersistenceException(msg)));
    assertTrue(e instanceof MyBatisSystemException);
    assertEquals(msg, e.getMessage());
  }

}
