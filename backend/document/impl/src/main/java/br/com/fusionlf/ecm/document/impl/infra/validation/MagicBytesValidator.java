package br.com.fusionlf.ecm.document.impl.infra.validation;

import br.com.fusionlf.ecm.document.api.exception.UnsupportedMediaException;

import java.util.Locale;
import java.util.Set;

public final class MagicBytesValidator {

    private static final Set<String> ALLOWLIST = Set.of("pdf", "png", "jpg", "jpeg", "txt", "docx");

    private MagicBytesValidator() {
    }

    public static void validate(String filename, String mimeType, byte[] head) {
        String ext = extensionOf(filename);
        if (!ALLOWLIST.contains(ext)) {
            throw new UnsupportedMediaException("UNSUPPORTED_MEDIA: extension not allowed: " + ext);
        }
        if (head == null || head.length < 4) {
            throw new UnsupportedMediaException("UNSUPPORTED_MEDIA: cannot sniff content");
        }
        boolean ok = switch (ext) {
            case "pdf" -> startsWith(head, '%', 'P', 'D', 'F');
            case "png" -> head[0] == (byte) 0x89 && head[1] == 0x50 && head[2] == 0x4E && head[3] == 0x47;
            case "jpg", "jpeg" -> head[0] == (byte) 0xFF && head[1] == (byte) 0xD8 && head[2] == (byte) 0xFF;
            case "docx" -> head[0] == 0x50 && head[1] == 0x4B && head[2] == 0x03 && head[3] == 0x04;
            case "txt" -> isText(head);
            default -> false;
        };
        if (!ok) {
            throw new UnsupportedMediaException("UNSUPPORTED_MEDIA: magic bytes mismatch for ." + ext);
        }
    }

    public static String extensionOf(String filename) {
        if (filename == null) {
            return "";
        }
        String base = filename.replace('\\', '/');
        int slash = base.lastIndexOf('/');
        if (slash >= 0) {
            base = base.substring(slash + 1);
        }
        int dot = base.lastIndexOf('.');
        if (dot < 0) {
            return "";
        }
        return base.substring(dot + 1).toLowerCase(Locale.ROOT);
    }

    private static boolean startsWith(byte[] head, char... chars) {
        if (head.length < chars.length) {
            return false;
        }
        for (int i = 0; i < chars.length; i++) {
            if (head[i] != (byte) chars[i]) {
                return false;
            }
        }
        return true;
    }

    private static boolean isText(byte[] head) {
        for (byte b : head) {
            if (b == 0x00) {
                return false;
            }
        }
        return true;
    }
}
