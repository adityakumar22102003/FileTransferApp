package com.learning.FTP.Controller;


import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.Resource;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

@RestController
@RequestMapping("/api/files")
public class FileController {

    private static final MediaType OCTET_STREAM = MediaType.APPLICATION_OCTET_STREAM;
    private static final MediaType WEBP = MediaType.parseMediaType("image/webp");

    @PostMapping("/upload")
    public String uploadFile(@RequestParam("file") MultipartFile[] files) {

        Path uploadPath = Paths.get("uploads");

        try {
            Files.createDirectories(uploadPath);

            for (MultipartFile file : files) {
                String originalFileName = file.getOriginalFilename();
                if (originalFileName == null || originalFileName.isBlank()) {
                    originalFileName = "file";
                }
                originalFileName = originalFileName.replace('\\', '/');
                originalFileName = originalFileName.substring(originalFileName.lastIndexOf('/') + 1);
                if (originalFileName.isBlank()) {
                    originalFileName = "file";
                }

                String storedFileName =
                        UUID.randomUUID() + "_" + originalFileName;

                Path filePath = uploadPath.resolve(storedFileName);

                Files.write(filePath, file.getBytes());
            }

            return files.length + " file(s) uploaded successfully";

        } catch (IOException e) {
            return "File upload failed";
        }
    }

    @GetMapping
    public List<UploadedFile> listFiles() {
        Path uploadPath = Paths.get("uploads");
        if (Files.notExists(uploadPath, LinkOption.NOFOLLOW_LINKS)) {
            return List.of();
        }

        try (var paths = Files.list(uploadPath)) {
            List<UploadedFile> files = new ArrayList<>();
            for (Path path : paths
                    .filter(file -> Files.isRegularFile(file, LinkOption.NOFOLLOW_LINKS))
                    .sorted(Comparator.comparing(file -> file.getFileName().toString()))
                    .toList()) {
                files.add(new UploadedFile(
                        path.getFileName().toString(),
                        Files.size(path),
                        Files.getLastModifiedTime(path, LinkOption.NOFOLLOW_LINKS).toInstant(),
                        isPreviewableImage(path.getFileName().toString())));
            }
            return files;
        } catch (IOException e) {
            throw new ResponseStatusException(
                    HttpStatus.INTERNAL_SERVER_ERROR, "Unable to list uploaded files", e);
        }
    }

    @GetMapping("/{filename:.+}")
    public ResponseEntity<Resource> getFile(@PathVariable String filename) {
        Path uploadPath = Paths.get("uploads").toAbsolutePath().normalize();
        Path filePath = uploadPath.resolve(filename).normalize();
        if (!filePath.startsWith(uploadPath)
                || !Files.isRegularFile(filePath, LinkOption.NOFOLLOW_LINKS)) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "File not found");
        }

        boolean previewableImage = isPreviewableImage(filename);
        MediaType contentType = previewableImage ? imageMediaType(filename) : OCTET_STREAM;
        ContentDisposition disposition = (previewableImage
                ? ContentDisposition.inline()
                : ContentDisposition.attachment())
                .filename(filename, StandardCharsets.UTF_8)
                .build();

        return ResponseEntity.ok()
                .contentType(contentType)
                .header(HttpHeaders.CONTENT_DISPOSITION, disposition.toString())
                .header("X-Content-Type-Options", "nosniff")
                .body(new FileSystemResource(filePath));
    }

    private boolean isPreviewableImage(String filename) {
        String extension = extensionOf(filename);
        return List.of("jpg", "jpeg", "png", "gif", "webp", "bmp").contains(extension);
    }

    private MediaType imageMediaType(String filename) {
        return switch (extensionOf(filename)) {
            case "jpg", "jpeg" -> MediaType.IMAGE_JPEG;
            case "png" -> MediaType.IMAGE_PNG;
            case "gif" -> MediaType.IMAGE_GIF;
            case "webp" -> WEBP;
            case "bmp" -> MediaType.parseMediaType("image/bmp");
            default -> OCTET_STREAM;
        };
    }

    private String extensionOf(String filename) {
        int dot = filename.lastIndexOf('.');
        return dot < 0 ? "" : filename.substring(dot + 1).toLowerCase(Locale.ROOT);
    }

    public record UploadedFile(String name, long size, Instant lastModified, boolean previewableImage) {
    }

}