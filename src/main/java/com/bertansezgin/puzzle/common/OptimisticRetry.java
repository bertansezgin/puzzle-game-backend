package com.bertansezgin.puzzle.common;

import java.util.function.Supplier;

import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Runs a unit of work in its own transaction and starts it again when another request changed the
 * same row first (optimistic locking). Each try re-reads the rows, so the retry sees the winner's result.
 */
@Component
public class OptimisticRetry {

    static final int MAX_TRIES = 8;

    private final TransactionTemplate tx;

    public OptimisticRetry(TransactionTemplate tx) {
        this.tx = tx;
    }

    public <T> T run(Supplier<T> work) {
        for (int attempt = 1; ; attempt++) {
            try {
                return tx.execute(status -> work.get());
            } catch (OptimisticLockingFailureException e) {
                if (attempt == MAX_TRIES) {
                    throw e;
                }
                try {
                    Thread.sleep((long) (Math.random() * 5 * attempt));
                } catch (InterruptedException ie) {
                    Thread.currentThread().interrupt();
                    throw e;
                }
            }
        }
    }
}
