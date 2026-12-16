package com.cycads.app.wallora.content.service;

import com.cycads.app.wallora.content.domain.ImageTag;
import com.cycads.app.wallora.content.domain.Tag;
import com.cycads.app.wallora.content.query.ImageTagRepository;
import com.cycads.app.wallora.content.query.TagRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.List;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicLong;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class TagServiceTest {

    private TagRepository tagRepository;
    private ImageTagRepository imageTagRepository;
    private TagService service;

    @BeforeEach
    void setUp() {
        tagRepository = mock(TagRepository.class);
        imageTagRepository = mock(ImageTagRepository.class);
        service = new TagService(tagRepository, imageTagRepository);
    }

    @Test
    void attachAutoReusesExistingTagAndCreatesMissingTypedTags() {
        Tag existing = Tag.create("动漫", "style", null);
        ReflectionTestUtils.setField(existing, "id", 10L);
        when(tagRepository.findByNameAndType("动漫", "style")).thenReturn(Optional.of(existing));
        when(tagRepository.findByNameAndType("蓝色", "color")).thenReturn(Optional.empty());
        when(tagRepository.findByNameAndType("纯色", "subject")).thenReturn(Optional.empty());
        AtomicLong ids = new AtomicLong(10L);
        when(tagRepository.save(any(Tag.class))).thenAnswer(inv -> {
            Tag saved = inv.getArgument(0);
            ReflectionTestUtils.setField(saved, "id", ids.incrementAndGet());
            return saved;
        });
        when(imageTagRepository.existsByImageIdAndTagId(anyLong(), anyLong())).thenReturn(false);

        service.attachAuto(5L, List.of("style:动漫", "color:蓝色", "纯色", "style:动漫", "  "));

        verify(tagRepository, times(2)).save(any(Tag.class));
        ArgumentCaptor<ImageTag> links = ArgumentCaptor.forClass(ImageTag.class);
        verify(imageTagRepository, times(3)).save(links.capture());
        assertThat(links.getAllValues()).extracting(ImageTag::getImageId).containsOnly(5L);
        assertThat(links.getAllValues()).extracting(ImageTag::getOrigin).containsOnly("auto");
    }

    @Test
    void tagsOfImageMapsRefs() {
        TagRepository.TagRefView ref = mock(TagRepository.TagRefView.class);
        when(ref.getId()).thenReturn(7L);
        when(ref.getName()).thenReturn("极简");
        when(ref.getType()).thenReturn("style");
        when(tagRepository.findRefsByImageId(11L)).thenReturn(List.of(ref));

        List<ImageTagInfo> tags = service.tagsOfImage(11L);

        assertThat(tags).containsExactly(new ImageTagInfo(7L, "极简", "style"));
    }

    @Test
    void listWithCountsMapsCounts() {
        TagRepository.TagCountView row = mock(TagRepository.TagCountView.class);
        when(row.getId()).thenReturn(7L);
        when(row.getName()).thenReturn("极简");
        when(row.getType()).thenReturn("style");
        when(row.getImageCount()).thenReturn(12L);
        when(tagRepository.findWithPublishedCounts()).thenReturn(List.of(row));

        List<TagService.TagView> views = service.listWithCounts();

        assertThat(views).containsExactly(new TagService.TagView(7L, "极简", "style", 12L));
    }
}
