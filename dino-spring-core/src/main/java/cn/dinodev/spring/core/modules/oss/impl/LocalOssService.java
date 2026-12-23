// Copyright 2024 dinosdev.cn.
// SPDX-License-Identifier: Apache-2.0

package cn.dinodev.spring.core.modules.oss.impl;

import java.io.File;
import java.io.FileNotFoundException;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;

import org.apache.commons.collections4.IterableUtils;
import org.apache.commons.collections4.IteratorUtils;
import org.apache.commons.io.FileUtils;
import org.apache.commons.io.IOUtils;
import org.apache.commons.io.filefilter.FileFilterUtils;
import org.apache.commons.lang3.StringUtils;
import org.apache.commons.lang3.Strings;

import cn.dinodev.spring.core.modules.oss.BucketMeta;
import cn.dinodev.spring.core.modules.oss.ObjectMeta;
import cn.dinodev.spring.core.modules.oss.OssService;
import cn.dinodev.spring.core.modules.oss.config.LocalOssProperties;
import jakarta.annotation.Nonnull;

/**
 *
 * @author Cody Lu
 * @author JL
 */

public class LocalOssService implements OssService {

  private final Path basePath;

  /**
   * 构造本地对象存储服务
   *
   * @param properties 本地 OSS 配置属性
   * @throws IOException 如果创建基础路径失败
   */
  public LocalOssService(@Nonnull LocalOssProperties properties) throws IOException {
    basePath = Path.of(properties.getBaseDir()).toAbsolutePath().normalize();
    Files.createDirectories(basePath);
  }

  private File bucketDir(String bucket) throws IOException {
    return child(basePath.toFile(), bucket);
  }

  private File objectFile(String bucket, String objectName) throws IOException {
    return child(bucketDir(bucket), objectName);
  }

  /** 名称可能来自请求，必须落在父目录之内，拒绝 {@code ..} 等越界写法。 */
  private static File child(File parent, String name) throws IOException {
    var path = new File(parent, name).toPath().normalize();
    if (!path.startsWith(parent.toPath()) || path.equals(parent.toPath())) {
      throw new IOException("illegal name: " + name);
    }
    return path.toFile();
  }

  @Override
  public boolean hasBucket(String bucketName) throws IOException {
    var bucketDir = bucketDir(bucketName);
    return bucketDir.exists() && bucketDir.isDirectory();
  }

  @Override
  public void createBucket(String bucketName) throws IOException {
    var bucketDir = bucketDir(bucketName);
    FileUtils.forceMkdir(bucketDir);
  }

  @Override
  public void deleteBucket(String bucketName) throws IOException {
    var bucketDir = bucketDir(bucketName);
    FileUtils.forceDelete(bucketDir);

  }

  @Override
  public List<BucketMeta> listBuckets() throws IOException {
    try (var paths = Files.list(basePath)) {
      return paths.filter(Files::isDirectory).map(Path::toFile).map(f -> BucketMeta.of(f.getName(), f.lastModified()))
          .collect(Collectors.toList());
    }
  }

  @Override
  public Iterable<ObjectMeta> listObjects(String bucketName) throws IOException {
    return listObjects(bucketName, null);
  }

  @Override
  public Iterable<ObjectMeta> listObjects(String bucketName, String dir) throws IOException {
    var dirFile = bucketDir(bucketName);
    if (StringUtils.isNotEmpty(Strings.CS.removeStart(dir, "/"))) {
      dirFile = objectFile(bucketName, dir);
    }
    var it = FileUtils.iterateFiles(dirFile, FileFilterUtils.trueFileFilter(), FileFilterUtils.falseFileFilter());

    return IterableUtils.transformedIterable(IteratorUtils.asIterable(it),
        f -> f.isDirectory() ? ObjectMeta.ofDir(f.getName(), f.lastModified())
            : ObjectMeta.ofFile(f.getName(), f.length(), f.lastModified()));
  }

  @Override
  public ObjectMeta statObject(String bucket, String objectName) throws IOException {
    var file = objectFile(bucket, objectName);
    if (!file.exists()) {
      throw new FileNotFoundException(bucket + ": " + objectName);
    }
    return ObjectMeta.ofFile(file.getName(), file.length(), file.lastModified());
  }

  @Override
  public void putObject(InputStream stream, String bucket, String objectName) throws IOException {
    var file = objectFile(bucket, objectName);
    FileUtils.createParentDirectories(file);
    if (!file.createNewFile()) {
      throw new FileAlreadyExistsException(bucket + ": " + objectName);
    }
    try (var out = Files.newOutputStream(file.toPath())) {
      IOUtils.copy(stream, out);
    }
  }

  @Override
  public void putObject(InputStream stream, String bucket, String objectName, String contentType) throws IOException {
    this.putObject(stream, bucket, objectName);
  }

  @Override
  public InputStream getObject(String bucket, String objectName) throws IOException {
    var file = objectFile(bucket, objectName);
    if (!file.exists()) {
      throw new FileNotFoundException(bucket + ": " + objectName);
    }
    return Files.newInputStream(file.toPath());
  }

  @Override
  public int trasferObject(String bucket, String objectName, OutputStream out) throws IOException {
    var file = objectFile(bucket, objectName);
    if (!file.exists()) {
      throw new FileNotFoundException(bucket + ": " + objectName);
    }
    try (var in = Files.newInputStream(file.toPath())) {
      return IOUtils.copy(in, out);
    }
  }

  @Override
  public void deleteObject(String bucket, String objectName) throws IOException {
    var objPath = objectFile(bucket, objectName).toPath();
    if (Files.isRegularFile(objPath)) {
      Files.deleteIfExists(objPath);
    }

  }

  @Override
  public void moveObject(String srcBucket, String srcObjectName, String destBucket, String destObjectName)
      throws IOException {
    var srcFile = objectFile(srcBucket, srcObjectName);
    if (!srcFile.exists()) {
      throw new FileNotFoundException(srcBucket + ": " + srcObjectName);
    }
    var destFile = objectFile(destBucket, destObjectName);
    if (destFile.exists()) {
      throw new FileAlreadyExistsException(destBucket + ": " + destObjectName);
    }
    FileUtils.moveFile(srcFile, destFile);

  }

  @Override
  public void copyObject(String srcBucket, String srcObjectName, String destBucket, String destObjectName)
      throws IOException {
    var srcFile = objectFile(srcBucket, srcObjectName);
    if (!srcFile.exists()) {
      throw new FileNotFoundException(srcBucket + ": " + srcObjectName);
    }
    var destFile = objectFile(destBucket, destObjectName);
    if (destFile.exists()) {
      throw new FileAlreadyExistsException(destBucket + ": " + destObjectName);
    }
    FileUtils.copyFile(srcFile, destFile);

  }

  @Override
  public String getPresignedObjectUrl(String bucket, String objectName) {
    return null;
  }

  @Override
  public String getPresignedObjectUrl(String bucket, String objectName, Integer timeout, TimeUnit unit) {
    return null;
  }

}
