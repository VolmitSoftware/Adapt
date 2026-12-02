package art.arcane.adapt.content.mutation.pairs.tragoul;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.ReceiveCancelledEvents;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.content.adaptation.tragoul.TragoulCues;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.TragOulDeclarations;
import art.arcane.adapt.platform.data.DataCodecs;
import art.arcane.adapt.platform.data.DataKey;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityPickupItemEvent;
import art.arcane.adapt.platform.event.inventory.EnchantItemEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;

/**
 * TragOul leading Enchanting, second ability: every Bone Harvest globe you collect banks marrow that stands in for
 * lapis. When you enchant, the banked marrow pays the lapis back into your inventory.
 */
public final class MarrowLapis extends PairAbility<MarrowLapis.Config> {
  private static final DataKey<Integer> MARROW = DataKey.adapt("tragoul-marrow-lapis", DataCodecs.INT);
  private static final Id LAPIS = Id.minecraft("lapis_lazuli");

  public MarrowLapis(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("lapis_lazuli"));
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().lapisPerGlobeByLevel, level), 1);
  }

  @Handle(priority = EventPriority.MONITOR, ignoreCancelled = false)
  @ReceiveCancelledEvents
  public void on(EntityPickupItemEvent e) {
    if (!(e.entity() instanceof PlayerRef player) || !GlobePickups.isGlobe(e.item()) || e.item().isValid()) {
      return;
    }
    int level = getActiveLevel(player);
    if (level > 0) {
      int banked = player.data().getOrDefault(MARROW, 0);
      player.data().set(MARROW, Math.min(getConfig().bankCap, banked + byLevel(getConfig().lapisPerGlobeByLevel, level)));
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EnchantItemEvent e) {
    PlayerRef player = e.player();
    if (getActiveLevel(player) > 0 && player.data().getOrDefault(MARROW, 0) > 0) {
      fire(player, null, e.table().location(), false, e);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    EnchantItemEvent enchant = context(EnchantItemEvent.class);
    if (enchant == null) {
      return Outcome.MISSED;
    }
    PlayerRef player = use.player();
    int banked = player.data().getOrDefault(MARROW, 0);
    int paid = Math.min(banked, enchant.button() + 1);
    if (paid <= 0) {
      return Outcome.MISSED;
    }
    player.data().set(MARROW, banked - paid);
    AdaptApi.scheduler().runEntity(player, () -> {
      if (player.isOnline()) {
        player.inventory().addItem(AdaptApi.platform().host().items().create(LAPIS, paid));
      }
    }, 1);
    Loc table = enchant.table().location().add(0.5D, 1D, 0.5D);
    TragoulCues.flyIn(AdaptApi.platform().host().items().create(LAPIS), table, player, paid);
    TragoulCues.play(this, table, TragOulDeclarations.CUE_MARROW_LAPIS,
        TragoulCues.toward(table, player.location().add(0D, 1D, 0D)).build(), FxPriority.TRANSITION, player,
        (FxEmitter fx) -> fx.sound(Sounds.BLOCK_AMETHYST_BLOCK_CHIME, 0.7F, 0.8F));
    return Outcome.INSTANT;
  }

  @ConfigDescription("Collected globes bank marrow that pays back the lapis of your next enchants.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Lapis each collected globe banks at levels 1, 2 and 3.", impact = "Higher values pay for more enchants per globe.")
    int[] lapisPerGlobeByLevel = {1, 2, 3};
    @ConfigDoc(value = "Most lapis the marrow bank holds.", impact = "Higher values let you save up more marrow.")
    int bankCap = 64;
  }
}
