package art.arcane.adapt.content.mutation.pairs.excavation;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.excavation.ExcavationClodHurler;
import art.arcane.adapt.content.adaptation.excavation.ExcavationFidelity;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.ProjectileHitEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;
import org.jetbrains.annotations.Nullable;

/**
 * Excavation leading Swords, second ability: clods blind what they hit for a moment, and the next sword hit on that
 * blinded mob lands as a focused duel strike, whatever crowd is around.
 */
public final class DirtInTheEyes extends PairAbility<DirtInTheEyes.Config> {
  private static final Rgb DIRT = new Rgb(120, 90, 60);
  private static final Id BLINDNESS = Id.minecraft("blindness");
  private final Marks marks = new Marks();

  public DirtInTheEyes(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("coarse_dirt"));
    requires(ExcavationClodHurler.ID);
    Clods.route(this, this::clod);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(byLevel(getConfig().blindTicksByLevel, level) * 50D, 1), 1);
    statLore(v, Format.pc(getConfig().focusBonus, 0), 2);
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(ProjectileHitEvent e) {
    clod(Clods.of(e));
  }

  private void clod(@Nullable Clods.Hit hit) {
    if (hit != null && getActiveLevel(hit.owner()) > 0) {
      fire(hit.owner(), hit.target(), hit.impact(), false, hit);
    }
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageByEntityEvent e) {
    PlayerRef owner = Marks.meleeAttacker(e);
    if (owner == null || getActiveLevel(owner) <= 0) {
      return;
    }
    if (!Double.isNaN(marks.spend(e, ItemKinds::isSword))) {
      fire(owner, e.entity(), e.entity().location(), false, e);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    marks.forget(e.player().uuid());
  }

  @Override
  public Outcome run(BlockUse use) {
    Clods.Hit hit = context(Clods.Hit.class);
    if (hit != null) {
      int ticks = byLevel(getConfig().blindTicksByLevel, use.level());
      hit.target().addEffect(EffectInstance.of(BLINDNESS, ticks, 0));
      marks.mark(use.player(), hit.target(), 1D, ticks * 50L);
      if (!(hit.target() instanceof PlayerRef)) {
        ExcavationFidelity.layer(hit.target(), "dirt_face", 0, null, ticks);
      }
      ExcavationFidelity.outline(getId().toString(), use.player(), hit.target(), DIRT, ticks);
      ExcavationFidelity.cue(this, hit.target().location(), "dirt_smear", FxArgs.builder()
              .vector("direction", use.player().location().direction()).number("eye", hit.target().height() * 0.85D)
              .build(), FxPriority.COMBAT, FxKind.AESTHETIC, use.player(),
          (FxEmitter fx) -> fx.particle(Particles.SMOKE, 8, 0, hit.target().height() * 0.85D, 0, 0.2D, 0.02D));
      return Outcome.INSTANT;
    }
    EntityDamageByEntityEvent strike = context(EntityDamageByEntityEvent.class);
    if (strike == null) {
      return Outcome.MISSED;
    }
    strike.setDamage(strike.damage() * (1D + getConfig().focusBonus));
    ExcavationFidelity.cue(this, strike.entity().location().add(0D, 1D, 0D), "focused_strike", FxArgs.builder()
            .vector("direction", use.player().location().direction()).build(), FxPriority.COMBAT, FxKind.AESTHETIC,
        use.player(), (FxEmitter fx) -> fx.particle(Particles.CRIT, 10, 0, 0.3D, 0, 0.3D, 0.1D));
    return Outcome.INSTANT;
  }

  @ConfigDescription("Clods blind what they hit, and your next sword hit on it lands as a focused strike.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Blindness on the hit mob at levels 1, 2 and 3, in ticks.", impact = "Higher values blind longer and keep the focused strike open longer.")
    int[] blindTicksByLevel = {20, 30, 40};
    @ConfigDoc(value = "Extra damage share of the focused sword hit on a blinded mob.", impact = "Higher values make the follow-up hit stronger.")
    double focusBonus = 0.3D;
  }
}
