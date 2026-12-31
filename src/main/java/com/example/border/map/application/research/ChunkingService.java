// d:\myproject\multi-agent-platform\src\main\java\com\example\border\map\application\research\ChunkingService.java
package com.example.border.map.application.research;

import java.util.ArrayList;
import java.util.List;

/**
 * 文档切分：标题递归 + 固定窗口重叠；表格独立成块并重复表头。
 * 文章 G1/5.6 的关键不是切得碎，而是每个 Chunk 独立可检索、自带上下文。
 */
public final class ChunkingService {

    /** 单块最大字符数。 */
    public static final int MAX_CHUNK_CHARS = 800;
    /** 窗口重叠字符数，保证跨界语义不被切断。 */
    public static final int OVERLAP_CHARS = 100;

    /** 切分单元（尚未绑定租户/文档）。 */
    public record RawChunk(String headingPath, String content, int start, int end,
                           String modality, String tableHeader) {
    }

    /**
     * 文本切分（支持 Markdown 标题与 Markdown 表格）。
     *
     * @param text 原文
     * @return 块列表，顺序即文档顺序
     */
    public List<RawChunk> chunkText(String text) {
        List<RawChunk> chunks = new ArrayList<>();
        String[] lines = text.split("\n", -1);
        String heading = "";
        StringBuilder paragraph = new StringBuilder();
        int paragraphStart = 0;
        int offset = 0;
        List<String> tableLines = new ArrayList<>();
        List<Integer> tableOffsets = new ArrayList<>();
        for (String line : lines) {
            String trimmed = line.trim();
            if (isTableLine(trimmed)) {
                flushParagraph(chunks, heading, paragraph, paragraphStart, offset);
                tableLines.add(line);
                tableOffsets.add(offset);
            } else {
                flushTable(chunks, heading, tableLines, tableOffsets);
                if (isHeading(trimmed)) {
                    flushParagraph(chunks, heading, paragraph, paragraphStart, offset);
                    heading = trimmed.replaceFirst("^#+\\s*", "").trim();
                } else if (trimmed.isEmpty()) {
                    flushParagraph(chunks, heading, paragraph, paragraphStart, offset);
                } else {
                    if (paragraph.length() == 0) {
                        paragraphStart = offset;
                    }
                    paragraph.append(line).append('\n');
                }
            }
            offset += line.length() + 1;
        }
        flushTable(chunks, heading, tableLines, tableOffsets);
        flushParagraph(chunks, heading, paragraph, paragraphStart, offset);
        return chunks;
    }

    /**
     * CSV 切分：首行是表头，每行独立成块并重复表头（跨页表头同理）。
     *
     * @param text CSV 原文
     * @return 块列表
     */
    public List<RawChunk> chunkCsv(String text) {
        List<RawChunk> chunks = new ArrayList<>();
        String[] lines = text.split("\r?\n", -1);
        List<String> rows = new ArrayList<>();
        for (String line : lines) {
            if (!line.trim().isEmpty()) {
                rows.add(line);
            }
        }
        if (rows.size() < 2) {
            return text.isBlank() ? chunks
                    : List.of(new RawChunk("", text, 0, text.length(), "table", ""));
        }
        String header = rows.get(0);
        int offset = header.length() + 1;
        for (int i = 1; i < rows.size(); i++) {
            String row = rows.get(i);
            chunks.add(new RawChunk("", header + "\n" + row, offset, offset + row.length(), "table", header));
            offset += row.length() + 1;
        }
        return chunks;
    }

    private static boolean isTableLine(String trimmed) {
        return trimmed.startsWith("|") && trimmed.endsWith("|") && trimmed.length() > 1;
    }

    private static boolean isHeading(String trimmed) {
        return trimmed.startsWith("#");
    }

    private static void flushParagraph(List<RawChunk> out, String heading, StringBuilder paragraph,
                                       int paragraphStart, int paragraphEnd) {
        if (paragraph.length() == 0) {
            return;
        }
        String content = paragraph.toString().strip();
        paragraph.setLength(0);
        if (content.isEmpty()) {
            return;
        }
        if (content.length() <= MAX_CHUNK_CHARS) {
            out.add(new RawChunk(heading, content, paragraphStart, paragraphEnd, "text", ""));
            return;
        }
        int step = MAX_CHUNK_CHARS - OVERLAP_CHARS;
        for (int start = 0; start < content.length(); start += step) {
            int end = Math.min(content.length(), start + MAX_CHUNK_CHARS);
            out.add(new RawChunk(heading, content.substring(start, end),
                    paragraphStart + start, paragraphStart + end, "text", ""));
            if (end == content.length()) {
                break;
            }
        }
    }

    private static void flushTable(List<RawChunk> out, String heading,
                                   List<String> tableLines, List<Integer> tableOffsets) {
        if (tableLines.isEmpty()) {
            return;
        }
        String header = tableLines.get(0).strip();
        for (int i = 1; i < tableLines.size(); i++) {
            String row = tableLines.get(i).strip();
            if (row.replace("|", "").replace("-", "").replace(" ", "").isEmpty()) {
                continue;
            }
            int start = tableOffsets.get(i);
            out.add(new RawChunk(heading, header + "\n" + row, start, start + row.length(), "table", header));
        }
        tableLines.clear();
        tableOffsets.clear();
    }
}
