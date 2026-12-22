package art.arcane.adapt.content.mutation.pairs.hunter;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.PeriodicDamage;
import art.arcane.adapt.content.adaptation.hunter.HunterFidelity;
import art.arcane.adapt.content.adaptation.hunter.HunterPairCues;
import art.arcane.adapt.content.adaptation.hunter.HunterSnares;
import art.arcane.adapt.content.fx.Looks;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Vec3;

import java.util.function.BiConsumer;

/**
 * Hunter leading Trag'Oul, second ability: a mob caught in your snare bleeds each second while it is held, and you
 * heal for what it loses.
 */
public final class BleedingSnare extends PairAbility<BleedingSnare.Config> {
  private final BiConsumer<PlayerRef, LivingRef> listener = this::caught;

  public BleedingSnare(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("crimson_roots"));
    HunterSnares.CATCH_LISTENERS.add(listener);
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().drainByLevel, level), 1), 1);
    statLore(v, Format.duration(getConfig().drains * 1000L, 0), 2);
  }

  private void caught(PlayerRef owner, LivingRef caught) {
    if (getActiveLevel(owner) > 0) {
      fire(owner, caught, null, Mutations.farmed(owner, caught));
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    LivingRef caught = use.target();
    if (caught == null || !canDamageTarget(use.player(), caught)) {
      return Outcome.MISSED;
    }
    double drain = byLevel(getConfig().drainByLevel, use.level());
    HunterFidelity.layer(caught, HunterFidelity.LAYER_BLEED, 0, HunterFidelity.BLOOD, getConfig().drains * 20);
    for (int second = 1; second <= getConfig().drains; second++) {
      AdaptApi.scheduler().runEntity(caught, () -> bleed(use.player(), caught, drain), second * 20L);
    }
    return Outcome.lasting(caught, getConfig().drains * 20);
  }

  private void bleed(PlayerRef owner, LivingRef caught, double drain) {
    if (!caught.isValid() || caught.isDead() || !owner.isOnline()) {
      return;
    }
    double lost = Math.min(drain, caught.health());
    PeriodicDamage.repeat(caught, lost, owner);
    Vec3 to = owner.location().add(0D, 1D, 0D).position();
    cue(caught.location().add(0D, caught.height() * 0.5D, 0D), new FxCue(HunterPairCues.BLEEDING_SNARE, FxArgs.builder()
            .entity("owner", owner.uuid()).vector("to", to).build()),
        FxPriority.COMBAT, FxKind.AESTHETIC, owner, (FxEmitter emitter) -> {
          Looks.tetherRig(this, caught.location().add(0D, caught.height() * 0.5D, 0D), owner.location().add(0D, 1D, 0D), 10,
              new Rgb(154, 18, 24), FxKind.AESTHETIC, owner);
          emitter.sound(Sounds.BLOCK_POINTED_DRIPSTONE_LAND, 0.4F, 1.4F);
        });

    AdaptApi.scheduler().runEntity(owner, () -> owner.setHealth(Math.min(owner.maxHealth(), owner.health() + lost)));
  }

  @Override
  public void unregister() {
    HunterSnares.CATCH_LISTENERS.remove(listener);
    super.unregister();
  }

  @ConfigDescription("A snared mob bleeds each second while held, and you heal for what it loses.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Health drained each second at levels 1, 2 and 3.", impact = "Higher values bleed snared mobs faster.")
    double[] drainByLevel = {1.5D, 2.5D, 3.5D};
    @ConfigDoc(value = "Seconds the snared mob bleeds, about as long as a snare holds it.", impact = "Higher values drain longer.")
    int drains = 4;
  }
}
