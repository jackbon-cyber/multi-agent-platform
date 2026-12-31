// d:\myproject\multi-agent-platform\src\main\java\com\example\border\map\infrastructure\research\PdfBoxPdfDocumentParser.java
package com.example.border.map.infrastructure.research;

import com.example.border.map.application.research.Ports;
import java.io.IOException;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.text.PDFTextStripper;

/**
 * 生产 PDF 解析（PDFBox）：支持 FlateDecode 压缩内容流。
 * 无文本（扫描件/空白页）抛不可用异常走 PENDING_PARSE，绝不编造。
 */
public final class PdfBoxPdfDocumentParser implements Ports.DocumentParser {

    @Override
    public Ports.ParsedText parse(String fileName, byte[] bytes) {
        try (PDDocument document = Loader.loadPDF(bytes)) {
            String text = new PDFTextStripper().getText(document);
            if (text == null || text.isBlank()) {
                throw new Ports.PortUnavailableException("pdf produced no text: " + fileName);
            }
            return new Ports.ParsedText(text, "text");
        } catch (IOException e) {
            throw new Ports.PortUnavailableException("pdf parse failed for " + fileName + ": " + e.getMessage());
        }
    }
}
