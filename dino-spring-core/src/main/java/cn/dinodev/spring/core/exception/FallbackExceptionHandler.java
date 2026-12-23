// Copyright 2024 dinosdev.cn.
// SPDX-License-Identifier: Apache-2.0

package cn.dinodev.spring.core.exception;

import java.util.stream.Collectors;

import org.springframework.context.MessageSourceResolvable;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.ErrorResponse;
import org.springframework.web.bind.ServletRequestBindingException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.HandlerMethodValidationException;
import org.springframework.web.multipart.MultipartException;
import org.springframework.web.servlet.NoHandlerFoundException;
import org.springframework.web.servlet.resource.NoResourceFoundException;
import org.springframework.web.util.DisconnectedClientHelper;

import cn.dinodev.spring.commons.response.Response;
import cn.dinodev.spring.commons.response.Status;
import jakarta.servlet.RequestDispatcher;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.extern.slf4j.Slf4j;

/**
 * 兜底异常处理：{@link GlobalExceptionHandler} 未处理的异常也返回 {@link Response}，由其中的 code 区分错误。
 *
 * <p>不修改 HTTP 状态码（默认即 200）：回调类接口会预先设置失败状态，依赖它触发对方重试，因此不要改用
 * {@code ResponseEntity}。
 *
 * <p>必须与 {@link GlobalExceptionHandler} 分开并排在其后：同一个类中一旦声明了 {@code Exception} 的处理方法，
 * Spring 不再按 cause 匹配，被包装的业务异常会丢失原来的 code。
 *
 * @author Cody Lu
 */
@Slf4j
@RestControllerAdvice
@Order(Ordered.LOWEST_PRECEDENCE)
public class FallbackExceptionHandler {

  /**
   * 处理无法解析的请求：请求体格式错误、缺少参数、上传内容不合法等
   * @param request HTTP请求对象
   * @param ex 异常
   * @return 包含错误信息的响应对象
   */
  @ExceptionHandler({ HttpMessageNotReadableException.class, ServletRequestBindingException.class,
      MultipartException.class })
  public HttpEntity<Response<Void>> badRequestHandler(HttpServletRequest request, Exception ex) {
    log.warn("bad request on {}: {}", uri(request), ex.getMessage());
    return json(Status.CODE.FAIL_INVALID_PARAM);
  }

  /**
   * 处理方法参数上的校验异常
   * @param request HTTP请求对象
   * @param ex 校验异常
   * @return 包含错误信息的响应对象
   */
  @ExceptionHandler(HandlerMethodValidationException.class)
  public HttpEntity<Response<Void>> methodValidationHandler(HttpServletRequest request,
      HandlerMethodValidationException ex) {
    if (ex.isForReturnValue()) {
      log.error("return value validation failed on {}", uri(request), ex);
      return json(Status.CODE.FAIL_EXCEPTION);
    }
    log.warn("validation failed on {}: {}", uri(request), ex.getMessage());
    var msg = ex.getAllErrors().stream().map(MessageSourceResolvable::getDefaultMessage)
        .collect(Collectors.joining("\n"));
    return json(Status.CODE.FAIL_VALIDATION.withMsg(msg));
  }

  /**
   * 处理不存在的地址，保留 HTTP 404
   * @param request HTTP请求对象
   * @param response HTTP响应对象
   * @return 包含错误信息的响应对象
   */
  @ExceptionHandler({ NoResourceFoundException.class, NoHandlerFoundException.class })
  public HttpEntity<Response<Void>> notFoundHandler(HttpServletRequest request, HttpServletResponse response) {
    if (log.isDebugEnabled()) {
      log.debug("no handler for {}", uri(request));
    }
    response.setStatus(HttpStatus.NOT_FOUND.value());
    return json(Status.CODE.FAIL_NOT_FOUND);
  }

  /**
   * 处理其他所有异常
   * @param request HTTP请求对象
   * @param response HTTP响应对象
   * @param ex 异常
   * @return 包含错误信息的响应对象，不含异常细节
   * @throws Exception 响应已开始输出或客户端已断开时原样抛出，避免在已输出的内容后追加 JSON
   */
  @ExceptionHandler(Exception.class)
  public HttpEntity<Response<Void>> exceptionHandler(HttpServletRequest request, HttpServletResponse response,
      Exception ex) throws Exception {
    if (response.isCommitted() || DisconnectedClientHelper.isClientDisconnectedException(ex)) {
      throw ex;
    }
    if (ex instanceof ErrorResponse error && error.getStatusCode().is4xxClientError()) {
      log.warn("bad request on {}: {}", uri(request), ex.getMessage());
      return json(Status.CODE.FAIL_INVALID_PARAM);
    }
    log.error("unhandled exception on {}", uri(request), ex);
    return json(Status.CODE.FAIL_EXCEPTION);
  }

  /** 过滤器中的异常经 /error 转发到达，此时取原始请求的地址。 */
  private static Object uri(HttpServletRequest request) {
    var origin = request.getAttribute(RequestDispatcher.ERROR_REQUEST_URI);
    return origin == null ? request.getRequestURI() : origin;
  }

  /** 显式指定类型，不受请求 Accept 头影响。 */
  private static HttpEntity<Response<Void>> json(Status status) {
    var headers = new HttpHeaders();
    headers.setContentType(MediaType.APPLICATION_JSON);
    return new HttpEntity<>(Response.fail(status), headers);
  }
}
