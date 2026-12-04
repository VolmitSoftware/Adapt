package art.arcane.adapt.content.mutation.pairs.architect;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.architect.ArchitectWirelessRedstone;
import art.arcane.adapt.content.adaptation.blocking.BlockingBastionStance;
import art.arcane.adapt.content.adaptation.blocking.BlockingShields;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerToggleSneakEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;

import java.util.List;

/** Architect leading Blocking, second ability: taking Bastion Stance pulses your nearest bound Redstone Remote. */
public final class GateGuard extends PairAbility<GateGuard.Config> {
  public GateGuard(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("redstone_torch"));
    requires(BlockingBastionStance.ID, ArchitectWirelessRedstone.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().reachByLevel, level), 0), 1);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerToggleSneakEvent e) {
    PlayerRef player = e.player();
    if (!e.isSneaking() || getActiveLevel(player) <= 0) {
      return;
    }
    BlockingBastionStance stance = owned(BlockingBastionStance.ID, BlockingBastionStance.class);
    if (stance != null && Parents.level(stance, player) > 0 && BlockingShields.held(stance, player)) {
      fire(player, null, player.location(), false);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    List<ItemRef> remotes = Remotes.bound(use.player(), byLevel(getConfig().reachByLevel, use.level()));
    return !remotes.isEmpty() && Remotes.pulse(use.player(), remotes.getFirst(), shield(use.player())) ? Outcome.INSTANT : Outcome.MISSED;
  }

  private static Vec3 shield(PlayerRef player) {
    return player.location().position().add(0D, 1.1D, 0D).add(player.location().direction().withY(0D).multiply(0.4D));
  }

  @ConfigDescription("Taking Bastion Stance pulses your bound Redstone Remote.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Farthest the remote's bound block may be at levels 1, 2 and 3, in blocks.", impact = "Higher values reach gates farther away.")
    double[] reachByLevel = {16D, 32D, 64D};

    public Config() {
      cooldownMillisByLevel = new long[]{4_000L, 3_000L, 2_000L};
    }
  }
}
