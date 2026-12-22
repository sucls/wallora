package com.cycads.app.wallora.content.service;

import com.cycads.app.wallora.common.error.BusinessException;
import com.cycads.app.wallora.content.domain.Category;
import com.cycads.app.wallora.content.domain.Image;
import com.cycads.app.wallora.content.domain.ImageDraft;
import com.cycads.app.wallora.content.domain.ImageStatus;
import com.cycads.app.wallora.content.domain.ImageVisibility;
import com.cycads.app.wallora.content.query.CategoryRepository;
import com.cycads.app.wallora.content.query.ImageRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class AdminImageServiceTest {

    private ImageRepository imageRepository;
    private CategoryRepository categoryRepository;
    private TagService tagService;
    private ApplicationEventPublisher events;
    private AdminImageService service;

    @BeforeEach
    void setUp() {
        imageRepository = mock(ImageRepository.class);
        categoryRepository = mock(CategoryRepository.class);
        tagService = mock(TagService.class);
        events = mock(ApplicationEventPublisher.class);
        service = new AdminImageService(imageRepository, categoryRepository, tagService, events);
    }

    private static Image image(long id, String title, Map<String, Object> rights) {
        Image img = Image.create(new ImageDraft(title, "Maker", null, null, "image",
                1500, 2500, "#1E40AF", "CC0", null, rights,
                "stub", "ext-" + id, null, OffsetDateTime.now(), null,
                "images/stub/" + id + "/original.jpg", ImageVisibility.PUBLIC, null, null, null, null, null));
        ReflectionTestUtils.setField(img, "id", id);
        return img;
    }

    private static Map<String, Object> publicRights() {
        return Map.of("canRedistribute", true, "canCommercial", true);
    }

    private Category leafCategory(long id) {
        Category category = Category.create("动漫", "anime", 1, 1L, "anime");
        ReflectionTestUtils.setField(category, "id", id);
        return category;
    }

    @Test
    void updateEditsTitleCategoryAndTags() {
        Image img = image(1L, "旧标题", publicRights());
        when(imageRepository.findById(1L)).thenReturn(Optional.of(img));
        when(categoryRepository.findById(8L)).thenReturn(Optional.of(leafCategory(8L)));
        when(tagService.tagsOfImage(1L)).thenReturn(List.of());

        AdminImageService.AdminImageDetail detail = service.update(1L, 7L, new AdminImageService.AdminImageCommand(
                "新标题", 8L, false, null, null, null, List.of("style:插画"), List.of(3L)));

        assertThat(img.getTitle()).isEqualTo("新标题");
        assertThat(img.getCategoryId()).isEqualTo(8L);
        assertThat(detail.categorySlug()).isEqualTo("anime");
        verify(tagService).attachManual(1L, List.of("style:插画"));
        verify(tagService).detach(1L, 3L);
        verify(imageRepository).save(img);
    }

    @Test
    void updateRejectsRootCategoryAndEmptyTitle() {
        Image img = image(1L, "旧标题", publicRights());
        when(imageRepository.findById(1L)).thenReturn(Optional.of(img));
        Category root = Category.create("插画与动漫", "anime-root", 0);
        ReflectionTestUtils.setField(root, "id", 1L);
        when(categoryRepository.findById(1L)).thenReturn(Optional.of(root));

        assertThatThrownBy(() -> service.update(1L, 7L, new AdminImageService.AdminImageCommand(
                null, 1L, false, null, null, null, null, null)))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("二级分类");
        assertThatThrownBy(() -> service.update(1L, 7L, new AdminImageService.AdminImageCommand(
                "  ", null, false, null, null, null, null, null)))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("标题");
        verify(imageRepository, never()).save(any());
    }

    @Test
    void visibilityPrivateHidesImageAndRestrictedCanStillGoPublic() {
        Image publicImage = image(1L, "公开图", publicRights());
        Image restricted = image(2L, "受限图", Map.of("canRedistribute", false, "canCommercial", true));
        when(imageRepository.findById(1L)).thenReturn(Optional.of(publicImage));
        when(imageRepository.findById(2L)).thenReturn(Optional.of(restricted));
        when(tagService.tagsOfImage(any())).thenReturn(List.of());

        service.update(1L, 7L, new AdminImageService.AdminImageCommand(
                null, null, false, "private", null, null, null, null));
        assertThat(publicImage.getVisibility()).isEqualTo(ImageVisibility.PRIVATE);
        assertThat(publicImage.getStatus()).isEqualTo(ImageStatus.PRIVATE);

        // 权利位不再阻断公开；私有转公开回到待审
        service.update(2L, 7L, new AdminImageService.AdminImageCommand(
                null, null, false, "public", null, null, null, null));
        assertThat(restricted.getVisibility()).isEqualTo(ImageVisibility.PUBLIC);
        assertThat(restricted.getStatus()).isEqualTo(ImageStatus.PENDING_REVIEW);
    }

    @Test
    void updatePublishNotBlockedByStateOrRights() {
        Image restricted = image(2L, "受限图", Map.of("canRedistribute", false, "canCommercial", false));
        when(imageRepository.findById(2L)).thenReturn(Optional.of(restricted));
        when(tagService.tagsOfImage(any())).thenReturn(List.of());

        AdminImageService.AdminImageDetail detail = service.update(2L, 7L, new AdminImageService.AdminImageCommand(
                null, null, false, null, "publish", null, null, null));

        assertThat(detail.status()).isEqualTo("published");
        assertThat(restricted.getVisibility()).isEqualTo(ImageVisibility.PUBLIC);
        assertThat(restricted.getStatus()).isEqualTo(ImageStatus.PUBLISHED);
    }

    @Test
    void statusActionsFollowStateMachine() {
        Image img = image(1L, "待审图", publicRights());
        when(imageRepository.findById(1L)).thenReturn(Optional.of(img));
        when(tagService.tagsOfImage(any())).thenReturn(List.of());

        service.update(1L, 7L, new AdminImageService.AdminImageCommand(
                null, null, false, null, "publish", null, null, null));
        assertThat(img.getStatus()).isEqualTo(ImageStatus.PUBLISHED);
        assertThat(img.getReviewedBy()).isEqualTo(7L);

        service.update(1L, 7L, new AdminImageService.AdminImageCommand(
                null, null, false, null, "disable", "投诉下架", null, null));
        assertThat(img.getStatus()).isEqualTo(ImageStatus.DISABLED);

        service.update(1L, 7L, new AdminImageService.AdminImageCommand(
                null, null, false, null, "resubmit", null, null, null));
        assertThat(img.getStatus()).isEqualTo(ImageStatus.PENDING_REVIEW);

        assertThatThrownBy(() -> service.update(1L, 7L, new AdminImageService.AdminImageCommand(
                null, null, false, null, "reject", " ", null, null)))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("原因");
    }

    @Test
    void batchBySourceSetsVisibilityForAllMatchedImages() {
        Image a = image(1L, "A", publicRights());
        Image b = image(2L, "B", publicRights());
        when(imageRepository.findAdminIds(null, null, null, "pixabay", null, null, false, false))
                .thenReturn(List.of(1L, 2L));
        when(imageRepository.findById(1L)).thenReturn(Optional.of(a));
        when(imageRepository.findById(2L)).thenReturn(Optional.of(b));

        AdminImageService.BatchOutcome outcome = service.batch(7L, new AdminImageService.AdminImageBatch(
                null, null, null, null, "pixabay", null, null, null, null,
                "setVisibility", "private", null, null, null, null, null));

        assertThat(outcome.affected()).isEqualTo(2);
        assertThat(outcome.failed()).isZero();
        assertThat(a.getVisibility()).isEqualTo(ImageVisibility.PRIVATE);
        assertThat(b.getVisibility()).isEqualTo(ImageVisibility.PRIVATE);
    }

    @Test
    void batchReportsPerItemFailuresWithoutAborting() {
        Image published = image(1L, "已上架", publicRights());
        published.publish(7L);
        Image pending = image(2L, "待审", publicRights());
        when(imageRepository.findById(1L)).thenReturn(Optional.of(published));
        when(imageRepository.findById(2L)).thenReturn(Optional.of(pending));

        AdminImageService.BatchOutcome outcome = service.batch(7L, new AdminImageService.AdminImageBatch(
                List.of(1L, 2L), null, null, null, null, null, null, null, null,
                "disable", null, null, null, null, null, null));

        assertThat(outcome.affected()).isEqualTo(1);
        assertThat(outcome.failed()).isEqualTo(1);
        assertThat(outcome.failures()).singleElement().asString().contains("#2");
        assertThat(published.getStatus()).isEqualTo(ImageStatus.DISABLED);
    }

    @Test
    void batchPublicAndPublishSucceedWithWarningsForRestrictedRights() {
        Image restricted = image(2L, "受限", Map.of("canRedistribute", false, "canCommercial", true));
        Image disabled = image(3L, "已下架", publicRights());
        disabled.publish(7L);
        disabled.disable("旧下架");
        when(imageRepository.findById(2L)).thenReturn(Optional.of(restricted));
        when(imageRepository.findById(3L)).thenReturn(Optional.of(disabled));

        AdminImageService.BatchOutcome visibilityOutcome = service.batch(7L, new AdminImageService.AdminImageBatch(
                List.of(2L), null, null, null, null, null, null, null, null,
                "setVisibility", "public", null, null, null, null, null));
        assertThat(visibilityOutcome.affected()).isEqualTo(1);
        assertThat(visibilityOutcome.failed()).isZero();
        assertThat(visibilityOutcome.warnings()).singleElement().asString()
                .contains("#2").contains("权利位");
        assertThat(restricted.getVisibility()).isEqualTo(ImageVisibility.PUBLIC);

        AdminImageService.BatchOutcome publishOutcome = service.batch(7L, new AdminImageService.AdminImageBatch(
                List.of(2L, 3L), null, null, null, null, null, null, null, null,
                "publish", null, null, null, null, null, null));
        assertThat(publishOutcome.affected()).isEqualTo(2);
        assertThat(publishOutcome.failed()).isZero();
        assertThat(publishOutcome.warnings()).anySatisfy(w -> assertThat(w).contains("#2").contains("权利位"));
        assertThat(publishOutcome.warnings()).anySatisfy(w -> assertThat(w).contains("#3").contains("已下架"));
        assertThat(restricted.getStatus()).isEqualTo(ImageStatus.PUBLISHED);
        assertThat(disabled.getStatus()).isEqualTo(ImageStatus.PUBLISHED);
    }

    @Test
    void batchRequiresIdsOrFiltersAndValidPayload() {
        assertThatThrownBy(() -> service.batch(7L, new AdminImageService.AdminImageBatch(
                null, null, null, null, null, null, null, null, null,
                "setVisibility", "private", null, null, null, null, null)))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("筛选条件");
        assertThatThrownBy(() -> service.batch(7L, new AdminImageService.AdminImageBatch(
                List.of(1L), null, null, null, null, null, null, null, null,
                "addTags", null, null, null, List.of(), null, null)))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("tags");
        assertThatThrownBy(() -> service.batch(7L, new AdminImageService.AdminImageBatch(
                List.of(1L), null, null, null, null, null, null, null, null,
                "explode", null, null, null, null, null, null)))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("批量操作");
    }

    @Test
    void detailSuggestsColorAndTitleKeywordsExcludingExistingTags() {
        Image img = image(1L, "星空下的少女", publicRights());
        when(imageRepository.findById(1L)).thenReturn(Optional.of(img));
        when(tagService.tagsOfImage(1L)).thenReturn(List.of(new ImageTagInfo(5L, "少女", "subject")));

        AdminImageService.AdminImageDetail detail = service.detail(1L);

        assertThat(detail.suggestions()).extracting(AdminImageService.TagSuggestion::name)
                .contains("星空", "蓝")
                .doesNotContain("少女");
        assertThat(detail.suggestions()).anySatisfy(s -> {
            if ("蓝".equals(s.name())) {
                assertThat(s.type()).isEqualTo("color");
                assertThat(s.reason()).contains("主色");
            }
        });
    }

    @Test
    void statsAggregatesCountsAndSources() {
        List<ImageRepository.GroupCountRow> statuses = List.of(
                row("published", 6L), row("pending_review", 1L), row("private", 3L));
        List<ImageRepository.GroupCountRow> visibilities = List.of(
                row("public", 7L), row("private", 3L));
        List<ImageRepository.GroupCountRow> sources = List.of(
                row("unsplash", 4L), row("pixabay", 6L));
        when(imageRepository.count()).thenReturn(10L);
        when(imageRepository.countByStatus()).thenReturn(statuses);
        when(imageRepository.countByVisibility()).thenReturn(visibilities);
        when(imageRepository.countBySource()).thenReturn(sources);
        when(imageRepository.countUntagged()).thenReturn(2L);
        when(imageRepository.countUncategorized()).thenReturn(1L);

        AdminImageService.AdminImageStats stats = service.stats();

        assertThat(stats.total()).isEqualTo(10L);
        assertThat(stats.published()).isEqualTo(6L);
        assertThat(stats.pending()).isEqualTo(1L);
        assertThat(stats.privateCount()).isEqualTo(3L);
        assertThat(stats.untagged()).isEqualTo(2L);
        assertThat(stats.uncategorized()).isEqualTo(1L);
        assertThat(stats.sources()).extracting(AdminImageService.SourceStat::source)
                .containsExactly("unsplash", "pixabay");
    }

    @Test
    void pageClampsSizeAndAttachesTags() {
        ImageRepository.AdminImageRow row = mock(ImageRepository.AdminImageRow.class);
        when(row.getId()).thenReturn(2L);
        when(row.getTitle()).thenReturn("图");
        when(row.getWidth()).thenReturn(1500);
        when(row.getHeight()).thenReturn(2500);
        when(row.getOriginalKey()).thenReturn("images/stub/2/original.jpg");
        when(imageRepository.countAdminPage(null, "published", null, null, null, null, false, false))
                .thenReturn(1L);
        when(imageRepository.findAdminPage(null, "published", null, null, null, null, false, false, 0, 200))
                .thenReturn(List.of(row));
        when(tagService.tagsOfImages(anyList())).thenReturn(Map.of(2L, List.of(new ImageTagInfo(1L, "插画", "style"))));

        AdminImageService.AdminImagePage page = service.page(new AdminImageService.AdminImageFilter(
                "  ", "PUBLISHED", null, null, null, null, null, null, 0, 500));

        assertThat(page.total()).isEqualTo(1L);
        assertThat(page.page()).isEqualTo(1);
        assertThat(page.size()).isEqualTo(200);
        assertThat(page.items()).singleElement().satisfies(item -> {
            assertThat(item.ratio()).isEqualTo(1.6667);
            assertThat(item.tags()).extracting(ImageTagInfo::name).containsExactly("插画");
        });
    }

    private static ImageRepository.GroupCountRow row(String key, long count) {
        ImageRepository.GroupCountRow row = mock(ImageRepository.GroupCountRow.class);
        when(row.getGroupKey()).thenReturn(key);
        when(row.getCount()).thenReturn(count);
        return row;
    }

    @Test
    void deleteRemovesImageAndPublishesEvent() {
        Image img = image(9L, "待删除", publicRights());
        when(imageRepository.findById(9L)).thenReturn(Optional.of(img));

        service.delete(9L, 7L);

        verify(imageRepository).delete(img);
        ArgumentCaptor<ImageDeletedEvent> captor = ArgumentCaptor.forClass(ImageDeletedEvent.class);
        verify(events).publishEvent(captor.capture());
        assertThat(captor.getValue().imageId()).isEqualTo(9L);
        assertThat(captor.getValue().originalKey()).isEqualTo("images/stub/9/original.jpg");
    }

    @Test
    void deleteMissingImageThrowsNotFound() {
        when(imageRepository.findById(404L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.delete(404L, 7L))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("图片不存在");
        verify(imageRepository, never()).delete(any(Image.class));
        verify(events, never()).publishEvent(any());
    }

    @Test
    void batchDeleteRemovesEachImageAndPublishesEvents() {
        Image first = image(1L, "A", publicRights());
        Image second = image(2L, "B", publicRights());
        when(imageRepository.findById(1L)).thenReturn(Optional.of(first));
        when(imageRepository.findById(2L)).thenReturn(Optional.of(second));

        AdminImageService.BatchOutcome outcome = service.batch(7L, new AdminImageService.AdminImageBatch(
                List.of(1L, 2L), null, null, null, null, null, null, null, null,
                "delete", null, null, null, null, null, null));

        assertThat(outcome.affected()).isEqualTo(2);
        assertThat(outcome.failed()).isZero();
        verify(imageRepository).delete(first);
        verify(imageRepository).delete(second);
        verify(events, times(2)).publishEvent(any(ImageDeletedEvent.class));
    }
}
