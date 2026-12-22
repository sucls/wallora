package com.cycads.app.wallora.api.content;

import com.cycads.app.wallora.api.system.GlobalExceptionHandler;
import com.cycads.app.wallora.common.error.BusinessException;
import com.cycads.app.wallora.common.error.ErrorCode;
import com.cycads.app.wallora.content.service.HomeHeroService;
import com.cycads.app.wallora.storage.StorageService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.util.List;

import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class HomeHeroControllerTest {

    private HomeHeroService homeHeroService;
    private StorageService storageService;
    private ImageAssetUrls imageAssetUrls;
    private MockMvc mvc;

    @BeforeEach
    void setUp() {
        homeHeroService = mock(HomeHeroService.class);
        storageService = mock(StorageService.class);
        when(storageService.signedUrl(anyString(), anyLong()))
                .thenAnswer(inv -> "/files/" + inv.getArgument(0) + "?exp=1&sig=abc");
        imageAssetUrls = mock(ImageAssetUrls.class);
        when(imageAssetUrls.forImages(org.mockito.ArgumentMatchers.anyCollection())).thenReturn(java.util.Map.of());
        when(imageAssetUrls.forImage(anyLong())).thenReturn(ImageAssetUrls.Assets.EMPTY);
        mvc = MockMvcBuilders.standaloneSetup(
                        new AdminHomeHeroController(homeHeroService, storageService),
                        new PublicHomeController(homeHeroService, storageService, imageAssetUrls))
                .setControllerAdvice(new GlobalExceptionHandler())
                .build();
    }

    private static HomeHeroService.HomeHeroItem item(long id, String status, String visibility) {
        return new HomeHeroService.HomeHeroItem(
                id, "星海旅人", "作者", 1024, 1536, "#334455", 3L,
                "images/test/" + id + ".jpg", status, visibility);
    }

    @Test
    void publicHeroReturnsCardsWithSignedUrl() throws Exception {
        when(homeHeroService.publicHero()).thenReturn(List.of(item(11L, "published", "public")));

        mvc.perform(get("/api/v1/home-hero"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data[0].id").value(11))
                .andExpect(jsonPath("$.data[0].title").value("星海旅人"))
                .andExpect(jsonPath("$.data[0].ratio").value(1.5))
                .andExpect(jsonPath("$.data[0].imageUrl")
                        .value("/files/images/test/11.jpg?exp=1&sig=abc"));
    }

    @Test
    void adminGetMapsAutoConfigAndUrls() throws Exception {
        when(homeHeroService.adminConfig()).thenReturn(
                new HomeHeroService.HomeHeroConfig(true, List.of(item(11L, "published", "public"))));

        mvc.perform(get("/api/admin/home-hero"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.auto").value(true))
                .andExpect(jsonPath("$.data.maxSlots").value(10))
                .andExpect(jsonPath("$.data.pcSlots").value(3))
                .andExpect(jsonPath("$.data.items[0].id").value(11))
                .andExpect(jsonPath("$.data.items[0].status").value("published"))
                .andExpect(jsonPath("$.data.items[0].imageUrl")
                        .value("/files/images/test/11.jpg?exp=1&sig=abc"));
    }

    @Test
    void adminPutPassesIdsToService() throws Exception {
        when(homeHeroService.save(List.of(2L, 5L))).thenReturn(
                new HomeHeroService.HomeHeroConfig(false, List.of(item(2L, "published", "public"))));

        mvc.perform(put("/api/admin/home-hero")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"imageIds\":[2,5]}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.auto").value(false))
                .andExpect(jsonPath("$.data.items[0].id").value(2));

        verify(homeHeroService).save(List.of(2L, 5L));
    }

    @Test
    void adminPutBusinessErrorMapsTo400() throws Exception {
        when(homeHeroService.save(List.of(4L)))
                .thenThrow(new BusinessException(ErrorCode.BAD_REQUEST, "只能选择已上架且公开可见的图片：待审图"));

        mvc.perform(put("/api/admin/home-hero")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"imageIds\":[4]}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(ErrorCode.BAD_REQUEST.code()))
                .andExpect(jsonPath("$.message").value("只能选择已上架且公开可见的图片：待审图"));
    }
}
