package jp.taro.spelllimit;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.UUID;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.entity.LivingEntity;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingAttackEvent;
import net.minecraftforge.event.entity.living.LivingChangeTargetEvent;
import net.minecraftforge.event.entity.player.AttackEntityEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.eventbus.api.EventPriority;

/**
 * The server puts a player in the world at once, but the player's own computer is busy for another 10 to 60 seconds,
 * and monsters could kill them in that time. So nothing hurts them until they walk or look around, and a moment longer.
 * Attacking or using something ends it immediately, and so does the time limit.
 */
final class JoinGuard {
    private static final int LIMIT = 120 * 20;
    private static final int GRACE = 3 * 20;
    private static final double STEP = 0.1;
    private static final Map<UUID, JoinGuard> GUARDED = new HashMap<>();

    private final ServerPlayer player;
    private final double x;
    private final double z;
    private final float yaw;
    private final float pitch;
    private int left = LIMIT;

    private JoinGuard(ServerPlayer player) {
        this.player = player;
        x = player.m_20185_();
        z = player.m_20189_();
        yaw = player.m_146908_();
        pitch = player.m_146909_();
    }

    static void register() {
        MinecraftForge.EVENT_BUS.addListener((PlayerEvent.PlayerLoggedInEvent event) -> {
            if (event.getEntity() instanceof ServerPlayer player) {
                GUARDED.put(player.m_20148_(), new JoinGuard(player));
            }
        });
        MinecraftForge.EVENT_BUS.addListener((PlayerEvent.PlayerLoggedOutEvent event) -> end(event.getEntity()));
        MinecraftForge.EVENT_BUS.addListener((AttackEntityEvent event) -> end(event.getEntity()));
        MinecraftForge.EVENT_BUS.addListener((PlayerInteractEvent.LeftClickBlock event) -> end(event.getEntity()));
        MinecraftForge.EVENT_BUS.addListener((PlayerInteractEvent.RightClickBlock event) -> end(event.getEntity()));
        MinecraftForge.EVENT_BUS.addListener((PlayerInteractEvent.RightClickItem event) -> end(event.getEntity()));
        MinecraftForge.EVENT_BUS.addListener((PlayerInteractEvent.EntityInteract event) -> end(event.getEntity()));
        MinecraftForge.EVENT_BUS.addListener(EventPriority.HIGHEST, false, LivingAttackEvent.class, event -> {
            if (guards(event.getEntity()) && !event.getSource().m_269533_(DamageTypeTags.f_268738_)) {
                event.setCanceled(true);
            }
        });
        MinecraftForge.EVENT_BUS.addListener((LivingChangeTargetEvent event) -> {
            if (event.getNewTarget() != null && guards(event.getNewTarget())) {
                event.setCanceled(true);
            }
        });
        MinecraftForge.EVENT_BUS.addListener(JoinGuard::onTick);
    }

    private static boolean guards(LivingEntity entity) {
        if (GUARDED.isEmpty() || !(entity instanceof ServerPlayer)) {
            return false;
        }
        JoinGuard guard = GUARDED.get(entity.m_20148_());
        return guard != null && guard.player == entity;
    }

    private static void end(LivingEntity player) {
        if (player instanceof ServerPlayer) {
            GUARDED.remove(player.m_20148_());
        }
    }

    private static void onTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || GUARDED.isEmpty()) {
            return;
        }
        for (Iterator<JoinGuard> guards = GUARDED.values().iterator(); guards.hasNext();) {
            JoinGuard guard = guards.next();
            if (guard.left > GRACE && guard.isActive()) {
                guard.left = GRACE;
            }
            if (--guard.left <= 0) {
                guards.remove();
            }
        }
    }

    private boolean isActive() {
        return Math.abs(player.m_20185_() - x) > STEP || Math.abs(player.m_20189_() - z) > STEP
                || player.m_146908_() != yaw || player.m_146909_() != pitch;
    }
}
