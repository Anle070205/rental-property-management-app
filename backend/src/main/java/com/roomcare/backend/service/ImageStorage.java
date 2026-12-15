package com.roomcare.backend.service;

import com.roomcare.backend.entity.UploadedImage;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.Resource;
import org.springframework.stereotype.Component;
import org.springframework.web.multipart.MultipartFile;

import javax.imageio.ImageIO;
import javax.imageio.stream.MemoryCacheImageInputStream;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.Locale;
import java.util.UUID;

@Component
public class ImageStorage {
    private static final long MAX_BYTES = 8L * 1024 * 1024;
    private static final String INVALID = "Vui lòng chọn ảnh JPEG hoặc PNG hợp lệ";
    private final Path root;

    public ImageStorage(@Value("${roomcare.images.directory}") String directory) {
        root = Path.of(directory).toAbsolutePath().normalize();
    }

    private Path path(UploadedImage image) {
        return root.resolve(UUID.fromString(image.getId()).toString());
    }

    public Resource read(UploadedImage image) {
        Path file = path(image);
        return Files.isRegularFile(file, LinkOption.NOFOLLOW_LINKS) ? new FileSystemResource(file) : null;
    }

    public void delete(UploadedImage image) throws IOException {
        Files.deleteIfExists(path(image));
    }

    public UploadedImage store(MultipartFile file, Long ownerId, UploadedImage.Purpose purpose) throws IOException {
        if (file.isEmpty()) throw new IllegalArgumentException(INVALID);
        if (file.getSize() > MAX_BYTES) throw new IllegalArgumentException("Ảnh vượt quá 8 MB");

        String format;
        BufferedImage decoded;
        try (var stream = file.getInputStream();
             var input = new MemoryCacheImageInputStream(stream)) {
            var readers = ImageIO.getImageReaders(input);
            if (!readers.hasNext()) throw new IllegalArgumentException(INVALID);
            var reader = readers.next();
            try {
                format = reader.getFormatName().toLowerCase(Locale.ROOT);
                if (!format.equals("jpeg") && !format.equals("png")) throw new IllegalArgumentException(INVALID);
                reader.setInput(input, true, true);
                int width = reader.getWidth(0);
                int height = reader.getHeight(0);
                if (width < 1 || height < 1 || width > 8192 || height > 8192 || (long) width * height > 20_000_000) {
                    throw new IllegalArgumentException("Ảnh quá lớn. Chọn ảnh tối đa 20 megapixel, mỗi cạnh tối đa 8192 px");
                }
                reader.addIIOReadWarningListener((source, message) -> { throw new IllegalArgumentException(INVALID); });
                decoded = reader.read(0);
            } finally {
                reader.dispose();
            }
        } catch (IOException e) {
            throw new IllegalArgumentException(INVALID, e);
        }

        // Only store re-encoded pixels, without EXIF/GPS, embedded files or the original filename.
        UploadedImage image = new UploadedImage(ownerId, purpose, "image/" + format);
        Files.createDirectories(root);
        Path target = path(image);
        var output = Files.newOutputStream(target, StandardOpenOption.CREATE_NEW);
        try {
            try (output) {
                if (!ImageIO.write(decoded, format, output)) throw new IllegalArgumentException(INVALID);
            }
            if (Files.size(target) > MAX_BYTES) throw new IllegalArgumentException("Ảnh sau xử lý vượt quá 8 MB");
            return image;
        } catch (IOException | RuntimeException e) {
            Files.deleteIfExists(target);
            throw e;
        }
    }
}
