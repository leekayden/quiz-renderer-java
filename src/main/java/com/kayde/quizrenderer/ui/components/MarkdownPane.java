package com.kayde.quizrenderer.ui.components;

import com.kayde.quizrenderer.ui.theme.Typography;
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
        this(false);
    }

    public MarkdownPane(boolean compactParagraphs) {
        setContentType("text/html");
        setEditable(false);
        putClientProperty(JEditorPane.HONOR_DISPLAY_PROPERTIES, Boolean.TRUE);
        setBorder(BorderFactory.createEmptyBorder());
        setOpaque(false);
        styleKit(compactParagraphs);
    }

    /**
     * Swing's HTML engine ignores &lt;style&gt; blocks (they render as body
     * text!), so the element rules go onto the editor kit's style sheet.
     * Body text inherits the component font/foreground via
     * HONOR_DISPLAY_PROPERTIES.
     */
    private void styleKit(boolean compactParagraphs) {
        if (getEditorKit() instanceof javax.swing.text.html.HTMLEditorKit kit) {
            var sheet = kit.getStyleSheet();
            sheet.addRule("body {margin:0}");
            if (compactParagraphs) sheet.addRule("p {margin-top:0; margin-bottom:0}");
            sheet.addRule("code {font-family:" + cssFamily(Typography.monoFamily()) + "}");
            sheet.addRule("pre {font-family:" + cssFamily(Typography.monoFamily()) + "; margin:4px 0}");
            sheet.addRule("blockquote {margin-left:12px; margin-right:4px}");
            sheet.addRule("a {color:" + hex(accent()) + "}");
        }
    }

    public void setMarkdown(String markdown) {
        setText(render(markdown == null ? "" : markdown));
        setCaretPosition(0);
    }

    /**
     * HTML panes report the full unwrapped line width as their preferred
     * width, which blows up MigLayout rows (answer combos pushed off-screen,
     * page-wide horizontal scrollbars). Cap the preferred width and re-measure
     * the height at the capped width via the view tree.
     */
    private static final int MAX_PREF_WIDTH = 640;

    @Override
    public Dimension getPreferredSize() {
        Dimension d = super.getPreferredSize();
        int w = d.width;
        Container p = getParent();
        if (p != null && p.getWidth() > 0 && w > p.getWidth()) {
            w = p.getWidth();
        }
        if (w > MAX_PREF_WIDTH) {
            w = MAX_PREF_WIDTH;
        }
        if (w >= d.width) {
            return d;
        }
        javax.swing.text.View root = getUI().getRootView(this);
        root.setSize(w, Integer.MAX_VALUE);
        int h = (int) Math.ceil(root.getPreferredSpan(javax.swing.text.View.VERTICAL)) + 2;
        return new Dimension(w, h);
    }

    /** Wrap at the viewport width when placed directly in a scroll pane. */
    @Override
    public boolean getScrollableTracksViewportWidth() {
        return getParent() instanceof JViewport;
    }

    private String render(String markdown) {
        // Swap math out for plain tokens first: running md→html per segment
        // would wrap every text fragment in its own <p> and shatter inline
        // math onto separate lines.
        java.util.List<String> mathHtml = new java.util.ArrayList<>();
        StringBuilder tokenized = new StringBuilder();
        Matcher m = MATH.matcher(markdown);
        int last = 0;
        while (m.find()) {
            String latex = m.group(1) != null ? m.group(1) : m.group(2);
            boolean display = m.group(1) != null;
            String img = renderMath(latex, display);
            mathHtml.add(img != null ? img : "<code>" + escape(latex) + "</code>");
            tokenized.append(markdown, last, m.start())
                    .append("qrjmath").append(mathHtml.size() - 1).append("tok");
            last = m.end();
        }
        tokenized.append(markdown.substring(last));
        String html = mdToHtml(tokenized.toString());
        for (int i = 0; i < mathHtml.size(); i++) {
            html = html.replace("qrjmath" + i + "tok", mathHtml.get(i));
        }
        return "<html><body>" + html + "</body></html>";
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
                    + "' width='" + w + "' height='" + h + "'"
                    + (display ? " align='middle' vspace='3'" : " align='bottom'") + ">";
        } catch (Exception e) {
            return null;
        }
    }

    /** Quotes a family name: a name with a space is several CSS tokens. */
    private static String cssFamily(String family) {
        return family.indexOf(' ') >= 0 ? "'" + family + "'" : family;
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
