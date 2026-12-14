package com.dmzlivingworld.network;

import com.dmzlivingworld.command.LivingWorldCommands;
import com.dmzlivingworld.world.CompanionOrders;
import com.dmzlivingworld.world.FighterMemoryManager;
import com.dmzlivingworld.world.LivingBondManager;
import java.util.UUID;
import java.util.function.Supplier;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent;

/** Explicit, confirmed client request to forget one or more entries from the player's own People journal. */
public final class PeopleMemoryActionPacket {
    private final String action;
    private final UUID recordId;

    public PeopleMemoryActionPacket(String action, UUID recordId) {
        this.action = action == null ? "" : action;
        this.recordId = recordId;
    }
    public static void encode(PeopleMemoryActionPacket msg, FriendlyByteBuf buf) {
        buf.writeUtf(msg.action, 24);
        buf.writeBoolean(msg.recordId != null);
        if (msg.recordId != null) buf.writeUUID(msg.recordId);
    }
    public static PeopleMemoryActionPacket decode(FriendlyByteBuf buf) {
        String action = buf.readUtf(24);
        UUID id = buf.readBoolean() ? buf.readUUID() : null;
        return new PeopleMemoryActionPacket(action, id);
    }
    public static void handle(PeopleMemoryActionPacket msg, Supplier<NetworkEvent.Context> supplier) {
        NetworkEvent.Context ctx = supplier.get();
        ServerPlayer player = ctx.getSender();
        if (player != null) ctx.enqueueWork(() -> {
            switch (msg.action) {
                case "one" -> { if (msg.recordId != null) FighterMemoryManager.forget(player, msg.recordId); }
                case "all" -> FighterMemoryManager.clear(player);
                case "fallen" -> FighterMemoryManager.clearFallenView(player);
                case "companion_recall" -> LivingBondManager.regroupCompanion(player);
                case "companion_end" -> LivingBondManager.clearCompanion(player);
                case "companion_order_follow" -> LivingWorldCommands.companionOrderCommand(player, CompanionOrders.FOLLOW);
                case "companion_order_wait" -> LivingWorldCommands.companionOrderCommand(player, CompanionOrders.WAIT);
                case "companion_order_home" -> LivingWorldCommands.companionOrderCommand(player, CompanionOrders.HOME);
                case "companion_mode_always" -> LivingWorldCommands.companionModeCommand(player, CompanionOrders.MODE_ALWAYS);
                case "companion_mode_when_hit" -> LivingWorldCommands.companionModeCommand(player, CompanionOrders.MODE_WHEN_HIT);
                case "companion_mode_stay_out" -> LivingWorldCommands.companionModeCommand(player, CompanionOrders.MODE_STAY_OUT);
        case "companion_haircut" -> LivingWorldCommands.companionHaircutCommand(player);
                case "meditation_invite" -> LivingBondManager.inviteNearestMeditationFriend(player);
                case "people_sort" -> FighterMemoryManager.cyclePeopleSort(player);
                default -> { }
            }
            if (msg.action.startsWith("companion_")) com.dmzlivingworld.command.LivingWorldCommands.openTravel(player);
            else if ("meditation_invite".equals(msg.action)) com.dmzlivingworld.command.LivingWorldCommands.openMeditationInfo(player);
            else com.dmzlivingworld.command.LivingWorldCommands.openPeople(player);
        });
        ctx.setPacketHandled(true);
    }
}
