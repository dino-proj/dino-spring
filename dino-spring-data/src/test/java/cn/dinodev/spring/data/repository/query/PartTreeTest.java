// Copyright 2024 dinosdev.cn.
// SPDX-License-Identifier: Apache-2.0

package cn.dinodev.spring.data.repository.query;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import cn.dinodev.spring.data.meta.EntityMeta;
import lombok.Data;

@DisplayName("派生查询方法名解析")
class PartTreeTest {

  /** 含易混淆属性名的实体。 */
  @Data
  public static class Sample {
    private Long id;
    private String userID;
    private String status;
    private String android;
    private String brand;
    private String orderNo;
    private String createBy;
    private String login;
    private String notes;
    private String firstname;
  }

  private static final EntityMeta META = EntityMeta.of(Sample.class);

  private static List<String> props(final PartTree tree) {
    return tree.branches().stream().flatMap(List::stream).map(p -> p.property() + ":" + p.type()).toList();
  }

  @Test
  @DisplayName("属性名中的 And / Or / By / In / Not / Order 不会被误拆")
  void confusableNames() {
    assertEquals(List.of("userID:SIMPLE", "status:SIMPLE"), props(PartTree.parse("findByUserIDAndStatus", META)));
    assertEquals(List.of("android:SIMPLE", "brand:IN"), props(PartTree.parse("findByAndroidAndBrandIn", META)));
    assertEquals(List.of("orderNo:SIMPLE"), props(PartTree.parse("findByOrderNoOrderByCreateByDesc", META)));
    assertEquals(List.of("createBy:SIMPLE", "login:NOT"), props(PartTree.parse("findByCreateByAndLoginNot", META)));
    assertEquals(List.of("notes:IS_NULL"), props(PartTree.parse("findByNotesIsNull", META)));
    final PartTree tree = PartTree.parse("findByOrderNoOrderByCreateByDesc", META);
    assertEquals(List.of(new PartTree.Order("createBy", false)), tree.orders());
  }

  @Test
  @DisplayName("First / Top / Distinct 只按完整关键字识别")
  void subjectKeywords() {
    assertEquals(0, PartTree.parse("findFirstnameListByStatus", META).limit());
    assertEquals(1, PartTree.parse("findFirstByStatus", META).limit());
    assertEquals(10, PartTree.parse("findTop10ByStatus", META).limit());
    assertEquals(3, PartTree.parse("findDistinctTop3ByStatus", META).limit());
    assertTrue(PartTree.parse("findDistinctByStatus", META).distinct());
    assertFalse(PartTree.parse("findDistinctiveByStatus", META).distinct());
    assertTrue(PartTree.parse("findAllOrderByStatusAsc", META).branches().isEmpty());
  }
}
