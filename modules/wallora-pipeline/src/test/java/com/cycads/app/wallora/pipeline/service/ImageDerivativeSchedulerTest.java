package com.cycads.app.wallora.pipeline.service;

import com.cycads.app.wallora.content.domain.Image;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Executor;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class ImageDerivativeSchedulerTest {

    @Test
    void scheduleQueuesDerivativeWithoutBlockingCaller() {
        ImageDerivativeService derivativeService = mock(ImageDerivativeService.class);
        IngestTransactions transactions = IngestTransactions.direct();
        List<Runnable> queue = new ArrayList<>();
        Executor queuedExecutor = queue::add;
        ImageDerivativeScheduler scheduler =
                new ImageDerivativeScheduler(derivativeService, transactions, queuedExecutor);

        Image image = mock(Image.class);
        when(image.getId()).thenReturn(42L);

        scheduler.schedule(image);

        // 仅入队，调用线程未等待派生图生成
        assertThat(queue).hasSize(1);
        verify(derivativeService, never()).ensureForImage(any());

        queue.remove(0).run();

        verify(derivativeService).ensureForImage(image);
    }

    @Test
    void scheduleSkipsImageWithoutIdAndSwallowsFailures() {
        ImageDerivativeService derivativeService = mock(ImageDerivativeService.class);
        ImageDerivativeScheduler scheduler =
                new ImageDerivativeScheduler(derivativeService, IngestTransactions.direct(), Runnable::run);

        Image unsaved = mock(Image.class);
        when(unsaved.getId()).thenReturn(null);
        scheduler.schedule(unsaved);
        verify(derivativeService, never()).ensureForImage(any());

        Image broken = mock(Image.class);
        when(broken.getId()).thenReturn(7L);
        when(derivativeService.ensureForImage(broken)).thenThrow(new IllegalStateException("decode failed"));

        // 失败只告警，不向调用方抛异常
        scheduler.schedule(broken);
        verify(derivativeService).ensureForImage(broken);
    }
}
