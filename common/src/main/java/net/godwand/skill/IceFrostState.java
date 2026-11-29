package net.godwand.skill;

import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.saveddata.SavedData;

import java.util.LinkedHashMap;
import java.util.Map;

/** Persistent journal of temporary Ice Domain frost blocks so every change is restored even after save/quit or a crash. */
public final class IceFrostState extends SavedData {
    public static final String IDENTIFIER = "godwand_ice_frost";

    public static final Factory<IceFrostState> TYPE = new Factory<>(
            IceFrostState::new,
            IceFrostState::load,
            null
    );

    private final Map<Long, BlockState> entries = new LinkedHashMap<>();

    public IceFrostState() {
        super();
    }

    public static IceFrostState get(ServerLevel level) {
        return level.getDataStorage().computeIfAbsent(TYPE, IDENTIFIER);
    }

    public static IceFrostState load(CompoundTag nbt, HolderLookup.Provider lookup) {
        IceFrostState state = new IceFrostState();
        if (nbt.contains("entries", Tag.TAG_LIST)) {
            ListTag list = nbt.getList("entries", Tag.TAG_COMPOUND);
            var blocks = BuiltInRegistries.BLOCK.asLookup();
            for (int i = 0; i < list.size(); i++) {
                CompoundTag item = list.getCompound(i);
                if (!item.contains("p", Tag.TAG_LONG) || !item.contains("s", Tag.TAG_COMPOUND)) continue;
                long pos = item.getLong("p");
                BlockState original = NbtUtils.readBlockState(blocks, item.getCompound("s"));
                state.entries.put(pos, original);
            }
        }
        return state;
    }

    @Override
    public CompoundTag save(CompoundTag nbt, HolderLookup.Provider lookup) {
        ListTag list = new ListTag();
        for (var e : entries.entrySet()) {
            CompoundTag item = new CompoundTag();
            item.putLong("p", e.getKey());
            item.put("s", NbtUtils.writeBlockState(e.getValue()));
            list.add(item);
        }
        nbt.put("entries", list);
        return nbt;
    }

    public void putIfAbsent(long posLong, BlockState original) {
        if (!entries.containsKey(posLong)) {
            entries.put(posLong, original);
            setDirty();
        }
    }

    public void remove(long posLong) {
        if (entries.remove(posLong) != null) {
            setDirty();
        }
    }

    public Map<Long, BlockState> snapshotAndClear() {
        if (entries.isEmpty()) return Map.of();
        Map<Long, BlockState> copy = new LinkedHashMap<>(entries);
        entries.clear();
        setDirty();
        return copy;
    }

    public boolean isEmpty() {
        return entries.isEmpty();
    }
}
