// d:\myproject\multi-agent-platform\src\main\java\com\example\border\map\infrastructure\research\DocxDocumentParser.java
package com.example.border.map.infrastructure.research;

import com.example.border.map.application.research.Ports;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import javax.xml.parsers.DocumentBuilderFactory;
import org.w3c.dom.Document;
import org.w3c.dom.NodeList;

/** DOCX 解析：解压取 word/document.xml，提取段落文本（仅 JDK 能力，无新依赖）。 */
public class DocxDocumentParser implements Ports.DocumentParser {

    @Override
    public Ports.ParsedText parse(String fileName, byte[] bytes) {
        try (ZipInputStream zip = new ZipInputStream(new ByteArrayInputStream(bytes))) {
            ZipEntry entry;
            while ((entry = zip.getNextEntry()) != null) {
                if ("word/document.xml".equals(entry.getName())) {
                    DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
                    factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
                    Document doc = factory.newDocumentBuilder().parse(zip);
                    NodeList paragraphs = doc.getElementsByTagName("w:p");
                    StringBuilder out = new StringBuilder();
                    for (int i = 0; i < paragraphs.getLength(); i++) {
                        NodeList texts = paragraphs.item(i).getChildNodes();
                        for (int j = 0; j < texts.getLength(); j++) {
                            if ("w:r".equals(texts.item(j).getNodeName())) {
                                NodeList runs = texts.item(j).getChildNodes();
                                for (int k = 0; k < runs.getLength(); k++) {
                                    if ("w:t".equals(runs.item(k).getNodeName())) {
                                        out.append(runs.item(k).getTextContent());
                                    }
                                }
                            }
                        }
                        out.append('\n');
                    }
                    return new Ports.ParsedText(out.toString(), "text");
                }
            }
        } catch (Exception ex) {
            // 解析失败如实降级为待处理，绝不返回编造文本。
            throw new Ports.PortUnavailableException("docx parse failed: " + fileName);
        }
        throw new Ports.PortUnavailableException("docx document.xml missing: " + fileName);
    }
}
