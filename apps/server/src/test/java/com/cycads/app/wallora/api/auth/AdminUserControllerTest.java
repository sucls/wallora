package com.cycads.app.wallora.api.auth;

import com.cycads.app.wallora.api.system.GlobalExceptionHandler;
import com.cycads.app.wallora.account.service.UserAdminService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.time.OffsetDateTime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class AdminUserControllerTest {

    private UserAdminService userAdminService;
    private MockMvc mvc;

    @BeforeEach
    void setUp() {
        userAdminService = mock(UserAdminService.class);
        mvc = MockMvcBuilders.standaloneSetup(new AdminUserController(userAdminService))
                .setControllerAdvice(new GlobalExceptionHandler())
                .build();
    }

    @Test
    void createsUserWith201() throws Exception {
        when(userAdminService.create(any())).thenReturn(new UserAdminService.AdminUserView(
                42L, "new@example.test", null, "new", "user", "普通用户", "active", OffsetDateTime.now()));

        mvc.perform(post("/api/admin/users")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"new@example.test\",\"password\":\"secret-123\",\"role\":\"user\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.id").value(42))
                .andExpect(jsonPath("$.data.email").value("new@example.test"))
                .andExpect(jsonPath("$.data.role").value("user"));

        ArgumentCaptor<UserAdminService.UserCreateCommand> captor =
                ArgumentCaptor.forClass(UserAdminService.UserCreateCommand.class);
        verify(userAdminService).create(captor.capture());
        assertThat(captor.getValue().email()).isEqualTo("new@example.test");
        assertThat(captor.getValue().password()).isEqualTo("secret-123");
        assertThat(captor.getValue().role()).isEqualTo("user");
    }
}
