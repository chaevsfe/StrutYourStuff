package com.cake.struts.content.mesh;

import com.cake.struts.content.geometry.StrutVertex;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.AABB;
import org.joml.Vector3f;

import java.util.List;
import java.util.function.Function;

public final class StrutConnectionMesh {

    private static final long LIGHT_REFRESH_NANOS = 250_000_000L;
    private static final int LIGHT_REFRESH_SPREAD_MILLIS = 128;

    private final List<StrutQuad> quads;
    private final AABB bounds;
    private final long lightRefreshNanos;
    private int[] light;
    private long lightTime;

    public StrutConnectionMesh(final List<StrutQuad> quads, final BlockPos pos) {
        this.quads = quads;
        this.bounds = computeBounds(quads, pos);
        this.lightRefreshNanos = LIGHT_REFRESH_NANOS
                + Math.floorMod(pos.hashCode(), LIGHT_REFRESH_SPREAD_MILLIS) * 1_000_000L;
    }

    private static AABB computeBounds(final List<StrutQuad> quads, final BlockPos pos) {
        final Vector3f min = new Vector3f(Float.POSITIVE_INFINITY);
        final Vector3f max = new Vector3f(Float.NEGATIVE_INFINITY);
        for (final StrutQuad quad : quads) {
            for (final StrutVertex vertex : quad.vertices()) {
                min.min(vertex.position());
                max.max(vertex.position());
            }
        }
        return quads.isEmpty()
                ? new AABB(pos)
                : new AABB(min.x(), min.y(), min.z(), max.x(), max.y(), max.z()).move(pos).inflate(0.5);
    }

    public List<StrutQuad> quads() {
        return this.quads;
    }

    public AABB bounds() {
        return this.bounds;
    }

    public int[] light(final Function<Vector3f, Integer> lighter) {
        final long now = System.nanoTime();
        if (this.light == null || now - this.lightTime >= this.lightRefreshNanos) {
            final int[] refreshed = new int[this.quads.size() * 4];
            for (int i = 0; i < refreshed.length; i++) {
                refreshed[i] = lighter.apply(new Vector3f(this.quads.get(i / 4).vertex(i % 4).position()));
            }
            this.light = refreshed;
            this.lightTime = now;
        }
        return this.light;
    }
}
