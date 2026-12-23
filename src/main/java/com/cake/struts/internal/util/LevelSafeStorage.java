package com.cake.struts.internal.util;

import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;

import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Function;
import java.util.function.Supplier;

public class LevelSafeStorage<T> {

    public static final List<LevelSafeStorage<?>> ALL_STORAGES = new CopyOnWriteArrayList<>();
    private final Supplier<T> storageFactory;
    private final Function<Level, T> levelAwareStorageFactory;
    private final Map<LevelKey, T> storageByLevel;

    public LevelSafeStorage(final Supplier<T> storageFactory) {
        ALL_STORAGES.add(this);
        this.storageFactory = storageFactory;
        this.levelAwareStorageFactory = null;
        this.storageByLevel = new ConcurrentHashMap<>();
    }

    public LevelSafeStorage(final Function<Level, T> levelAwareStorageFactory) {
        ALL_STORAGES.add(this);
        this.storageFactory = null;
        this.levelAwareStorageFactory = levelAwareStorageFactory;
        this.storageByLevel = new ConcurrentHashMap<>();
    }

    public T getForLevel(final Level level) {
        return storageByLevel.computeIfAbsent(LevelKey.of(level), ignored -> {
            if (levelAwareStorageFactory != null) {
                return levelAwareStorageFactory.apply(level);
            }
            return storageFactory.get();
        });
    }

    public void clearForLevel(final Level level) {
        storageByLevel.remove(LevelKey.of(level));
    }

    public static void clearAll(final Level level) {
        for (final LevelSafeStorage<?> storage : ALL_STORAGES) {
            storage.clearForLevel(level);
        }
    }

    private record LevelKey(ResourceKey<Level> dimension, boolean clientSide) {

        static LevelKey of(final Level level) {
            return new LevelKey(level.dimension(), level.isClientSide());
        }
    }
}
