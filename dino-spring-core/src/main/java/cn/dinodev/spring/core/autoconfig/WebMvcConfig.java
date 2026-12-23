// Copyright 2024 dinosdev.cn.
// SPDX-License-Identifier: Apache-2.0

package cn.dinodev.spring.core.autoconfig;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;

import org.apache.commons.lang3.StringUtils;
import org.jspecify.annotations.Nullable;
import org.springframework.context.ApplicationContext;
import org.springframework.context.ApplicationContextAware;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.converter.BufferedImageHttpMessageConverter;
import org.springframework.http.converter.HttpMessageConverters;
import org.springframework.http.converter.json.JacksonJsonHttpMessageConverter;
import org.springframework.validation.Validator;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;
import org.springframework.web.filter.CorsFilter;
import org.springframework.web.method.support.HandlerMethodArgumentResolver;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.servlet.HandlerMapping;
import org.springframework.web.servlet.ModelAndView;
import org.springframework.web.servlet.config.annotation.EnableWebMvc;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

import cn.dinodev.spring.auth.DinoAuth;
import cn.dinodev.spring.commons.context.ContextHelper;
import cn.dinodev.spring.commons.context.DinoContext;
import cn.dinodev.spring.commons.response.Status;
import cn.dinodev.spring.commons.sys.Tenant;
import cn.dinodev.spring.commons.utils.Assert;
import cn.dinodev.spring.commons.utils.TypeUtils;
import cn.dinodev.spring.core.pdf.HtmlToPdfMessageConverter;
import cn.dinodev.spring.core.sys.tenant.TenantService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import tools.jackson.databind.json.JsonMapper;

/**
 *
 * @author Cody Lu
 */

@Slf4j
@Configuration
@EnableWebMvc
public class WebMvcConfig implements WebMvcConfigurer, ApplicationContextAware {

  private static final String DEFAULT_VALIDATOR_BEAN = "defaultValidator";

  private ApplicationContext applicationContext;

  @Nullable
  private final HtmlToPdfMessageConverter htmlToPdfMessageConverter;

  /**
   * @param htmlToPdfMessageConverter HTML 转 PDF 的转换器，未启用时为 null
   */
  public WebMvcConfig(@Nullable HtmlToPdfMessageConverter htmlToPdfMessageConverter) {
    this.htmlToPdfMessageConverter = htmlToPdfMessageConverter;
  }

  private CorsConfiguration buildConfig() {
    CorsConfiguration corsConfiguration = new CorsConfiguration();
    //sessionid 多次访问一致
    corsConfiguration.setAllowCredentials(true);

    // 允许访问的客户端域名
    List<String> allowedOriginPatterns = new ArrayList<>();
    allowedOriginPatterns.add("*");
    // 允许任何域名使用
    corsConfiguration.setAllowedOriginPatterns(allowedOriginPatterns);
    // 允许任何头
    corsConfiguration.addAllowedHeader("*");
    // 允许任何方法（post、get等）
    corsConfiguration.addAllowedMethod("*");
    return corsConfiguration;
  }

  /**
   * 创建CORS过滤器Bean
   * @return CORS过滤器实例
   */
  @Bean
  public CorsFilter corsFilter() {
    log.info("--->> mvc: config cors filter");
    UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
    // 对接口配置跨域设置
    source.registerCorsConfiguration("/**", this.buildConfig());
    return new CorsFilter(source);
  }

  /**
   * 添加拦截器，注册TenantSupportInterceptor用于租户上下文处理
   * @param registry 拦截器注册器
   */
  @Override
  public void addInterceptors(InterceptorRegistry registry) {
    WebMvcConfigurer.super.addInterceptors(registry);
    log.info("--->> mvc: add TenantSupportInterceptor");
    registry.addInterceptor(this.tenantSupportInterceptor());
  }

  /**
   * 在 Spring 默认转换器基础上，使用框架统一的 {@link JsonMapper} 作为 JSON 转换器。
   * @param builder 转换器构建器（已注册默认转换器）
   */
  @Override
  public void configureMessageConverters(HttpMessageConverters.ServerBuilder builder) {
    log.info("--->> mvc: use dino JsonMapper for json converter");
    builder.withJsonConverter(new JacksonJsonHttpMessageConverter(this.applicationContext.getBean(JsonMapper.class)));
    if (Objects.nonNull(this.htmlToPdfMessageConverter)) {
      log.info("--->> mvc: add HtmlToPdfMessageConverter");
      builder.addCustomConverter(this.htmlToPdfMessageConverter);
    }
    log.info("--->> mvc: add Image converter");
    builder.addCustomConverter(new BufferedImageHttpMessageConverter());
  }

  @Override
  public void addArgumentResolvers(List<HandlerMethodArgumentResolver> resolvers) {
    WebMvcConfigurer.super.addArgumentResolvers(resolvers);
    log.info("--->> mvc: add TenantArgumentResolver");
    resolvers.add(new TenantArgumentResolver());
    log.info("--->> mvc: add UserArgumentResolver");
    resolvers.add(new UserArgumentResolver());
  }

  /**
   * 创建租户支持拦截器Bean
   * @return TenantSupportInterceptor实例
   */
  @Bean
  public TenantSupportInterceptor tenantSupportInterceptor() {
    return new TenantSupportInterceptor(this.applicationContext.getBean(DinoContext.class),
        this.applicationContext.getBean(TenantService.class));
  }

  /**
   * 租户支持拦截器，用于处理请求中的租户信息并设置到上下文中
   */
  @RequiredArgsConstructor
  public static class TenantSupportInterceptor implements HandlerInterceptor {

    private static final String TENANT_VAR_NAME = "tenant_id";

    private final DinoContext dinoContext;

    private final TenantService tenantService;

    @Override
    public void afterCompletion(HttpServletRequest request, HttpServletResponse response, Object handler, Exception ex)
        throws Exception {
      this.dinoContext.currentTenant(null);
      HandlerInterceptor.super.afterCompletion(request, response, handler, ex);
    }

    @Override
    public void postHandle(HttpServletRequest request, HttpServletResponse response, Object handler,
        ModelAndView modelAndView) throws Exception {
      HandlerInterceptor.super.postHandle(request, response, handler, modelAndView);
    }

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler)
        throws Exception {
      Map<String, String> uriTemplateVars = TypeUtils.cast(request.getAttribute(
          HandlerMapping.URI_TEMPLATE_VARIABLES_ATTRIBUTE));
      if (Objects.nonNull(uriTemplateVars) && uriTemplateVars.containsKey(TENANT_VAR_NAME)) {
        var tenantId = uriTemplateVars.get(TENANT_VAR_NAME);
        var session = DinoAuth.getAuthSession();
        if (session != null && StringUtils.isNotBlank(session.getBoundTenantId())) {
          Assert.isTrue(session.getBoundTenantId().equals(tenantId), Status.CODE.FAIL_NO_PERMISSION);
        }
        var tenant = this.tenantService.getById(tenantId);

        this.dinoContext.currentTenant(this.tenantService.projection(Tenant.class, tenant));
      }
      return HandlerInterceptor.super.preHandle(request, response, handler);
    }

  }

  /**
   * MVC 参数校验使用 Spring Boot 的 {@code defaultValidator}。
   * <p>{@code @EnableWebMvc} 会让 MVC 自建一个校验器，不经过 Boot 的消息插值与
   * {@code ValidationConfigurationCustomizer}；这里与 Boot 保持一致。</p>
   * @return Boot 的校验器，不存在时由 Spring MVC 使用默认校验器
   */
  @Override
  public Validator getValidator() {
    if (this.applicationContext.containsBean(DEFAULT_VALIDATOR_BEAN)) {
      return this.applicationContext.getBean(DEFAULT_VALIDATOR_BEAN, Validator.class);
    }
    return null;
  }

  @Override
  public void setApplicationContext(ApplicationContext applicationContext) {
    this.applicationContext = applicationContext;
    log.info("--->> setup ContextHelper with applicationContext[id={}]", applicationContext.getId());
    ContextHelper.setApplicationContext(applicationContext);
  }

}
