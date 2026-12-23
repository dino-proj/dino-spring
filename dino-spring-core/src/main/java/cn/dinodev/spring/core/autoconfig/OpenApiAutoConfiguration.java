// Copyright 2024 dinosdev.cn.
// SPDX-License-Identifier: Apache-2.0

package cn.dinodev.spring.core.autoconfig;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;

import org.apache.commons.lang3.StringUtils;
import org.springdoc.core.customizers.OpenApiCustomizer;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;

import cn.dinodev.spring.commons.utils.NamingUtils;
import io.swagger.v3.oas.models.info.Contact;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.info.License;
import io.swagger.v3.oas.models.media.Schema;
import io.swagger.v3.oas.models.servers.Server;
import lombok.extern.slf4j.Slf4j;

/**
 *
 * @author Cody Lu
 */

@Slf4j
@Configuration
@Profile("!prod")
public class OpenApiAutoConfiguration {

  @Value("${spring.application.name}")
  private String apiName;

  @Value("${spring.application.version:#{null}}")
  private String apiVersion;

  @Value("${spring.application.description:#{null}}")
  private String apiDescription;

  @Bean
  OpenApiCustomizer openApiCustomiser(ObjectProvider<Info> infoProvider, ObjectProvider<Contact> contactProvider,
      ObjectProvider<License> licenseProvider, ObjectProvider<Server> serverProvider) {
    log.info("--->> api-doc: add info, contact:{}, license:{}", contactProvider.getIfAvailable(),
        licenseProvider.getIfAvailable());
    return openApi -> {
      var info = openApi.getInfo();
      if (Objects.isNull(info)) {
        info = infoProvider.getIfAvailable();
      }
      if (Objects.isNull(info)) {
        info = new Info()
            .title(StringUtils.capitalize(this.apiName) + " Open API")
            .description(Objects.toString(this.apiDescription, "开放API"))
            .version(this.apiVersion);

      }
      if (Objects.isNull(info.getContact())) {
        info.setContact(contactProvider.getIfAvailable());
      }
      if (Objects.isNull(info.getLicense())) {
        info.setLicense(licenseProvider.getIfAvailable());
      }
      openApi.setInfo(info);

      serverProvider.forEach(openApi::addServersItem);

      log.info("--->> snake schema property");
      if (openApi.getComponents() != null && openApi.getComponents().getSchemas() != null) {
        openApi.getComponents().getSchemas().values().forEach(this::snakeSchemaProperties);
      }
    };
  }

  @SuppressWarnings("rawtypes")
  private void snakeSchemaProperties(Schema<?> schema) {
    if (schema.getProperties() != null) {
      var kvs = schema.getProperties().entrySet().iterator();
      Map<String, Schema> newProps = new LinkedHashMap<>();
      while (kvs.hasNext()) {
        var kv = kvs.next();
        var newKey = NamingUtils.toSnake(kv.getKey());
        newProps.put(newKey, kv.getValue());
      }
      schema.setProperties(newProps);
    }
  }

  /**
   * 路径中含 {@code {tenant_id}} 的接口自动补充租户路径参数文档（租户由拦截器注入数据作用域，控制器无需声明参数）。
   *
   * @return OpenApiCustomizer
   */
  @Bean
  OpenApiCustomizer tenantPathParameterCustomizer() {
    return openApi -> {
      if (openApi.getPaths() == null) {
        return;
      }
      openApi.getPaths().forEach((path, item) -> {
        if (!path.contains("{tenant_id}")) {
          return;
        }
        item.readOperations().forEach(op -> {
          final boolean present = op.getParameters() != null
              && op.getParameters().stream().anyMatch(p -> "tenant_id".equals(p.getName()));
          if (!present) {
            op.addParametersItem(new io.swagger.v3.oas.models.parameters.PathParameter().name("tenant_id")
                .required(true).description("租户ID，如/v*/{tenant_id}")
                .schema(new io.swagger.v3.oas.models.media.StringSchema()));
          }
        });
      });
    };
  }
}
