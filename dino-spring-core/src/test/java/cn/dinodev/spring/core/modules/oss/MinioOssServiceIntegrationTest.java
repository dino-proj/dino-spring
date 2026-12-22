// Copyright 2024 dinosdev.cn.
// SPDX-License-Identifier: Apache-2.0

package cn.dinodev.spring.core.modules.oss;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import java.util.stream.StreamSupport;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;

import cn.dinodev.spring.core.modules.oss.config.MinioProperties;
import cn.dinodev.spring.core.modules.oss.impl.MinioOssService;

/**
 * 真实 MinIO 集成测试：设置 DINO_IT_MINIO_URL（及 DINO_IT_MINIO_ACCESS_KEY / DINO_IT_MINIO_SECRET_KEY）后启用。
 */
@DisplayName("MinIO 对象存储")
@EnabledIfEnvironmentVariable(named = "DINO_IT_MINIO_URL", matches = ".+")
class MinioOssServiceIntegrationTest {

  private final OssService oss = new MinioOssService(new MinioProperties(System.getenv("DINO_IT_MINIO_URL"),
      System.getenv().getOrDefault("DINO_IT_MINIO_ACCESS_KEY", "minioadmin"),
      System.getenv().getOrDefault("DINO_IT_MINIO_SECRET_KEY", "minioadmin")));

  @Test
  @DisplayName("桶与对象的增删改查、复制移动、预签名 URL")
  void objectLifecycle() throws Exception {
    final String bucket = "dino-it-" + UUID.randomUUID().toString().substring(0, 8);
    oss.createBucket(bucket);
    assertThat(oss.hasBucket(bucket)).isTrue();
    assertThat(oss.listBuckets()).anyMatch(b -> bucket.equals(b.getName()));

    final byte[] content = "hello minio".getBytes(StandardCharsets.UTF_8);
    oss.putObject(new ByteArrayInputStream(content), bucket, "dir/a.txt", "text/plain");
    assertThat(oss.statObject(bucket, "dir/a.txt").getSize()).isEqualTo(content.length);
    try (var in = oss.getObject(bucket, "dir/a.txt")) {
      assertThat(in.readAllBytes()).isEqualTo(content);
    }

    oss.copyObject(bucket, "dir/a.txt", bucket, "dir/b.txt");
    oss.moveObject(bucket, "dir/b.txt", bucket, "c.txt");
    assertThat(names(oss.listObjects(bucket))).containsExactlyInAnyOrder("dir/a.txt", "c.txt");
    assertThat(names(oss.listObjects(bucket, "dir"))).containsExactly("dir/a.txt");
    final ByteArrayOutputStream copied = new ByteArrayOutputStream();
    oss.trasferObject(bucket, "c.txt", copied);
    assertThat(copied.toByteArray()).isEqualTo(content);

    final String url = oss.getPresignedObjectUrl(bucket, "c.txt", 60, TimeUnit.SECONDS);
    final HttpResponse<byte[]> resp = HttpClient.newHttpClient()
        .send(HttpRequest.newBuilder(URI.create(url)).build(), HttpResponse.BodyHandlers.ofByteArray());
    assertThat(resp.statusCode()).isEqualTo(200);
    assertThat(resp.body()).isEqualTo(content);

    oss.deleteObject(bucket, "dir/a.txt");
    oss.deleteObject(bucket, "c.txt");
    oss.deleteBucket(bucket);
    assertThat(oss.hasBucket(bucket)).isFalse();
  }

  private static java.util.List<String> names(final Iterable<ObjectMeta> metas) throws IOException {
    return StreamSupport.stream(metas.spliterator(), false).map(ObjectMeta::getName).toList();
  }
}
