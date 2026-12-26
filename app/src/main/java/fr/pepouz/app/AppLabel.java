package fr.pepouz.app;

/** An application name written by its author: shown without control or direction characters. */
final class AppLabel {
    private AppLabel(){}
    static String safe(CharSequence label, String fallback) {
        if (label == null) return fallback;
        StringBuilder out = new StringBuilder();
        label.codePoints().limit(120).forEach(cp -> {
            int type = Character.getType(cp);
            if (type != Character.CONTROL && type != Character.FORMAT
                    && type != Character.LINE_SEPARATOR && type != Character.PARAGRAPH_SEPARATOR)
                out.appendCodePoint(cp);
        });
        String text = out.toString().trim();
        return text.isEmpty() ? fallback : text;
    }
}
