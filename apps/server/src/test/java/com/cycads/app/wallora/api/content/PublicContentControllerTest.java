package com.cycads.app.wallora.api.content;

import com.cycads.app.wallora.api.system.GlobalExceptionHandler;
import com.cycads.app.wallora.account.security.AuthContext;
import com.cycads.app.wallora.account.security.AuthPrincipal;
import com.cycads.app.wallora.common.error.BusinessException;
import com.cycads.app.wallora.common.error.ErrorCode;
import com.cycads.app.wallora.content.service.CategoryService;
import com.cycads.app.wallora.content.service.FavoritePage;
import com.cycads.app.wallora.content.service.FavoriteService;
import com.cycads.app.wallora.content.service.ImageDetail;
import com.cycads.app.wallora.content.service.ImagePage;
import com.cycads.app.wallora.content.service.ImageQueryService;
import com.cycads.app.wallora.content.service.ImageSummary;
import com.cycads.app.wallora.content.service.ImageTagInfo;
import com.cycads.app.wallora.content.service.TagService;
import com.cycads.app.wallora.storage.StorageService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.time.OffsetDateTime;
import java.util.List;

import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class PublicContentControllerTest {

    private ImageQueryService imageQueryService;
    private CategoryService categoryService;
    private TagService tagService;
    private FavoriteService favoriteService;
    private StorageService storageService;
    private ImageAssetUrls imageAssetUrls;
    private MockMvc mvc;

    @BeforeEach
    void setUp() {
        imageQueryService = mock(ImageQueryService.class);
        categoryService = mock(CategoryService.class);
        tagService = mock(TagService.class);
        favoriteService = mock(FavoriteService.class);
        storageService = mock(StorageService.class);
        when(storageService.signedUrl(anyString(), anyLong()))
                .thenAnswer(inv -> "/files/" + inv.getArgument(0) + "?exp=1&sig=abc");
        when(storageService.downloadUrl(anyString(), anyLong()))
                .thenAnswer(inv -> "/files/" + inv.getArgument(0) + "?exp=1&sig=abc&download=1");
        imageAssetUrls = mock(ImageAssetUrls.class);
        when(imageAssetUrls.forImages(org.mockito.ArgumentMatchers.anyCollection())).thenReturn(java.util.Map.of());
        when(imageAssetUrls.forImage(anyLong())).thenReturn(ImageAssetUrls.Assets.EMPTY);
        mvc = MockMvcBuilders.standaloneSetup(
                        new PublicContentController(imageQueryService, categoryService,
                                tagService, favoriteService, storageService, imageAssetUrls))
                .setControllerAdvice(new GlobalExceptionHandler())
                .build();
    }

    private static String anyString() {
        return org.mockito.ArgumentMatchers.anyString();
    }

    @AfterEach
    void tearDown() {
        AuthContext.clear();
    }

    private static ImageSummary summary(long id) {
        return new ImageSummary(id, "星海旅人", "Wallora 本地素材", 1024, 1536,
                "#334455", "images/local-ai/a/original.jpg", 3L);
    }

    @Test
    void listsPublicImagesWithSignedUrl() throws Exception {
        when(imageQueryService.page(eq("anime"), eq("星海"), eq(null), eq(null), eq(24)))
                .thenReturn(new ImagePage(List.of(summary(11L)), "11", true));

        mvc.perform(get("/api/v1/images").param("category", "anime").param("q", "星海"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.items[0].id").value(11))
                .andExpect(jsonPath("$.data.items[0].ratio").value(1.5))
                .andExpect(jsonPath("$.data.items[0].imageUrl").value("/files/images/local-ai/a/original.jpg?exp=1&sig=abc"))
                .andExpect(jsonPath("$.data.nextCursor").value("11"))
                .andExpect(jsonPath("$.data.hasMore").value(true));
    }

    @Test
    void listsPublicImagesFilteredByTag() throws Exception {
        when(imageQueryService.page(eq(null), eq(null), eq("极简"), eq(null), eq(24)))
                .thenReturn(new ImagePage(List.of(summary(11L)), null, false));

        mvc.perform(get("/api/v1/images").param("tag", "极简"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.items[0].id").value(11));
    }

    @Test
    void returnsImageDetailWithDownloadUrl() throws Exception {
        when(imageQueryService.detail(11L)).thenReturn(new ImageDetail(
                11L, "星海旅人", "Wallora 本地素材", null, 3L, "动漫", "anime",
                1024, 1536, 1.5, "#334455", "本地测试素材", null,
                "local-ai", null, OffsetDateTime.now(), "images/local-ai/a/original.jpg", false,
                List.of(new ImageTagInfo(7L, "极简", "style"))));

        mvc.perform(get("/api/v1/images/11"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.title").value("星海旅人"))
                .andExpect(jsonPath("$.data.categoryName").value("动漫"))
                .andExpect(jsonPath("$.data.tags[0].name").value("极简"))
                .andExpect(jsonPath("$.data.tags[0].type").value("style"))
                .andExpect(jsonPath("$.data.downloadUrl").value(
                        "/files/images/local-ai/a/original.jpg?exp=1&sig=abc&download=1"));
    }

    @Test
    void unpublishedImageIs404WithContentErrorCode() throws Exception {
        when(imageQueryService.detail(99L))
                .thenThrow(new BusinessException(ErrorCode.CONTENT_NOT_PUBLISHED));

        mvc.perform(get("/api/v1/images/99"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value(ErrorCode.CONTENT_NOT_PUBLISHED.code()));
    }

    @Test
    void listsActiveCategoriesAsTree() throws Exception {
        when(categoryService.tree()).thenReturn(List.of(
                new CategoryService.CategoryNode(1L, "插画与动漫", "illustration-anime", 14, null,
                        List.of(new CategoryService.CategoryNode(3L, "动漫", "anime", 14, 1L, List.of())))));

        mvc.perform(get("/api/v1/categories"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].slug").value("illustration-anime"))
                .andExpect(jsonPath("$.data[0].imageCount").value(14))
                .andExpect(jsonPath("$.data[0].children[0].slug").value("anime"))
                .andExpect(jsonPath("$.data[0].children[0].parentId").value(1));
    }

    @Test
    void listsTagsWithPublishedCount() throws Exception {
        when(tagService.listWithCounts()).thenReturn(List.of(
                new TagService.TagView(7L, "极简", "style", 12)));

        mvc.perform(get("/api/v1/tags"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].name").value("极简"))
                .andExpect(jsonPath("$.data[0].type").value("style"))
                .andExpect(jsonPath("$.data[0].imageCount").value(12));
    }

    @Test
    void favoritesRequireLoggedInUser() throws Exception {
        mvc.perform(get("/api/v1/favorites/ids"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value(ErrorCode.UNAUTHORIZED.code()));
    }

    @Test
    void addsAndRemovesFavoriteForLoggedInUser() throws Exception {
        AuthContext.set(new AuthPrincipal(7L, null, "user"));

        mvc.perform(post("/api/v1/favorites/11"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.favorited").value(true));
        verify(favoriteService).add(7L, 11L);

        mvc.perform(delete("/api/v1/favorites/11"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.favorited").value(false));
        verify(favoriteService).remove(7L, 11L);

        when(favoriteService.ids(7L)).thenReturn(List.of(11L));
        mvc.perform(get("/api/v1/favorites/ids"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.ids[0]").value(11));
    }

    @Test
    void listsFavoritesWithSignedUrls() throws Exception {
        AuthContext.set(new AuthPrincipal(7L, null, "user"));
        when(favoriteService.page(eq(7L), eq(null), eq(24)))
                .thenReturn(new FavoritePage(List.of(summary(11L)), "5", true));

        mvc.perform(get("/api/v1/favorites"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.items[0].id").value(11))
                .andExpect(jsonPath("$.data.nextCursor").value("5"))
                .andExpect(jsonPath("$.data.hasMore").value(true));
    }
}
