// Copyright 2024 dinosdev.cn.
// SPDX-License-Identifier: Apache-2.0

package cn.dinodev.spring.core.utils;

import java.io.BufferedInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.UUID;

import org.apache.commons.io.FileUtils;
import org.apache.commons.io.FilenameUtils;
import org.apache.commons.lang3.StringUtils;
import org.apache.commons.lang3.Strings;
import org.springframework.web.multipart.MultipartFile;

import com.drew.imaging.FileType;
import com.drew.imaging.FileTypeDetector;
import com.drew.imaging.ImageMetadataReader;
import com.drew.imaging.ImageProcessingException;
import com.drew.imaging.png.PngChunkType;
import com.drew.metadata.Directory;
import com.drew.metadata.Metadata;
import com.drew.metadata.MetadataException;
import com.drew.metadata.avi.AviDirectory;
import com.drew.metadata.bmp.BmpHeaderDirectory;
import com.drew.metadata.gif.GifHeaderDirectory;
import com.drew.metadata.jpeg.JpegDirectory;
import com.drew.metadata.mov.QuickTimeDirectory;
import com.drew.metadata.mov.media.QuickTimeVideoDirectory;
import com.drew.metadata.mp4.Mp4Directory;
import com.drew.metadata.mp4.media.Mp4VideoDirectory;
import com.drew.metadata.png.PngDirectory;
import com.drew.metadata.wav.WavDirectory;
import com.drew.metadata.webp.WebpDirectory;

import lombok.Data;
import lombok.experimental.UtilityClass;
import lombok.extern.slf4j.Slf4j;
import ws.schild.jave.EncoderException;
import ws.schild.jave.MultimediaObject;

/**
 * 多媒体工具类、图片、视频、音频、文件等处理
 *
 * @author Cody Lu
 */

@UtilityClass
@Slf4j
public class MultiMediaUtils {

  /**
   * 获取视频、图片、音频的元信息
   * @param file
   * @return
   */
  public static MediaInfo extractMediaInfo(MultipartFile file) {

    try (BufferedInputStream input = new BufferedInputStream(file.getInputStream())) {
      MediaInfo media;
      var fileType = FileTypeDetector.detectFileType(input);
      if (fileType.getMimeType() == null || fileType == FileType.Zip) {
        String fileContentType = file.getContentType();
        String fileExtension = FilenameUtils.getExtension(file.getOriginalFilename());
        if (StringUtils.isBlank(fileContentType)) {
          return null;
        }
        media = new MediaInfo(fileExtension, fileContentType);
      } else {
        media = new MediaInfo(fileType.getName(), fileType.getMimeType());
      }

      if (!isMultiMediaMime(media.getMime())) {
        return media;
      }

      if (media.isAudio()) {
        media.setDuration(getAudioDuration(input) / 1000L);
        return media;
      }

      var meta = ImageMetadataReader.readMetadata(input);

      fillMediaInfo(meta, media);
      return media;

    } catch (IOException | ImageProcessingException | EncoderException | MetadataException e) {
      log.error("error occurred", e);
      return null;
    }
  }

  private static void fillMediaInfo(Metadata meta, MediaInfo media) throws MetadataException {
    for (var dir : meta.getDirectories()) {
      if (processImageDirectory(dir, media)) {
        return;
      }
      if (processVideoDirectory(dir, media)) {
        // Video processing might not return immediately for some formats
        continue;
      }
      if (processAudioDirectory(dir, media)) {
        return;
      }
    }
  }

  private static boolean processImageDirectory(Directory dir, MediaInfo media) throws MetadataException {
    if (dir instanceof JpegDirectory) {
      var jpegDir = (JpegDirectory) dir;
      media.setWidth(jpegDir.getImageWidth());
      media.setHeight(jpegDir.getImageHeight());
      return true;
    } else if (dir instanceof PngDirectory) {
      var pngDir = (PngDirectory) dir;
      if (pngDir.getPngChunkType().equals(PngChunkType.IHDR)) {
        media.setWidth(dir.getInt(PngDirectory.TAG_IMAGE_WIDTH));
        media.setHeight(dir.getInt(PngDirectory.TAG_IMAGE_HEIGHT));
      }
      return true;
    } else if (dir instanceof GifHeaderDirectory) {
      media.setWidth(dir.getInt(GifHeaderDirectory.TAG_IMAGE_WIDTH));
      media.setHeight(dir.getInt(GifHeaderDirectory.TAG_IMAGE_HEIGHT));
      return true;
    } else if (dir instanceof BmpHeaderDirectory) {
      media.setWidth(dir.getInt(BmpHeaderDirectory.TAG_IMAGE_WIDTH));
      media.setHeight(dir.getInt(BmpHeaderDirectory.TAG_IMAGE_HEIGHT));
      return true;
    } else if (dir instanceof WebpDirectory) {
      media.setWidth(dir.getInt(WebpDirectory.TAG_IMAGE_WIDTH));
      media.setHeight(dir.getInt(WebpDirectory.TAG_IMAGE_HEIGHT));
      return true;
    }
    return false;
  }

  private static boolean processVideoDirectory(Directory dir, MediaInfo media) throws MetadataException {
    if (dir instanceof AviDirectory) {
      media.setWidth(dir.getInt(AviDirectory.TAG_WIDTH));
      media.setHeight(dir.getInt(AviDirectory.TAG_HEIGHT));
      media.setDuration(dir.getLong(AviDirectory.TAG_DURATION));
      media.setResolution(calResolution(media.getWidth(), media.getHeight()));
      return true;
    } else if (dir instanceof QuickTimeDirectory) {
      processQuickTimeDirectory(dir, media);
      return false; // Continue processing other directories
    } else if (dir instanceof Mp4Directory) {
      processMp4Directory(dir, media);
      return false; // Continue processing other directories
    }
    return false;
  }

  private static void processQuickTimeDirectory(Directory dir, MediaInfo media) throws MetadataException {
    if (dir instanceof QuickTimeVideoDirectory) {
      media.setWidth(dir.getInt(QuickTimeVideoDirectory.TAG_WIDTH));
      media.setHeight(dir.getInt(QuickTimeVideoDirectory.TAG_HEIGHT));
      media.setResolution(calResolution(media.getWidth(), media.getHeight()));
    } else if (dir.hasTagName(QuickTimeDirectory.TAG_DURATION)) {
      media.setDuration(dir.getLong(QuickTimeDirectory.TAG_DURATION) / 1000L);
    }
  }

  private static void processMp4Directory(Directory dir, MediaInfo media) throws MetadataException {
    if (dir instanceof Mp4VideoDirectory) {
      media.setWidth(dir.getInt(Mp4VideoDirectory.TAG_WIDTH));
      media.setHeight(dir.getInt(Mp4VideoDirectory.TAG_HEIGHT));
      media.setResolution(calResolution(media.getWidth(), media.getHeight()));
    } else if (dir.hasTagName(Mp4Directory.TAG_DURATION)) {
      var timeScale = dir.hasTagName(Mp4Directory.TAG_TIME_SCALE) ? dir.getDouble(Mp4Directory.TAG_TIME_SCALE)
          : 1000D;
      media.setDuration(Math.round(dir.getLong(Mp4Directory.TAG_DURATION) / timeScale));
    }
  }

  private static boolean processAudioDirectory(Directory dir, MediaInfo media) throws MetadataException {
    if (dir instanceof WavDirectory) {
      media.setDuration(dir.getLong(WavDirectory.TAG_DURATION) / 1000L);
      return true;
    }
    return false;
  }

  /**
   * 计算视频文件的长度
   * @param input
   * @return
   * @throws IOException
   * @throws EncoderException
   */
  public static long getAudioDuration(InputStream input) throws IOException, EncoderException {
    var tempFile = FileUtils.getFile(FileUtils.getTempDirectory(), UUID.randomUUID().toString());
    try {
      FileUtils.copyToFile(input, tempFile);
      return new MultimediaObject(tempFile).getInfo().getDuration();
    } finally {
      FileUtils.deleteQuietly(tempFile);
    }
  }

  /**
   * 将图片转换为ico格式文件，并写出到指定流
   * @param image 图片
   * @param out 输出流
   * @param size ico图片大小，width = height = size，如：32。如果为0，则使用原图片
   * @throws IOException
   */
  public static void writeIcoImage(java.awt.image.BufferedImage image, OutputStream out, int size) throws IOException {
    if (size == 0) {
      net.sf.image4j.codec.ico.ICOEncoder.write(image, out);
    } else {
      var ico = new java.awt.image.BufferedImage(size, size, java.awt.image.BufferedImage.TYPE_INT_RGB);
      java.awt.Graphics2D graphics = ico.createGraphics();
      graphics.setColor(java.awt.Color.WHITE);
      graphics.drawImage(image.getScaledInstance(size, size, java.awt.Image.SCALE_SMOOTH), 0, 0, null);

      net.sf.image4j.codec.ico.ICOEncoder.write(ico, out);
    }
  }

  /**
   * 计算视频的清晰度
   *
   * @param width
   * @param height
   * @return ["240p", "360p", "480p", "720p", "1080p", "2k", "4k", "8k", "16k", "32k", "64k", "128k"]
   */
  public String calResolution(int width, int height) {
    var min = Math.min(width, height);
    if (min >= 71_820) {
      return "128k";
    } else if (min >= 35_640) {
      return "64k";
    } else if (min >= 17_820) {
      return "32k";
    } else if (min >= 8640) {
      return "16k";
    } else if (min >= 4320) {
      return "8k";
    } else if (min >= 2160) {
      return "4k";
    } else if (min >= 1080) {
      return "1080";
    } else if (min >= 720) {
      return "720";
    } else if (min >= 480) {
      return "480";
    } else if (min >= 360) {
      return "360";
    } else {
      return "240";
    }
  }

  /**
   * 判断MimeType是否是图片
   * @param mime
   * @return
   */
  public static boolean isImageMime(String mime) {
    return Strings.CS.startsWith(mime, "image/");
  }

  /**
   * 判断MimeType是否是视频
   * @param mime
   * @return
   */
  public static boolean isVideoMime(String mime) {
    return Strings.CS.startsWith(mime, "video/");
  }

  /**
   * 判断MimeType是否是音频
   * @param mime
   * @return
   */
  public static boolean isAudioMime(String mime) {
    return Strings.CS.startsWith(mime, "audio/");
  }

  /**
   * 判断MemeType是否是多媒体，即是否是图片、音频、视频中的一种
   * @param mime
   * @return
   */
  public static boolean isMultiMediaMime(String mime) {
    return Strings.CS.startsWithAny(mime, "audio/", "video/", "image/");
  }

  /**
   * 多媒体信息类，用于存储和操作多媒体文件的元数据信息
   * 包括文件类型、MIME类型、尺寸、时长、清晰度等信息
   */
  @Data
  public static class MediaInfo {
    private final String typeName;
    private final String mime;
    //宽度
    private Integer width;
    //高度
    private Integer height;
    //时长(秒)
    private Long duration;
    //清晰度["240", "360", "480", "720", "1080", "2k", "4k", "8k"]
    private String resolution;

    /**
     * 判断是否为图片文件
     * @return true表示是图片文件，false表示不是
     */
    public boolean isImage() {
      return isImageMime(mime);
    }

    /**
     * 判断是否为音频文件
     * @return true表示是音频文件，false表示不是
     */
    public boolean isAudio() {
      return isAudioMime(mime);
    }

    /**
     * 判断是否为视频文件
     * @return true表示是视频文件，false表示不是
     */
    public boolean isVideo() {
      return isVideoMime(mime);
    }

    /**
     * 判断是否为多媒体文件（图片、音频或视频）
     * @return true表示是多媒体文件，false表示不是
     */
    public boolean isMultiMedia() {
      return isMultiMediaMime(mime);
    }
  }
}
