package dev.toxicblocks;

import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.common.Tags;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.event.level.BlockEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

@Mod(ToxicBlocks.ID)
@Mod.EventBusSubscriber(modid = ToxicBlocks.ID)
public class ToxicBlocks {
    public static final String ID = "toxicblocks";

    /** Приказ: присесть (sneak = true) или подпрыгнуть. */
    private record Order(boolean sneak, int deadline) {}

    private static final Map<UUID, Order> ORDERS = new HashMap<>();
    private static final Map<UUID, Integer> COOLDOWN = new HashMap<>();

    private static void say(Player p, String key, int variants) {
        int n = p.getRandom().nextInt(variants) + 1;
        p.displayClientMessage(Component.translatable("toxic." + key + "." + n), false);
    }

    private static void sound(Player p, SoundEvent s) {
        p.level().playSound(null, p.blockPosition(), s, SoundSource.BLOCKS, 1F, 0.8F);
    }

    private static boolean chance(Player p, float c) {
        return p.getRandom().nextFloat() < c;
    }

    @SubscribeEvent
    public static void onUse(PlayerInteractEvent.RightClickBlock e) {
        Player p = e.getEntity();
        if (e.getLevel().isClientSide || e.getHand() != InteractionHand.MAIN_HAND
                || p.isSpectator() || p.isShiftKeyDown()) return;
        BlockState state = e.getLevel().getBlockState(e.getPos());
        Block b = state.getBlock();

        String who;
        if (b instanceof ChestBlock) who = "chest";
        else if (b instanceof AbstractFurnaceBlock) who = "furnace";
        else if (b instanceof CraftingTableBlock) who = "table";
        else if (b instanceof DoorBlock) who = "door";
        else return;

        int now = p.getServer().getTickCount();
        if (now < COOLDOWN.getOrDefault(p.getUUID(), 0) || ORDERS.containsKey(p.getUUID())) return;

        float roll = p.getRandom().nextFloat();
        if (roll < 0.20F) {
            // Доминирование: блок не открывается, пока не выполнишь приказ
            boolean sneak = p.getRandom().nextBoolean();
            ORDERS.put(p.getUUID(), new Order(sneak, now + 100));
            say(p, sneak ? "order_sneak" : "order_jump", 3);
            sound(p, SoundEvents.VILLAGER_NO);
            deny(e);
        } else if (roll < 0.30F) {
            // Токсичность: отказ и пинок
            say(p, who + "_refuse", 3);
            sound(p, SoundEvents.ANVIL_LAND);
            p.knockback(0.6, e.getPos().getX() + 0.5 - p.getX(), e.getPos().getZ() + 0.5 - p.getZ());
            p.hurtMarked = true;
            COOLDOWN.put(p.getUUID(), now + 40);
            deny(e);
        } else if (roll < 0.70F) {
            say(p, who, 5);
            COOLDOWN.put(p.getUUID(), now + 100);
        }
    }

    private static void deny(PlayerInteractEvent.RightClickBlock e) {
        e.setCancellationResult(InteractionResult.FAIL);
        e.setCanceled(true);
    }

    @SubscribeEvent
    public static void onTick(TickEvent.PlayerTickEvent e) {
        if (e.phase != TickEvent.Phase.END || e.player.level().isClientSide) return;
        Player p = e.player;
        Order order = ORDERS.get(p.getUUID());
        if (order == null) return;
        int now = p.getServer().getTickCount();
        boolean done = order.sneak() ? p.isShiftKeyDown() : !p.onGround() && p.getDeltaMovement().y > 0;
        if (done) {
            say(p, "obeyed", 4);
            p.addEffect(new MobEffectInstance(MobEffects.DIG_SPEED, 600, 0));
        } else if (now > order.deadline()) {
            say(p, "disobeyed", 4);
            sound(p, SoundEvents.ANVIL_LAND);
            p.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 200, 1));
        } else return;
        ORDERS.remove(p.getUUID());
        COOLDOWN.put(p.getUUID(), now + 200);
    }

    @SubscribeEvent
    public static void onBreak(BlockEvent.BreakEvent e) {
        Player p = e.getPlayer();
        if (!p.level().isClientSide && e.getState().is(Tags.Blocks.ORES) && chance(p, 0.25F)) say(p, "ore", 5);
    }

    @SubscribeEvent
    public static void onCraft(PlayerEvent.ItemCraftedEvent e) {
        Player p = e.getEntity();
        if (!p.level().isClientSide && chance(p, 0.15F)) say(p, "craft", 4);
    }

    @SubscribeEvent
    public static void onWake(net.minecraftforge.event.entity.player.PlayerSleepInBedEvent e) {
        Player p = e.getEntity();
        if (!p.level().isClientSide) say(p, "bed", 4);
    }

    /** Кровать командует: раз в полминуты ночью напоминает, кто тут главный. */
    @SubscribeEvent
    public static void onNight(TickEvent.PlayerTickEvent e) {
        Player p = e.player;
        if (e.phase != TickEvent.Phase.END || p.level().isClientSide || p.tickCount % 600 != 0) return;
        if (p.level().isNight() && p.level().dimensionType().bedWorks() && !p.isSleeping() && chance(p, 0.5F)) {
            say(p, "bedtime", 4);
        }
    }

    @SubscribeEvent
    public static void onDeath(LivingDeathEvent e) {
        if (e.getEntity() instanceof Player p && !p.level().isClientSide) {
            ORDERS.remove(p.getUUID());
            say(p, "death", 4);
        }
    }

    @SubscribeEvent
    public static void onLogout(PlayerEvent.PlayerLoggedOutEvent e) {
        ORDERS.remove(e.getEntity().getUUID());
        COOLDOWN.remove(e.getEntity().getUUID());
    }
}
