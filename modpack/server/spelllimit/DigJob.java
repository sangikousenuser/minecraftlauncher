package jp.taro.spelllimit;

import it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import java.lang.reflect.Method;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerChunkCache;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ThreadedLevelLightEngine;
import net.minecraft.server.level.TicketType;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.common.util.FakePlayerFactory;
import net.minecraftforge.event.level.BlockEvent;

/**
 * One Spectral Hammer being dug over many ticks. It takes what the spell takes: the "mineable" blocks
 * inside the box that connect to the block that was hit. The search goes 16x16x16 section by section,
 * so chunk lookups are rare and clients get a few big updates instead of many small ones.
 */
final class DigJob {
    private static final TagKey<Block> MINEABLE = TagKey.m_203882_(Registries.f_256747_,
            new ResourceLocation("irons_spellbooks", "spectral_hammer_mineable"));
    private static final Direction[] SIDES = Direction.values();
    private static final int TICKET_TICKS = 600;
    /** Keeps the chunks being dug loaded; expires by itself. */
    private static final TicketType<ChunkPos> TICKET = TicketType.m_9465_("spelllimit",
            (a, b) -> Long.compare(a.m_45588_(), b.m_45588_()), TICKET_TICKS);
    private static final int DROP_INTERVAL = 100;
    /** Break effects sent per tick; the spell itself sends one for every fifth block. */
    private static final int EFFECTS_PER_TICK = 4;
    /** Pause while the light engine has this many dug sections still to work through. */
    private static final int MAX_LIGHT_BACKLOG = 48;

    /** The part of the search inside one chunk section; cells are packed as y << 8 | z << 4 | x. */
    private static final class Section {
        final int x, y, z;
        final long[] seen = new long[64];
        short[] stack = new short[64];
        int size;
        boolean queued;

        Section(int x, int y, int z) {
            this.x = x;
            this.y = y;
            this.z = z;
        }

        void push(int cell) {
            long bit = 1L << cell;
            if ((seen[cell >> 6] & bit) == 0) {
                seen[cell >> 6] |= bit;
                if (size == stack.length) {
                    stack = Arrays.copyOf(stack, size * 2);
                }
                stack[size++] = (short) cell;
            }
        }
    }

    final int startTick;
    private final ServerLevel level;
    private final Player owner;
    private final BlockPos origin;
    private final BlockPos dropPos;
    private final int minX, maxX, minY, maxY, minZ, maxZ;

    private final Long2ObjectOpenHashMap<Section> sections = new Long2ObjectOpenHashMap<>();
    private final ArrayDeque<Section> queue = new ArrayDeque<>();
    private final Long2IntOpenHashMap tickets = new Long2IntOpenHashMap();
    private final Map<Item, List<Drop>> drops = new HashMap<>();
    private final AtomicInteger lightBacklog = new AtomicInteger();
    private final BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
    private long dug;
    private int effects;
    private int nextDrop;
    private int beganTick;

    /** Everything of one kind that was dug, and the item entity it was last added to. */
    private static final class Drop {
        final ItemStack kind;
        long count;
        ItemEntity entity;

        Drop(ItemStack kind) {
            this.kind = kind;
        }
    }

    DigJob(ServerLevel level, Player owner, BlockHitResult hit, BlockPos dropPos, int radius, int depth, int startTick) {
        this.level = level;
        this.owner = owner != null ? owner : FakePlayerFactory.getMinecraft(level);
        this.origin = hit.m_82425_().m_7949_();
        this.dropPos = dropPos;
        this.startTick = startTick;
        // Radius in every direction, except along the hit axis: from the hit face inwards by depth.
        int[] min = {origin.m_123341_() - radius, origin.m_123342_() - radius, origin.m_123343_() - radius};
        int[] max = {origin.m_123341_() + radius, origin.m_123342_() + radius, origin.m_123343_() + radius};
        Direction face = hit.m_82434_();
        int axis = face.m_122434_().ordinal();
        int at = min[axis] + radius;
        boolean positive = face.m_122421_() == Direction.AxisDirection.POSITIVE;
        min[axis] = positive ? at - depth : at;
        max[axis] = positive ? at : at + depth;
        minX = min[0];
        maxX = max[0];
        minY = Math.max(min[1], level.m_141937_());
        maxY = Math.min(max[1], level.m_151558_() - 1);
        minZ = min[2];
        maxZ = max[2];
    }

    boolean isOwnedBy(Player player) {
        return owner.m_20148_().equals(player.m_20148_());
    }

    /** Called when the hammer lands. Returns false if there is nothing to dig, as in the spell. */
    boolean start() {
        if (!level.m_8055_(origin).m_204336_(MINEABLE)) {
            return false;
        }
        beganTick = startTick;
        nextDrop = startTick + DROP_INTERVAL;
        push(origin.m_123341_(), origin.m_123342_(), origin.m_123343_());
        return true;
    }

    /** Digs until the deadline. Returns true when everything is done. */
    boolean tick(int now, long deadline) {
        effects = EFFECTS_PER_TICK;
        keepLoaded(dropPos.m_123341_() >> 4, dropPos.m_123343_() >> 4, now);
        int waiting = 0;
        while (waiting < queue.size() && lightBacklog.get() < MAX_LIGHT_BACKLOG && System.nanoTime() < deadline) {
            Section section = queue.poll();
            LevelChunk chunk = loadedChunk(section.x, section.z, now);
            if (chunk == null) {
                queue.add(section); // its chunk is on the way
                waiting++;
                continue;
            }
            waiting = 0;
            if (dig(section, chunk, deadline)) {
                section.queued = false;
                section.stack = new short[4];
            } else {
                queue.addFirst(section);
            }
            probeLight(section);
        }
        if (now >= nextDrop) {
            nextDrop = now + DROP_INTERVAL;
            dropItems();
            owner.m_5661_(Component.m_237113_(String.format("Spectral Hammer: %,d", dug)), true);
        }
        return queue.isEmpty();
    }

    void finish(String why) {
        dropItems();
        owner.m_5661_(Component.m_237113_(String.format("Spectral Hammer: %,d (%s)", dug, why)), true);
        SpellLimit.LOG.info("Spectral Hammer at {} {}: {} blocks in {} ticks", origin, why, dug,
                level.m_7654_().m_129921_() - beganTick);
    }

    /** The chunk, once it and its four neighbours are loaded; asks for them otherwise. */
    private LevelChunk loadedChunk(int x, int z, int now) {
        keepLoaded(x, z, now);
        ServerChunkCache chunks = level.m_7726_();
        if (chunks.m_7131_(x - 1, z) == null || chunks.m_7131_(x + 1, z) == null
                || chunks.m_7131_(x, z - 1) == null || chunks.m_7131_(x, z + 1) == null) {
            return null;
        }
        return chunks.m_7131_(x, z);
    }

    private void keepLoaded(int x, int z, int now) {
        long key = ChunkPos.m_45589_(x, z);
        if (!tickets.containsKey(key) || now - tickets.get(key) > TICKET_TICKS / 2) {
            tickets.put(key, now);
            ChunkPos pos = new ChunkPos(x, z);
            level.m_7726_().m_8387_(TICKET, pos, 1, pos);
        }
    }

    private void push(int x, int y, int z) {
        if (x < minX || x > maxX || y < minY || y > maxY || z < minZ || z > maxZ) {
            return;
        }
        int sx = x >> 4, sy = y >> 4, sz = z >> 4;
        long key = BlockPos.m_121882_(sx, sy, sz);
        Section section = sections.get(key);
        if (section == null) {
            sections.put(key, section = new Section(sx, sy, sz));
        }
        section.push((y & 15) << 8 | (z & 15) << 4 | x & 15);
        if (section.size > 0 && !section.queued) {
            section.queued = true;
            queue.add(section);
        }
    }

    /** Returns true when the section has nothing left to visit, false when time ran out. */
    private boolean dig(Section section, LevelChunk chunk, long deadline) {
        LevelChunkSection blocks = chunk.m_183278_(chunk.m_151566_(section.y));
        int baseX = section.x << 4, baseY = section.y << 4, baseZ = section.z << 4;
        for (int n = 1; section.size > 0; n++) {
            if ((n & 31) == 0 && System.nanoTime() >= deadline) {
                return false;
            }
            int cell = section.stack[--section.size];
            int cx = cell & 15, cy = cell >> 8, cz = cell >> 4 & 15;
            BlockState state = blocks.m_62982_(cx, cy, cz);
            if (!state.m_204336_(MINEABLE)) {
                continue;
            }
            int x = baseX + cx, y = baseY + cy, z = baseZ + cz;
            BlockPos pos = new BlockPos(x, y, z);
            boolean broken = dig(chunk, pos, state);
            for (Direction side : SIDES) {
                int nx = cx + side.m_122429_(), ny = cy + side.m_122430_(), nz = cz + side.m_122431_();
                BlockState next;
                if (((nx | ny | nz) & ~15) == 0) {
                    next = blocks.m_62982_(nx, ny, nz);
                } else {
                    next = level.m_8055_(cursor.m_122178_(baseX + nx, baseY + ny, baseZ + nz));
                }
                if (next.m_60795_()) {
                    continue;
                }
                nx += baseX;
                ny += baseY;
                nz += baseZ;
                if (nx >= minX && nx <= maxX && ny >= minY && ny <= maxY && nz >= minZ && nz <= maxZ
                        && next.m_204336_(MINEABLE)) {
                    push(nx, ny, nz);
                } else if (broken) {
                    // Only what stays behind needs to know: water flows in, torches fall off, and so on.
                    BlockPos neighbour = new BlockPos(nx, ny, nz);
                    level.m_213683_(side.m_122424_(), level.m_8055_(pos), neighbour, pos, 3, 512);
                    level.m_46586_(neighbour, state.m_60734_(), pos);
                }
            }
        }
        return true;
    }

    /** Breaks one block and keeps its drops. Returns false if something, such as a claim, forbids it. */
    private boolean dig(LevelChunk chunk, BlockPos pos, BlockState state) {
        if (MinecraftForge.EVENT_BUS.post(new BlockEvent.BreakEvent(level, pos, state, owner))) {
            return false;
        }
        if (chunk.m_6978_(pos, state.m_60819_().m_76188_(), false) == null) {
            return false;
        }
        level.m_7726_().m_8450_(pos);
        if (effects > 0 && dug % 5 == 0) {
            effects--;
            level.m_46796_(2001, pos, Block.m_49956_(state));
        }
        dug++;
        for (ItemStack stack : Block.m_49869_(state, level, pos, null)) {
            collect(stack);
        }
        state.m_222967_(level, pos, ItemStack.f_41583_, true);
        return true;
    }

    private void collect(ItemStack stack) {
        if (stack.m_41619_()) {
            return;
        }
        List<Drop> kinds = drops.computeIfAbsent(stack.m_41720_(), item -> new ArrayList<>(1));
        for (Drop drop : kinds) {
            if (ItemStack.m_150942_(drop.kind, stack)) {
                drop.count += stack.m_41613_();
                return;
            }
        }
        Drop drop = new Drop(stack.m_41777_());
        drop.count = stack.m_41613_();
        kinds.add(drop);
    }

    /** Puts what was dug where the spell would, as one item entity per kind instead of thousands. */
    private void dropItems() {
        for (List<Drop> kinds : drops.values()) {
            for (Drop drop : kinds) {
                if (drop.count == 0) {
                    continue;
                }
                ItemEntity entity = drop.entity;
                boolean add = entity != null && !entity.m_213877_() && entity.m_32059_() < 1200;
                long total = drop.count + (add ? entity.m_32055_().m_41613_() : 0);
                ItemStack stack = drop.kind.m_255036_((int) Math.min(total, 1_000_000_000L));
                if (add) {
                    entity.m_32045_(stack);
                } else {
                    entity = new ItemEntity(level, dropPos.m_123341_() + 0.5, dropPos.m_123342_() + 0.5,
                            dropPos.m_123343_() + 0.5, stack, 0, 0.1, 0);
                    entity.m_32060_();
                    level.m_7967_(entity);
                    drop.entity = entity;
                }
                drop.count = 0;
            }
        }
    }

    private static Method lightTask;
    private static Object lightTaskType;

    static {
        try {
            for (Method method : ThreadedLevelLightEngine.class.getDeclaredMethods()) {
                if (method.getName().equals("m_9312_")) {
                    method.setAccessible(true);
                    lightTaskType = method.getParameterTypes()[2].getEnumConstants()[0];
                    lightTask = method;
                }
            }
        } catch (RuntimeException e) {
            lightTask = null;
        }
        if (lightTask == null) {
            SpellLimit.LOG.warn("Cannot follow the light engine; digging will not wait for it");
        }
    }

    /** Queues a marker behind the section's light updates, so that tick() can see how far they are. */
    private void probeLight(Section section) {
        if (lightTask == null) {
            return;
        }
        lightBacklog.incrementAndGet();
        try {
            lightTask.invoke(level.m_7726_().m_7827_(), section.x, section.z, lightTaskType,
                    (Runnable) lightBacklog::decrementAndGet);
        } catch (ReflectiveOperationException e) {
            lightBacklog.decrementAndGet();
            lightTask = null;
            SpellLimit.LOG.warn("Cannot follow the light engine; digging will not wait for it", e);
        }
    }
}
