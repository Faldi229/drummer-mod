package com.sahur;

import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.*;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.entity.living.LivingFallEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Vector3f;
import java.util.*;

@Mod.EventBusSubscriber(modid = SahurMod.ID)
public class Rope {
    static final double LENGTH = 8;
    private static final Map<UUID, UUID> swinging = new HashMap<>();
    private static final Map<UUID, Integer> flying = new HashMap<>();

    static void clear() { swinging.clear(); flying.clear(); }

    static void swing(ServerPlayer holder, boolean down) {
        if (down) {
            if (!holder.isAlive() || holder.isSpectator()) return;
            // Нельзя крутить того, кто уже крутит, или крутить, пока крутят тебя
            if (swinging.containsValue(holder.getUUID())) return;
            ServerPlayer best = null;
            for (ServerPlayer o : holder.serverLevel().players()) {
                if (o == holder || !o.isAlive() || o.isSpectator() || swinging.containsKey(o.getUUID())) continue;
                if (o.distanceTo(holder) < 10 && (best == null || o.distanceTo(holder) < best.distanceTo(holder))) best = o;
            }
            if (best != null) swinging.put(holder.getUUID(), best.getUUID());
        } else {
            UUID id = swinging.remove(holder.getUUID());
            if (id == null) return;
            ServerPlayer t = holder.server.getPlayerList().getPlayer(id);
            if (t == null) return;
            push(t, holder.getLookAngle().scale(2.0).add(0, 0.4, 0));
            flying.put(id, 30);
        }
    }

    private static void push(ServerPlayer p, Vec3 v) {
        p.setDeltaMovement(v);
        p.hurtMarked = true;
        p.fallDistance = 0;
    }

    static void tick(MinecraftServer server) {
        var list = server.getPlayerList();
        for (var it = swinging.entrySet().iterator(); it.hasNext(); ) {
            var e = it.next();
            ServerPlayer h = list.getPlayer(e.getKey()), t = list.getPlayer(e.getValue());
            if (h == null || t == null || !h.isAlive() || !t.isAlive() || h.level() != t.level()) { it.remove(); continue; }
            double a = server.getTickCount() * 0.35;
            Vec3 goal = h.position().add(Math.cos(a) * 3.5, 1.0, Math.sin(a) * 3.5);
            push(t, goal.subtract(t.position()).scale(0.6));
            smash(t, h);
        }
        for (var it = flying.entrySet().iterator(); it.hasNext(); ) {
            var e = it.next();
            ServerPlayer t = list.getPlayer(e.getKey());
            if (t == null || e.getValue() <= 0) { it.remove(); continue; }
            e.setValue(e.getValue() - 1);
            t.fallDistance = 0;
            smash(t, null);
        }

        // Верёвка: все игроки одной цепочкой
        List<ServerPlayer> ps = new ArrayList<>(list.getPlayers());
        ps.removeIf(p -> !p.isAlive() || p.isSpectator());
        ps.sort(Comparator.comparing(ServerPlayer::getUUID));
        for (int i = 0; i + 1 < ps.size(); i++) {
            ServerPlayer a = ps.get(i), b = ps.get(i + 1);
            if (a.level() != b.level()) continue;
            Vec3 d = b.position().subtract(a.position());
            double len = d.length();
            if (len > 48) continue; // после смерти или телепорта не тащим
            boolean busy = swinging.containsValue(a.getUUID()) || swinging.containsValue(b.getUUID())
                    || flying.containsKey(a.getUUID()) || flying.containsKey(b.getUUID());
            if (len > LENGTH && !busy) {
                Vec3 pull = d.normalize().scale(Math.min((len - LENGTH) * 0.08, 0.6));
                push(a, a.getDeltaMovement().scale(0.5).add(pull));
                push(b, b.getDeltaMovement().scale(0.5).subtract(pull));
            }
            if (server.getTickCount() % 3 == 0) {
                var dust = new DustParticleOptions(new Vector3f(0.55f, 0.35f, 0.15f), 0.7f);
                for (double s = 0; s <= 1; s += 1.0 / Math.max(2, len * 3)) {
                    Vec3 q = a.position().add(d.scale(s)).add(0, 0.9 - Math.sin(s * Math.PI) * 0.3, 0);
                    a.serverLevel().sendParticles(dust, q.x, q.y, q.z, 1, 0, 0, 0, 0);
                }
            }
        }
    }

    /** Летящий игрок бьёт мобов и ломает непрочные блоки */
    private static void smash(ServerPlayer body, ServerPlayer thrower) {
        ServerLevel level = body.serverLevel();
        for (LivingEntity m : level.getEntitiesOfClass(LivingEntity.class, body.getBoundingBox().inflate(0.7))) {
            if (m == body || m == thrower || m instanceof ServerPlayer) continue;
            m.hurt(level.damageSources().playerAttack(thrower != null ? thrower : body), 10);
        }
        if (!level.getGameRules().getBoolean(GameRules.RULE_MOBGRIEFING)) return;
        BlockPos c = body.blockPosition();
        for (BlockPos p : BlockPos.betweenClosed(c.offset(-1, 0, -1), c.offset(1, 2, 1))) {
            BlockState s = level.getBlockState(p);
            float hard = s.getDestroySpeed(level, p);
            if (!s.isAir() && !s.hasBlockEntity() && !s.is(SahurMod.FRIDGE.get()) && hard >= 0 && hard <= 2.0f)
                level.destroyBlock(p, true);
        }
    }

    @SubscribeEvent
    public static void fall(LivingFallEvent e) {
        UUID id = e.getEntity().getUUID();
        if (flying.containsKey(id) || swinging.containsValue(id)) e.setCanceled(true);
    }
}
