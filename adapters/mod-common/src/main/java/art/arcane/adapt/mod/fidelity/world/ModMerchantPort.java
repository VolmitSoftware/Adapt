package art.arcane.adapt.mod.fidelity.world;

import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.world.MerchantPort;
import art.arcane.adapt.mod.platform.ModRefs;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.trading.MerchantOffer;
import net.minecraft.world.item.trading.MerchantOffers;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

/** Per-player prices: hooks run after vanilla sets a villager's special prices for the trading player. */
public final class ModMerchantPort implements MerchantPort {
    private static final List<PriceHook> HOOKS = new CopyOnWriteArrayList<>();

    @Override
    public boolean available() {
        return true;
    }

    @Override
    public Subscription onPrices(PriceHook hook) {
        if (hook == null) {
            return Subscription.NONE;
        }
        HOOKS.add(hook);
        return () -> HOOKS.remove(hook);
    }

    /** Applies every hook to the offers a villager just priced for {@code player}. */
    public static void priced(Entity merchant, Player player, MerchantOffers offers) {
        if (HOOKS.isEmpty() || !(player instanceof ServerPlayer trader)) {
            return;
        }
        PlayerRef traderRef = ModRefs.player(trader);
        EntityRef merchantRef = ModRefs.entity(merchant);
        for (MerchantOffer offer : offers) {
            int special = offer.getSpecialPriceDiff();
            int base = offer.getBaseCostA().getCount();
            for (PriceHook hook : HOOKS) {
                special = hook.specialPrice(traderRef, merchantRef, ModRefs.item(offer.getResult()), base, special);
            }
            offer.setSpecialPriceDiff(special);
        }
    }
}
