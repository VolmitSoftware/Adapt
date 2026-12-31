package art.arcane.adapt.content.mutation.pairs.excavation;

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
import art.arcane.adapt.content.adaptation.excavation.ExcavationFidelity;
import art.arcane.adapt.content.adaptation.excavation.upgraded.Landshaper;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockBreakEvent;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.entity.EntityTargetEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockRef;

/**
 * Excavation leading Nether, second ability: a Burrow into soul sand or soul soil hides you in the ground. While you
 * stay in the shaft you take no fire damage and ghasts lose track of you.
 */
public final class SoulBurrow extends PairAbility<SoulBurrow.Config> {
  private static final Id GHAST = Id.minecraft("ghast");
  private final ShaftLog shafts = new ShaftLog();

  public SoulBurrow(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("soul_sand"));
    requires(Landshaper.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(byLevel(getConfig().lastsMillisByLevel, level), 0), 1);
  }

  @LearnerOnly(Actor.PLAYER)
  @Handle(priority = EventPriority.MONITOR)
  public void on(BlockBreakEvent e) {
    PlayerRef player = e.player();
    if (getActiveLevel(player) <= 0) {
      return;
    }
    BlockRef start = Burrows.sunk(e);
    if (start != null && Digging.is(start.type(), "soul_sand", "soul_soil")) {
      Burrows.afterDig(player, start, (Burrows.Shaft shaft) -> fire(player, null, start.location(), false, shaft));
    }
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageEvent e) {
    if (e.entity() instanceof PlayerRef player && fiery(e.cause()) && shafts.inside(player) != null) {
      e.setCancelled(true);
      player.setFireTicks(0);
    }
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityTargetEvent e) {
    if (GHAST.equals(e.entity().type()) && e.target() instanceof PlayerRef player && shafts.inside(player) != null) {
      e.setCancelled(true);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    shafts.forget(e.player().uuid());
  }

  @Override
  public Outcome run(BlockUse use) {
    Burrows.Shaft shaft = context(Burrows.Shaft.class);
    if (shaft == null) {
      return Outcome.MISSED;
    }
    long lasts = byLevel(getConfig().lastsMillisByLevel, use.level());
    shafts.put(use.player(), shaft, lasts);
    Loc mid = new Loc(use.player().world(), shaft.x() + 0.5D, shaft.bottomY(), shaft.z() + 0.5D);
    boolean walls = ExcavationFidelity.anchor(mid, "soul_shaft", use.player().uuid().toString(), "soul_shaft",
        FxArgs.builder().number("height", shaft.depth()).build(), (int) (lasts / 50L)).isPresent();
    if (!walls) {
      fx(use.player().location(), FxPriority.GAMEPLAY, FxKind.AESTHETIC, use.player())
          .particle(Particles.SOUL, 10, 0, 0.5D, 0, 0.4D, 0.02D);
    }
    return Outcome.INSTANT;
  }

  private static boolean fiery(DamageCause cause) {
    return cause == DamageCause.FIRE || cause == DamageCause.FIRE_TICK || cause == DamageCause.HOT_FLOOR
        || cause == DamageCause.CAMPFIRE;
  }

  @ConfigDescription("A Burrow into soul sand or soul soil hides you from fire and ghasts while you stay in it.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Milliseconds the soul shaft hides you at levels 1, 2 and 3.", impact = "Higher values keep you hidden longer.")
    long[] lastsMillisByLevel = {12_000L, 24_000L, 45_000L};
  }
}
