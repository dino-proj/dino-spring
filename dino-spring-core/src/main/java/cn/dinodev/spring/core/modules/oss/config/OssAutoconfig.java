// Copyright 2024 dinosdev.cn.
// SPDX-License-Identifier: Apache-2.0

package cn.dinodev.spring.core.modules.oss.config;

import java.io.IOException;

import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import cn.dinodev.spring.core.modules.oss.impl.LocalOssService;
import cn.dinodev.spring.core.modules.oss.impl.MinioOssService;
import cn.dinodev.spring.core.modules.oss.impl.TencentOssService;

/**
 *
 * @author Cody Lu
 */

@Configuration
@EnableConfigurationProperties(OssModuleProperties.class)
public class OssAutoconfig {

  @Bean
  @ConditionalOnProperty(prefix = OssModuleProperties.PREFIX, name = "local")
  LocalOssService localOssService(OssModuleProperties ossProps) throws IOException {
    return new LocalOssService(ossProps.getLocal());
  }

  /**
   * MinIO 为可选依赖：按类名判断，避免类不存在时解析注解告警。
   */
  @Configuration(proxyBeanMethods = false)
  @ConditionalOnClass(name = "io.minio.MinioClient")
  static class MinioConfiguration {

    @Bean
    MinioOssService minioOssService(OssModuleProperties ossProps) {
      return new MinioOssService(ossProps.getMinio());
    }
  }

  /**
   * 腾讯云 COS 为可选依赖：按类名判断，避免类不存在时解析注解告警。
   */
  @Configuration(proxyBeanMethods = false)
  @ConditionalOnClass(name = "com.qcloud.cos.COSClient")
  static class TencentCosConfiguration {

    @Bean
    @ConditionalOnProperty(prefix = OssModuleProperties.PREFIX, name = "tencent-cos")
    TencentOssService tencentOssService(OssModuleProperties ossProps) {
      return new TencentOssService(ossProps.getTencentCos());
    }
  }

}
