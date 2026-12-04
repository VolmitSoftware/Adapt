package art.arcane.adapt.content.mutation.pairs.architect;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.content.adaptation.architect.ArchitectWirelessRedstone;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockPlaceEvent;
import art.arcane.adapt.platform.event.entity.ProjectileHitEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;

import java.util.List;

/** Architect leading Ranged, third ability: an arrow hitting a target block you placed fires your Redstone Remotes. */
public final class SignalArrow extends PairAbility<SignalArrow.Config> {
  private static final Id TARGET = Id.minecraft("target");
  private final PlacedBlocks targets = new PlacedBlocks(64);

  public SignalArrow(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("redstone_torch"));
    requires(ArchitectWirelessRedstone.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().reachByLevel, level), 1);
    statLore(v, byLevel(getConfig().remotesByLevel, level), 2);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(BlockPlaceEvent e) {
    if (TARGET.equals(e.block().type()) && getActiveLevel(e.player()) > 0) {
      targets.record(e.player(), e.block());
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(ProjectileHitEvent e) {
    BlockRef hit = e.hitBlock();
    ProjectileRef arrow = e.projectile();
    if (hit == null || arrow == null || !TARGET.equals(hit.type()) || !(arrow.shooter() instanceof PlayerRef player)
        || !arrow.type().path().contains("arrow") || getActiveLevel(player) <= 0
        || !targets.placedBy(hit, player.uuid())) {
      return;
    }
    fire(player, null, hit.center(), false);
  }

  @Handle
  public void on(PlayerQuitEvent e) {
    targets.forget(e.player().uuid());
  }

  @Override
  public Outcome run(BlockUse use) {
    List<ItemRef> remotes = Remotes.bound(use.player(), byLevel(getConfig().reachByLevel, use.level()));
    int most = byLevel(getConfig().remotesByLevel, use.level());
    int sent = 0;
    for (ItemRef remote : remotes) {
      if (sent >= most) {
        break;
      }
      if (Remotes.pulse(use.player(), remote, use.center().position())) {
        sent++;
      }
    }
    return sent > 0 ? Outcome.INSTANT : Outcome.MISSED;
  }

  @ConfigDescription("An arrow hitting your own target block fires your Redstone Remotes.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Farthest a remote's bound block may be from you at levels 1, 2 and 3, in blocks.", impact = "Higher values reach farther machines.")
    int[] reachByLevel = {32, 64, 96};
    @ConfigDoc(value = "Most remotes one hit fires at levels 1, 2 and 3.", impact = "Higher values start more machines at once.")
    int[] remotesByLevel = {1, 2, 3};

    public Config() {
      cooldownMillisByLevel = new long[]{1_000L, 1_000L, 1_000L};
    }
  }
}
