package art.arcane.adapt.content.mutation.pairs.axes;

import art.arcane.adapt.api.AdaptApi;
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
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.chronos.ChronosBorrowedTime;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.AxesDeclarations;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.api.content.ReceiveCancelledEvents;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.fx.ParticleSpec;
import art.arcane.adapt.platform.value.Id;
import org.jetbrains.annotations.Nullable;

/**
 * Axes leading Chronos, third ability: part of every hit you take with an axe in hand becomes Borrowed Time debt, paid
 * back over a few seconds, and every axe kill erases part of what is still owed.
 */
public final class GrowthRings extends PairAbility<GrowthRings.Config> {
  private static final Id OAK_LOG = Id.minecraft("oak_log");

  public GrowthRings(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("stripped_oak_wood"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().deferShareByLevel, level), 0), 1);
    statLore(v, Format.f(byLevel(getConfig().erasePerKillByLevel, level), 0), 2);
  }

  @LearnerOnly(Actor.VICTIM)
  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageEvent e) {
    if (e.isCancelled() || e.damage() <= 0D || !(e.entity() instanceof PlayerRef player) || getActiveLevel(player) <= 0
        || !AxesKit.countsAsAxe(player, player.inventory().mainHand())) {
      return;
    }
    fire(player, null, player.location(), false, e);
  }

  /** Turns the held-back part of a hit that went through into debt; Borrowed Time finishes its own share. */
  @ReceiveCancelledEvents
  @Handle(priority = EventPriority.MONITOR, ignoreCancelled = false)
  public void finish(EntityDamageEvent e) {
    ChronosBorrowedTime borrowed = borrowed();
    if (borrowed != null && e.entity() instanceof PlayerRef) {
      borrowed.debt.finish(e);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    EntityDamageEvent e = context(EntityDamageEvent.class);
    PlayerRef player = use.player();
    ChronosBorrowedTime borrowed = borrowed();
    if (e == null || borrowed == null) {
      return Outcome.MISSED;
    }
    double hit = e.finalDamage();
    if (hit <= 0D || hit >= player.health() + player.absorption()) {
      return Outcome.MISSED;
    }
    double rest = Math.max(0D, hit - player.absorption());
    double fraction = byLevel(getConfig().deferShareByLevel, use.level()) * (rest / hit);
    double before = e.damage();
    borrowed.debt.defer(player, e, fraction, 0D, getConfig().paybackSeconds);
    if (e.damage() >= before) {
      return Outcome.MISSED;
    }
    ring(player, false);
    return Outcome.QUIET;
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDeathEvent e) {
    PlayerRef player = e.killer();
    if (player == null || getActiveLevel(player) <= 0 || Mutations.farmed(player, e.entity())
        || !(AxesKit.countsAsAxe(player, player.inventory().mainHand()) || AxesKit.isThrownAxe(e.directDamager()))) {
      return;
    }
    ChronosBorrowedTime borrowed = borrowed();
    if (borrowed != null && borrowed.debt.erase(player.uuid(), byLevel(getConfig().erasePerKillByLevel, getActiveLevel(player))) > 0D) {
      ring(player, true);
    }
  }

  private void ring(PlayerRef player, boolean pop) {
    Fx.cue(this, player, new FxCue(AxesDeclarations.CUE_GROWTH_RING, FxArgs.builder().flag("pop", pop).build()), FxPriority.COMBAT,
        FxKind.AESTHETIC, player, (FxEmitter fallback) -> {
          ParticleSpec bark = Particles.blockCrack(AdaptApi.platform().host().items().blockState(OAK_LOG));
          fallback.ring(bark, pop ? 1.3D : 0.8D, pop ? 16 : 10, 0.05D);
          if (pop) {
            fallback.particle(bark, 8, 0D, 1.1D, 0D, 0.25D, 0.05D)
                .sound(Sounds.BLOCK_WOOD_BREAK, 0.6F, 0.8F)
                .sound(Sounds.BLOCK_NOTE_BLOCK_HAT, 0.5F, 1.4F);
          } else {
            fallback.sound(Sounds.BLOCK_WOOD_BREAK, 0.3F, 1.4F);
          }
        });
  }

  private static @Nullable ChronosBorrowedTime borrowed() {
    ChronosBorrowedTime borrowed = PairAbility.owned(ChronosBorrowedTime.ID, ChronosBorrowedTime.class);
    return borrowed == null || !borrowed.isEnabled() ? null : borrowed;
  }

  @ConfigDescription("Part of every hit taken with an axe in hand is deferred as Borrowed Time debt; axe kills erase debt.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Share of every hit after armor that is deferred at levels 1, 2 and 3.", impact = "Higher values push more of each hit into debt.")
    double[] deferShareByLevel = {0.2D, 0.3D, 0.4D};
    @ConfigDoc(value = "Points of outstanding debt each axe kill erases at levels 1, 2 and 3.", impact = "Higher values let kills clear more of the debt.")
    double[] erasePerKillByLevel = {4D, 6D, 8D};
    @ConfigDoc(value = "Seconds the deferred damage is paid back over, one payment each second.", impact = "Higher values spread the debt thinner and give kills more time to erase it.")
    int paybackSeconds = 6;
  }
}
