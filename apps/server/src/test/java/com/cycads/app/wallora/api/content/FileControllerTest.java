package com.cycads.app.wallora.api.content;

import com.cycads.app.wallora.api.system.GlobalExceptionHandler;
import com.cycads.app.wallora.storage.StorageService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class FileControllerTest {

    private StorageService storageService;
    private MockMvc mvc;

    @BeforeEach
    void setUp() {
        storageService = mock(StorageService.class);
        mvc = MockMvcBuilders.standaloneSetup(new FileController(storageService))
                .setControllerAdvice(new GlobalExceptionHandler())
                .build();
    }

    @Test
    void servesFileWhenSignatureValid() throws Exception {
        String key = "images/local-ai/a/original.jpg";
        when(storageService.verifySignature(key, 123L, "sig")).thenReturn(true);
        when(storageService.exists(key)).thenReturn(true);
        when(storageService.read(key)).thenReturn(new byte[]{1, 2, 3});

        mvc.perform(get("/files/" + key).param("exp", "123").param("sig", "sig"))
                .andExpect(status().isOk())
                .andExpect(content().contentType("image/jpeg"))
                .andExpect(content().bytes(new byte[]{1, 2, 3}))
                .andExpect(header().string("X-Content-Type-Options", "nosniff"));
    }

    @Test
    void rejectsInvalidOrExpiredSignature() throws Exception {
        String key = "images/local-ai/a/original.jpg";
        when(storageService.verifySignature(key, 123L, "bad")).thenReturn(false);

        mvc.perform(get("/files/" + key).param("exp", "123").param("sig", "bad"))
                .andExpect(status().isForbidden())
                .andExpect(content().contentTypeCompatibleWith("application/json"));
    }

    @Test
    void returnsNotFoundWhenKeyMissingAfterValidSignature() throws Exception {
        String key = "images/local-ai/a/original.jpg";
        when(storageService.verifySignature(key, 123L, "sig")).thenReturn(true);
        when(storageService.exists(key)).thenReturn(false);

        mvc.perform(get("/files/" + key).param("exp", "123").param("sig", "sig"))
                .andExpect(status().isNotFound());
    }

    @Test
    void setsAttachmentDispositionWhenDownloadRequested() throws Exception {
        String key = "images/local-ai/a/original.png";
        when(storageService.verifySignature(key, 123L, "sig")).thenReturn(true);
        when(storageService.exists(key)).thenReturn(true);
        when(storageService.read(key)).thenReturn(new byte[]{9});

        mvc.perform(get("/files/" + key).param("exp", "123").param("sig", "sig").param("download", "true"))
                .andExpect(status().isOk())
                .andExpect(content().contentType("image/png"))
                .andExpect(header().string("Content-Disposition",
                        org.hamcrest.Matchers.containsString("attachment")));
    }
}
