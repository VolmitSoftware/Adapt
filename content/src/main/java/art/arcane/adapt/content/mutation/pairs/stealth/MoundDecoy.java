package art.arcane.adapt.content.mutation.pairs.stealth;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.excavation.ExcavationSoftFall;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.PlayerInventoryRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.event.player.PlayerToggleSneakEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;

/**
 * Stealth leading Excavation, second ability: a Shadow Decoy left with a soft ground block in your main hand is packed
 * from it and stands longer. The block is used up.
 */
public final class MoundDecoy extends PairAbility<MoundDecoy.Config> {
  private final DecoyWatch watch = new DecoyWatch();

  public MoundDecoy(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("coarse_dirt"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().lifetimeByLevel, level), 1) + "x", 1);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerToggleSneakEvent e) {
    PlayerRef player = e.player();
    if (getActiveLevel(player) <= 0) {
      return;
    }
    EntityRef decoy = watch.spawned(player);
    if (decoy != null && ExcavationSoftFall.isSoftGround(player.inventory().mainHand().type())) {
      fire(player, null, decoy.location(), false);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    watch.forget(e.player().uuid());
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    PlayerInventoryRef inventory = player.inventory();
    ItemRef held = inventory.mainHand();
    if (!ExcavationSoftFall.isSoftGround(held.type()) || held.amount() <= 0) {
      return Outcome.MISSED;
    }
    EntityRef decoy = DecoyTime.lengthen(player, byLevel(getConfig().lifetimeByLevel, use.level()));
    if (decoy == null) {
      return Outcome.MISSED;
    }
    watch.spawned(player);
    if (held.amount() == 1) {
      inventory.setMainHand(AdaptApi.platform().host().items().empty());
    } else {
      held.setAmount(held.amount() - 1);
      inventory.setMainHand(held);
    }
    fx(decoy.location().add(0, 0.5D, 0), FxPriority.TRANSITION, FxKind.AESTHETIC, player)
        .burst(Particles.CLOUD, 8, 0.4D);
    return Outcome.lasting(decoy, Math.max(1, (int) Math.round(DecoyTime.ticks(player)
        * byLevel(getConfig().lifetimeByLevel, use.level()))));
  }

  @Override
  public void unregister() {
    watch.clear();
    super.unregister();
  }

  @ConfigDescription("A decoy left with a soft ground block in hand is packed from it and stands longer.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "How many times Phantom Decoy's lifetime a packed decoy stands, at levels 1, 2 and 3.", impact = "Higher values keep the decoy up longer.")
    double[] lifetimeByLevel = {1.5D, 2D, 2.5D};
  }
}
