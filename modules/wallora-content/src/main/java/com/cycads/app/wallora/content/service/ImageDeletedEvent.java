package com.cycads.app.wallora.content.service;

/**
 * 图片被物理删除后发布的事件。
 *
 * <p>内容模块不依赖存储模块，因此只发布 object key；由接入层（api.content）监听并在
 * 事务提交后调用存储服务删除原图文件，避免 DB 回滚导致文件误删。
 */
public record ImageDeletedEvent(Long imageId, String originalKey) {
}
