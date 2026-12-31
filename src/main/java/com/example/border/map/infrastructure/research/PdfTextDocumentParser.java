// d:\myproject\multi-agent-platform\src\main\java\com\example\border\map\infrastructure\research\PdfTextDocumentParser.java
package com.example.border.map.infrastructure.research;

import com.example.border.map.application.research.Ports;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * PDF 文本流提取（零依赖降级实现）：仅能处理未压缩内容流中的 Tj 文本；
 * 压缩/扫描型 PDF 抛 PortUnavailableException 走 PENDING_PARSE，
 * 真实生产解析应换 PDFBox 实现同一端口（见 design D6）。
 */
public class PdfTextDocumentParser implements Ports.DocumentParser {

    private static final Pattern TJ_TEXT = Pattern.compile("\\((?:\\\\.|[^\\\\()])*\\)\\s*Tj");

    @Override
    public Ports.ParsedText parse(String fileName, byte[] bytes) {
        String raw = new String(bytes, StandardCharsets.ISO_8859_1);
        Matcher matcher = TJ_TEXT.matcher(raw);
        List<String> fragments = new ArrayList<>();
        while (matcher.find()) {
            String matched = matcher.group();
            String inner = matched.substring(1, matched.lastIndexOf(')'));
            fragments.add(inner.replace("\\(", "(").replace("\\)", ")"));
        }
        if (fragments.isEmpty()) {
            throw new Ports.PortUnavailableException("pdf text stream not extractable: " + fileName);
        }
        return new Ports.ParsedText(String.join("", fragments), "text");
    }
}
