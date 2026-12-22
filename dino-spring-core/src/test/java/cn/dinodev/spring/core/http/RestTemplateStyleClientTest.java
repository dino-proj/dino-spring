// Copyright 2024 dinosdev.cn.
// SPDX-License-Identifier: Apache-2.0

package cn.dinodev.spring.core.http;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.function.Supplier;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.http.converter.HttpMessageConverters;
import org.springframework.http.converter.json.JacksonJsonHttpMessageConverter;
import org.springframework.web.client.RestTemplate;

import com.sun.net.httpserver.HttpServer;

import tools.jackson.databind.PropertyNamingStrategies;
import tools.jackson.databind.json.JsonMapper;

@DisplayName("RestTemplateStyleClient 与 RestTemplate 行为一致")
@SuppressWarnings("removal")
class RestTemplateStyleClientTest {

  /** 请求 DTO。 */
  public record Req(String userName, int age) {
  }

  /** 响应 DTO。 */
  public record Resp(String userName, Integer age) {
  }

  private HttpServer server;
  private final List<String> captured = new ArrayList<>();
  private final JsonMapper snakeCase = JsonMapper.builder()
      .propertyNamingStrategy(PropertyNamingStrategies.SNAKE_CASE).build();

  @BeforeEach
  void start() throws IOException {
    server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
    server.createContext("/", ex -> {
      final Map<String, Object> req = new TreeMap<>();
      req.put("method", ex.getRequestMethod());
      req.put("uri", ex.getRequestURI().getRawPath()
          + (ex.getRequestURI().getRawQuery() == null ? "" : "?" + ex.getRequestURI().getRawQuery()));
      ex.getRequestHeaders().forEach((k, v) -> {
        final String key = k.toLowerCase(java.util.Locale.ROOT);
        if (!"host".equals(key) && !"connection".equals(key) && !"user-agent".equals(key)) {
          req.put(key, v);
        }
      });
      req.put("body", new String(ex.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
      captured.add(req.toString());
      final boolean text = ex.getRequestURI().getPath().startsWith("/text");
      final byte[] out = (text ? "文本" : "{\"user_name\":\"张三\",\"age\":3}").getBytes(StandardCharsets.UTF_8);
      ex.getResponseHeaders().add("Content-Type", text ? "text/plain;charset=UTF-8" : "application/json");
      ex.sendResponseHeaders(ex.getRequestURI().getPath().startsWith("/err") ? 500 : 200, out.length);
      ex.getResponseBody().write(out);
      ex.close();
    });
    server.start();
  }

  @AfterEach
  void stop() {
    server.stop(0);
  }

  private String url(final String path) {
    return "http://127.0.0.1:" + server.getAddress().getPort() + path;
  }

  private Object outcome(final Supplier<ResponseEntity<?>> call) {
    try {
      final ResponseEntity<?> e = call.get();
      final Object body = e.getBody() instanceof byte[] bytes ? new String(bytes, StandardCharsets.UTF_8) : e.getBody();
      return List.of(e.getStatusCode().value(), String.valueOf(body), captured);
    } catch (RuntimeException e) {
      return List.of(e.getClass().getName(), String.valueOf(e.getMessage()), captured);
    }
  }

  private interface Call {
    ResponseEntity<?> run(RestTemplate template, RestTemplateStyleClient client, boolean legacy);
  }

  private void same(final boolean snake, final Call call) {
    final var factory = new SimpleClientHttpRequestFactory();
    final var builder = HttpMessageConverters.forClient().registerDefaults();
    final var converters = (snake ? builder.withJsonConverter(new JacksonJsonHttpMessageConverter(snakeCase))
        : builder).build();
    final var template = new RestTemplate(factory);
    if (snake) {
      template.getMessageConverters().replaceAll(c -> c instanceof JacksonJsonHttpMessageConverter
          ? new JacksonJsonHttpMessageConverter(snakeCase) : c);
    }
    final var client = RestTemplateStyleClient.create(factory, converters);
    captured.clear();
    final String expected = outcome(() -> call.run(template, client, true)).toString();
    captured.clear();
    final String actual = outcome(() -> call.run(template, client, false)).toString();
    assertThat(actual).isEqualTo(expected);
  }

  @Test
  @DisplayName("GET：URI 编码（含已编码字符、中文、模板变量）、Accept、响应映射")
  void get() {
    final String q = url("/json?ip=1.2.3.4&name=中文 空格&enc=a%2Bb");
    same(true, (t, c, legacy) -> legacy ? t.getForEntity(q, Resp.class) : c.getForEntity(q, Resp.class));
    same(false, (t, c, legacy) -> legacy ? t.getForEntity(url("/text/{id}?x={x}"), String.class, "a b", "中")
        : c.getForEntity(url("/text/{id}?x={x}"), String.class, "a b", "中"));
    same(false, (t, c, legacy) -> legacy ? t.getForEntity(url("/json?k={k}"), Map.class, Map.of("k", "v&w"))
        : c.getForEntity(url("/json?k={k}"), Map.class, Map.of("k", "v&w")));
    same(false, (t, c, legacy) -> legacy ? t.getForEntity(url("/bin"), byte[].class)
        : c.getForEntity(url("/bin"), byte[].class));
  }

  @Test
  @DisplayName("POST / exchange：对象与 HttpEntity 请求体，显式请求头覆盖 Accept")
  void post() {
    final Req req = new Req("李四", 18);
    same(true, (t, c, legacy) -> legacy ? t.postForEntity(url("/json"), req, Resp.class)
        : c.postForEntity(url("/json"), req, Resp.class));
    final HttpHeaders headers = new HttpHeaders();
    headers.setContentType(MediaType.APPLICATION_JSON);
    headers.setAccept(List.of(MediaType.APPLICATION_JSON));
    headers.set("X-Key", "k");
    final HttpEntity<Req> entity = new HttpEntity<>(req, headers);
    same(true, (t, c, legacy) -> legacy ? t.postForEntity(url("/json"), entity, Resp.class)
        : c.postForEntity(url("/json"), entity, Resp.class));
    same(false, (t, c, legacy) -> legacy ? t.exchange(url("/json/{id}"), HttpMethod.PUT, entity, String.class, 7)
        : c.exchange(url("/json/{id}"), HttpMethod.PUT, entity, String.class, 7));
    same(false, (t, c, legacy) -> legacy ? t.exchange(url("/json"), HttpMethod.DELETE, null, String.class)
        : c.exchange(url("/json"), HttpMethod.DELETE, null, String.class));
  }

  @Test
  @DisplayName("4xx/5xx：异常类型与消息（含方法与 URL）一致")
  void errors() {
    same(true, (t, c, legacy) -> legacy ? t.postForEntity(url("/err"), new Req("a", 1), Resp.class)
        : c.postForEntity(url("/err"), new Req("a", 1), Resp.class));
    same(false, (t, c, legacy) -> legacy ? t.getForEntity(url("/err?x={x}"), String.class, "1")
        : c.getForEntity(url("/err?x={x}"), String.class, "1"));
  }
}
