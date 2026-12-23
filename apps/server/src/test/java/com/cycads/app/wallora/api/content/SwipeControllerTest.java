package com.cycads.app.wallora.api.content;

import com.cycads.app.wallora.account.security.AuthContext;
import com.cycads.app.wallora.account.security.AuthPrincipal;
import com.cycads.app.wallora.api.system.GlobalExceptionHandler;
import com.cycads.app.wallora.content.service.ImageSummary;
import com.cycads.app.wallora.content.service.SwipeService;
import com.cycads.app.wallora.storage.StorageService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.util.List;
import java.util.Map;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class SwipeControllerTest {

    private SwipeService swipeService;
    private ImageAssetUrls imageAssetUrls;
    private StorageService storageService;
    private MockMvc mvc;

    @BeforeEach
    void setUp() {
        swipeService = mock(SwipeService.class);
        imageAssetUrls = mock(ImageAssetUrls.class);
        storageService = mock(StorageService.class);
        when(imageAssetUrls.forImages(anyCollection())).thenReturn(Map.of());
        when(storageService.signedUrl(anyString(), anyLong())).thenReturn("/files/signed.jpg");
        mvc = MockMvcBuilders.standaloneSetup(new SwipeController(swipeService, imageAssetUrls, storageService))
                .setControllerAdvice(new GlobalExceptionHandler())
                .build();
        AuthContext.set(new AuthPrincipal(null, "guest-fp", AuthPrincipal.ROLE_GUEST));
    }

    @AfterEach
    void tearDown() {
        AuthContext.clear();
    }

    @Test
    void guestFeedReturnsCardsAndSignedUrl() throws Exception {
        ImageSummary card = new ImageSummary(11L, "星海", "作者", 1200, 1800, "#334455", "images/test/11.jpg", 1L);
        when(swipeService.feed(any(), anyString(), any(), org.mockito.ArgumentMatchers.anyInt()))
                .thenReturn(new SwipeService.FeedPage(List.of(card), null));

        mvc.perform(get("/api/v1/swipe/feed").param("size", "10"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.items[0].id").value(11))
                .andExpect(jsonPath("$.data.items[0].imageUrl").value("/files/signed.jpg"))
                .andExpect(jsonPath("$.data.nextCursor").doesNotExist());
    }

    @Test
    void feedbackAndUndoDelegateToService() throws Exception {
        when(swipeService.feedback(any(), any(), anyLong(), anyString()))
                .thenReturn(new SwipeService.FeedbackResult(11L, "like", false));

        mvc.perform(post("/api/v1/swipe/feedback")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"imageId\":11,\"action\":\"like\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.imageId").value(11))
                .andExpect(jsonPath("$.data.action").value("like"));

        mvc.perform(delete("/api/v1/swipe/feedback/11")).andExpect(status().isOk());
        verify(swipeService).undo(null, "guest-fp", 11L);
    }
}
