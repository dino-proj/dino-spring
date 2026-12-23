// Copyright 2024 dinosdev.cn.
// SPDX-License-Identifier: Apache-2.0

package cn.dinodev.spring.core.modules.oss;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import cn.dinodev.spring.core.modules.oss.config.LocalOssProperties;
import cn.dinodev.spring.core.modules.oss.impl.LocalOssService;

@DisplayName("本地对象存储")
class LocalOssServiceTest {

  @TempDir
  private Path root;
  private LocalOssService oss;

  @BeforeEach
  void init() throws IOException {
    oss = new LocalOssService(new LocalOssProperties(root.resolve("a/base").toString()));
  }

  private void put(final String bucket, final String name) throws IOException {
    oss.putObject(new ByteArrayInputStream(new byte[] { 1, 2 }), bucket, name);
  }

  @Test
  @DisplayName("上传到多级目录，自动创建父目录；重复上传报错")
  void putNested() throws IOException {
    put("tmp", "ta/x.bin");
    assertArrayEquals(new byte[] { 1, 2 }, oss.getObject("tmp", "ta/x.bin").readAllBytes());
    assertThrows(FileAlreadyExistsException.class, () -> put("tmp", "ta/x.bin"));
    assertEquals(List.of("tmp"), oss.listBuckets().stream().map(BucketMeta::getName).toList());
    final var names = new java.util.ArrayList<String>();
    oss.listObjects("tmp", "/ta").forEach(meta -> names.add(meta.getName()));
    assertEquals(List.of("x.bin"), names);
    oss.deleteObject("tmp", "ta/x.bin");
    assertThrows(IOException.class, () -> oss.getObject("tmp", "ta/x.bin"));
  }

  @Test
  @DisplayName("不能越过桶或根目录")
  void traversalRejected() throws IOException {
    final var outside = Files.writeString(root.resolve("a/secret.txt"), "s");
    put("tmp", "x");
    put("other", "y");
    assertThrows(IOException.class, () -> oss.getObject("tmp", "../../secret.txt"));
    assertThrows(IOException.class, () -> oss.getObject("tmp", "../other/y"));
    assertThrows(IOException.class, () -> oss.getObject("..", "secret.txt"));
    assertThrows(IOException.class, () -> oss.deleteObject("tmp", "../../secret.txt"));
    assertThrows(IOException.class, () -> put("tmp", "../../new.txt"));
    assertThrows(IOException.class, () -> oss.listObjects("tmp", "../.."));
    assertThrows(IOException.class, () -> oss.deleteBucket(".."));
    assertThrows(IOException.class, () -> oss.deleteBucket(""));
    assertTrue(Files.exists(outside));
  }
}
