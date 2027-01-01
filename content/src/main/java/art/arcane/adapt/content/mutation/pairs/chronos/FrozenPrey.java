package art.arcane.adapt.content.mutation.pairs.chronos;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.StatLines;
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
import art.arcane.adapt.api.viewer.LayerPort;
import art.arcane.adapt.api.viewer.LayerSpec;
import art.arcane.adapt.content.adaptation.chronos.ChronosCues;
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
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;

/**
 * Chronos leading Stealth, third ability: a mob pinned in your field has not seen you. Your hits on it carry part of
 * Assassinate's multiplier, and Death Mark, which fuses Assassinate, treats the hit as unseen.
 */
public final class FrozenPrey extends PairAbility<FrozenPrey.Config> {
  private static final Id CUE = Id.adapt("chronos/frozen_prey");
  private static final Id WOOL_HIT = Id.minecraft("block.wool.hit");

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

  @LearnerOnly(Actor.DAMAGER)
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
    Vec3 toward = towardAttacker(target, player);
    double height = target.height();
    Loc struck = struckPoint(target, player);
    cue(struck, new FxCue(CUE, FxArgs.builder().vector("direction", toward.multiply(-1D)).number("height", height).build()),
        FxPriority.COMBAT, FxKind.AESTHETIC, player, (FxEmitter cueFx) -> cueFx
        .particle(Particles.SMOKE, 3, 0D, 0D, 0D, 0.1D, 0D)
        .particle(ChronosCues.fallingSand(), 3, 0D, -0.1D * height, 0D, 0.1D, 0D)
        .sound(WOOL_HIT, 0.5F, 0.8F)
        .sound(Sounds.BLOCK_SAND_STEP, 0.3F, 1.2F));
    return Outcome.INSTANT;
  }

  /** The level unit vector from {@code target} toward {@code attacker}; the target's own facing when they overlap. */
  static Vec3 towardAttacker(LivingRef target, PlayerRef attacker) {
    Vec3 flat = attacker.location().position().subtract(target.location().position()).withY(0D);
    if (flat.lengthSquared() > 1.0E-6D) {
      return flat.normalize();
    }
    Vec3 facing = target.location().direction().withY(0D);
    return facing.lengthSquared() > 1.0E-6D ? facing.normalize() : new Vec3(0D, 0D, 1D);
  }

  /** Where the hit lands: 0.6 of the target's height, on the side of its body facing the attacker. */
  static Loc struckPoint(LivingRef target, PlayerRef attacker) {
    Vec3 toward = towardAttacker(target, attacker);
    return target.location().add(toward.multiply(target.width() * 0.5D)).add(0D, target.height() * 0.6D, 0D);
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
