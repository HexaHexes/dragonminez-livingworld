package com.dmzlivingworld.compat.mixin;

import com.dmzlivingworld.compat.SparkingAccess;
import com.dmzlivingworld.world.FighterAfterlifeManager;
import com.dragonminez.common.wish.Wish;
import com.yami.dmzsparking.DMZSparking;
import java.util.List;
import java.util.UUID;
import java.util.function.Predicate;
import java.util.stream.Stream;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Living World's revive integration (issue #2): LW's wish supplies the kept
 * credit, Sparking's choice machinery serves both populations. The choose
 * branch mirrors the strict LifeRule.ASKING rails - kept, token, expiry,
 * one-at-a-time - minus the Vegeta-only world gate, which for LW targets is
 * replaced by the fighter actually being dead (LW's tombstones are the death
 * authority). Package-private Sparking members are reached through shadows
 * (this mixin merges into WishRevival) and {@link SparkingAccess}.
 *
 * <p>@Pseudo: Sparking is absent from this repo's dev/gametest runs.</p>
 */
@Pseudo
@Mixin(value = com.yami.dmzsparking.living.WishRevival.class, remap = false)
public abstract class SparkingRevivalMixin {

    @Shadow
    @Final
    private static java.util.Map<UUID, Object> OFFERS;

    @Shadow
    @Final
    private static java.util.Map<UUID, Long> LAST;

    @Shadow
    static void offer(ServerPlayer player, String note) {
        throw new AssertionError("mixin shadow");
    }

    /** The merged list: one revive experience regardless of wish origin. */
    @Redirect(method = "reviveListed", at = @At(value = "INVOKE",
            target = "java/util/stream/Stream.anyMatch(Ljava/util/function/Predicate;)Z"))
    private static boolean dmzlivingworld$reviveListed(Stream<Wish> stream,
            Predicate<Wish> predicate) {
        return stream.anyMatch(wish -> predicate.test(wish)
                || wish instanceof com.dmzlivingworld.world.FighterRevivalWish);
    }

    /** lw: keys are routed to Living World's afterlife, rails intact. */
    @Inject(method = "choose", at = @At("HEAD"), cancellable = true)
    private static void dmzlivingworld$choose(ServerPlayer player, long token, String key,
            CallbackInfo ci) {
        if (key == null || !key.startsWith("lw:")) {
            return;
        }
        String refused = lwAdmit(player, token);
        if (refused == null) {
            refused = lwRevive(player, key);
        }
        if (refused != null) {
            DMZSparking.LOGGER.info("[Living] {} chose {} - refused: {}.",
                    player.getName().getString(), key, refused);
            offer(player, refused);
        }
        ci.cancel();
    }

    /**
     * The strict LifeRule.ASKING rails minus the Vegeta world gate: a kept
     * credit, the live token, a live window, one choice per tick.
     */
    @Unique
    private static String lwAdmit(ServerPlayer player, long token) {
        UUID who = player.getUUID();
        long now = player.getServer().overworld().getGameTime();
        List<Object> credits = SparkingAccess.credits(player);
        if (credits.isEmpty()) {
            return "you have no dragon's wish kept for this";
        }
        Object offer = OFFERS.get(who);
        if (offer == null || SparkingAccess.offerLong(offer, "token") != token) {
            return "this list is not the current one";
        }
        if (now > SparkingAccess.offerLong(offer, "expires")) {
            return "this list has run out - here it is afresh";
        }
        Long last = LAST.get(who);
        if (last != null && last == now) {
            return "one choice at a time";
        }
        LAST.put(who, now);
        return null;
    }

    /**
     * The spend half: only a fighter LW's afterlife still holds can be
     * chosen; success spends the kept credit exactly like a resident pick.
     */
    @Unique
    private static String lwRevive(ServerPlayer player, String key) {
        MinecraftServer server = player.getServer();
        UUID wanted = lwId(key);
        List<FighterAfterlifeManager.DeadFighter> dead = wanted == null
                ? List.of()
                : FighterAfterlifeManager.deadFighters(server.overworld()).stream()
                        .filter(f -> f.id().equals(wanted)).toList();
        if (dead.isEmpty()) {
            return "they are not dead";
        }
        FighterAfterlifeManager.revive(player, wanted, "ONE");
        SparkingAccess.spendFirst(player);
        OFFERS.remove(player.getUUID());
        player.displayClientMessage(
                net.minecraft.network.chat.Component
                        .translatable("gui.dmzsparking.revive.done",
                                net.minecraft.network.chat.Component.literal(dead.get(0).name()))
                        .withStyle(net.minecraft.ChatFormatting.GOLD),
                false);
        if (SparkingAccess.credits(player).isEmpty()) {
            SparkingAccess.close(player);
        } else {
            offer(player, null);
        }
        return null;
    }

    @Unique
    private static UUID lwId(String key) {
        try {
            return UUID.fromString(key.substring(3));
        } catch (IllegalArgumentException e) {
            return null;
        }
    }
}
