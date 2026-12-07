package com.learning.FTP.Controller;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.Resource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class FileControllerTest {

    private final FileController controller = new FileController();
    private final Path uploadPath = Paths.get("uploads");
    private final String testPrefix = "controller-test-" + UUID.randomUUID();
    private Set<String> existingFiles;

    @BeforeEach
    void setUp() throws IOException {
        Files.createDirectories(uploadPath);
        existingFiles = new HashSet<>();
        try (var files = Files.list(uploadPath)) {
            files.forEach(file -> existingFiles.add(file.getFileName().toString()));
        }
    }

    @AfterEach
    void tearDown() throws IOException {
        if (Files.exists(uploadPath)) {
            try (var paths = Files.list(uploadPath)) {
                for (Path path : paths.toList()) {
                    if (!existingFiles.contains(path.getFileName().toString())) {
                        deleteRecursively(path);
                    }
                }
            }
        }
    }

    @Test
    void uploadFilesSanitizesNamesAndUsesFallbacks() throws IOException {
        byte[] content = "sample".getBytes();
        MockMultipartFile nullName = new MockMultipartFile("file", null, null, content);
        MockMultipartFile emptyName = new MockMultipartFile("file", "  ", null, content);
        MockMultipartFile trailingSeparator = new MockMultipartFile("file", "folder/", null, content);
        MockMultipartFile windowsPath = new MockMultipartFile("file", "folder\\report.txt", null, content);

        assertEquals("4 file(s) uploaded successfully",
                controller.uploadFile(new MultipartFile[]{nullName, emptyName, trailingSeparator, windowsPath}));

        List<String> names;
        try (var files = Files.list(uploadPath)) {
            names = files.map(path -> path.getFileName().toString())
                    .filter(name -> name.endsWith("_file") || name.endsWith("_report.txt"))
                    .toList();
        }
        assertEquals(4, names.size());
        for (String name : names) {
            assertArrayEquals(content, Files.readAllBytes(uploadPath.resolve(name)));
        }
    }

    @Test
    void uploadWithNoFilesReturnsZeroCount() {
        assertEquals("0 file(s) uploaded successfully",
                controller.uploadFile(new MultipartFile[0]));
    }

    @Test
    void uploadReturnsFailureWhenReadingMultipartFileThrows() throws Exception {
        var file = mock(MultipartFile.class);
        when(file.getOriginalFilename()).thenReturn("broken.txt");
        when(file.getBytes()).thenThrow(new IOException("read failed"));

        assertEquals("File upload failed",
                controller.uploadFile(new MultipartFile[]{file}));
    }

    @Test
    void listFilesIncludesSortedRegularFilesAndImageMetadata() throws IOException {
        String alpha = testPrefix + "-alpha.PNG";
        String zeta = testPrefix + "-zeta.txt";
        Files.write(uploadPath.resolve(zeta), new byte[]{1, 2});
        Files.write(uploadPath.resolve(alpha), new byte[]{1, 2, 3});
        Files.createDirectory(uploadPath.resolve(testPrefix + "-directory"));

        List<FileController.UploadedFile> listed = controller.listFiles().stream()
                .filter(file -> file.name().startsWith(testPrefix))
                .toList();

        assertEquals(List.of(alpha, zeta), listed.stream().map(FileController.UploadedFile::name).toList());
        assertEquals(3, listed.get(0).size());
        assertTrue(listed.get(0).previewableImage());
        assertEquals(2, listed.get(1).size());
        assertFalse(listed.get(1).previewableImage());
        assertNotNull(listed.get(0).lastModified());
    }

    @Test
    void servesSupportedImagesInlineWithTheirMediaTypes() throws Exception {
        List<ImageCase> cases = List.of(
                new ImageCase("photo.jpg", MediaType.IMAGE_JPEG),
                new ImageCase("photo.JPEG", MediaType.IMAGE_JPEG),
                new ImageCase("photo.png", MediaType.IMAGE_PNG),
                new ImageCase("photo.gif", MediaType.IMAGE_GIF),
                new ImageCase("photo.webp", MediaType.parseMediaType("image/webp")),
                new ImageCase("photo.bmp", MediaType.parseMediaType("image/bmp")));

        for (ImageCase imageCase : cases) {
            String filename = testPrefix + "-" + imageCase.filename();
            byte[] content = {4, 5, 6};
            Files.write(uploadPath.resolve(filename), content);

            ResponseEntity<Resource> response = controller.getFile(filename);
            assertEquals(200, response.getStatusCode().value());
            assertEquals(imageCase.mediaType(), response.getHeaders().getContentType());
            assertTrue(response.getHeaders().getFirst(HttpHeaders.CONTENT_DISPOSITION).contains("inline"));
            assertEquals("nosniff", response.getHeaders().getFirst("X-Content-Type-Options"));
            assertArrayEquals(content, response.getBody().getContentAsByteArray());
        }
    }

    @Test
    void servesNonImageFilesAsAttachments() throws Exception {
        String filename = testPrefix + "-document";
        byte[] content = {7, 8};
        Files.write(uploadPath.resolve(filename), content);

        ResponseEntity<Resource> response = controller.getFile(filename);

        assertEquals(MediaType.APPLICATION_OCTET_STREAM, response.getHeaders().getContentType());
        assertTrue(response.getHeaders().getFirst(HttpHeaders.CONTENT_DISPOSITION).contains("attachment"));
        assertArrayEquals(content, response.getBody().getContentAsByteArray());
    }

    @Test
    void getFileReturnsNotFoundForMissingDirectoryAndTraversalPaths() throws IOException {
        String directoryName = testPrefix + "-directory";
        Files.createDirectory(uploadPath.resolve(directoryName));

        ResponseStatusException missing = assertThrows(ResponseStatusException.class,
                () -> controller.getFile(testPrefix + "-missing.txt"));
        assertEquals(404, missing.getStatusCode().value());

        ResponseStatusException directory = assertThrows(ResponseStatusException.class,
                () -> controller.getFile(directoryName));
        assertEquals(404, directory.getStatusCode().value());

        ResponseStatusException traversal = assertThrows(ResponseStatusException.class,
                () -> controller.getFile("../" + testPrefix + "-outside.txt"));
        assertEquals(404, traversal.getStatusCode().value());
    }

    private void deleteRecursively(Path path) throws IOException {
        if (Files.isDirectory(path) && !Files.isSymbolicLink(path)) {
            try (var children = Files.list(path)) {
                for (Path child : children.toList()) {
                    deleteRecursively(child);
                }
            }
        }
        Files.deleteIfExists(path);
    }

    private record ImageCase(String filename, MediaType mediaType) {
    }
}
