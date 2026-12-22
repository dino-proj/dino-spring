// Copyright 2024 dinosdev.cn.
// SPDX-License-Identifier: Apache-2.0

package cn.dinodev.spring.core.http;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import org.jspecify.annotations.Nullable;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.http.client.ClientHttpRequestFactory;
import org.springframework.http.converter.HttpMessageConverter;
import org.springframework.http.converter.HttpMessageConverters;
import org.springframework.util.MimeTypeUtils;
import org.springframework.web.client.DefaultResponseErrorHandler;
import org.springframework.web.client.RestClient;
import org.springframework.web.util.DefaultUriBuilderFactory;

/**
 * 基于 {@link RestClient}、行为与 {@code RestTemplate} 一致的 HTTP 客户端，用于从已废弃的 RestTemplate 平滑迁移。
 *
 * <p>与直接使用 RestClient 的差异（均按 RestTemplate 处理）：
 * <ul>
 *   <li>URI 模板编码为 {@code URI_COMPONENT}（RestClient 默认 {@code TEMPLATE_AND_VALUES}）；</li>
 *   <li>按能读取响应类型的转换器计算 {@code Accept}（RestClient 默认不设置，即 {@code *}{@code /*}）；
 *       请求实体中显式设置的头优先；</li>
 *   <li>请求参数为 {@link HttpEntity} 时取其头与体；</li>
 *   <li>4xx/5xx 使用 {@link DefaultResponseErrorHandler}，异常消息包含请求方法与 URL。</li>
 * </ul>
 * 方法签名与 RestTemplate 同名方法一致，替换字段类型即可迁移。新代码建议直接使用 RestClient。
 *
 * <pre>{@code
 * var client = RestTemplateStyleClient.create(requestFactory,
 *     HttpMessageConverters.forClient().registerDefaults().withJsonConverter(snakeCaseConverter).build());
 * ResponseEntity<Resp> resp = client.postForEntity(url, req, Resp.class);
 * }</pre>
 *
 * @author Cody Lu
 */
public final class RestTemplateStyleClient {

  /** getForEntity 不走 HttpEntity 回调：不补 Content-Length。 */
  private static final Object NO_ENTITY = new Object();

  private final RestClient restClient;

  private final HttpMessageConverters converters;

  private final Map<Class<?>, List<MediaType>> acceptCache = new ConcurrentHashMap<>();

  private RestTemplateStyleClient(final RestClient restClient, final HttpMessageConverters converters) {
    this.restClient = restClient;
    this.converters = converters;
  }

  /**
   * 使用默认转换器（与 {@code new RestTemplate(requestFactory)} 相同）创建客户端。
   *
   * @param requestFactory 请求工厂（超时等在其上设置）
   * @return 客户端
   */
  public static RestTemplateStyleClient create(final ClientHttpRequestFactory requestFactory) {
    return create(requestFactory, HttpMessageConverters.forClient().registerDefaults().build());
  }

  /**
   * 使用指定转换器创建客户端。
   *
   * @param requestFactory 请求工厂（超时等在其上设置）
   * @param converters 消息转换器
   * @return 客户端
   */
  public static RestTemplateStyleClient create(final ClientHttpRequestFactory requestFactory,
      final HttpMessageConverters converters) {
    final DefaultUriBuilderFactory uriBuilderFactory = new DefaultUriBuilderFactory();
    uriBuilderFactory.setEncodingMode(DefaultUriBuilderFactory.EncodingMode.URI_COMPONENT);
    final RestClient client = RestClient.builder()
        .requestFactory(requestFactory)
        .uriBuilderFactory(uriBuilderFactory)
        .messageConverters(converters)
        .defaultStatusHandler(new DefaultResponseErrorHandler())
        .build();
    return new RestTemplateStyleClient(client, converters);
  }

  /**
   * 底层的 RestClient，需要流式 API 时使用（不会自动计算 Accept）。
   *
   * @return RestClient
   */
  public RestClient getRestClient() {
    return restClient;
  }

  /**
   * 同 {@code RestTemplate.getForEntity(String, Class, Object...)}。
   *
   * @param <T> 响应类型
   * @param url URI 模板
   * @param responseType 响应类型
   * @param uriVariables URI 变量
   * @return 响应
   */
  public <T> ResponseEntity<T> getForEntity(final String url, final Class<T> responseType,
      final Object... uriVariables) {
    return send(HttpMethod.GET, url, NO_ENTITY, responseType, uriVariables, null);
  }

  /**
   * 同 {@code RestTemplate.getForEntity(String, Class, Map)}。
   *
   * @param <T> 响应类型
   * @param url URI 模板
   * @param responseType 响应类型
   * @param uriVariables URI 变量
   * @return 响应
   */
  public <T> ResponseEntity<T> getForEntity(final String url, final Class<T> responseType,
      final Map<String, ?> uriVariables) {
    return send(HttpMethod.GET, url, NO_ENTITY, responseType, null, uriVariables);
  }

  /**
   * 同 {@code RestTemplate.postForEntity(String, Object, Class, Object...)}。
   *
   * @param <T> 响应类型
   * @param url URI 模板
   * @param request 请求体，或带头的 {@link HttpEntity}
   * @param responseType 响应类型
   * @param uriVariables URI 变量
   * @return 响应
   */
  public <T> ResponseEntity<T> postForEntity(final String url, @Nullable final Object request,
      final Class<T> responseType, final Object... uriVariables) {
    return send(HttpMethod.POST, url, request, responseType, uriVariables, null);
  }

  /**
   * 同 {@code RestTemplate.postForEntity(String, Object, Class, Map)}。
   *
   * @param <T> 响应类型
   * @param url URI 模板
   * @param request 请求体，或带头的 {@link HttpEntity}
   * @param responseType 响应类型
   * @param uriVariables URI 变量
   * @return 响应
   */
  public <T> ResponseEntity<T> postForEntity(final String url, @Nullable final Object request,
      final Class<T> responseType, final Map<String, ?> uriVariables) {
    return send(HttpMethod.POST, url, request, responseType, null, uriVariables);
  }

  /**
   * 同 {@code RestTemplate.exchange(String, HttpMethod, HttpEntity, Class, Object...)}。
   *
   * @param <T> 响应类型
   * @param url URI 模板
   * @param method 请求方法
   * @param requestEntity 请求实体，可为 null
   * @param responseType 响应类型
   * @param uriVariables URI 变量
   * @return 响应
   */
  public <T> ResponseEntity<T> exchange(final String url, final HttpMethod method,
      @Nullable final HttpEntity<?> requestEntity, final Class<T> responseType, final Object... uriVariables) {
    return send(method, url, requestEntity, responseType, uriVariables, null);
  }

  /**
   * 同 {@code RestTemplate.exchange(String, HttpMethod, HttpEntity, Class, Map)}。
   *
   * @param <T> 响应类型
   * @param url URI 模板
   * @param method 请求方法
   * @param requestEntity 请求实体，可为 null
   * @param responseType 响应类型
   * @param uriVariables URI 变量
   * @return 响应
   */
  public <T> ResponseEntity<T> exchange(final String url, final HttpMethod method,
      @Nullable final HttpEntity<?> requestEntity, final Class<T> responseType, final Map<String, ?> uriVariables) {
    return send(method, url, requestEntity, responseType, null, uriVariables);
  }

  private <T> ResponseEntity<T> send(final HttpMethod method, final String url, @Nullable final Object request,
      final Class<T> responseType, final Object @Nullable [] uriVariables,
      @Nullable final Map<String, ?> uriVariableMap) {
    final RestClient.RequestBodySpec spec = uriVariableMap != null
        ? restClient.method(method).uri(url, uriVariableMap)
        : restClient.method(method).uri(url, uriVariables == null ? new Object[0] : uriVariables);
    spec.headers(headers -> headers.setAccept(acceptCache.computeIfAbsent(responseType,
        type -> acceptFor(converters, type))));
    if (request == NO_ENTITY) {
      return spec.retrieve().toEntity(responseType);
    }
    Object body = request;
    if (request instanceof HttpEntity<?> entity) {
      spec.headers(headers -> entity.getHeaders().forEach(headers::put));
      body = entity.getBody();
    }
    if (body != null) {
      spec.body(body);
    } else {
      // 与 RestTemplate 的 HttpEntityRequestCallback 一致：无请求体时声明 Content-Length: 0，而不是空的分块请求体
      spec.headers(headers -> {
        if (headers.getContentLength() < 0) {
          headers.setContentLength(0L);
        }
      });
    }
    return spec.retrieve().toEntity(responseType);
  }

  /**
   * 与 RestTemplate 一致的 Accept：能读取响应类型的转换器所支持的媒体类型（去掉 charset、去重、按具体程度排序）。
   * 直接使用 RestClient 又需要与 RestTemplate 相同的 Accept 时可调用。
   *
   * @param converters 消息转换器
   * @param responseType 响应类型
   * @return 媒体类型
   */
  public static List<MediaType> acceptFor(final Iterable<HttpMessageConverter<?>> converters,
      final Class<?> responseType) {
    final List<MediaType> types = new ArrayList<>();
    for (HttpMessageConverter<?> converter : converters) {
      if (converter.canRead(responseType, null)) {
        for (MediaType mediaType : converter.getSupportedMediaTypes(responseType)) {
          final MediaType withoutCharset = mediaType.getCharset() != null
              ? new MediaType(mediaType.getType(), mediaType.getSubtype()) : mediaType;
          if (!types.contains(withoutCharset)) {
            types.add(withoutCharset);
          }
        }
      }
    }
    MimeTypeUtils.sortBySpecificity(types);
    return List.copyOf(types);
  }
}
