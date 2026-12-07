
package com.learning.FTP;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MockMvc;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc	
class FileControllerTest {

	@Autowired
	private MockMvc mockMvc;

	private final ObjectMapper objectMapper = new ObjectMapper();

	private final Path uploadPath = Paths.get("uploads");
	private Set<String> existingFiles;

	@BeforeEach
	void setUp() throws Exception {
		Files.createDirectories(uploadPath);

		existingFiles = new HashSet<>();

		try (var files = Files.list(uploadPath)) {
			files.forEach(file -> existingFiles.add(file.getFileName().toString()));
		}
	}

	// Remove only files created during this test.
	@AfterEach
	void tearDown() throws Exception {
		if (Files.exists(uploadPath)) {
			try (var files = Files.list(uploadPath)) {
				files.filter(Files::isRegularFile)
						.filter(file -> !existingFiles.contains(
								file.getFileName().toString()))
						.forEach(file -> {
							try {
								Files.deleteIfExists(file);
							} catch (Exception e) {
								throw new RuntimeException(e);
							}
						});
			}
		}
	}

	// TEST 1: Upload a single file
	@Test
	void uploadSingleFile() throws Exception {

		MockMultipartFile file = new MockMultipartFile(
				"file",
				"test.txt",
				MediaType.TEXT_PLAIN_VALUE,
				"Hello FileTransferApp".getBytes());

		mockMvc.perform(multipart("/api/files/upload")
				.file(file))
				.andExpect(status().isOk())
				.andExpect(content().string(
						"1 file(s) uploaded successfully"));
	}

	// TEST 2: Upload multiple files
	@Test
	void uploadMultipleFiles() throws Exception {

		MockMultipartFile file1 = new MockMultipartFile(
				"file", "first.txt",
				MediaType.TEXT_PLAIN_VALUE,
				"First file".getBytes());

		MockMultipartFile file2 = new MockMultipartFile(
				"file", "second.txt",
				MediaType.TEXT_PLAIN_VALUE,
				"Second file".getBytes());

		mockMvc.perform(multipart("/api/files/upload")
				.file(file1)
				.file(file2))
				.andExpect(status().isOk())
				.andExpect(content().string(
						"2 file(s) uploaded successfully"));
	}

	// TEST 3: Upload file with empty filename
	@Test
	void uploadFileWithEmptyFilename() throws Exception {

		MockMultipartFile file = new MockMultipartFile(
				"file",
				"",
				MediaType.TEXT_PLAIN_VALUE,
				"File without name".getBytes());

		mockMvc.perform(multipart("/api/files/upload")
				.file(file))
				.andExpect(status().isOk())
				.andExpect(content().string(
						"1 file(s) uploaded successfully"));

		// Verify that the controller uses the fallback filename.
		JsonNode response = objectMapper.readTree(
				mockMvc.perform(get("/api/files"))
						.andReturn()
						.getResponse()
						.getContentAsString());

		boolean found = false;

		for (JsonNode item : response) {
			if (item.get("name").asText().endsWith("_file")) {
				found = true;
				break;
			}
		}

		assertTrue(found, "Fallback filename should be file");
	}

	// TEST 4: List uploaded files
	@Test
	void listUploadedFiles() throws Exception {

		String filename = "test-list-" + UUID.randomUUID() + ".txt";

		Files.write(uploadPath.resolve(filename), "Testing".getBytes());

		mockMvc.perform(get("/api/files"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$[?(@.name == '" + filename + "')]")
						.exists());
	}

	// TEST 5: Verify file metadata
	@Test
	void verifyFileMetadata() throws Exception {

		String filename = "metadata-" + UUID.randomUUID() + ".txt";
		byte[] data = "Hello World".getBytes();

		Files.write(uploadPath.resolve(filename), data);

		mockMvc.perform(get("/api/files"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$[?(@.name == '" + filename + "')]"
						+ ".size").value(data.length))
				.andExpect(jsonPath("$[?(@.name == '" + filename + "')]"
						+ ".previewableImage").value(false));
	}

	// TEST 6: Verify image preview
	@Test
	void getImageFile() throws Exception {

		String filename = "test-" + UUID.randomUUID() + ".png";
		byte[] imageData = { 1, 2, 3, 4, 5 };

		Files.write(uploadPath.resolve(filename), imageData);

		mockMvc.perform(get("/api/files/" + filename))
				.andExpect(status().isOk())
				.andExpect(content().contentType(MediaType.IMAGE_PNG))
				.andExpect(header().string(
						"X-Content-Type-Options", "nosniff"))
				.andExpect(header().string(
						"Content-Disposition",
						org.hamcrest.Matchers.containsString("inline")))
				.andExpect(content().bytes(imageData));
	}

	// TEST 7: Verify normal file download
	@Test
	void downloadNormalFile() throws Exception {

		String filename = "document-" + UUID.randomUUID() + ".txt";
		byte[] fileData = "Download this file".getBytes();

		Files.write(uploadPath.resolve(filename), fileData);

		mockMvc.perform(get("/api/files/" + filename))
				.andExpect(status().isOk())
				.andExpect(content().contentType(
						MediaType.APPLICATION_OCTET_STREAM))
				.andExpect(header().string(
						"Content-Disposition",
						org.hamcrest.Matchers.containsString("attachment")))
				.andExpect(content().bytes(fileData));
	}

	// TEST 8: Request a non-existing file
	@Test
	void getNonExistingFile() throws Exception {

		String filename = "missing-" + UUID.randomUUID() + ".txt";

		mockMvc.perform(get("/api/files/" + filename))
				.andExpect(status().isNotFound());
	}
}
