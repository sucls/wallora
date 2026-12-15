package com.cycads.app.wallora.content.domain;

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
 * 标签。CLIP 自动打标必须收敛到受控枚举（方案 7.5 第 4 条），
 * 否则标签会演化成大量语义漂移的词，检索不可用。
 */
@Entity
@Table(name = "tags")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Tag {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, length = 64)
    private String name;

    /** style | subject | color | place */
    @Column(nullable = false, length = 16)
    private String type;

    @Column(name = "parent_id")
    private Long parentId;
}
