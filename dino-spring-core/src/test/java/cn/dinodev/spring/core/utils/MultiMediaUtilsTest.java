// Copyright 2024 dinosdev.cn.
// SPDX-License-Identifier: Apache-2.0

package cn.dinodev.spring.core.utils;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

@DisplayName("多媒体工具")
class MultiMediaUtilsTest {

  @TempDir
  private Path temp;

  @Test
  @DisplayName("计算音频时长后不残留临时文件，解析失败时也一样")
  void tempFileRemoved() throws IOException {
    final var origin = System.setProperty("java.io.tmpdir", temp.toString());
    try {
      assertThrows(Exception.class, () -> MultiMediaUtils.getAudioDuration(new ByteArrayInputStream(new byte[] { 1 })));
    } finally {
      System.setProperty("java.io.tmpdir", origin);
    }
    try (var files = Files.list(temp)) {
      assertEquals(List.of(), files.filter(Files::isRegularFile).toList());
    }
  }
}
