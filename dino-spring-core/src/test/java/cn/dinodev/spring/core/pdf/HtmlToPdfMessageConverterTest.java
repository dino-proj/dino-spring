// Copyright 2024 dinosdev.cn.
// SPDX-License-Identifier: Apache-2.0

package cn.dinodev.spring.core.pdf;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;

import org.apache.pdfbox.Loader;
import org.apache.pdfbox.text.PDFTextStripper;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.mock.http.MockHttpOutputMessage;

@DisplayName("HTML 转 PDF")
class HtmlToPdfMessageConverterTest {

  private static final String HTML = """
      <html><body>
        <p>Hello PDF</p>
        <svg xmlns="http://www.w3.org/2000/svg" width="20" height="20"><rect width="20" height="20"/></svg>
      </body></html>
      """;

  private static MockHttpOutputMessage render(final PdfFromHtmlModel model) throws IOException {
    final MockHttpOutputMessage out = new MockHttpOutputMessage();
    new HtmlToPdfMessageConverter().write(model, MediaType.APPLICATION_PDF, out);
    return out;
  }

  @Test
  @DisplayName("渲染含 SVG 的 HTML，输出可解析的 PDF")
  void rendersPdf() throws IOException {
    final PdfFromHtmlModel model = new PdfFromHtmlModel();
    model.setHtml(HTML);
    model.setFileName("demo");
    model.setCreator("dino");
    final MockHttpOutputMessage out = render(model);

    assertThat(out.getHeaders().getFirst("Content-Disposition")).isEqualTo("inline; filename=demo.pdf");
    try (var doc = Loader.loadPDF(out.getBodyAsBytes())) {
      assertThat(doc.getNumberOfPages()).isEqualTo(1);
      assertThat(doc.getDocumentInformation().getCreator()).isEqualTo("dino");
      assertThat(new PDFTextStripper().getText(doc)).contains("Hello PDF");
    }
  }

  @Test
  @DisplayName("设置用户密码与只读时输出加密 PDF")
  void protectsPdf() throws IOException {
    final PdfFromHtmlModel model = new PdfFromHtmlModel();
    model.setHtml(HTML);
    model.setUserPassword("secret");
    model.setReadOnly(true);
    final byte[] bytes = render(model).getBodyAsBytes();

    try (var doc = Loader.loadPDF(bytes, "secret")) {
      assertThat(doc.isEncrypted()).isTrue();
      assertThat(doc.getCurrentAccessPermission().canModify()).isFalse();
    }
  }
}
