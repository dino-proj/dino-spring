// Copyright 2024 dinosdev.cn.
// SPDX-License-Identifier: Apache-2.0

package cn.dinodev.spring.core.modules.sms.impl;

import java.time.Duration;
import java.util.List;

import org.apache.commons.lang3.RandomStringUtils;
import org.jspecify.annotations.Nullable;
import org.springframework.data.redis.core.StringRedisTemplate;

import cn.dinodev.spring.core.modules.sms.SmsCaptchaService;
import cn.dinodev.spring.core.modules.sms.SmsService;
import cn.dinodev.spring.core.modules.sms.config.SmsModuleProperties;
import lombok.extern.slf4j.Slf4j;

/**
 *
 * @author Cody Lu
 */

@Slf4j
public abstract class SmsServiceBase implements SmsService, SmsCaptchaService {

  @Nullable
  private final StringRedisTemplate captchaRedisTemplate;

  private final SmsModuleProperties smsModuleProperties;

  /**
   * @param captchaRedisTemplate 保存验证码的 Redis，未配置时为 null（无法校验验证码）
   * @param smsModuleProperties 短信配置
   */
  protected SmsServiceBase(@Nullable StringRedisTemplate captchaRedisTemplate,
      SmsModuleProperties smsModuleProperties) {
    this.captchaRedisTemplate = captchaRedisTemplate;
    this.smsModuleProperties = smsModuleProperties;
  }

  @Override
  public boolean sendCaptcha(String mobile, String captcha, String signName) {
    return this.sendCaptcha(this.smsModuleProperties.getCaptcha().getTemplateId(), mobile, captcha, signName);
  }

  @Override
  public String sendCaptcha(String mobile) {
    return this.sendCaptcha(mobile, this.smsModuleProperties.getCaptcha().getLength());
  }

  @Override
  public String sendCaptcha(String mobile, int length) {
    String captcha = String.valueOf(RandomStringUtils.secure().nextNumeric(length));
    if (this.sendCaptcha(mobile, captcha, this.smsModuleProperties.getCaptcha().getSignName())) {
      return captcha;
    } else {
      return null;
    }
  }

  @Override
  public boolean sendCaptcha(String templateId, String mobile, String captcha, String signName) {
    var props = this.smsModuleProperties.getCaptcha();
    if (!this.acquireSendSlot(mobile, props.getSendInterval())) {
      log.warn("短信验证码发送过于频繁，已忽略");
      return false;
    }
    Duration expire = props.getExpire();
    if (!this.sendTemplateSms(mobile, templateId, List.of(captcha, String.valueOf(expire.toMinutes())), signName)) {
      this.releaseSendSlot(mobile);
      return false;
    }
    if (this.captchaRedisTemplate != null) {
      this.captchaRedisTemplate.opsForValue().set(this.getCaptchaRedisKey(mobile), captcha, expire);
      this.captchaRedisTemplate.delete(this.failuresKey(mobile));
    } else {
      log.warn("验证码发送成功，但是未配置Redis，无法保存验证码");
    }
    return true;
  }

  @Override
  public boolean verifyCaptcha(String mobile, String captcha) {
    if (this.captchaRedisTemplate == null) {
      log.error("未配置Redis，无法验证验证码");
      return false;
    }
    var key = this.getCaptchaRedisKey(mobile);
    String savedCaptcha = this.captchaRedisTemplate.opsForValue().get(key);
    if (savedCaptcha == null || captcha == null) {
      return false;
    }
    if (savedCaptcha.equals(captcha)) {
      // 以删除结果为准，并发校验时只有一次成功
      return Boolean.TRUE.equals(this.captchaRedisTemplate.delete(key));
    }
    this.recordFailure(mobile, key);
    return false;
  }

  private void recordFailure(String mobile, String captchaKey) {
    var props = this.smsModuleProperties.getCaptcha();
    var failuresKey = this.failuresKey(mobile);
    Long failures = this.captchaRedisTemplate.opsForValue().increment(failuresKey);
    this.captchaRedisTemplate.expire(failuresKey, props.getExpire());
    if (failures != null && failures >= props.getMaxAttempts()) {
      this.captchaRedisTemplate.delete(List.of(captchaKey, failuresKey));
    }
  }

  private boolean acquireSendSlot(String mobile, Duration interval) {
    return this.captchaRedisTemplate == null || interval == null || !interval.isPositive()
        || Boolean.TRUE.equals(this.captchaRedisTemplate.opsForValue()
            .setIfAbsent(this.sendSlotKey(mobile), "1", interval));
  }

  private void releaseSendSlot(String mobile) {
    if (this.captchaRedisTemplate != null) {
      this.captchaRedisTemplate.delete(this.sendSlotKey(mobile));
    }
  }

  private String sendSlotKey(String mobile) {
    return this.getCaptchaRedisKey(mobile) + ":sent";
  }

  private String failuresKey(String mobile) {
    return this.getCaptchaRedisKey(mobile) + ":failures";
  }

  /**
   * 获取Captcha Redis Key
   * @param mobile 手机号
   * @return Redis Key
   */
  protected String getCaptchaRedisKey(String mobile) {
    return "sms:captcha:" + mobile;
  }

}
