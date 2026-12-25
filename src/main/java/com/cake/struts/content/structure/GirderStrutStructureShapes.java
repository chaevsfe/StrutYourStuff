package com.cake.struts.content.structure;

import com.cake.struts.content.StrutModelType;
import com.cake.struts.internal.util.LevelSafeStorage;
import com.cake.struts.registry.StrutBlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jetbrains.annotations.Nullable;

import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;

/**
 * Handler and storage for all the connections between girder struts in a level.
 */
public class GirderStrutStructureShapes {

    private static final LevelSafeStorage<ShapeRegistry> STORAGE = new LevelSafeStorage<>(ShapeRegistry::new);

    public static void registerConnection(final Level level, final BlockPos from, final Direction fromFacing, final BlockPos to, final Direction toFacing, final StrutModelType modelType) {
        STORAGE.getForLevel(level).registerConnection(level, from, fromFacing, to, toFacing, modelType);
    }

    public static void unregisterConnection(final Level level, final BlockPos a, final BlockPos b) {
        STORAGE.getForLevel(level).unregisterConnection(level, new ConnectionKey(a, b));
    }

    public static VoxelShape getShape(final Level level, final BlockPos pos) {
        return STORAGE.getForLevel(level).getShape(pos);
    }

    public static VoxelShape getOutlineShape(final Level level, final BlockPos pos, final CollisionContext context) {
        return STORAGE.getForLevel(level).getOutlineShape(pos, context);
    }

    public static @Nullable ConnectionKey getTargetedConnection(final Level level, final BlockPos pos, final Vec3 origin, final Vec3 direction) {
        return STORAGE.getForLevel(level).getTargetedConnection(pos, origin, direction);
    }

    public static Set<ConnectionKey> getConnectionsAt(final Level level, final BlockPos pos) {
        return STORAGE.getForLevel(level).getConnectionsAt(pos);
    }

    public static void removePositionData(final Level level, final BlockPos pos) {
        STORAGE.getForLevel(level).removePositionData(pos);
    }

    public static boolean hasPositionData(final Level level, final BlockPos pos) {
        return STORAGE.getForLevel(level).hasPositionData(pos);
    }

    public static Set<BlockPos> getStructurePositionsForConnectionsAt(final Level level, final BlockPos pos) {
        return STORAGE.getForLevel(level).getStructurePositionsForConnectionsAt(pos);
    }

    public static void restoreMissingStructureBlocksAt(final Level level, final BlockPos pos) {
        STORAGE.getForLevel(level).restoreMissingStructureBlocksAt(level, pos);
    }

    public static void queueRestoreFromBreak(final Level level, final BlockPos pos) {
        STORAGE.getForLevel(level).queueRestoreFromBreak(pos);
    }

    public static void flushQueuedRestores(final Level level) {
        STORAGE.getForLevel(level).flushQueuedRestores(level);
    }

    public static boolean placeStructureBlockIfPossible(final Level level, final BlockPos pos) {
        if (!level.isLoaded(pos)) {
            return false;
        }

        final BlockState currentState = level.getBlockState(pos);
        if (currentState.getBlock() == StrutBlocks.GIRDER_STRUT_STRUCTURE) {
            return true;
        }
        if (!currentState.canBeReplaced()) {
            return false;
        }

        final FluidState fluidState = level.getFluidState(pos);
        final boolean waterlogged = fluidState.getType() == Fluids.WATER;
        if (fluidState.isSource() && !waterlogged) {
            return false;
        }
        BlockState structureState = StrutBlocks.GIRDER_STRUT_STRUCTURE.defaultBlockState();
        if (structureState.hasProperty(BlockStateProperties.WATERLOGGED)) {
            structureState = structureState.setValue(BlockStateProperties.WATERLOGGED, waterlogged);
        }

        return level.setBlock(pos, structureState, Block.UPDATE_ALL);
    }

    private static class ShapeRegistry {
        private final Map<ConnectionKey, BlockyStrutLineGeometry> connectionsByKey = new HashMap<>();
        private final Map<BlockPos, PositionData> shapesByPosition = new HashMap<>();
        private final Set<BlockPos> queuedRestores = new LinkedHashSet<>();

        void registerConnection(final Level level, final BlockPos from, final Direction fromFacing, final BlockPos to, final Direction toFacing, final StrutModelType modelType) {
            final ConnectionKey key = new ConnectionKey(from, to);
            final BlockyStrutLineGeometry geometry = this.connectionsByKey.computeIfAbsent(key, $ -> new BlockyStrutLineGeometry(from, fromFacing, to, toFacing,
                    modelType.shapeSizeXPixels(), modelType.shapeSizeYPixels(), modelType.voxelShapeResolutionPixels()));

            for (final BlockPos pos : geometry.getPositions()) {
                final PositionData known = this.shapesByPosition.get(pos);
                if (known == null || !known.perConnectionShapes.containsKey(key)) {
                    final VoxelShape shape = geometry.getShapeForPosition(pos);
                    if (shape.isEmpty()) continue;

                    this.shapesByPosition.computeIfAbsent(pos, $ -> new PositionData()).add(key, shape);
                }

                if (!pos.equals(from) && !pos.equals(to) && !level.isClientSide()) {
                    placeStructureBlockIfPossible(level, pos);
                }
            }
        }

        void unregisterConnection(final Level level, final ConnectionKey key) {
            final BlockyStrutLineGeometry geometry = this.connectionsByKey.remove(key);
            if (geometry == null) return;

            for (final BlockPos pos : geometry.getPositions()) {
                final PositionData pd = this.shapesByPosition.get(pos);
                if (pd != null) {
                    pd.remove(key);
                    if (pd.perConnectionShapes.isEmpty()) {
                        this.shapesByPosition.remove(pos);
                        if (!level.isClientSide() && level.isLoaded(pos) && level.getBlockState(pos).getBlock() == StrutBlocks.GIRDER_STRUT_STRUCTURE) {
                            level.removeBlock(pos, false);
                        }
                    }
                }
            }
        }

        VoxelShape getShape(final BlockPos pos) {
            final PositionData pd = this.shapesByPosition.get(pos);
            return pd == null ? Shapes.empty() : pd.mergedShape;
        }

        VoxelShape getOutlineShape(final BlockPos pos, final CollisionContext context) {
            final PositionData pd = this.shapesByPosition.get(pos);
            return pd == null ? Shapes.empty() : pd.getOutlineShape(pos, context);
        }

        @Nullable ConnectionKey getTargetedConnection(final BlockPos pos, final Vec3 origin, final Vec3 direction) {
            final PositionData pd = this.shapesByPosition.get(pos);
            return pd == null ? null : pd.getTargetedConnection(pos, origin, direction);
        }

        Set<ConnectionKey> getConnectionsAt(final BlockPos pos) {
            final PositionData pd = this.shapesByPosition.get(pos);
            return pd == null ? Set.of() : Set.copyOf(pd.perConnectionShapes.keySet());
        }

        void removePositionData(final BlockPos pos) {
            this.shapesByPosition.remove(pos);
        }

        boolean hasPositionData(final BlockPos pos) {
            return this.shapesByPosition.containsKey(pos);
        }

        Set<BlockPos> getStructurePositionsForConnectionsAt(final BlockPos pos) {
            final PositionData positionData = this.shapesByPosition.get(pos);
            if (positionData == null) {
                return Set.of();
            }

            final Set<BlockPos> structurePositions = new LinkedHashSet<>();
            for (final ConnectionKey key : positionData.perConnectionShapes.keySet()) {
                final BlockyStrutLineGeometry geometry = this.connectionsByKey.get(key);
                if (geometry == null) {
                    continue;
                }

                for (final BlockPos connectionPos : geometry.getPositions()) {
                    if (!connectionPos.equals(key.a())
                            && !connectionPos.equals(key.b())
                            && this.shapesByPosition.containsKey(connectionPos)) {
                        structurePositions.add(connectionPos);
                    }
                }
            }
            return Set.copyOf(structurePositions);
        }

        void restoreMissingStructureBlocksAt(final Level level, final BlockPos pos) {
            for (final BlockPos structurePos : this.getStructurePositionsForConnectionsAt(pos)) {
                placeStructureBlockIfPossible(level, structurePos);
            }
        }

        void queueRestoreFromBreak(final BlockPos pos) {
            this.queuedRestores.add(new BlockPos(pos.getX(), pos.getY(), pos.getZ()));
        }

        void flushQueuedRestores(final Level level) {
            if (this.queuedRestores.isEmpty()) {
                return;
            }

            final Set<BlockPos> positionsToRestore = Set.copyOf(this.queuedRestores);
            this.queuedRestores.clear();
            for (final BlockPos pos : positionsToRestore) {
                this.restoreMissingStructureBlocksAt(level, pos);
            }
        }
    }
}
