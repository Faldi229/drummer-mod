package com.sahur;

import net.minecraft.network.syncher.*;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.attributes.*;
import net.minecraft.world.entity.ai.goal.*;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;

public class SahurEntity extends Monster {
    public static final int WATCH = 0, HUNT = 1, BOSS = 2;
    private static final EntityDataAccessor<Integer> MODE =
            SynchedEntityData.defineId(SahurEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> COLOR =
            SynchedEntityData.defineId(SahurEntity.class, EntityDataSerializers.INT);

    public SahurEntity(EntityType<? extends Monster> type, Level level) { super(type, level); }

    public static AttributeSupplier.Builder attributes() {
        return Monster.createMonsterAttributes()
                .add(Attributes.MAX_HEALTH, 400)
                .add(Attributes.MOVEMENT_SPEED, 0.27)
                .add(Attributes.ATTACK_DAMAGE, 6)
                .add(Attributes.KNOCKBACK_RESISTANCE, 0.8)
                .add(Attributes.FOLLOW_RANGE, 64);
    }

    @Override
    protected void defineSynchedData() {
        super.defineSynchedData();
        entityData.define(MODE, WATCH);
        entityData.define(COLOR, 0);
    }

    public int mode() { return entityData.get(MODE); }
    public void setMode(int m) { entityData.set(MODE, m); }
    public int color() { return entityData.get(COLOR); }
    public void setColor(int c) { entityData.set(COLOR, c); }

    @Override
    protected void registerGoals() {
        goalSelector.addGoal(0, new FloatGoal(this));
        goalSelector.addGoal(1, new MeleeAttackGoal(this, 1.0, true));
        goalSelector.addGoal(2, new LookAtPlayerGoal(this, Player.class, 64f, 1f));
    }

    @Override
    public void aiStep() {
        super.aiStep();
        if (!level().isClientSide && tickCount % 10 == 0) {
            Player p = level().getNearestPlayer(this, 64);
            boolean ok = p != null && !p.isCreative() && !p.isSpectator();
            setTarget(mode() != WATCH && ok ? p : null);
        }
    }

    @Override public boolean removeWhenFarAway(double d) { return false; }
    @Override public boolean shouldBeSaved() { return false; }
}
