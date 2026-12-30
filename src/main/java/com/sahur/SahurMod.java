package com.sahur;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.*;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraftforge.event.entity.EntityAttributeCreationEvent;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;
import net.minecraftforge.network.NetworkRegistry;
import net.minecraftforge.network.simple.SimpleChannel;
import net.minecraftforge.registries.*;

@Mod(SahurMod.ID)
public class SahurMod {
    public static final String ID = "sahur";
    static final DeferredRegister<Block> BLOCKS = DeferredRegister.create(ForgeRegistries.BLOCKS, ID);
    static final DeferredRegister<Item> ITEMS = DeferredRegister.create(ForgeRegistries.ITEMS, ID);
    static final DeferredRegister<EntityType<?>> ENTITIES = DeferredRegister.create(ForgeRegistries.ENTITY_TYPES, ID);

    public static final RegistryObject<Block> FRIDGE = BLOCKS.register("fridge", FridgeBlock::new);
    public static final RegistryObject<Item> FRIDGE_ITEM = ITEMS.register("fridge",
            () -> new BlockItem(FRIDGE.get(), new Item.Properties()));
    public static final RegistryObject<EntityType<SahurEntity>> SAHUR = ENTITIES.register("drummer",
            () -> EntityType.Builder.of(SahurEntity::new, MobCategory.MONSTER).sized(0.7f, 2.0f).build("drummer"));
    public static final RegistryObject<EntityType<NuggetEntity>> NUGGET = ENTITIES.register("nugget",
            () -> EntityType.Builder.<NuggetEntity>of(NuggetEntity::new, MobCategory.MISC).sized(0.8f, 0.8f).build("nugget"));

    public static final SimpleChannel NET = NetworkRegistry.newSimpleChannel(
            new ResourceLocation(ID, "main"), () -> "1", "1"::equals, "1"::equals);

    public record SwingPacket(boolean down) {}

    public SahurMod() {
        IEventBus bus = FMLJavaModLoadingContext.get().getModEventBus();
        BLOCKS.register(bus);
        ITEMS.register(bus);
        ENTITIES.register(bus);
        bus.addListener((EntityAttributeCreationEvent e) -> e.put(SAHUR.get(), SahurEntity.attributes().build()));
        NET.registerMessage(0, SwingPacket.class,
                (SwingPacket p, FriendlyByteBuf b) -> b.writeBoolean(p.down()),
                b -> new SwingPacket(b.readBoolean()),
                (p, ctx) -> {
                    ctx.get().enqueueWork(() -> {
                        ServerPlayer sp = ctx.get().getSender();
                        if (sp != null) Rope.swing(sp, p.down());
                    });
                    ctx.get().setPacketHandled(true);
                });
    }

    static class FridgeBlock extends Block {
        FridgeBlock() { super(BlockBehaviour.Properties.of().strength(2.0f)); }

        @Override
        public InteractionResult use(BlockState s, Level level, BlockPos pos, Player player,
                                     InteractionHand hand, BlockHitResult hit) {
            if (!level.isClientSide && hand == InteractionHand.MAIN_HAND) {
                player.getFoodData().eat(8, 0.8f);
                Director.say(level.getServer(), "ВЫ ЕДИТЕ МОЮ ЕДУ?!");
                Director.anger += 40;
            }
            return InteractionResult.sidedSuccess(level.isClientSide);
        }
    }
}
