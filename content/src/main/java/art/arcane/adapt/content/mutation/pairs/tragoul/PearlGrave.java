package art.arcane.adapt.content.mutation.pairs.tragoul;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.Fx;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.content.adaptation.tragoul.ServantRise;
import art.arcane.adapt.content.adaptation.tragoul.TragoulCues;
import art.arcane.adapt.content.adaptation.tragoul.TragoulSkeletalServant;
import art.arcane.adapt.content.minion.ServantOrder;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.TragOulDeclarations;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.entity.TeleportCause;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.ProjectileLaunchEvent;
import art.arcane.adapt.platform.event.player.PlayerTeleportEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * TragOul leading Rift, second ability: when your ender pearl carries you away, servants you left behind sink and rise
 * again where you land.
 */
public final class PearlGrave extends PairAbility<PearlGrave.Config> {
  private static final Id ENDER_PEARL = Id.minecraft("ender_pearl");

  public PearlGrave(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("ender_pearl"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().servantsByLevel, level), 1);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(ProjectileLaunchEvent e) {
    ProjectileRef pearl = e.projectile();
    if (!ENDER_PEARL.equals(pearl.type()) || !(pearl.shooter() instanceof PlayerRef player)
        || getActiveLevel(player) <= 0 || !readyToFire(player)) {
      return;
    }
    TragoulSkeletalServant pack = ServantRaises.pack();
    if (pack != null && !pack.servants(player.uuid()).isEmpty()) {
      Fx.attach(this, pearl, FxCue.of(TragOulDeclarations.CUE_PEARL_GRAVE), FxKind.AESTHETIC, player);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerTeleportEvent e) {
    PlayerRef player = e.player();
    int level = getActiveLevel(player);
    if (e.cause() != TeleportCause.ENDER_PEARL || level <= 0) {
      return;
    }
    List<MobRef> carried = leftBehind(player, e.from(), e.to());
    if (!carried.isEmpty()) {
      fire(player, null, e.to(), false,
          new Carry(carried.subList(0, Math.min(carried.size(), byLevel(getConfig().servantsByLevel, level)))));
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    Carry carry = context(Carry.class);
    Loc landing = use.at();
    if (carry == null || landing == null) {
      return Outcome.MISSED;
    }
    int moved = 0;
    for (MobRef servant : carry.servants()) {
      if (servant.isValid() && !servant.isDead() && servant.location().sameWorld(landing)) {
        if (!ServantRise.rise(this, servant, landing, use.player(), false)) {
          servant.teleport(landing, TeleportCause.PLUGIN);
        }
        moved++;
      }
    }
    if (moved == 0) {
      return Outcome.MISSED;
    }
    TragoulCues.play(this, landing.add(0, 0.5D, 0), TragOulDeclarations.CUE_PEARL_LANDING, FxArgs.EMPTY,
        FxPriority.GAMEPLAY, use.player(), (FxEmitter fx) -> fx
            .burst(Particles.PORTAL, 20, 0.5D)
            .sound(Sounds.ENTITY_ENDERMAN_TELEPORT, 0.8F, 0.6F));
    return Outcome.INSTANT;
  }

  /** The player's free servants near {@code from} and not already by {@code to}, nearest to {@code from} first. */
  private List<MobRef> leftBehind(PlayerRef player, Loc from, Loc to) {
    TragoulSkeletalServant pack = ServantRaises.pack();
    if (pack == null) {
      return List.of();
    }
    double range = getConfig().carryRange * getConfig().carryRange;
    double gap = getConfig().minimumGap * getConfig().minimumGap;
    List<MobRef> found = new ArrayList<>();
    for (MobRef servant : pack.servants(player.uuid())) {
      Loc at = servant.location();
      if (servant.isValid() && !servant.isDead() && at.sameWorld(to) && at.sameWorld(from)
          && at.distanceSquared(from) <= range && at.distanceSquared(to) > gap
          && pack.order(servant).mode() != ServantOrder.Mode.HOLD) {
        found.add(servant);
      }
    }
    found.sort(Comparator.comparingDouble((MobRef servant) -> servant.location().distanceSquared(from)));
    return found;
  }

  private record Carry(List<MobRef> servants) {
  }

  @ConfigDescription("Servants you leave behind with an ender pearl rise where you land.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Servants one pearl carries at levels 1, 2 and 3.", impact = "Higher values send more servants with one throw.")
    int[] servantsByLevel = {1, 2, 3};
    @ConfigDoc(value = "Blocks from where you threw that a servant can be to follow you.", impact = "Higher values bring servants from further away.")
    double carryRange = 24D;
    @ConfigDoc(value = "Blocks from where you land inside which a servant is already close enough to stay.", impact = "Higher values leave more nearby servants where they are.")
    double minimumGap = 4D;

    public Config() {
      cooldownMillisByLevel = new long[]{20_000L, 14_000L, 9000L};
    }
  }
}
