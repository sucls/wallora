package com.cycads.app.wallora.pipeline.service;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.function.Supplier;

/**
 * 采集管道使用的事务边界工具：每次调用开启独立事务（{@code REQUIRES_NEW}）并立即提交。
 *
 * <p>批次登记、单条候选落库、标签关联各自成事务：工作线程与主线程之间能立即看到已提交的批次行，
 * 单条失败只回滚该条，不会拖垮整批，也不长时间占用数据库连接。
 */
@Component
public class IngestTransactions {

    private final TransactionTemplate template;

    @Autowired
    public IngestTransactions(PlatformTransactionManager transactionManager) {
        TransactionTemplate t = new TransactionTemplate(transactionManager);
        t.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        this.template = t;
    }

    private IngestTransactions() {
        this.template = null;
    }

    /** 测试用：不开真实事务，直接执行。 */
    public static IngestTransactions direct() {
        return new IngestTransactions();
    }

    public <T> T requiredNew(Supplier<T> action) {
        if (template == null) {
            return action.get();
        }
        return template.execute(status -> action.get());
    }

    public void requiredNewVoid(Runnable action) {
        requiredNew(() -> {
            action.run();
            return null;
        });
    }
}
