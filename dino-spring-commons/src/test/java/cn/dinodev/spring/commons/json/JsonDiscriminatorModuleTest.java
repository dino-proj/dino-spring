// Copyright 2024 dinosdev.cn.
// SPDX-License-Identifier: Apache-2.0
package cn.dinodev.spring.commons.json;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import com.fasterxml.jackson.annotation.JsonTypeName;

import cn.dinodev.spring.commons.json.annotation.JsonDiscriminator;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

class JsonDiscriminatorModuleTest {

  private static final JsonMapper MAPPER = JsonMapper.builder().addModule(new JsonDiscriminatorModule()).build();

  @BeforeAll
  static void register() throws Exception {
    AnnotionedJsonTypeIdResolver.addAnnotion(JsonTypeName.class, JsonTypeName::value,
        "cn.dinodev.spring.commons.json");
  }

  @Test
  void roundTripUsesCustomDiscriminatorProperty() {
    var circle = new TestCircle();
    circle.radius = 3;
    var json = MAPPER.writerFor(TestShape.class).writeValueAsString(circle);
    assertThat(json).contains("\"kind\":\"circle\"").contains("\"radius\":3");

    List<TestShape> shapes = MAPPER.readValue(
        "[{\"kind\":\"circle\",\"radius\":2},{\"kind\":\"square\",\"side\":5}]",
        new TypeReference<List<TestShape>>() {
        });
    assertThat(shapes.get(0)).isInstanceOf(TestCircle.class);
    assertThat(((TestSquare) shapes.get(1)).side).isEqualTo(5);
  }
}

@JsonDiscriminator(property = "kind")
interface TestShape {
}

@JsonTypeName("circle")
class TestCircle implements TestShape {
  public int radius;
}

@JsonTypeName("square")
class TestSquare implements TestShape {
  public int side;
}
