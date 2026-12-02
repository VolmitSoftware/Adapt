package art.arcane.adapt.mod.fidelity.world;

import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.world.EnchantOffer;
import art.arcane.adapt.api.world.EnchantOffersPort;
import art.arcane.adapt.client.link.FidelityChannels;
import art.arcane.adapt.client.protocol.fidelity.FxFrame;
import art.arcane.adapt.mod.mixin.fidelity.EnchantmentMenuSeedAccess;
import art.arcane.adapt.mod.platform.ModRefs;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Id;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.inventory.EnchantmentMenu;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.List;

/** Reads and writes the costs and clues of an open enchantment menu. */
public final class ModEnchantOffersPort implements EnchantOffersPort {
    private static final int SLOTS = 3;

    @Override
    public boolean available() {
        return true;
    }

    @Override
    public List<EnchantOffer> offers(PlayerRef player) {
        EnchantmentMenu menu = menu(player);
        if (menu == null) {
            return List.of();
        }
        List<EnchantOffer> offers = new ArrayList<>(SLOTS);
        for (int slot = 0; slot < SLOTS; slot++) {
            offers.add(new EnchantOffer(slot, menu.costs[slot], EnchantClues.key(menu.enchantClue[slot]),
                    menu.levelClue[slot]));
        }
        return List.copyOf(offers);
    }

    @Override
    public boolean setOffers(PlayerRef player, List<EnchantOffer> offers) {
        EnchantmentMenu menu = menu(player);
        if (menu == null || offers == null) {
            return false;
        }
        for (EnchantOffer offer : offers) {
            int clue = offer.clue() == null ? EnchantClues.NONE : EnchantClues.id(offer.clue());
            menu.costs[offer.slot()] = Math.max(0, offer.levelCost());
            menu.enchantClue[offer.slot()] = clue;
            menu.levelClue[offer.slot()] = clue == EnchantClues.NONE ? EnchantClues.NONE : offer.clueLevel();
        }
        menu.broadcastChanges();
        sendClues(player, offers);
        return true;
    }

    @Override
    public boolean reroll(PlayerRef player) {
        EnchantmentMenu menu = menu(player);
        ServerPlayer handle = menu == null ? null : ModRefs.player(player);
        if (handle == null) {
            return false;
        }
        handle.onEnchantmentPerformed(ItemStack.EMPTY, 0);
        ((EnchantmentMenuSeedAccess) menu).adapt$enchantmentSeed().set(handle.getEnchantmentSeed());
        menu.slotsChanged(menu.getSlot(0).container);
        menu.broadcastChanges();
        return true;
    }

    /**
     * Every clue of each offer to a client that draws world UI, for the row tooltips; rows without an offer are sent
     * empty so a previous item's clues do not linger.
     */
    private static void sendClues(PlayerRef player, List<EnchantOffer> offers) {
        if (!WorldUiViewers.draws(player)) {
            return;
        }
        boolean[] filled = new boolean[SLOTS];
        for (EnchantOffer offer : offers) {
            if (offer.slot() >= 0 && offer.slot() < SLOTS) {
                filled[offer.slot()] = true;
            }
            List<Id> enchantments = new ArrayList<>(offer.clues().size());
            List<Integer> levels = new ArrayList<>(offer.clues().size());
            List<Id> icons = new ArrayList<>(offer.clues().size());
            boolean anyIcon = false;
            for (EnchantOffer.Clue clue : offer.clues()) {
                enchantments.add(clue.enchantment());
                levels.add(clue.level());
                icons.add(clue.icon());
                anyIcon |= clue.icon() != null;
            }
            FidelityChannels.send(player.uuid(), new FxFrame.EnchantClues(offer.slot(), enchantments, levels,
                    anyIcon ? icons : List.of()), FxPriority.GAMEPLAY);
        }
        for (int slot = 0; slot < SLOTS; slot++) {
            if (!filled[slot]) {
                FidelityChannels.send(player.uuid(), new FxFrame.EnchantClues(slot, List.of(), List.of(), List.of()),
                        FxPriority.GAMEPLAY);
            }
        }
    }

    private static EnchantmentMenu menu(PlayerRef player) {
        if (player == null || !player.isOnline()) {
            return null;
        }
        ServerPlayer handle = ModRefs.player(player);
        return handle != null && handle.containerMenu instanceof EnchantmentMenu menu ? menu : null;
    }
}
