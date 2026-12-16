package com.cycads.app.wallora.ingest.adapter.site;

/**
 * 抓取/解析失败异常。由管道记为 FAILED 并保留原因，不向上冒泡为 500。
 */
public class IngestFetchException extends RuntimeException {

    public IngestFetchException(String message) {
        super(message);
    }

    public IngestFetchException(String message, Throwable cause) {
        super(message, cause);
    }
}
