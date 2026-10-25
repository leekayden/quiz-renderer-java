package com.kayde.quizrenderer.ui.components;

import org.commonmark.node.Node;
import org.commonmark.parser.Parser;
import org.commonmark.renderer.html.HtmlRenderer;
import org.scilab.forge.jlatexmath.TeXConstants;
import org.scilab.forge.jlatexmath.TeXFormula;

import javax.imageio.ImageIO;
import javax.swing.*;
import java.awt.*;
import java.awt.image.BufferedImage;
import java.io.File;
import java.nio.file.Files;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Rich text: Markdown (GFM tables) with embedded LaTeX, matching the web's
 * react-markdown + remark-math + rehype-katex pipeline. LaTeX segments are
 * rendered by JLatexMath to temp PNGs referenced from the HTML — Swing's
 * HTML engine loads file:// images but not data: URIs.
 */
public final class MarkdownPane extends JEditorPane {

    private static final Parser PARSER = Parser.builder()
            .extensions(java.util.List.of(org.commonmark.ext.gfm.tables.TablesExtension.create()))
            .build();
    private static final HtmlRenderer RENDERER = HtmlRenderer.builder()
            .extensions(java.util.List.of(org.commonmark.ext.gfm.tables.TablesExtension.create()))
            .build();

    private static final Pattern MATH = Pattern.compile("\\$\\$([\\s\\S]+?)\\$\\$|\\$([^$\\n]+?)\\$");

    private static File mathDir;

    public MarkdownPane() {
        setContentType("text/html");
        setEditable(false);
        putClientProperty(JEditorPane.HONOR_DISPLAY_PROPERTIES, Boolean.TRUE);
        setBorder(BorderFactory.createEmptyBorder());
        setOpaque(false);
    }

    public void setMarkdown(String markdown) {
        setText(render(markdown == null ? "" : markdown));
        setCaretPosition(0);
    }

    private String render(String markdown) {
        StringBuilder html = new StringBuilder();
        Matcher m = MATH.matcher(markdown);
        int last = 0;
        while (m.find()) {
            html.append(mdToHtml(markdown.substring(last, m.start())));
            String latex = m.group(1) != null ? m.group(1) : m.group(2);
            boolean display = m.group(1) != null;
            String img = renderMath(latex, display);
            html.append(img != null ? img : escape(latex));
            last = m.end();
        }
        html.append(mdToHtml(markdown.substring(last)));

        Color fg = getForeground();
        Color muted = new Color(fg.getRed(), fg.getGreen(), fg.getBlue(), 200);
        return "<html><body style='font-family:" + getFont().getFamily()
                + "; font-size:" + getFont().getSize()
                + "pt; color:" + hex(fg)
                + "; margin:0'>"
                + "<style>code{background:#88888833; padding:1px 3px; border-radius:3px}"
                + "pre{background:#88888822; padding:6px; border-radius:4px}"
                + "blockquote{border-left:3px solid #88888866; margin:4px 0; padding-left:8px; color:"
                + hex(muted) + "}"
                + "table{border-collapse:collapse} th,td{border:1px solid #88888855; padding:3px 8px}"
                + "th{background:#88888822} a{color:" + hex(accent()) + "}"
                + ".muted{color:" + hex(muted) + "}</style>"
                + html + "</body></html>";
    }

    /**
     * One-line plain-text rendering of markdown (for previews and cards):
     * math collapses to [math], markdown syntax is stripped, whitespace
     * normalized. Whitespace is normalized FIRST so multi-line $$…$$
     * blocks match.
     */
    public static String plainText(String markdown) {
        if (markdown == null || markdown.isBlank()) return "";
        String s = markdown.replaceAll("\\s+", " ").trim();
        s = s.replaceAll("\\$\\$.*?\\$\\$", " [math] ");
        s = s.replaceAll("\\$[^$]+?\\$", " [math] ");
        s = s.replaceAll("!\\[[^\\]]*]\\([^)]*\\)", "");          // images
        s = s.replaceAll("\\[([^\\]]*)]\\([^)]*\\)", "$1");       // links → text
        s = s.replaceAll("`{3}[^`]*`{3}", " [code] ");           // fenced code
        s = s.replaceAll("`([^`]*)`", "$1");                      // inline code
        s = s.replaceAll("#{1,6}\\s*", "");                        // heading marks
        s = s.replaceAll("[-:]{3,}", " ");                        // table separators
        s = s.replaceAll("\\|", " ");                              // table pipes
        s = s.replaceAll("[*_]{1,3}", "");                        // bold/italic markers
        s = s.replaceAll(">\\s?", "");                             // blockquote marks
        s = s.replaceAll("\\s{2,}", " ").trim();
        return s;
    }

    private static String mdToHtml(String md) {
        if (md.isBlank()) return "";
        Node doc = PARSER.parse(md);
        return RENDERER.render(doc);
    }

    /** Renders LaTeX to a temp PNG and returns an <img> tag (null on failure). */
    private String renderMath(String latex, boolean display) {
        try {
            TeXFormula formula = new TeXFormula(latex);
            Icon icon = formula.createTeXIcon(
                    display ? TeXConstants.STYLE_DISPLAY : TeXConstants.STYLE_TEXT,
                    display ? 15f : getFont().getSize() + 1f);
            int w = Math.max(icon.getIconWidth(), 8);
            int h = Math.max(icon.getIconHeight(), 8);
            BufferedImage img = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
            Graphics2D g2 = img.createGraphics();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            icon.paintIcon(null, g2, 0, 0);
            g2.dispose();

            if (mathDir == null) {
                mathDir = Files.createTempDirectory("qrj-math").toFile();
                mathDir.deleteOnExit();
            }
            File png = new File(mathDir, UUID.randomUUID() + ".png");
            png.deleteOnExit();
            ImageIO.write(img, "png", png);

            return "<img src='file:/" + png.getAbsolutePath().replace('\\', '/')
                    + "' width='" + w + "' height='" + h
                    + "' style='vertical-align:" + (display ? "middle" : "text-bottom") + ";'"
                    + (display ? " vspace='3'" : "") + ">";
        } catch (Exception e) {
            return null;
        }
    }

    private static String hex(Color c) {
        return String.format("#%02x%02x%02x", c.getRed(), c.getGreen(), c.getBlue());
    }

    private static Color accent() {
        Color c = UIManager.getColor("Component.accentColor");
        return c != null ? c : new Color(0x3B6CEC);
    }

    private static String escape(String s) {
        return s.replace("&", "&amp;").replace("<", "&lt;");
    }
}
