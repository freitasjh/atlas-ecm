package br.com.fusionlf.ecm.document.impl.infra.validation;

import br.com.fusionlf.ecm.document.api.exception.UnsupportedMediaException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class MagicBytesValidatorTest {

    @Test
    @DisplayName("PDF magic -> accepted")
    void whenPdfMagic_thenAccepted() {
        assertThatCode(() -> MagicBytesValidator.validate("contrato.pdf", "application/pdf",
                new byte[]{'%', 'P', 'D', 'F', '-', '1', 'x', 'x'}))
                .doesNotThrowAnyException();
    }

    @Test
    @DisplayName("exe renamed to pdf -> 415")
    void whenExeRenamedPdf_thenThrow415() {
        assertThatThrownBy(() -> MagicBytesValidator.validate("malware.pdf", "application/pdf",
                new byte[]{'M', 'Z', 0x03, 0x04, 0x00, 0x00}))
                .isInstanceOf(UnsupportedMediaException.class);
    }

    @Test
    @DisplayName("PNG magic -> accepted")
    void whenPngMagic_thenAccepted() {
        assertThatCode(() -> MagicBytesValidator.validate("scan.png", "image/png",
                new byte[]{(byte) 0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A}))
                .doesNotThrowAnyException();
    }

    @Test
    @DisplayName("JPEG magic -> accepted")
    void whenJpegMagic_thenAccepted() {
        assertThatCode(() -> MagicBytesValidator.validate("foto.jpg", "image/jpeg",
                new byte[]{(byte) 0xFF, (byte) 0xD8, (byte) 0xFF, (byte) 0xE0}))
                .doesNotThrowAnyException();
    }

    @Test
    @DisplayName("TXT with NUL byte -> 415")
    void whenTxtWithNul_thenThrow415() {
        assertThatThrownBy(() -> MagicBytesValidator.validate("nota.txt", "text/plain",
                new byte[]{'h', 'i', 0x00, 'x'}))
                .isInstanceOf(UnsupportedMediaException.class);
    }

    @Test
    @DisplayName("exe extension -> 415 allowlist")
    void whenExeExtension_thenThrow415() {
        assertThatThrownBy(() -> MagicBytesValidator.validate("run.exe", "application/octet-stream",
                new byte[]{'M', 'Z', 0x03, 0x04}))
                .isInstanceOf(UnsupportedMediaException.class);
    }
}
