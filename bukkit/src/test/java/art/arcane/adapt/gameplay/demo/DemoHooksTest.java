package art.arcane.adapt.gameplay.demo;

import art.arcane.adapt.ListenerDispatch;
import org.bukkit.block.Block;
import org.bukkit.enchantments.EnchantmentOffer;
import org.bukkit.entity.Player;
import org.bukkit.event.enchantment.PrepareItemEnchantEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.view.EnchantmentView;
import org.bukkit.plugin.Plugin;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class DemoHooksTest {
    /**
     * Paper prepares the table again right after an enchant, with the item now enchanted and the event cancelled before
     * any listener runs. The player sees no offers from it, so it must not replace the offers the enchant was taken from.
     */
    @Test
    void aPrepareCancelledForAnEnchantedItemIsNotRecordedAsShown() {
        Player player = mock(Player.class);
        when(player.getUniqueId()).thenReturn(UUID.randomUUID());
        DemoHooks hooks = new DemoHooks();
        PrepareItemEnchantEvent reprepare = new PrepareItemEnchantEvent(player, mock(EnchantmentView.class), mock(Block.class),
                mock(ItemStack.class), new EnchantmentOffer[3], 0);
        reprepare.setCancelled(true);

        ListenerDispatch.dispatch(mock(Plugin.class), reprepare, hooks);

        assertThat(hooks.offers(player)).isEqualTo("ADAPT_QA DEMO OFFERS none");
    }

    /** A take must not read the offers an earlier take's table preview left behind. */
    @Test
    void resetForgetsThePlayersShownOffers() {
        Player player = mock(Player.class);
        when(player.getUniqueId()).thenReturn(UUID.randomUUID());
        DemoHooks hooks = new DemoHooks();
        PrepareItemEnchantEvent shown = new PrepareItemEnchantEvent(player, mock(EnchantmentView.class), mock(Block.class),
                mock(ItemStack.class), new EnchantmentOffer[3], 0);
        ListenerDispatch.dispatch(mock(Plugin.class), shown, hooks);
        assertThat(hooks.offers(player)).isEqualTo("ADAPT_QA DEMO OFFERS - - -");

        hooks.reset(player);

        assertThat(hooks.offers(player)).isEqualTo("ADAPT_QA DEMO OFFERS none");
    }
}
