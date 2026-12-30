package com.sahur;

import net.minecraft.commands.Commands;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.*;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.*;
import net.minecraft.sounds.*;
import net.minecraft.world.BossEvent;
import net.minecraft.world.effect.*;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.*;
import net.minecraftforge.event.entity.living.*;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.level.BlockEvent;
import net.minecraftforge.event.server.ServerStartingEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import java.util.*;

@Mod.EventBusSubscriber(modid = SahurMod.ID)
public class Director {
    static final ResourceKey<Level> NUGGETS =
            ResourceKey.create(Registries.DIMENSION, new ResourceLocation(SahurMod.ID, "nuggets"));
    static int stage = SahurEntity.WATCH, anger = 0;
    private static int timer = 0, phase = 1, empty = 0;
    private static float bossHealth = 400;
    private static SahurEntity boss;
    private static final Random RND = new Random();
    private static final List<Entity> extras = new ArrayList<>();
    private static final Map<UUID, Back> back = new HashMap<>();
    private static final ServerBossEvent bar = new ServerBossEvent(Component.literal("Ночной Барабанщик"),
            BossEvent.BossBarColor.RED, BossEvent.BossBarOverlay.PROGRESS);

    private record Back(ResourceKey<Level> dim, Vec3 pos) {}

    static void say(MinecraftServer server, String text) {
        for (ServerPlayer p : server.getPlayerList().getPlayers())
            p.sendSystemMessage(Component.literal("§4<Барабанщик> §c" + text));
    }

    @SubscribeEvent
    public static void start(ServerStartingEvent e) {
        stage = 0; anger = 0; timer = 0; phase = 1; boss = null;
        back.clear(); extras.clear(); Rope.clear(); bar.removeAllPlayers();
    }

    @SubscribeEvent
    public static void login(PlayerEvent.PlayerLoggedInEvent e) {
        if (!(e.getEntity() instanceof ServerPlayer p)) return;
        if (p.level().dimension() == NUGGETS && phase != 2) home(p);
        if (p.addTag("sahur_started")) {
            p.getInventory().add(new ItemStack(SahurMod.FRIDGE_ITEM.get()));
            p.sendSystemMessage(Component.literal("§7Прошлой ночью вы украли чей-то холодильник..."));
            p.sendSystemMessage(Component.literal("§4<Барабанщик> §cЯ знаю, что он у вас."));
        }
    }

    @SubscribeEvent
    public static void tick(TickEvent.ServerTickEvent e) {
        if (e.phase != TickEvent.Phase.END) return;
        MinecraftServer server = e.getServer();
        Rope.tick(server);
        List<ServerPlayer> players = new ArrayList<>(server.getPlayerList().getPlayers());
        players.removeIf(p -> !p.isAlive() || p.isSpectator());
        if (players.isEmpty()) return;
        timer++;
        ServerPlayer victim = players.get(RND.nextInt(players.size()));

        if (stage == SahurEntity.WATCH) watch(server, victim);
        else if (stage == SahurEntity.HUNT) hunt(server, victim);
        else fight(server, players, victim);
    }

    private static void watch(MinecraftServer server, ServerPlayer v) {
        if (timer % 40 == 0) anger++;
        if (timer % 500 == 0) {
            switch (RND.nextInt(4)) {
                case 0 -> v.addEffect(new MobEffectInstance(MobEffects.DARKNESS, 120));
                case 1 -> v.playNotifySound(SoundEvents.WARDEN_HEARTBEAT, SoundSource.HOSTILE, 3f, 0.7f);
                case 2 -> v.playNotifySound(SoundEvents.ZOMBIE_ATTACK_WOODEN_DOOR, SoundSource.HOSTILE, 1f, 0.5f);
                default -> say(server, pick("тук... тук... тук...", "Оглянись.", "Верни холодильник.", "Я вижу вашу верёвку."));
            }
        }
        if (boss != null && !boss.isRemoved()) {
            // Исчезает, если подойти или посмотреть прямо на него
            for (ServerPlayer p : server.getPlayerList().getPlayers()) {
                if (p.level() != boss.level()) continue;
                Vec3 to = boss.getEyePosition().subtract(p.getEyePosition()).normalize();
                boolean seen = p.getLookAngle().dot(to) > 0.98 && p.hasLineOfSight(boss);
                if (p.distanceTo(boss) < 10 || (seen && boss.tickCount > 30)) {
                    p.playNotifySound(SoundEvents.ENDERMAN_TELEPORT, SoundSource.HOSTILE, 1f, 0.5f);
                    boss.discard();
                    break;
                }
            }
            if (boss.tickCount > 400) boss.discard();
        } else if (timer % 700 == 100) {
            boss = spawn(v.serverLevel(), v, 24, SahurEntity.WATCH, 0);
        }
        if (anger >= 100) setStage(server, SahurEntity.HUNT);
    }

    private static void hunt(MinecraftServer server, ServerPlayer v) {
        if (timer % 20 == 0) anger++;
        if (boss == null || boss.isRemoved()) {
            if (timer % 100 == 0) boss = spawn(v.serverLevel(), v, 20, SahurEntity.HUNT, 0);
        } else if (timer % 200 == 0) {
            v.addEffect(new MobEffectInstance(MobEffects.DARKNESS, 80));
            v.playNotifySound(SoundEvents.WARDEN_HEARTBEAT, SoundSource.HOSTILE, 3f, 1f);
        }
        if (anger >= 250) setStage(server, SahurEntity.BOSS);
    }

    static void setStage(MinecraftServer server, int s) {
        cleanup(server);
        stage = s; timer = 0;
        if (s == SahurEntity.WATCH) { anger = 0; say(server, "Я подожду."); }
        if (s == SahurEntity.HUNT) { anger = Math.max(anger, 100); say(server, "Хватит. Теперь я иду за вами."); }
        if (s == SahurEntity.BOSS) { phase = 1; empty = 0; bossHealth = 400; say(server, "ВЫ МЕНЯ РАЗОЗЛИЛИ!"); }
    }

    private static void fight(MinecraftServer server, List<ServerPlayer> players, ServerPlayer v) {
        ServerLevel arena = phase == 2 ? server.getLevel(NUGGETS) : boss != null && !boss.isRemoved()
                ? (ServerLevel) boss.level() : v.serverLevel();
        List<ServerPlayer> here = new ArrayList<>(players);
        here.removeIf(p -> p.level() != arena);
        if (here.isEmpty()) {
            if (++empty > 200) setStage(server, SahurEntity.WATCH);
            return;
        }
        empty = 0;
        ServerPlayer t = here.get(RND.nextInt(here.size()));
        if (boss == null || boss.isRemoved()) {
            boss = spawn(arena, t, 12, SahurEntity.BOSS, 0);
            if (boss == null) return;
            boss.setHealth(bossHealth);
        }
        bossHealth = boss.getHealth();
        bar.setProgress(bossHealth / boss.getMaxHealth());
        for (ServerPlayer p : here) bar.addPlayer(p);
        if (timer % 160 == 0) {
            // Удар барабана: всех поблизости подбрасывает
            for (ServerPlayer p : here) {
                if (p.distanceTo(boss) > 12) continue;
                p.setDeltaMovement(0, 0.9, 0);
                p.hurtMarked = true;
                p.hurt(arena.damageSources().mobAttack(boss), 4);
                p.playNotifySound(SoundEvents.GENERIC_EXPLODE, SoundSource.HOSTILE, 1f, 0.6f);
            }
        }
        if (phase == 1 && bossHealth < 200) secondPhase(server, players);
    }

    private static void secondPhase(MinecraftServer server, List<ServerPlayer> players) {
        ServerLevel dim = server.getLevel(NUGGETS);
        if (dim == null) return;
        phase = 2;
        boss.discard();
        boss = null;
        say(server, "ДОБРО ПОЖАЛОВАТЬ В МОЙ МОРОЗИЛЬНИК!");
        int i = 0;
        for (ServerPlayer p : players) {
            back.put(p.getUUID(), new Back(p.level().dimension(), p.position()));
            p.teleportTo(dim, i++ * 2, 5, 0, 0, 0);
        }
        dim.getChunk(0, 0);
        for (int c = 1; c <= 4; c++) {
            SahurEntity clone = SahurMod.SAHUR.get().create(dim);
            if (clone == null) continue;
            clone.moveTo(c * 5 - 12, 5, 12, 180, 0);
            clone.setMode(SahurEntity.HUNT);
            clone.setColor(c);
            clone.setHealth(60);
            dim.addFreshEntity(clone);
            extras.add(clone);
        }
        for (int n = 0; n < 30; n++) {
            NuggetEntity nug = SahurMod.NUGGET.get().create(dim);
            if (nug == null) continue;
            double a = n * Math.PI / 15;
            nug.moveTo(Math.cos(a) * 18, 4, Math.sin(a) * 18, 0, 0);
            dim.addFreshEntity(nug);
            extras.add(nug);
        }
    }

    private static void home(ServerPlayer p) {
        Back b = back.remove(p.getUUID());
        ServerLevel l = b == null ? null : p.server.getLevel(b.dim());
        if (l == null) {
            l = p.server.overworld();
            var s = l.getSharedSpawnPos();
            b = new Back(l.dimension(), new Vec3(s.getX(), s.getY(), s.getZ()));
        }
        p.teleportTo(l, b.pos().x, b.pos().y, b.pos().z, p.getYRot(), p.getXRot());
    }

    private static void cleanup(MinecraftServer server) {
        if (boss != null) boss.discard();
        boss = null;
        extras.forEach(Entity::discard);
        extras.clear();
        bar.removeAllPlayers();
        for (ServerPlayer p : server.getPlayerList().getPlayers())
            if (p.level().dimension() == NUGGETS) home(p);
        phase = 1;
    }

    private static SahurEntity spawn(ServerLevel level, ServerPlayer near, int dist, int mode, int color) {
        double a = RND.nextDouble() * Math.PI * 2;
        int x = (int) Math.floor(near.getX() + Math.cos(a) * dist);
        int z = (int) Math.floor(near.getZ() + Math.sin(a) * dist);
        int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
        if (Math.abs(y - near.getY()) > 12) y = (int) near.getY(); // пещеры
        SahurEntity s = SahurMod.SAHUR.get().create(level);
        if (s == null) return null;
        s.moveTo(x + 0.5, y, z + 0.5, 0, 0);
        s.setMode(mode);
        s.setColor(color);
        s.setHealth(s.getMaxHealth());
        return level.addFreshEntity(s) ? s : null;
    }

    private static String pick(String... a) { return a[RND.nextInt(a.length)]; }

    @SubscribeEvent
    public static void hurt(LivingHurtEvent e) {
        if (!(e.getEntity() instanceof SahurEntity s) || s.level().isClientSide) return;
        if (s == boss && stage != SahurEntity.BOSS) {
            e.setAmount(0); // убить можно только в босс-файте
            if (e.getSource().getEntity() instanceof ServerPlayer) anger += 30;
        }
    }

    @SubscribeEvent
    public static void death(LivingDeathEvent e) {
        if (e.getEntity() != boss || stage != SahurEntity.BOSS) return;
        MinecraftServer server = boss.getServer();
        say(server, "Ладно... оставьте себе этот холодильник...");
        boss = null;
        cleanup(server);
        stage = SahurEntity.WATCH; anger = -600; timer = 0;
    }

    @SubscribeEvent
    public static void broke(BlockEvent.BreakEvent e) {
        if (e.getState().is(SahurMod.FRIDGE.get()) && stage != SahurEntity.BOSS && e.getPlayer() instanceof ServerPlayer p) {
            setStage(p.server, SahurEntity.BOSS);
        }
    }

    @SubscribeEvent
    public static void commands(RegisterCommandsEvent e) {
        var root = Commands.literal("sahur").requires(s -> s.hasPermission(2));
        String[] names = {"watch", "hunt", "boss"};
        for (int i = 0; i < names.length; i++) {
            int s = i;
            root.then(Commands.literal(names[i]).executes(c -> { setStage(c.getSource().getServer(), s); return 1; }));
        }
        e.getDispatcher().register(root);
    }
}
