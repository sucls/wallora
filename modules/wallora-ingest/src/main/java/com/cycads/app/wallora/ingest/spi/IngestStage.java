package com.cycads.app.wallora.ingest.spi;

/**
 * 入库管道九段（见方案 6.2）。
 * 适配器只负责 discover / acquire / normalize，其余各段由管道统一执行。
 */
public enum IngestStage {
    DISCOVERED,
    FETCHED,
    NORMALIZED,
    STORED,
    DERIVED,
    TAGGED,
    PENDING_REVIEW,
    PUBLISHED,
    REJECTED,
    FAILED
}
