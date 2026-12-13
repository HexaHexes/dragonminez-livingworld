package com.dmzlivingworld.compat;

import com.yami.dmzsparking.living.ReviveOfferS2C;
import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.util.List;
import java.util.UUID;
import java.util.logging.Logger;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

/**
 * The only place Living World crosses into Sparking's package-private API
 * (issue #2). Mixins may target foreign packages but their compiled code may
 * not *call* package-private members from ours, and shipping classes inside
 * Sparking's package would split it across two jars - a JPMS resolution
 * failure the moment both mods load. So: public types are named directly,
 * everything else goes through cached reflective handles that fail safe
 * (logged once, no-op) if a future Sparking release reshapes them.
 */
public final class SparkingAccess {

    private static final Logger LOG = Logger.getLogger("dmzlivingworld");
    private static volatile boolean resolved;
    private static Method wishOffer;
    private static Method peopleOf;
    private static Method peopleCredits;
    private static Method peopleCredit;
    private static Method peopleSpend;
    private static Constructor<?> creditCtor;
    private static Method reviveSend;
    private static Method reviveClose;

    private SparkingAccess() {
    }

    private static synchronized void resolve() {
        if (resolved) {
            return;
        }
        resolved = true;
        try {
            wishOffer = declared("com.yami.dmzsparking.living.WishRevival", "offer",
                    ServerPlayer.class, String.class);
            peopleOf = declared("com.yami.dmzsparking.living.People", "of",
                    MinecraftServer.class);
            Class<?> people = Class.forName("com.yami.dmzsparking.living.People");
            Class<?> credit = Class.forName("com.yami.dmzsparking.living.People$Credit");
            peopleCredits = people.getDeclaredMethod("credits", UUID.class);
            peopleCredits.setAccessible(true);
            peopleCredit = people.getDeclaredMethod("credit", UUID.class, credit);
            peopleCredit.setAccessible(true);
            peopleSpend = people.getDeclaredMethod("spend", UUID.class, credit);
            peopleSpend.setAccessible(true);
            creditCtor = credit.getDeclaredConstructor(String.class, String.class, long.class);
            creditCtor.setAccessible(true);
            reviveSend = declared("com.yami.dmzsparking.living.ReviveNet", "send",
                    ServerPlayer.class, ReviveOfferS2C.class);
            reviveClose = declared("com.yami.dmzsparking.living.ReviveOfferS2C", "close");
        } catch (ReflectiveOperationException e) {
            LOG.warning("Sparking revive seams unavailable, LW flow degrades: " + e);
        }
    }

    private static Method declared(String cls, String name, Class<?>... params)
            throws ReflectiveOperationException {
        Method method = Class.forName(cls).getDeclaredMethod(name, params);
        method.setAccessible(true);
        return method;
    }

    public static boolean ready() {
        resolve();
        return wishOffer != null && peopleOf != null && peopleCredit != null;
    }

    /** Mints the kept credit and opens Sparking's one choice list. */
    public static void creditAndOffer(ServerPlayer player, String dragon, String list) {
        resolve();
        if (!ready()) {
            return;
        }
        try {
            MinecraftServer server = player.getServer();
            Object people = peopleOf.invoke(null, server);
            Object credit = creditCtor.newInstance(dragon, list,
                    server.overworld().getGameTime());
            peopleCredit.invoke(people, player.getUUID(), credit);
            wishOffer.invoke(null, player, null);
        } catch (ReflectiveOperationException | RuntimeException e) {
            LOG.warning("could not mint the revive credit: " + e);
        }
    }

    @SuppressWarnings("unchecked")
    public static List<Object> credits(ServerPlayer player) {
        resolve();
        if (peopleOf == null || peopleCredits == null) {
            return List.of();
        }
        try {
            Object people = peopleOf.invoke(null, player.getServer());
            return (List<Object>) peopleCredits.invoke(people, player.getUUID());
        } catch (ReflectiveOperationException | RuntimeException e) {
            return List.of();
        }
    }

    /** Spends the first kept credit - the pick always selects index 0. */
    public static void spendFirst(ServerPlayer player) {
        resolve();
        try {
            Object people = peopleOf.invoke(null, player.getServer());
            List<?> kept = (List<?>) peopleCredits.invoke(people, player.getUUID());
            if (!kept.isEmpty()) {
                peopleSpend.invoke(people, player.getUUID(), kept.get(0));
            }
        } catch (ReflectiveOperationException | RuntimeException e) {
            LOG.warning("could not spend the revive credit: " + e);
        }
    }

    public static void open(ServerPlayer player, String note) {
        resolve();
        if (wishOffer != null) {
            try {
                wishOffer.invoke(null, player, note);
            } catch (ReflectiveOperationException | RuntimeException e) {
                LOG.warning("could not reopen the revive offer: " + e);
            }
        }
    }

    /** Closes the choice screen through Sparking's packet path. */
    public static void close(ServerPlayer player) {
        resolve();
        if (reviveSend == null || reviveClose == null) {
            return;
        }
        try {
            reviveSend.invoke(null, player, reviveClose.invoke(null));
        } catch (ReflectiveOperationException | RuntimeException e) {
            LOG.warning("could not close the revive offer: " + e);
        }
    }

    /** The offer's token/expiry, read from the private Offer record. */
    public static long offerLong(Object offer, String accessor) {
        if (offer == null) {
            return -1L;
        }
        try {
            Method method = offer.getClass().getMethod(accessor);
            method.setAccessible(true);
            return (Long) method.invoke(offer);
        } catch (ReflectiveOperationException | RuntimeException e) {
            return -1L;
        }
    }
}
