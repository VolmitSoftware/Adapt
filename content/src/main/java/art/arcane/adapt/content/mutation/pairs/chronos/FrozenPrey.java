package art.arcane.adapt.content.mutation.pairs.chronos;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.viewer.LayerPort;
import art.arcane.adapt.api.viewer.LayerSpec;
import art.arcane.adapt.content.adaptation.chronos.ChronosFidelity;
import art.arcane.adapt.content.adaptation.chronos.ChronosStasisField;
import art.arcane.adapt.content.adaptation.stealth.StealthAssassinate;
import art.arcane.adapt.content.adaptation.stealth.upgraded.DeathMark;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.value.Id;

/**
 * Chronos leading Stealth, third ability: a mob pinned in your field has not seen you. Your hits on it carry part of
 * Assassinate's multiplier, and Death Mark, which fuses Assassinate, treats the hit as unseen.
 */
public final class FrozenPrey extends PairAbility<FrozenPrey.Config> {
  private static final Id CUE = Id.adapt("chronos/frozen_prey");

  private static final long OPENING_MILLIS = 250L;

  private final StasisKit.FieldWatch fields = new StasisKit.FieldWatch(this, this::opened);

  public FrozenPrey(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("gray_dye"));
    requires(ChronosStasisField.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().shareByLevel, level), 0), 1);
  }

  /** Each mob the owner's field pins wears dimmed eyes for the owner while the field holds it. */
  private void opened(StasisKit.Field field) {
    PlayerRef owner = AdaptApi.platform().host().player(field.owner());
    if (owner == null || getActiveLevel(owner) <= 0 || !LayerPort.current().available()) {
      return;
    }
    AdaptApi.scheduler().runAt(field.center(), () -> {
      for (LivingRef pinned : StasisKit.pinned(this, field, StasisKit.MAX_PINNED)) {
        LayerPort.current().show(pinned, LayerSpec.of(ChronosFidelity.DIM_EYES_LAYER).forTicks(field.ticks())
            .onlyFor(owner));
      }
      field.onEnd(() -> AdaptApi.scheduler().runAt(field.center(), () -> {
        for (LivingRef pinned : StasisKit.pinned(this, field, StasisKit.MAX_PINNED)) {
          LayerPort.current().hide(pinned, ChronosFidelity.DIM_EYES_LAYER);
        }
      }));
    }, 2L);
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageByEntityEvent e) {
    if (!fields.any() || e.cause() != DamageCause.ENTITY_ATTACK || !(e.damager() instanceof PlayerRef player)
        || !(e.entity() instanceof LivingRef target) || getActiveLevel(player) <= 0
        || fields.pinning(player.uuid(), target) == null) {
      return;
    }
    fire(player, target, target.location(), false, e);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    fields.endAll(e.player().uuid());
  }

  @Override
  public Outcome run(BlockUse use) {
    EntityDamageByEntityEvent e = context(EntityDamageByEntityEvent.class);
    if (e == null || !(use.target() instanceof LivingRef target)) {
      return Outcome.MISSED;
    }
    PlayerRef player = use.player();
    DeathMark mark = PairAbility.owned(DeathMark.ID, DeathMark.class);
    if (mark != null && mark.isEnabled() && mark.getActiveLevel(player) > 0) {
      mark.open(player, target, OPENING_MILLIS);
    }
    double bonus = (multiplier(player) - 1D) * byLevel(getConfig().shareByLevel, use.level());
    if (bonus > 0D) {
      e.setDamage(e.damage() * (1D + bonus));
    }
    cue(target.location().add(0D, 1D, 0D), FxCue.of(CUE), FxPriority.COMBAT, FxKind.AESTHETIC, player,
        (FxEmitter cueFx) -> cueFx
        .burst(Particles.SCULK_SOUL, 6, 0.3D));
    return Outcome.INSTANT;
  }

  /** Assassinate's multiplier at the level it works at for the player, lent by Death Mark; level 1 otherwise. */
  static double multiplier(PlayerRef player) {
    StealthAssassinate assassinate = PairAbility.owned(StealthAssassinate.ID, StealthAssassinate.class);
    if (assassinate == null || !assassinate.isEnabled()) {
      return 1D;
    }
    int level = Mutations.level(assassinate, (Adaptation<?> held) -> held.getActiveLevel(player));
    return assassinate.getMultiplier(Math.max(1, level));
  }

  @ConfigDescription("Mobs pinned in your stasis field have not seen you, so your hits carry part of Assassinate's multiplier.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Share of Assassinate's extra damage your hits on pinned mobs carry at levels 1, 2 and 3.", impact = "Higher values hit pinned mobs harder.")
    double[] shareByLevel = {0.4D, 0.6D, 0.8D};
  }
}
