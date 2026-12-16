package com.bertansezgin.puzzle.player;

import java.util.UUID;

import com.bertansezgin.puzzle.config.CacheConfig;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.cache.CacheManager;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * Evicts a cached profile after the writing transaction commits. Evicting before commit would let a
 * concurrent reader put the old row back into the cache. If Redis is down the eviction is logged and
 * skipped; the entry then lives at most until its TTL.
 */
@Component
public class PlayerCache {

    private static final Logger log = LoggerFactory.getLogger(PlayerCache.class);

    private final CacheManager caches;

    public PlayerCache(CacheManager caches) {
        this.caches = caches;
    }

    public void evictAfterCommit(UUID playerId) {
        if (!TransactionSynchronizationManager.isSynchronizationActive()) {
            evict(playerId);
            return;
        }
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                evict(playerId);
            }
        });
    }

    private void evict(UUID playerId) {
        try {
            var cache = caches.getCache(CacheConfig.PROFILES);
            if (cache != null) {
                cache.evict(playerId);
            }
        } catch (RuntimeException e) {
            log.warn("profile cache eviction failed for {}: {}", playerId, e.getMessage());
        }
    }
}
