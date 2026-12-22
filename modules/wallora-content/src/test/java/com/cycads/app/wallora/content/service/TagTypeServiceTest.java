package com.cycads.app.wallora.content.service;

import com.cycads.app.wallora.common.error.BusinessException;
import com.cycads.app.wallora.content.domain.Tag;
import com.cycads.app.wallora.content.domain.TagType;
import com.cycads.app.wallora.content.query.TagRepository;
import com.cycads.app.wallora.content.query.TagTypeRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class TagTypeServiceTest {

    private TagTypeRepository tagTypeRepository;
    private TagRepository tagRepository;
    private TagTypeService service;

    @BeforeEach
    void setUp() {
        tagTypeRepository = mock(TagTypeRepository.class);
        tagRepository = mock(TagRepository.class);
        service = new TagTypeService(tagTypeRepository, tagRepository);
    }

    private static Tag tag(String name, String type) {
        Tag tag = Tag.create(name, type, null);
        ReflectionTestUtils.setField(tag, "id", 1L);
        return tag;
    }

    @Test
    void listReturnsCountsPerType() {
        when(tagTypeRepository.findAllByOrderBySortAscCodeAsc()).thenReturn(List.of(
                TagType.create("style", "风格", "geekblue", 3, 0),
                TagType.create("mood", "氛围", "purple", 2, 1),
                TagType.create("color", "颜色", "magenta", 1, 2)));
        when(tagRepository.findAll()).thenReturn(List.of(
                tag("极简", "style"), tag("治愈", "mood"), tag("蓝色", "color"), tag("插画", "style")));

        List<TagTypeService.TagTypeView> views = service.list();

        assertThat(views).extracting(TagTypeService.TagTypeView::code)
                .containsExactly("style", "mood", "color");
        assertThat(views).extracting(TagTypeService.TagTypeView::tagCount)
                .containsExactly(2L, 1L, 1L);
    }

    @Test
    void createRejectsDuplicateCodeOrInvalidWeight() {
        when(tagTypeRepository.existsById("mood")).thenReturn(true);
        assertThatThrownBy(() -> service.create(new TagTypeService.TagTypeCommand(
                "mood", "氛围", "purple", 2, 4)))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("已存在");

        when(tagTypeRepository.existsById("bad weight")).thenReturn(false);
        assertThatThrownBy(() -> service.create(new TagTypeService.TagTypeCommand(
                "mood2", "氛围", "purple", 99, 4)))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("权重");

        assertThatThrownBy(() -> service.create(new TagTypeService.TagTypeCommand(
                "Bad Code", "氛围", "purple", 2, 4)))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("类型编码");
    }

    @Test
    void createSavesCustomType() {
        when(tagTypeRepository.existsById("mood")).thenReturn(false);
        when(tagTypeRepository.save(any(TagType.class))).thenAnswer(inv -> inv.getArgument(0));

        TagTypeService.TagTypeView view = service.create(new TagTypeService.TagTypeCommand(
                " MOOD ", "氛围", "purple", 2, 4));

        assertThat(view.code()).isEqualTo("mood");
        assertThat(view.label()).isEqualTo("氛围");
        assertThat(view.color()).isEqualTo("purple");
        assertThat(view.weight()).isEqualTo(2);
        assertThat(view.sort()).isEqualTo(4);
        assertThat(view.tagCount()).isZero();
    }

    @Test
    void updateChangesEditableFieldsOnly() {
        TagType existing = TagType.create("mood", "氛围", "purple", 2, 4);
        when(tagTypeRepository.findById("mood")).thenReturn(Optional.of(existing));
        when(tagTypeRepository.save(any(TagType.class))).thenAnswer(inv -> inv.getArgument(0));
        when(tagRepository.findAll()).thenReturn(List.of(tag("治愈", "mood")));

        TagTypeService.TagTypeView view = service.update("mood",
                new TagTypeService.TagTypeCommand(null, "情绪氛围", "green", 5, 1));

        assertThat(view.code()).isEqualTo("mood");
        assertThat(view.label()).isEqualTo("情绪氛围");
        assertThat(view.color()).isEqualTo("green");
        assertThat(view.weight()).isEqualTo(5);
        assertThat(view.sort()).isEqualTo(1);
        assertThat(view.tagCount()).isEqualTo(1);
    }

    @Test
    void updateMissingTypeIsNotFound() {
        when(tagTypeRepository.findById("ghost")).thenReturn(Optional.empty());
        assertThatThrownBy(() -> service.update("ghost",
                new TagTypeService.TagTypeCommand(null, "幽灵", null, 1, 0)))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("标签类型不存在");
    }

    @Test
    void deleteBlocksBuiltinAndTypesStillInUse() {
        when(tagTypeRepository.findById("style")).thenReturn(Optional.of(
                TagType.create("style", "风格", "geekblue", 3, 0)));
        when(tagTypeRepository.findById("mood")).thenReturn(Optional.of(
                TagType.create("mood", "氛围", "purple", 2, 4)));
        when(tagRepository.findAll()).thenReturn(List.of(tag("治愈", "mood")));

        assertThatThrownBy(() -> service.delete("style"))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("内置类型");
        assertThatThrownBy(() -> service.delete("mood"))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("仍有 1 个标签");
        verify(tagTypeRepository, never()).delete(any());
    }

    @Test
    void deleteRemovesUnusedCustomType() {
        TagType mood = TagType.create("mood", "氛围", "purple", 2, 4);
        when(tagTypeRepository.findById("mood")).thenReturn(Optional.of(mood));
        when(tagRepository.findAll()).thenReturn(List.of());

        service.delete("mood");

        verify(tagTypeRepository).delete(mood);
    }
}
