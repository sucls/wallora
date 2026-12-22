package com.cycads.app.wallora.content.domain;

import com.cycads.app.wallora.content.error.ContentException;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;


/**
 * 标签。CLIP 自动打标必须收敛到受控词表（方案 7.5 第 4 条），
 * 否则标签会演化成大量语义漂移的词，检索不可用。
 *
 * <p>类型指向标签类型字典（{@code cms_tag_types.code}，由 {@code TagTypeService} 校验存在性），
 * 默认内置 {@code style | subject | color | place}；同名标签可跨类型存在。
 */
@Entity
@Table(name = "cms_tags")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Tag {

    /** 主键（自增）。 */
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** 标签名称（同名标签可跨类型存在，最长 64 字符）。 */
    @Column(nullable = false, length = 64)
    private String name;

    /** 标签类型编码（对应 cms_tag_types.code）。 */
    @Column(nullable = false, length = 16)
    private String type;

    /** 父标签 ID（预留层级，当前为空）。 */
    @Column(name = "parent_id")
    private Long parentId;

    public static Tag create(String name, String type, Long parentId) {
        String n = name == null ? "" : name.trim();
        if (n.isEmpty()) {
            throw ContentException.illegalArgument("标签名称不可为空");
        }
        if (n.length() > 64) {
            throw ContentException.illegalArgument("标签名称不能超过 64 个字符");
        }
        String t = TagType.normalizeTagType(type);
        Tag tag = new Tag();
        tag.name = n;
        tag.type = t;
        tag.parentId = parentId;
        return tag;
    }

    /** 后台修改标签名称或类型；name 去空白不可为空，type 需为合法的类型编码（存在性由服务层查字典校验）。 */
    public void update(String name, String type) {
        String n = name == null ? "" : name.trim();
        if (n.isEmpty()) {
            throw ContentException.illegalArgument("标签名称不可为空");
        }
        if (n.length() > 64) {
            throw ContentException.illegalArgument("标签名称不能超过 64 个字符");
        }
        String t = TagType.normalizeTagType(type);
        this.name = n;
        this.type = t;
    }
}
