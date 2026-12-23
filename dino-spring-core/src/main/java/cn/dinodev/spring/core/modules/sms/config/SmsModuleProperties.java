// Copyright 2024 dinosdev.cn.
// SPDX-License-Identifier: Apache-2.0

package cn.dinodev.spring.core.modules.sms.config;

import java.time.Duration;
import java.time.temporal.ChronoUnit;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.NestedConfigurationProperty;
import org.springframework.boot.convert.DurationUnit;
import org.springframework.context.annotation.Configuration;

import lombok.Data;

/**
 * @author Cody Lu
 */

@Data
@Configuration
@ConfigurationProperties(prefix = SmsModuleProperties.PREFIX)
public class SmsModuleProperties {
  public static final String PREFIX = "dino.spring.module.sms";

  /**
   * 短信厂商
   */
  private SmsVendor vendor;

  /**
   * 验证码配置
   */
  @NestedConfigurationProperty
  private CaptchaProperties captcha = new CaptchaProperties();

  /**
   * 阿里云短信配置
   */
  @NestedConfigurationProperty
  private AliSmsProperties ali;

  /**
   * 腾讯云短信配置
   */
  @NestedConfigurationProperty
  private TencentSmsProperties tencent;

  /**
   * 验证码相关配置属性
   *
   * @author Cody Lu
   * @date 2022-03-07
   */
  @Data
  public static class CaptchaProperties {
    /**
     * 验证码长度, 默认6位
     */
    private int length = 6;

    /**
     * 验证码有效期，默认5分钟
     */
    @DurationUnit(ChronoUnit.SECONDS)
    private Duration expire = Duration.ofMinutes(5);

    /**
     * 同一手机号两次发送的最小间隔，默认60秒，0表示不限制
     */
    @DurationUnit(ChronoUnit.SECONDS)
    private Duration sendInterval = Duration.ofSeconds(60);

    /**
     * 一个验证码允许的最大错误次数，达到后验证码失效，默认5次
     */
    private int maxAttempts = 5;

    /**
     * 验证码模版ID
     */
    private String templateId;

    /**
     * 短信签名
     */
    private String signName;
  }

  /**
   * 短信服务供应商枚举
   *
   * @author Cody Lu
   * @date 2022-03-07
   */
  public enum SmsVendor {
    /**
     * 阿里巴巴短信通道
     */
    ALI,
    /**
     * 腾讯短信通道
     */
    TENCENT;

    @Override
    public String toString() {
      return this.name().toLowerCase();
    }
  }
}
