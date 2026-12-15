package com.cycads.app.wallora.content.domain;

/**
 * 可见性：与审核状态正交。
 *
 * <p>{@link #PRIVATE} 用于权利受限或仅限内部参考的素材（例如 Unsplash / Pexels / Pixabay 来源）：
 * 可以入库、可以内部检索，但永远不得对外发布、不得出现在公开列表与公开 URL 中。
 * 这是一道系统级闸门，不依赖运营记得「不要发布」。
 */
public enum ImageVisibility {
    PUBLIC,
    PRIVATE
}
