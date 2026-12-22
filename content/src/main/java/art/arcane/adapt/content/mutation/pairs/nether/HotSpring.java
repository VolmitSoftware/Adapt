package art.arcane.adapt.content.mutation.pairs.nether;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.axe.AxeFidelity;
import art.arcane.adapt.content.adaptation.nether.NetherBlazeFeed;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.NetherDeclarations;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;

import java.util.Set;

/**
 * Nether leading Seaborne, second ability: swimming in water above magma or beside lava feeds you as Blaze Leech does,
 * with Regeneration while you stay in it.
 */
public final class HotSpring extends PairAbility<HotSpring.Config> {
  private static final Set<Id> HEAT = Set.of(Id.minecraft("magma_block"), Id.minecraft("lava"));
  private static final int REACH = 2;

  public HotSpring(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("nautilus_shell"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().healByLevel, level), 0), 1);
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerMoveEvent e) {
    PlayerRef player = e.player();
    if (!e.changedPosition() || !player.isInWater() || getActiveLevel(player) <= 0 || !warm(player)) {
      return;
    }
    fire(player, null, player.location(), false);
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    double heal = Math.min(byLevel(getConfig().healByLevel, use.level()), player.maxHealth() - player.health());
    if (heal > 0D) {
      player.setHealth(player.health() + heal);
    }
    NetherBlazeFeed.feed(this, player, getConfig().foodRestore, getConfig().saturationRestore, getConfig().regenTicks, 0, true, null);
    AxeFidelity.cue(this, player, NetherDeclarations.Cues.HOT_SPRING, FxArgs.EMPTY, FxPriority.AMBIENT,
        FxKind.AESTHETIC, player,
        () -> fx(player.location().add(0D, 0.5D, 0D), FxPriority.AMBIENT, FxKind.AESTHETIC,
        player).burst(Particles.BUBBLE, 6, 0.4D));
    return Outcome.INSTANT;
  }

  /** Magma or lava below the swimmer, or lava beside them, within two blocks. */
  static boolean warm(PlayerRef player) {
    BlockRef feet = player.world().blockAt(player.location());
    for (int dx = -REACH; dx <= REACH; dx++) {
      for (int dy = -REACH - 1; dy <= 0; dy++) {
        for (int dz = -REACH; dz <= REACH; dz++) {
          if (HEAT.contains(feet.relative(dx, dy, dz).type())) {
            return true;
          }
        }
      }
    }
    return false;
  }

  @ConfigDescription("Swimming in warm water heals and feeds you as Blaze Leech does.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Health restored each time, at levels 1, 2 and 3.", impact = "Higher values heal faster.")
    double[] healByLevel = {2D, 3D, 4D};
    @ConfigDoc(value = "Hunger restored each time.", impact = "Higher values keep you fed.")
    double foodRestore = 1D;
    @ConfigDoc(value = "Saturation restored each time.", impact = "Higher values keep you full longer.")
    double saturationRestore = 0.6D;
    @ConfigDoc(value = "Regeneration given each time, in ticks.", impact = "Higher values keep healing between pulses.")
    int regenTicks = 100;

    public Config() {
      cooldownMillisByLevel = new long[]{3500L, 3000L, 2500L};
    }
  }
}
