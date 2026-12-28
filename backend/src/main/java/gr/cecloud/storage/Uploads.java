package gr.cecloud.storage;

import gr.cecloud.common.Errors;
import org.springframework.util.unit.DataSize;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.text.Normalizer;

/** Checks on uploaded files. */
public final class Uploads {

    private Uploads() {
    }

    /**
     * Logo and signature images are embedded in declaration PDFs, so only real PNG/JPEG files are accepted
     * (checked by their first bytes, not by the name or the declared type).
     *
     * @return the detected content type
     */
    public static String requireImage(MultipartFile file, DataSize max) {
        if (file == null || file.isEmpty() || file.getSize() > max.toBytes()) {
            throw Errors.rule("image.invalid", human(max));
        }
        byte[] head = new byte[8];
        try (InputStream in = file.getInputStream()) {
            int n = in.readNBytes(head, 0, head.length);
            if (n >= 8 && (head[0] & 0xff) == 0x89 && head[1] == 'P' && head[2] == 'N' && head[3] == 'G') {
                return "image/png";
            }
            if (n >= 3 && (head[0] & 0xff) == 0xFF && (head[1] & 0xff) == 0xD8 && (head[2] & 0xff) == 0xFF) {
                return "image/jpeg";
            }
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        throw Errors.rule("image.invalid", human(max));
    }

    public static void requireDocument(MultipartFile file, DataSize max) {
        if (file == null || file.isEmpty()) {
            throw Errors.rule("document.empty");
        }
        if (file.getSize() > max.toBytes()) {
            throw Errors.rule("document.tooLarge", human(max));
        }
    }

    /** The name shown to users: no path, no control characters, at most 255 characters. */
    public static String cleanFilename(String original) {
        String name = original == null ? "file" : original;
        name = name.replace('\\', '/');
        name = name.substring(name.lastIndexOf('/') + 1);
        name = Normalizer.normalize(name, Normalizer.Form.NFC).replaceAll("\\p{Cntrl}", "").trim();
        if (name.isEmpty()) {
            name = "file";
        }
        return name.length() > 255 ? name.substring(name.length() - 255) : name;
    }

    public static String human(DataSize size) {
        long mb = size.toMegabytes();
        return mb >= 1 ? mb + " MB" : size.toKilobytes() + " KB";
    }
}
