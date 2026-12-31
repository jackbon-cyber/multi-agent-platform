// d:\myproject\multi-agent-platform\src\main\java\com\example\border\map\infrastructure\research\TextDocumentParser.java
package com.example.border.map.infrastructure.research;

import com.example.border.map.application.research.Ports;
import java.nio.charset.StandardCharsets;
import java.util.Locale;

/** 纯文本系解析（txt/md/csv）：按扩展名定模态，UTF-8 解码。 */
public class TextDocumentParser implements Ports.DocumentParser {

    @Override
    public Ports.ParsedText parse(String fileName, byte[] bytes) {
        String text = new String(bytes, StandardCharsets.UTF_8);
        String lower = fileName.toLowerCase(Locale.ROOT);
        String modality = lower.endsWith(".csv") ? "table" : "text";
        return new Ports.ParsedText(text, modality);
    }
}
