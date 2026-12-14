package uk.gov.laa.ccms.caab.bean.file;

import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.Serial;
import java.io.Serializable;
import java.nio.file.Files;
import java.util.UUID;
import lombok.Getter;
import org.springframework.web.multipart.MultipartFile;

/**
 * An uploaded file held in memory so it outlives the request that posted it; the container deletes
 * a multipart part's temporary file once the request completes.
 */
public final class RetainedMultipartFile implements MultipartFile, Serializable {

  @Serial private static final long serialVersionUID = 1L;

  @Getter private final String id;
  private final String name;
  private final String originalFilename;
  private final String contentType;
  private final byte[] content;

  private RetainedMultipartFile(
      final String name,
      final String originalFilename,
      final String contentType,
      final byte[] content) {
    this.id = UUID.randomUUID().toString();
    this.name = name;
    this.originalFilename = originalFilename;
    this.contentType = contentType;
    this.content = content;
  }

  /**
   * Copies an uploaded file into memory.
   *
   * @param file the uploaded file.
   * @return the retained copy.
   * @throws IOException if the upload cannot be read.
   */
  public static RetainedMultipartFile copyOf(final MultipartFile file) throws IOException {
    return new RetainedMultipartFile(
        file.getName(), file.getOriginalFilename(), file.getContentType(), file.getBytes());
  }

  @Override
  public String getName() {
    return name;
  }

  @Override
  public String getOriginalFilename() {
    return originalFilename;
  }

  @Override
  public String getContentType() {
    return contentType;
  }

  @Override
  public boolean isEmpty() {
    return content.length == 0;
  }

  @Override
  public long getSize() {
    return content.length;
  }

  @Override
  public byte[] getBytes() {
    return content.clone();
  }

  @Override
  public InputStream getInputStream() {
    return new ByteArrayInputStream(content);
  }

  @Override
  public void transferTo(final File dest) throws IOException {
    Files.write(dest.toPath(), content);
  }
}
