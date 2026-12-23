// Copyright 2024 dinosdev.cn.
// SPDX-License-Identifier: Apache-2.0

package cn.dinodev.spring.core.modules.sms;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.time.Duration;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;

import cn.dinodev.spring.core.modules.sms.config.SmsModuleProperties;
import cn.dinodev.spring.core.modules.sms.impl.SmsServiceBase;

@DisplayName("短信验证码：发送后可验证、一次性、限频、错误次数")
@SuppressWarnings("unchecked")
class SmsCaptchaTest {

  private static final String MOBILE = "13800138000";

  private final Map<String, String> store = new HashMap<>();
  private final SmsModuleProperties props = new SmsModuleProperties();
  private boolean delivered = true;
  private SmsServiceBase sms;

  @BeforeEach
  void setUp() {
    final StringRedisTemplate redis = mock(StringRedisTemplate.class);
    final ValueOperations<String, String> ops = mock(ValueOperations.class);
    when(redis.opsForValue()).thenReturn(ops);
    doAnswer(call -> store.put(call.getArgument(0), call.getArgument(1))).when(ops).set(anyString(), anyString(),
        any(Duration.class));
    when(ops.setIfAbsent(anyString(), anyString(), any(Duration.class)))
        .thenAnswer(call -> store.putIfAbsent(call.getArgument(0), call.getArgument(1)) == null);
    when(ops.get(any())).thenAnswer(call -> store.get(call.getArgument(0)));
    when(ops.increment(anyString())).thenAnswer(
        call -> Long.valueOf(store.merge(call.getArgument(0), "1", (old, one) -> String.valueOf(Long.parseLong(old) + 1))));
    when(redis.delete(anyString())).thenAnswer(call -> store.remove(call.getArgument(0)) != null);
    when(redis.delete(anyCollection())).thenAnswer(call -> {
      ((Collection<String>) call.getArgument(0)).forEach(store::remove);
      return 1L;
    });
    sms = new SmsServiceBase(redis, props) {
      @Override
      public Collection<String> sendTemplateSms(final Collection<String> mobiles, final String templateId,
          final Object templateParams, final String signName) {
        return delivered ? List.of() : mobiles;
      }

      @Override
      public boolean sendSms(final Collection<String> mobiles, final String message) {
        throw new UnsupportedOperationException();
      }
    };
  }

  @Test
  @DisplayName("正确的验证码只能使用一次")
  void singleUse() {
    assertTrue(sms.sendCaptcha("tpl", MOBILE, "123456", null));
    assertFalse(sms.verifyCaptcha("13800138001", "123456"));
    assertTrue(sms.verifyCaptcha(MOBILE, "123456"));
    assertFalse(sms.verifyCaptcha(MOBILE, "123456"));
  }

  @Test
  @DisplayName("间隔内不能重复发送；发送失败不占用间隔")
  void sendInterval() {
    delivered = false;
    assertFalse(sms.sendCaptcha("tpl", MOBILE, "111111", null));
    delivered = true;
    assertTrue(sms.sendCaptcha("tpl", MOBILE, "222222", null));
    assertFalse(sms.sendCaptcha("tpl", MOBILE, "333333", null));
    assertTrue(sms.verifyCaptcha(MOBILE, "222222"));
  }

  @Test
  @DisplayName("错误次数达到上限后验证码失效")
  void attemptsLimited() {
    assertTrue(sms.sendCaptcha("tpl", MOBILE, "123456", null));
    for (int i = 0; i < props.getCaptcha().getMaxAttempts(); i++) {
      assertFalse(sms.verifyCaptcha(MOBILE, "000000"));
    }
    assertFalse(sms.verifyCaptcha(MOBILE, "123456"));
  }
}
