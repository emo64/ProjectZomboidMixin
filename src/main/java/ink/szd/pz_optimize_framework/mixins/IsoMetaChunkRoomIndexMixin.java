package ink.szd.pz_optimize_framework.mixins;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Map;

import org.jetbrains.annotations.NotNull;
import org.spongepowered.asm.mixin.Debug;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import zombie.iso.IsoMetaChunk;
import zombie.iso.RoomDef;

/**
 * Optimises IsoMetaChunk#getRoomAt / #getEmptyOutsideAt.
 *
 * The original implementations linearly scan every room in the metachunk and
 * filter by {@code level == z}. During chunk loading these two methods are
 * invoked once per square per level, which turns the linear scan into a
 * O(roomsSize * squares) hotspot.
 *
 * This mixin buckets rooms by their level, so each lookup only scans the rooms
 * that share the queried level. The bucketing preserves the original iteration
 * order (the rooms array order), so the result is semantically identical:
 *   - getRoomAt keeps the reverse scan and the "userDefined returns immediately"
 *     rule.
 *   - getEmptyOutsideAt keeps the forward scan.
 *
 * The bucket index is rebuilt lazily and invalidated whenever the room array
 * changes (addRoom / removeRoom / clearRooms). If the index is ever unavailable
 * the handlers fall back to the original code (no cancellation), so the game
 * stays safe.
 */
@Debug(export = true)
@Mixin(IsoMetaChunk.class)
public abstract class IsoMetaChunkRoomIndexMixin {

    @Shadow(remap = false)
    private RoomDef[] rooms;

    @Shadow(remap = false)
    private int roomsSize;

    /**
     * Buckets of rooms keyed by level, preserving rooms-array order per bucket.
     */
    private Map<Integer, RoomDef[]> roomIndexByLevel;

    /**
     * Monotonic counter bumped whenever the room array changes.
     */
    private long roomIndexGeneration;

    /**
     * The generation the current roomIndexByLevel was built for.
     */
    private long roomIndexBuiltGeneration;

    /**
     * True once roomIndexByLevel reflects the latest rooms array.
     */
    private boolean roomIndexReady;

    @Inject(method = "getRoomAt", at = @At("HEAD"), cancellable = true, remap = false)
    private void pzOptGetRoomAt(int x, int y, int z, CallbackInfoReturnable<RoomDef> cir) {
        RoomDef[] bucket = this.getRoomBucket(z);
        if (bucket == null) {
            // Index unavailable or this level has no rooms; fall through to original.
            if (!this.roomIndexReady) {
                return;
            }
            // This level has no rooms -> original logic would also return null
            // (rooms of other levels are filtered out by level == z).
            cir.setReturnValue(null);
            cir.cancel();
            return;
        }

        RoomDef best = null;
        for (int i = bucket.length - 1; i >= 0; i--) {
            RoomDef room = bucket[i];
            if (room != null && !room.isEmptyOutside() && room.contains(x, y)) {
                if (room.userDefined) {
                    cir.setReturnValue(room);
                    cir.cancel();
                    return;
                }
                if (best == null) {
                    best = room;
                }
            }
        }

        if (best != null) {
            cir.setReturnValue(best);
            cir.cancel();
        }
    }

    @Inject(method = "getEmptyOutsideAt", at = @At("HEAD"), cancellable = true, remap = false)
    private void pzOptGetEmptyOutsideAt(int x, int y, int z, CallbackInfoReturnable<RoomDef> cir) {
        RoomDef[] bucket = this.getRoomBucket(z);
        if (bucket == null) {
            if (!this.roomIndexReady) {
                return;
            }
            cir.setReturnValue(null);
            cir.cancel();
            return;
        }

        for (int i = 0; i < bucket.length; i++) {
            RoomDef room = bucket[i];
            if (room != null && room.isEmptyOutside() && room.contains(x, y)) {
                cir.setReturnValue(room);
                cir.cancel();
                return;
            }
        }

        cir.setReturnValue(null);
        cir.cancel();
    }

    @Inject(method = "addRoom", at = @At("HEAD"), remap = false)
    private void pzOptInvalidateOnAddRoom(RoomDef room, CallbackInfo ci) {
        this.invalidateRoomIndex();
    }

    @Inject(method = "removeRoom", at = @At("HEAD"), remap = false)
    private void pzOptInvalidateOnRemoveRoom(RoomDef room, CallbackInfo ci) {
        this.invalidateRoomIndex();
    }

    @Inject(method = "clearRooms", at = @At("HEAD"), remap = false)
    private void pzOptInvalidateOnClearRooms(CallbackInfo ci) {
        this.invalidateRoomIndex();
    }

    private void invalidateRoomIndex() {
        this.roomIndexGeneration++;
        this.roomIndexReady = false;
    }

    /**
     * Returns the bucket of rooms for the given level, rebuilding the index if
     * needed. Returns null if the level has no rooms.
     */
    private RoomDef[] getRoomBucket(int z) {
        if (!this.roomIndexReady) {
            this.buildRoomIndex();
        }
        if (this.roomIndexByLevel == null) {
            return null;
        }
        return this.roomIndexByLevel.get(z);
    }

    private void buildRoomIndex() {
        this.roomIndexByLevel = null;
        this.roomIndexBuiltGeneration = this.roomIndexGeneration;
        try {
            Map<Integer, ArrayList<RoomDef>> buckets = getIntegerArrayListMap();

            Map<Integer, RoomDef[]> indexed = new HashMap<>();
            for (Map.Entry<Integer, ArrayList<RoomDef>> entry : buckets.entrySet()) {
                ArrayList<RoomDef> list = entry.getValue();
                indexed.put(entry.getKey(), list.toArray(new RoomDef[0]));
            }
            this.roomIndexByLevel = indexed;
            this.roomIndexReady = true;
        } catch (Throwable t) {
            // On any unexpected failure keep the index unavailable so the
            // original (correct) implementation is used.
            this.roomIndexByLevel = null;
            this.roomIndexReady = false;
        }
    }

    @NotNull
    private Map<Integer, ArrayList<RoomDef>> getIntegerArrayListMap() {
        Map<Integer, ArrayList<RoomDef>> buckets = new HashMap<>();
        RoomDef[] rs = this.rooms;
        int n = this.roomsSize;
        if (rs != null) {
            for (int i = 0; i < n && i < rs.length; i++) {
                RoomDef room = rs[i];
                if (room == null) {
                    continue;
                }
                ArrayList<RoomDef> bucket = buckets.computeIfAbsent(room.level, k -> new ArrayList<>());
                bucket.add(room);
            }
        }
        return buckets;
    }
}
