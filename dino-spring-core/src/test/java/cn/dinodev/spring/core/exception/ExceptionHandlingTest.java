// Copyright 2024 dinosdev.cn.
// SPDX-License-Identifier: Apache-2.0

package cn.dinodev.spring.core.exception;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.boot.jdbc.autoconfigure.DataSourceAutoConfiguration;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import cn.dinodev.spring.commons.exception.BusinessException;
import cn.dinodev.spring.commons.response.Response;
import cn.dinodev.spring.commons.response.Status;
import jakarta.servlet.Filter;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.constraints.Min;

@DisplayName("异常处理（内嵌 Tomcat）")
class ExceptionHandlingTest {

  private static ConfigurableApplicationContext context;
  private static final HttpClient CLIENT = HttpClient.newHttpClient();

  @Configuration
  @EnableAutoConfiguration(exclude = DataSourceAutoConfiguration.class)
  @Import({ GlobalExceptionHandler.class, FallbackExceptionHandler.class, ErrorRethrowController.class,
      ProbeController.class })
  static class App {
    @Bean
    FilterRegistrationBean<Filter> failingFilter() {
      final var bean = new FilterRegistrationBean<Filter>((req, resp, chain) -> {
        throw new IllegalStateException("secret detail");
      });
      bean.addUrlPatterns("/filtered");
      return bean;
    }
  }

  @RestController
  static class ProbeController {
    @GetMapping("/state")
    Response<Void> state() {
      throw new IllegalStateException("secret detail");
    }

    @GetMapping("/wrapped")
    Response<Void> wrapped() {
      throw new IllegalStateException(BusinessException.of(Status.CODE.FAIL_EXISTS));
    }

    @GetMapping("/callback")
    Response<Void> callback(final HttpServletResponse response) {
      response.setStatus(500);
      throw new IllegalStateException("retry me");
    }

    @GetMapping("/partial")
    void partial(final HttpServletResponse response) throws IOException {
      response.setContentLength(1000);
      response.getOutputStream().write("partial".getBytes());
      response.flushBuffer();
      throw new IllegalStateException("broken");
    }

    @PostMapping("/body")
    Map<String, Object> body(@RequestBody final Map<String, Object> body) {
      return body;
    }

    @GetMapping("/param")
    int param(@RequestParam final int num) {
      return num;
    }

    @GetMapping("/valid")
    int valid(@RequestParam @Min(value = 1, message = "太小") final int num) {
      return num;
    }
  }

  @BeforeAll
  static void start() {
    context = new SpringApplicationBuilder(App.class).run("--server.port=0");
  }

  @AfterAll
  static void stop() {
    context.close();
  }

  private static HttpResponse<String> send(final String method, final String path, final String body,
      final String accept) throws Exception {
    final var uri = URI.create("http://127.0.0.1:" + context.getEnvironment().getProperty("local.server.port") + path);
    return CLIENT.send(HttpRequest.newBuilder(uri).header("Content-Type", "application/json").header("Accept", accept)
        .method(method, HttpRequest.BodyPublishers.ofString(body)).build(), HttpResponse.BodyHandlers.ofString());
  }

  private static void assertFail(final int httpStatus, final Status.CODE code, final HttpResponse<String> resp) {
    assertEquals(httpStatus, resp.statusCode(), resp.body());
    assertTrue(resp.body().contains("\"code\":" + code.getCode()), () -> resp.uri() + " => " + resp.body());
    assertFalse(resp.body().contains("secret"), "exception detail must not leak");
  }

  @Test
  @DisplayName("未单独处理的异常返回 200 与系统异常 code，过滤器中的异常与非 JSON 的 Accept 也一样")
  void unhandled() throws Exception {
    assertFail(200, Status.CODE.FAIL_EXCEPTION, send("GET", "/state", "", "application/json"));
    assertFail(200, Status.CODE.FAIL_EXCEPTION, send("GET", "/filtered", "", "application/json"));
    assertFail(200, Status.CODE.FAIL_EXCEPTION, send("GET", "/state", "", "text/event-stream"));
  }

  @Test
  @DisplayName("被包装的业务异常与参数类型错误仍按 cause 返回原来的 code")
  void causeStillMatched() throws Exception {
    assertFail(200, Status.CODE.FAIL_EXISTS, send("GET", "/wrapped", "", "application/json"));
    assertFail(200, Status.CODE.FAIL_INVALID_PARAM, send("GET", "/param?num=x", "", "application/json"));
  }

  @Test
  @DisplayName("请求格式错误返回 200 与参数错误 code；地址不存在保留 404")
  void badRequest() throws Exception {
    assertFail(200, Status.CODE.FAIL_INVALID_PARAM, send("POST", "/body", "{bad", "application/json"));
    assertFail(200, Status.CODE.FAIL_INVALID_PARAM, send("GET", "/param", "", "application/json"));
    assertFail(200, Status.CODE.FAIL_INVALID_PARAM, send("POST", "/param", "", "application/json"));
    final var invalid = send("GET", "/valid?num=0", "", "application/json");
    assertFail(200, Status.CODE.FAIL_VALIDATION, invalid);
    assertTrue(invalid.body().contains("太小"));
    assertFail(404, Status.CODE.FAIL_NOT_FOUND, send("GET", "/none", "", "application/json"));
  }

  @Test
  @DisplayName("接口预先设置的失败状态不被覆盖（支付回调依赖它触发重试）")
  void presetStatusKept() throws Exception {
    assertFail(500, Status.CODE.FAIL_EXCEPTION, send("GET", "/callback", "", "application/json"));
  }

  @Test
  @DisplayName("响应已开始输出后出错：中断连接，不追加 JSON")
  void committedResponse() {
    assertThrows(IOException.class, () -> send("GET", "/partial", "", "*/*"));
  }

  @Test
  @DisplayName("兜底处理器排在 GlobalExceptionHandler 之后")
  void ordering() {
    assertEquals(List.of(GlobalExceptionHandler.class, FallbackExceptionHandler.class),
        org.springframework.web.method.ControllerAdviceBean.findAnnotatedBeans(context).stream()
            .map(org.springframework.web.method.ControllerAdviceBean::getBeanType)
            .filter(type -> type.getPackage().equals(GlobalExceptionHandler.class.getPackage())).toList());
  }
}
