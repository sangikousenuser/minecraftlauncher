package jp.taro.spelllimit;

import it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongArrayList;
import it.unimi.dsi.fastutil.objects.Reference2ByteOpenHashMap;
import it.unimi.dsi.fastutil.objects.Reference2IntOpenHashMap;
import it.unimi.dsi.fastutil.objects.Reference2ObjectOpenHashMap;
import java.lang.reflect.Method;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.SectionPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerBossEvent;
import net.minecraft.server.level.ServerChunkCache;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.ThreadedLevelLightEngine;
import net.minecraft.server.level.TicketType;
import net.minecraft.tags.TagKey;
import net.minecraft.world.BossEvent;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.lighting.ChunkSkyLightSources;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.common.util.FakePlayerFactory;
import net.minecraftforge.event.level.BlockEvent;

/**
 * One Spectral Hammer being dug over many ticks. It takes what the spell takes: the "mineable" blocks
 * inside the box that connect to the block that was hit.
 *
 * The search goes chunk column by chunk column, and several columns are dug at once: the server thread
 * hands them out and waits, so nothing else touches the world meanwhile. A worker only ever reads and
 * writes the one column it was given. Whatever concerns anything else (the column next door, block
 * updates, loot, events) it writes down, and the server thread does it afterwards in {@link #merge}.
 */
final class DigJob {
    private static final TagKey<Block> MINEABLE = TagKey.m_203882_(Registries.f_256747_,
            new ResourceLocation("irons_spellbooks", "spectral_hammer_mineable"));
    /** In the order down, up, then the four horizontal ones. */
    private static final Direction[] SIDES = Direction.values();
    private static final BlockState AIR = Blocks.f_50016_.m_49966_();
    private static final int TICKET_TICKS = 600;
    /** Keeps the chunks being dug loaded; expires by itself. */
    private static final TicketType<ChunkPos> TICKET = TicketType.m_9465_("spelllimit",
            (a, b) -> Long.compare(a.m_45588_(), b.m_45588_()), TICKET_TICKS);
    private static final int DROP_INTERVAL = 100;
    private static final int BAR_INTERVAL = 20;
    /** Break effects sent per tick; the spell itself sends one for every fifth block. */
    private static final int EFFECTS_PER_TICK = 4;
    /** Loot is rolled this often per kind of block and tick, and scaled to the number dug. */
    private static final int LOOT_ROLLS = 32;
    /** Pause while the light engine has this many blocks still to look at. */
    private static final int MAX_LIGHT_BACKLOG = 100_000;
    /** A worker moves on to another column after this many blocks, so that all of them finish together. */
    private static final int BLOCKS_PER_TURN = 8192;
    /** Liquids next to the hole are let go this many per tick once the digging is done. */
    private static final int LIQUIDS_PER_TICK = 400;

    /** The part of the search inside one chunk section; cells are packed as y << 8 | z << 4 | x. */
    private static final class Section {
        final long[] seen = new long[64];
        /** Dug in the current turn. */
        final long[] fresh = new long[64];
        short[] stack = new short[64];
        int size;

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

        boolean isFresh(int cell) {
            return (fresh[cell >> 6] & 1L << cell) != 0;
        }
    }

    /** The part of the search inside one chunk, and what its worker leaves for the server thread. */
    private final class Column {
        final int x, z;
        final Section[] sections = new Section[(maxY >> 4) - (minY >> 4) + 1];
        /** Cells of this column that its neighbours reached: position, side; position, side; ... */
        final List<LongArrayList> inbox = new ArrayList<>(4);
        boolean queued;
        /** Null until the break event was asked; false if every block has to ask for itself. */
        Boolean allowed;
        LevelChunk chunk;

        boolean counted;
        long mineable;
        boolean done;
        int dug;
        final LongArrayList[] outbox = new LongArrayList[4];
        final LongArrayList updates = new LongArrayList();
        final LongArrayList liquids = new LongArrayList();
        final LongArrayList special = new LongArrayList();
        /** Dug blocks from where light can spread into the hole. */
        final LongArrayList lit = new LongArrayList();
        final Reference2IntOpenHashMap<BlockState> broken = new Reference2IntOpenHashMap<>();
        long samplePos;

        Column(int x, int z) {
            this.x = x;
            this.z = z;
        }

        void push(int px, int y, int pz) {
            int index = (y >> 4) - (minY >> 4);
            Section section = sections[index];
            if (section == null) {
                sections[index] = section = new Section();
            }
            section.push((y & 15) << 8 | (pz & 15) << 4 | px & 15);
        }
    }

    final int startTick;
    private final ServerLevel level;
    private final Player owner;
    private final BlockPos origin;
    private final BlockPos dropPos;
    private final int radius;
    private final int minX, maxX, minY, maxY, minZ, maxZ;

    private final Long2ObjectOpenHashMap<Column> columns = new Long2ObjectOpenHashMap<>();
    private final ArrayDeque<Column> queue = new ArrayDeque<>();
    private final Long2IntOpenHashMap tickets = new Long2IntOpenHashMap();
    private final ArrayDeque<LongArrayList> liquids = new ArrayDeque<>();
    /** This tick's blocks: how many of each, and where one of them was. */
    private final Reference2ObjectOpenHashMap<BlockState, long[]> broken = new Reference2ObjectOpenHashMap<>();
    private final Map<Item, List<Drop>> drops = new HashMap<>();
    private final AtomicInteger lightBacklog = new AtomicInteger();
    private final ServerBossEvent bar;
    private long dug;
    private long mineable;
    private long countedArea;
    private float progress;
    private int effects;
    private int nextDrop;
    private int nextBar;
    private int beganTick;
    private boolean draining;
    /** Where the time went, for the log: in the workers, in merge(), and ticks cut short by the light engine. */
    private long digNanos, mergeNanos;
    private int lightWaits;

    /** Everything of one kind that was dug, and the item entity it was last added to. */
    private static final class Drop {
        final ItemStack kind;
        long count;
        long total;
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
        this.radius = radius;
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
        bar = new ServerBossEvent(Component.m_237113_("Spectral Hammer"), BossEvent.BossBarColor.PURPLE,
                BossEvent.BossBarOverlay.PROGRESS);
        bar.m_142711_(0);
    }

    boolean isOwnedBy(Player player) {
        return owner.m_20148_().equals(player.m_20148_());
    }

    boolean isDigging() {
        return !draining;
    }

    /** Called when the hammer lands. Returns false if there is nothing to dig, as in the spell. */
    boolean start() {
        if (!level.m_8055_(origin).m_204336_(MINEABLE)) {
            return false;
        }
        beganTick = startTick;
        nextDrop = startTick + DROP_INTERVAL;
        nextBar = startTick + BAR_INTERVAL;
        Column column = column(origin.m_123341_() >> 4, origin.m_123343_() >> 4);
        column.push(origin.m_123341_(), origin.m_123342_(), origin.m_123343_());
        enqueue(column);
        return true;
    }

    /** Works until the deadline. Returns true when everything is done. */
    boolean tick(int now, long tickStart, long deadline) {
        if (draining) {
            return drain(now, System.nanoTime() - tickStart < 25_000_000L ? LIQUIDS_PER_TICK : 0);
        }
        effects = EFFECTS_PER_TICK;
        keepLoaded(dropPos.m_123341_() >> 4, dropPos.m_123343_() >> 4, now);
        while (!queue.isEmpty() && lightBacklog.get() < MAX_LIGHT_BACKLOG && System.nanoTime() < deadline) {
            List<Column> turn = nextColumns(now);
            if (turn.isEmpty()) {
                break;
            }
            List<Runnable> work = new ArrayList<>();
            for (Column column : turn) {
                if (column.allowed) {
                    work.add(() -> dig(column, deadline));
                }
            }
            long t0 = System.nanoTime();
            SpellLimit.runAll(level, work);
            long t1 = System.nanoTime();
            for (Column column : turn) {
                if (!column.allowed) {
                    dig(column, deadline);
                }
                merge(column);
            }
            digNanos += t1 - t0;
            mergeNanos += System.nanoTime() - t1;
        }
        if (lightBacklog.get() >= MAX_LIGHT_BACKLOG) {
            lightWaits++;
        }
        rollLoot();
        if (now >= nextDrop) {
            nextDrop = now + DROP_INTERVAL;
            dropItems();
        }
        if (now >= nextBar) {
            nextBar = now + BAR_INTERVAL;
            updateBar(now);
        }
        if (queue.isEmpty()) {
            finish("finished");
        }
        return false;
    }

    /** The next columns whose chunks are loaded: more than workers, as some have little to do. */
    private List<Column> nextColumns(int now) {
        List<Column> turn = new ArrayList<>();
        int wanted = SpellLimit.parallel * 3;
        for (int left = queue.size(); left > 0 && turn.size() < wanted; left--) {
            Column column = queue.poll();
            column.chunk = loadedChunk(column.x, column.z, now);
            if (column.chunk == null) {
                queue.add(column); // on its way
                continue;
            }
            if (column.allowed == null) {
                column.allowed = ask(column);
            }
            turn.add(column);
        }
        return turn;
    }

    /** Ends the digging: hands out the items. The liquids around the hole follow in the next ticks. */
    void finish(String why) {
        draining = true;
        queue.clear();
        columns.clear();
        dropItems();
        bar.m_7706_();
        owner.m_5661_(Component.m_237113_(String.format("Spectral Hammer: %,d (%s)", dug, why)), true);
        SpellLimit.LOG.info("Spectral Hammer at {} {}: {} blocks in {} ticks ({} ms digging, {} ms after it, {} ticks waiting for light)",
                origin, why, dug, level.m_7654_().m_129921_() - beganTick, digNanos / 1_000_000, mergeNanos / 1_000_000,
                lightWaits);
    }

    /** For the server stopping: the liquids' scheduled ticks are saved with their chunks. */
    void finishNow(String why) {
        if (!draining) {
            finish(why);
        }
        drain(level.m_7654_().m_129921_(), Integer.MAX_VALUE);
    }

    /** Wakes up the liquids around the hole. While it still grows they would flow all over again each time. */
    private boolean drain(int now, int budget) {
        for (int tries = liquids.size(); tries > 0 && budget > 0; tries--) {
            LongArrayList cells = liquids.poll();
            BlockPos first = BlockPos.m_122022_(cells.getLong(0));
            if (loadedChunk(first.m_123341_() >> 4, first.m_123343_() >> 4, now) == null) {
                liquids.add(cells);
                continue;
            }
            while (!cells.isEmpty() && budget-- > 0) {
                BlockPos pos = BlockPos.m_122022_(cells.removeLong(cells.size() - 1));
                level.m_46586_(pos, Blocks.f_50016_, pos);
            }
            if (!cells.isEmpty()) {
                liquids.addFirst(cells);
            }
        }
        return liquids.isEmpty();
    }

    private Column column(int x, int z) {
        long key = ChunkPos.m_45589_(x, z);
        Column column = columns.get(key);
        if (column == null) {
            columns.put(key, column = new Column(x, z));
        }
        return column;
    }

    private void enqueue(Column column) {
        if (!column.queued) {
            column.queued = true;
            queue.add(column);
        }
    }

    /** The chunk, once it and its four neighbours are loaded; asks for them otherwise. */
    private LevelChunk loadedChunk(int x, int z, int now) {
        keepLoaded(x, z, now);
        keepLoaded(x - 1, z, now);
        keepLoaded(x + 1, z, now);
        keepLoaded(x, z - 1, now);
        keepLoaded(x, z + 1, now);
        ServerChunkCache chunks = level.m_7726_();
        if (chunks.m_7131_(x - 1, z) == null || chunks.m_7131_(x + 1, z) == null
                || chunks.m_7131_(x, z - 1) == null || chunks.m_7131_(x, z + 1) == null) {
            return null;
        }
        return chunks.m_7131_(x, z);
    }

    /**
     * Loaded only, not ticking: away from players the liquids, leaves and items of a big hole would take most
     * of every tick. What they had to do is saved with the chunk and goes on when somebody comes near.
     */
    private void keepLoaded(int x, int z, int now) {
        long key = ChunkPos.m_45589_(x, z);
        if (!tickets.containsKey(key) || now - tickets.get(key) > TICKET_TICKS / 2) {
            tickets.put(key, now);
            ChunkPos pos = new ChunkPos(x, z);
            level.m_7726_().m_8387_(TICKET, pos, 0, pos);
        }
    }

    /**
     * Posts one break event for the whole column: claims go by chunk, and with many gems equipped one
     * event takes longer than breaking a hundred blocks. If it is refused, each block asks for itself.
     */
    private boolean ask(Column column) {
        BlockPos pos = new BlockPos(middle(column.x, minX, maxX), origin.m_123342_(), middle(column.z, minZ, maxZ));
        return !MinecraftForge.EVENT_BUS.post(
                new BlockEvent.BreakEvent(level, pos, Blocks.f_50069_.m_49966_(), owner));
    }

    /** The middle of the chunk, moved into the box if it is outside. */
    private static int middle(int chunk, int min, int max) {
        return Math.max(min, Math.min(max, (chunk << 4) + 8));
    }

    private static final byte KNOWN = 1, CAN_MINE = 2, SPECIAL = 4, LIQUID = 8, LISTENS = 16, DARK = 32;
    private static final Map<Class<?>, Byte> OVERRIDES = new ConcurrentHashMap<>();

    /** What matters about a block here; only cached for one turn because tags can be reloaded. */
    private static byte look(Reference2ByteOpenHashMap<BlockState> cache, BlockState state) {
        byte flags = cache.getByte(state);
        if (flags == 0) {
            byte own = OVERRIDES.computeIfAbsent(state.m_60734_().getClass(), DigJob::overrides);
            flags = (byte) (KNOWN | own & LISTENS);
            if (state.m_204336_(MINEABLE)) {
                flags |= CAN_MINE;
                if ((own & SPECIAL) != 0 || state.m_155947_() || !state.m_60819_().m_76178_()) {
                    flags |= SPECIAL;
                }
            }
            if (state.m_60734_() instanceof LiquidBlock) {
                flags |= LIQUID;
            }
            if (isDark(state)) {
                flags |= DARK;
            }
            cache.put(state, flags);
        }
        return flags;
    }

    /** Whether no light passes through the block or comes from it. */
    private static boolean isDark(BlockState state) {
        try {
            return state.m_60815_() && !state.m_60787_() && state.m_60791_() == 0
                    && state.m_60739_(EmptyBlockGetter.INSTANCE, BlockPos.f_121853_) >= 15;
        } catch (RuntimeException e) {
            return false; // it wants to know its surroundings
        }
    }

    /** SPECIAL: does something when removed. LISTENS: reacts to changes next to it. Most blocks do neither. */
    private static byte overrides(Class<?> block) {
        try {
            byte flags = 0;
            if (block.getMethod("m_6810_", BlockState.class, Level.class, BlockPos.class, BlockState.class,
                    boolean.class).getDeclaringClass() != BlockBehaviour.class) {
                flags |= SPECIAL;
            }
            if (block.getMethod("m_7417_", BlockState.class, Direction.class, BlockState.class, LevelAccessor.class,
                    BlockPos.class, BlockPos.class).getDeclaringClass() != BlockBehaviour.class
                    || block.getMethod("m_6861_", BlockState.class, Level.class, BlockPos.class, Block.class,
                    BlockPos.class, boolean.class).getDeclaringClass() != BlockBehaviour.class) {
                flags |= LISTENS;
            }
            return flags;
        } catch (ReflectiveOperationException | LinkageError e) {
            return SPECIAL | LISTENS;
        }
    }

    /** A worker's turn at one column. Touches nothing but the column and its chunk. */
    private void dig(Column column, long deadline) {
        LevelChunk chunk = column.chunk;
        boolean[] empty = new boolean[column.sections.length];
        for (int i = 0; i < empty.length; i++) {
            empty[i] = chunk.m_183278_(chunk.m_151566_((minY >> 4) + i)).m_188008_();
        }
        search(column, deadline);
        if (column.dug > 0) {
            chunk.m_8092_(true);
        }
        // Light goes last: it is worked out on another thread, which must find the whole turn's hole.
        ThreadedLevelLightEngine light = level.m_7726_().m_7827_();
        for (int i = 0; i < empty.length; i++) {
            if (column.sections[i] != null) {
                Arrays.fill(column.sections[i].fresh, 0);
            }
            if (!empty[i] && chunk.m_183278_(chunk.m_151566_((minY >> 4) + i)).m_188008_()) {
                light.m_6191_(SectionPos.m_123173_(column.x, (minY >> 4) + i, column.z), true);
            }
        }
        BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
        for (int i = 0; i < column.lit.size(); i++) {
            light.m_7174_(cursor.m_122188_(column.lit.getLong(i)));
        }
    }

    /** Digs and searches on until the column is done or the turn is over. */
    private void search(Column column, long deadline) {
        Reference2ByteOpenHashMap<BlockState> cache = new Reference2ByteOpenHashMap<>();
        LevelChunk chunk = column.chunk;
        ServerChunkCache chunks = level.m_7726_();
        BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
        if (!column.counted) {
            column.mineable = count(column, cache);
        }
        for (LongArrayList cells : column.inbox) {
            for (int i = 0; i < cells.size(); i += 2) {
                cursor.m_122188_(cells.getLong(i));
                BlockState state = chunk.m_8055_(cursor);
                int side = (int) cells.getLong(i + 1);
                if (side >= 0 && (look(cache, state) & DARK) == 0) {
                    Direction to = SIDES[side];
                    column.lit.add(BlockPos.m_121882_(cursor.m_123341_() - to.m_122429_(), cursor.m_123342_(),
                            cursor.m_123343_() - to.m_122431_()));
                }
                reach(column, cache, state, cursor.m_123341_(), cursor.m_123342_(), cursor.m_123343_(), side);
            }
        }
        column.inbox.clear();
        column.done = false;
        Heightmap[] heights = {chunk.m_6005_(Heightmap.Types.MOTION_BLOCKING),
                chunk.m_6005_(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES), chunk.m_6005_(Heightmap.Types.OCEAN_FLOOR),
                chunk.m_6005_(Heightmap.Types.WORLD_SURFACE)};
        ChunkSkyLightSources sky = chunk.m_284400_();
        int baseX = column.x << 4, baseZ = column.z << 4;
        boolean again = true;
        while (again) {
            again = false;
            for (int index = column.sections.length - 1; index >= 0; index--) {
                Section section = column.sections[index];
                if (section == null || section.size == 0) {
                    continue;
                }
                again = true;
                int sectionY = (minY >> 4) + index;
                LevelChunkSection blocks = chunk.m_183278_(chunk.m_151566_(sectionY));
                while (section.size > 0) {
                    if ((column.dug & 63) == 63 && (column.dug > BLOCKS_PER_TURN || System.nanoTime() >= deadline)) {
                        return;
                    }
                    int cell = section.stack[--section.size];
                    int cx = cell & 15, cy = cell >> 8, cz = cell >> 4 & 15;
                    BlockState state = blocks.m_62982_(cx, cy, cz);
                    byte flags = look(cache, state);
                    if ((flags & CAN_MINE) == 0) {
                        continue;
                    }
                    int x = baseX + cx, y = (sectionY << 4) + cy, z = baseZ + cz;
                    BlockPos pos = new BlockPos(x, y, z);
                    boolean gone = true;
                    boolean lit = false;
                    if ((flags & SPECIAL) != 0) {
                        column.special.add(pos.m_121878_());
                    } else if (column.allowed || !MinecraftForge.EVENT_BUS.post(
                            new BlockEvent.BreakEvent(level, pos, state, owner))) {
                        // What LevelChunk.setBlockState does for a plain block, but for the light, which would
                        // look at every single block of the inside.
                        blocks.m_62986_(cx, cy, cz, AIR);
                        for (Heightmap height : heights) {
                            height.m_64249_(cx, y, cz, AIR);
                        }
                        section.fresh[cell >> 6] |= 1L << cell;
                        lit = sky.m_284521_(chunk, cx, y, cz) | (flags & DARK) == 0;
                        chunks.m_8450_(pos);
                        column.broken.addTo(state, 1);
                        column.samplePos = pos.m_121878_();
                    } else {
                        gone = false;
                    }
                    column.dug++;
                    for (int side = 0; side < 6; side++) {
                        Direction to = SIDES[side];
                        int nx = cx + to.m_122429_(), ny = y + to.m_122430_(), nz = cz + to.m_122431_();
                        if (((nx | nz) & ~15) != 0) {
                            LongArrayList out = column.outbox[side - 2];
                            if (out == null) {
                                column.outbox[side - 2] = out = new LongArrayList();
                            }
                            out.add(BlockPos.m_121882_(baseX + nx, ny, baseZ + nz));
                            out.add(gone ? side : -1);
                            continue;
                        }
                        BlockState next = ny >> 4 == sectionY ? blocks.m_62982_(nx, ny & 15, nz)
                                : chunk.m_8055_(cursor.m_122178_(baseX + nx, ny, baseZ + nz));
                        if (!lit && (look(cache, next) & DARK) == 0 && !(next.m_60795_() && isFresh(column, nx, ny, nz))) {
                            lit = true;
                        }
                        reach(column, cache, next, baseX + nx, ny, baseZ + nz, gone ? side : -1);
                    }
                    if (lit && gone && (flags & SPECIAL) == 0) {
                        column.lit.add(pos.m_121878_());
                    }
                }
            }
        }
        column.done = true;
    }

    private boolean isFresh(Column column, int x, int y, int z) {
        int index = (y >> 4) - (minY >> 4);
        return index >= 0 && index < column.sections.length && column.sections[index] != null
                && column.sections[index].isFresh((y & 15) << 8 | z << 4 | x);
    }

    /** The search arrives at a cell of the column, going towards side; -1 if the last block stayed. */
    private void reach(Column column, Reference2ByteOpenHashMap<BlockState> cache, BlockState state, int x, int y, int z,
            int side) {
        if (state.m_60795_()) {
            return;
        }
        byte flags = look(cache, state);
        if ((flags & CAN_MINE) != 0 && x >= minX && x <= maxX && y >= minY && y <= maxY && z >= minZ && z <= maxZ) {
            column.push(x, y, z);
        } else if (side >= 0 && (flags & LIQUID) != 0) {
            column.liquids.add(BlockPos.m_121882_(x, y, z));
        } else if (side >= 0 && (flags & LISTENS) != 0) {
            column.updates.add(BlockPos.m_121882_(x, y, z));
            column.updates.add(side);
        }
    }

    /** How many blocks of the column could be dug, for the progress bar. */
    private long count(Column column, Reference2ByteOpenHashMap<BlockState> cache) {
        int x0 = Math.max(minX, column.x << 4), x1 = Math.min(maxX, (column.x << 4) + 15);
        int z0 = Math.max(minZ, column.z << 4), z1 = Math.min(maxZ, (column.z << 4) + 15);
        if (x0 > x1 || z0 > z1) {
            return 0;
        }
        long[] sum = {0};
        for (int sy = minY >> 4; sy <= maxY >> 4; sy++) {
            LevelChunkSection blocks = column.chunk.m_183278_(column.chunk.m_151566_(sy));
            if (blocks.m_188008_()) {
                continue;
            }
            int y0 = Math.max(minY, sy << 4), y1 = Math.min(maxY, (sy << 4) + 15);
            if (x1 - x0 == 15 && z1 - z0 == 15 && y1 - y0 == 15) {
                blocks.m_63019_().m_63099_((state, n) -> sum[0] += (look(cache, state) & CAN_MINE) != 0 ? n : 0);
                continue;
            }
            for (int y = y0; y <= y1; y++) {
                for (int z = z0; z <= z1; z++) {
                    for (int x = x0; x <= x1; x++) {
                        sum[0] += (look(cache, blocks.m_62982_(x & 15, y & 15, z & 15)) & CAN_MINE) != 0 ? 1 : 0;
                    }
                }
            }
        }
        return sum[0];
    }

    /** Back on the server thread: does what the column's worker wrote down. */
    private void merge(Column column) {
        if (!column.counted) {
            column.counted = true;
            mineable += column.mineable;
            countedArea += Math.max(0, Math.min(maxX, (column.x << 4) + 15) - Math.max(minX, column.x << 4) + 1L)
                    * Math.max(0, Math.min(maxZ, (column.z << 4) + 15) - Math.max(minZ, column.z << 4) + 1L);
        }
        column.chunk = null;
        for (int i = 0; i < 4; i++) {
            LongArrayList out = column.outbox[i];
            if (out != null) {
                column.outbox[i] = null;
                Direction side = SIDES[i + 2];
                Column next = column(column.x + side.m_122429_(), column.z + side.m_122431_());
                next.inbox.add(out);
                enqueue(next);
            }
        }
        int total = 0;
        for (var entry : column.broken.reference2IntEntrySet()) {
            total += entry.getIntValue();
            addBroken(entry.getKey(), entry.getIntValue(), column.samplePos);
        }
        if (!column.lit.isEmpty()) {
            probeLight(column, column.lit.size());
            column.lit.clear();
        }
        if (total > 0) {
            if (effects > 0) {
                effects--;
                level.m_46796_(2001, BlockPos.m_122022_(column.samplePos),
                        Block.m_49956_(column.broken.keySet().iterator().next()));
            }
        }
        dug += total;
        column.broken.clear();
        for (int i = 0; i < column.special.size(); i++) {
            BlockPos pos = BlockPos.m_122022_(column.special.getLong(i));
            BlockState state = level.m_8055_(pos);
            if ((column.allowed || !MinecraftForge.EVENT_BUS.post(new BlockEvent.BreakEvent(level, pos, state, owner)))
                    && level.m_7471_(pos, false)) {
                addBroken(state, 1, pos.m_121878_());
                dug++;
            }
        }
        column.special.clear();
        for (int i = 0; i < column.updates.size(); i += 2) {
            BlockPos pos = BlockPos.m_122022_(column.updates.getLong(i));
            Direction back = SIDES[(int) column.updates.getLong(i + 1)].m_122424_();
            BlockPos from = new BlockPos(pos.m_123341_() + back.m_122429_(), pos.m_123342_() + back.m_122430_(),
                    pos.m_123343_() + back.m_122431_());
            level.m_213683_(back, level.m_8055_(from), pos, from, 3, 512);
            level.m_46586_(pos, Blocks.f_50016_, from);
        }
        column.updates.clear();
        if (!column.liquids.isEmpty()) {
            liquids.add(new LongArrayList(column.liquids));
            column.liquids.clear();
        }
        column.dug = 0;
        column.queued = false;
        if (!column.done || !column.inbox.isEmpty()) {
            enqueue(column);
        }
    }

    private void addBroken(BlockState state, int count, long pos) {
        long[] sum = broken.computeIfAbsent(state, s -> new long[2]);
        sum[0] += count;
        sum[1] = pos;
    }

    /** Rolls the loot of this tick's blocks. The averages are the same as rolling for each block. */
    private void rollLoot() {
        for (var entry : broken.reference2ObjectEntrySet()) {
            BlockState state = entry.getKey();
            BlockPos pos = BlockPos.m_122022_(entry.getValue()[1]);
            long count = entry.getValue()[0];
            int rolls = (int) Math.min(count, LOOT_ROLLS);
            for (int i = 0; i < rolls; i++) {
                long blocks = count / rolls + (i < count % rolls ? 1 : 0);
                for (ItemStack stack : Block.m_49869_(state, level, pos, null)) {
                    collect(stack, stack.m_41613_() * blocks);
                }
            }
        }
        broken.clear();
    }

    private void collect(ItemStack stack, long count) {
        if (stack.m_41619_()) {
            return;
        }
        List<Drop> kinds = drops.computeIfAbsent(stack.m_41720_(), item -> new ArrayList<>(1));
        for (Drop drop : kinds) {
            if (ItemStack.m_150942_(drop.kind, stack)) {
                drop.count += count;
                return;
            }
        }
        Drop drop = new Drop(stack.m_41777_());
        drop.count = count;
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
                drop.total += drop.count;
                drop.count = 0;
            }
        }
    }

    /** Blocks to dig in all: what the chunks seen so far hold, extended to the whole box. */
    private long total() {
        double area = (maxX - minX + 1.0) * (maxZ - minZ + 1.0);
        return countedArea == 0 ? dug : Math.max(dug, Math.round(mineable * area / countedArea));
    }

    /** Shows the progress to the caster and to everybody near the hole. */
    private void updateBar(int now) {
        long total = total();
        progress = Math.max(progress, total == 0 ? 0 : (float) Math.min(0.999, (double) dug / total));
        String left = "";
        if (now - beganTick >= 100 && progress > 0.01f) {
            long seconds = Math.round((now - beganTick) / 20.0 / progress * (1 - progress));
            left = seconds >= 60 ? "  残り約" + (seconds + 30) / 60 + "分" : "  残り約" + Math.max(1, seconds) + "秒";
        }
        bar.m_142711_(progress);
        bar.m_6456_(Component.m_237113_(String.format("%s の Spectral Hammer  %.1f%%  (%,d / 約%,d ブロック)%s",
                owner.m_6302_(), progress * 100, dug, total, left)));
        double range = radius + 192.0;
        for (ServerPlayer player : level.m_7654_().m_6846_().m_11314_()) {
            boolean near = player.m_9236_() == level && player.m_20275_(origin.m_123341_(), player.m_20186_(),
                    origin.m_123343_()) < range * range;
            if (near || isOwnedBy(player)) {
                bar.m_6543_(player);
            } else {
                bar.m_6539_(player);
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

    /** Queues a marker behind the column's light updates, so that tick() can see how far they are. */
    private void probeLight(Column column, int blocks) {
        if (lightTask == null) {
            return;
        }
        lightBacklog.addAndGet(blocks);
        try {
            lightTask.invoke(level.m_7726_().m_7827_(), column.x, column.z, lightTaskType,
                    (Runnable) () -> lightBacklog.addAndGet(-blocks));
        } catch (ReflectiveOperationException e) {
            lightBacklog.set(0);
            lightTask = null;
            SpellLimit.LOG.warn("Cannot follow the light engine; digging will not wait for it", e);
        }
    }

    @Override
    public String toString() {
        return String.format("%s: %.1f%%, %,d of about %,d, %d columns queued, light backlog %,d, liquids %d, bar '%s'",
                draining ? "draining" : "digging", progress * 100, dug, total(), queue.size(), lightBacklog.get(),
                liquids.stream().mapToInt(LongArrayList::size).sum(), bar.m_18861_().getString());
    }
}
