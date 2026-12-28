package br.com.archstudio.shared.domain.service;

/** Neutralises user text placed inside generated Markdown. */
public final class MarkdownText {

    private MarkdownText() {
    }

    /** For inline use (titles, table cells): one line, without HTML or table breaks. */
    public static String escape(String text) {
        return html(text).replaceAll("[\\r\\n\\t]+", " ").replace("|", "\\|").replace("`", "'").strip();
    }

    /** For paragraphs written by the user, where Markdown is welcome but raw HTML is not. */
    public static String block(String text) {
        return html(text).strip();
    }

    private static String html(String text) {
        return text.replaceAll("[\\p{Cntrl}&&[^\\r\\n\\t]]", "").replace("<", "&lt;");
    }
}
