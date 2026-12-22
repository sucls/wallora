package com.cycads.app.wallora.api.content;

import com.cycads.app.wallora.account.security.AuthContext;
import com.cycads.app.wallora.account.security.AuthPrincipal;
import com.cycads.app.wallora.api.system.GlobalExceptionHandler;
import com.cycads.app.wallora.content.service.AdminImageService;
import com.cycads.app.wallora.content.service.TitleSuggestionService;
import com.cycads.app.wallora.storage.StorageService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class AdminImageControllerTest {

    private AdminImageService adminImageService;
    private MockMvc mvc;

    @BeforeEach
    void setUp() {
        adminImageService = mock(AdminImageService.class);
        mvc = MockMvcBuilders.standaloneSetup(new AdminImageController(
                        adminImageService, mock(TitleSuggestionService.class), mock(StorageService.class)))
                .setControllerAdvice(new GlobalExceptionHandler())
                .build();
        AuthContext.set(new AuthPrincipal(7L, null, "admin"));
    }

    @AfterEach
    void tearDown() {
        AuthContext.clear();
    }

    @Test
    void deletesImageAndDelegatesToService() throws Exception {
        mvc.perform(delete("/api/admin/images/5"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0));

        verify(adminImageService).delete(5L, 7L);
    }

    @Test
    void batchDeletePassesDeleteAction() throws Exception {
        when(adminImageService.batch(eq(7L), org.mockito.ArgumentMatchers.any()))
                .thenReturn(new AdminImageService.BatchOutcome(2, 0, List.of(), List.of()));

        mvc.perform(post("/api/admin/images/batch")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"ids\":[1,2],\"action\":\"delete\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.affected").value(2));

        ArgumentCaptor<AdminImageService.AdminImageBatch> captor =
                ArgumentCaptor.forClass(AdminImageService.AdminImageBatch.class);
        verify(adminImageService).batch(eq(7L), captor.capture());
        assertThat(captor.getValue().action()).isEqualTo("delete");
        assertThat(captor.getValue().ids()).containsExactly(1L, 2L);
    }
}
