package com.offertrust.service;

import lombok.extern.slf4j.Slf4j;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.pdmodel.font.PDFont;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;
import org.apache.pdfbox.text.PDFTextStripper;
import org.springframework.stereotype.Service;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

@Service
@Slf4j
public class PdfService {
    private static final float MARGIN = 56;
    private static final float TEXT_WIDTH = PDRectangle.A4.getWidth() - 2 * MARGIN;
    private static final float BOTTOM = 56;

    private record Line(String text, PDFont font, float size, float leading) {}

    /** Renders simple text lines into an A4 PDF. */
    public byte[] render(String title, List<String> lines) {
        return render(title, lines, null);
    }

    /**
     * Renders a title, a block of summary lines and an optional free-text body (paragraphs separated by newlines).
     * Long lines are word-wrapped and pages are added as needed.
     */
    public byte[] render(String title, List<String> lines, String body) {
        PDFont regular = new PDType1Font(Standard14Fonts.FontName.HELVETICA);
        PDFont bold = new PDType1Font(Standard14Fonts.FontName.HELVETICA_BOLD);
        List<Line> out = new ArrayList<>();
        out.add(new Line(ascii(title), bold, 18, 26));
        out.add(new Line("", regular, 11, 10));
        for (String l : lines) {
            for (String w : wrap(ascii(l), regular, 11)) out.add(new Line(w, regular, 11, 17));
        }
        if (body != null && !body.isBlank()) {
            out.add(new Line("", regular, 11, 14));
            for (String para : body.replace("\r", "").split("\n")) {
                if (para.isBlank()) {
                    out.add(new Line("", regular, 11, 10));
                    continue;
                }
                for (String w : wrap(ascii(para.trim()), regular, 11)) out.add(new Line(w, regular, 11, 15));
            }
        }
        try (PDDocument doc = new PDDocument(); ByteArrayOutputStream bos = new ByteArrayOutputStream()) {
            PDPage page = null;
            PDPageContentStream cs = null;
            float y = 0;
            try {
                for (Line line : out) {
                    if (page == null || y - line.leading() < BOTTOM) {
                        if (cs != null) cs.close();
                        page = new PDPage(PDRectangle.A4);
                        doc.addPage(page);
                        cs = new PDPageContentStream(doc, page);
                        y = PDRectangle.A4.getHeight() - MARGIN;
                    }
                    y -= line.leading();
                    if (!line.text().isEmpty()) {
                        cs.beginText();
                        cs.setFont(line.font(), line.size());
                        cs.newLineAtOffset(MARGIN, y);
                        cs.showText(line.text());
                        cs.endText();
                    }
                }
            } finally {
                if (cs != null) cs.close();
            }
            doc.save(bos);
            return bos.toByteArray();
        } catch (IOException e) {
            throw new IllegalStateException("Could not generate PDF", e);
        }
    }

    /** Deterministic text extraction; returns "" for images, scanned PDFs, or unreadable files. */
    public String extractText(byte[] data, String contentType) {
        if (contentType == null || !contentType.toLowerCase().contains("pdf")) return "";
        try (PDDocument doc = Loader.loadPDF(data)) {
            PDFTextStripper stripper = new PDFTextStripper();
            stripper.setEndPage(Math.min(doc.getNumberOfPages(), 10));
            return stripper.getText(doc);
        } catch (IOException e) {
            log.debug("PDF text extraction failed: {}", e.getMessage());
            return "";
        }
    }

    private static List<String> wrap(String text, PDFont font, float size) {
        List<String> result = new ArrayList<>();
        StringBuilder current = new StringBuilder();
        for (String word : text.split(" ")) {
            String candidate = current.isEmpty() ? word : current + " " + word;
            if (width(candidate, font, size) <= TEXT_WIDTH) {
                current = new StringBuilder(candidate);
                continue;
            }
            if (!current.isEmpty()) result.add(current.toString());
            current = new StringBuilder(word);
            while (width(current.toString(), font, size) > TEXT_WIDTH && current.length() > 1) {
                int cut = current.length() - 1;
                while (cut > 1 && width(current.substring(0, cut), font, size) > TEXT_WIDTH) cut--;
                result.add(current.substring(0, cut));
                current = new StringBuilder(current.substring(cut));
            }
        }
        if (!current.isEmpty()) result.add(current.toString());
        return result.isEmpty() ? List.of("") : result;
    }

    private static float width(String s, PDFont font, float size) {
        try {
            return font.getStringWidth(s) / 1000f * size;
        } catch (IOException e) {
            return s.length() * size * 0.5f;
        }
    }

    /** Standard-14 fonts only support WinAnsi; map common typography and drop the rest. */
    static String ascii(String s) {
        if (s == null) return "";
        return s.replace('‘', '\'').replace('’', '\'')
                .replace('“', '"').replace('”', '"')
                .replace('–', '-').replace('—', '-')
                .replace("•", "-").replace("₹", "INR ").replace("…", "...")
                .replace('\t', ' ')
                .replaceAll("[^\\x20-\\x7E]", "");
    }
}
