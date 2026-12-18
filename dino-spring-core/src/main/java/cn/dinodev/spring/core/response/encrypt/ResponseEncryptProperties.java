package cn.dinodev.spring.core.response.encrypt;

import org.springframework.boot.context.properties.ConfigurationProperties;

import lombok.Data;

/**
 * 响应数据加密配置
 * @author Cody Lu
 * @date 2025-09-17 18:16:41
 */

@Data
@ConfigurationProperties(prefix = ResponseEncryptProperties.PREFIX)
public class ResponseEncryptProperties {
  public static final String PREFIX = "dino.spring.response.encrypt";

  /**
   * 是否启用响应数据加密功能，默认关闭；开启时必须配置 16、24 或 32 字节的 aesKey，否则启动失败
   */
  private boolean enabled;

  /**
   * 用于加密的secretKey, 长度必须为16, 24, 或32个字符
   */
  private String aesKey;
}
