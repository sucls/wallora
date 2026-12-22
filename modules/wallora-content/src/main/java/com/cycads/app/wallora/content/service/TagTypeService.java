package com.cycads.app.wallora.content.service;

import com.cycads.app.wallora.content.domain.Tag;
import com.cycads.app.wallora.content.domain.TagType;
import com.cycads.app.wallora.content.error.ContentException;
import com.cycads.app.wallora.content.query.TagRepository;
import com.cycads.app.wallora.content.query.TagTypeRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 标签类型字典服务：管理端维护标签类型（编码固定、名称/颜色/命名权重/排序可改），
 * 提供标签与命名主题匹配使用。
 *
 * <p>内置 4 类（style/subject/color/place）被自动打标、智能标签建议与命名词库默认引用，不可删除；
 * 自定义类型下仍有标签时也不可删除（需先迁移或删除标签）。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class TagTypeService {

    /** 标签类型视图；tagCount 为该类型下的标签数（全部图片口径，不受上架状态影响）。 */
    public record TagTypeView(String code, String label, String color, int weight, int sort, long tagCount) {
    }

    /** 新增 / 修改入参；修改时忽略 code。 */
    public record TagTypeCommand(String code, String label, String color, Integer weight, Integer sort) {
    }

    private final TagTypeRepository tagTypeRepository;
    private final TagRepository tagRepository;

    @Transactional(readOnly = true)
    public List<TagTypeView> list() {
        Map<String, Long> counts = new HashMap<>();
        for (Tag tag : tagRepository.findAll()) {
            counts.merge(tag.getType(), 1L, Long::sum);
        }
        return tagTypeRepository.findAllByOrderBySortAscCodeAsc().stream()
                .map(t -> toView(t, counts.getOrDefault(t.getCode(), 0L)))
                .toList();
    }

    @Transactional
    public TagTypeView create(TagTypeCommand command) {
        TagType type = TagType.create(command.code(), command.label(), command.color(),
                command.weight(), command.sort());
        if (tagTypeRepository.existsById(type.getCode())) {
            throw ContentException.badRequest("标签类型编码已存在: " + type.getCode());
        }
        TagType saved = tagTypeRepository.save(type);
        log.info("新增标签类型: code={} label={} color={} weight={} sort={}",
                saved.getCode(), saved.getLabel(), saved.getColor(), saved.getWeight(), saved.getSort());
        return toView(saved, 0L);
    }

    @Transactional
    public TagTypeView update(String code, TagTypeCommand command) {
        String normalized = TagType.normalizeCode(code);
        TagType type = tagTypeRepository.findById(normalized)
                .orElseThrow(() -> ContentException.notFound("标签类型不存在: " + code));
        type.update(command.label(), command.color(), command.weight(), command.sort());
        TagType saved = tagTypeRepository.save(type);
        log.info("修改标签类型: code={} label={} color={} weight={} sort={}",
                saved.getCode(), saved.getLabel(), saved.getColor(), saved.getWeight(), saved.getSort());
        return toView(saved, countOf(saved.getCode()));
    }

    @Transactional
    public void delete(String code) {
        String normalized = TagType.normalizeCode(code);
        TagType type = tagTypeRepository.findById(normalized)
                .orElseThrow(() -> ContentException.notFound("标签类型不存在: " + code));
        if (TagType.BUILTIN_CODES.contains(type.getCode())) {
            throw ContentException.badRequest("内置类型 " + type.getCode()
                    + " 不可删除（自动打标与命名匹配默认引用），可修改名称、颜色或权重");
        }
        long count = countOf(type.getCode());
        if (count > 0) {
            throw ContentException.badRequest("该类型下仍有 " + count + " 个标签，请先改为其他类型或删除后再删类型");
        }
        tagTypeRepository.delete(type);
        log.info("删除标签类型: code={} label={}", type.getCode(), type.getLabel());
    }

    private long countOf(String code) {
        long count = 0;
        for (Tag tag : tagRepository.findAll()) {
            if (code.equals(tag.getType())) {
                count++;
            }
        }
        return count;
    }

    private static TagTypeView toView(TagType type, long tagCount) {
        return new TagTypeView(type.getCode(), type.getLabel(), type.getColor(),
                type.getWeight(), type.getSort(), tagCount);
    }
}
