package art.arcane.adapt.content.mutation.pairs.brewing;

import art.arcane.adapt.api.viewer.LayerLook;
import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.viewer.LayerPort;
import art.arcane.adapt.api.viewer.LayerSpec;
import art.arcane.adapt.content.golem.GolemBody;
import art.arcane.adapt.content.golem.GolemHandle;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.BrewingDeclarations;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.PotionSplashEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;

import java.util.List;
import java.util.Set;

/**
 * Brewing leading Golemancy, third ability: a Bottled Decay splash ages your copper golem one patina stage, for more
 * armor under Copper Frame, and a Bottled Haste splash scrapes it back one stage, for more speed. The golem is waxed
 * for the hold time so the stage stays put, then weathers on as usual.
 */
public final class PatinaBrew extends PairAbility<PatinaBrew.Config> {
  private static final Id FRONT = LayerLook.declare(Id.adapt("brewing/patina_front"), LayerLook.tint(Id.minecraft("oxidized_copper"), 0xCC4FA88A));
  private static final int FRONT_TICKS = 16;
  private static final Id DECAY = Id.minecraft("wither");
  private static final Id HASTE = Id.minecraft("haste");
  private static final int TOP_STAGE = 3;

  public PatinaBrew(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("oxidized_copper"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(byLevel(getConfig().holdMillisByLevel, level), 0), 1);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PotionSplashEvent e) {
    PlayerRef thrower = e.isCancelled() ? null : Brews.brewerThrew(e.potion(), e.item());
    if (thrower == null || getActiveLevel(thrower) <= 0 || !Brews.carries(e.effects(), Set.of(DECAY, HASTE))) {
      return;
    }
    fire(thrower, null, e.potion().location(), false, e);
  }

  @Override
  public Outcome run(BlockUse use) {
    PotionSplashEvent e = context(PotionSplashEvent.class);
    List<GolemHandle> golems = e == null ? List.of() : SplashedGolems.among(use.player(), e.affected().keySet());
    int step = Brews.carries(e == null ? List.of() : e.effects(), Set.of(DECAY)) ? 1 : -1;
    long holdTicks = byLevel(getConfig().holdMillisByLevel, use.level()) / 50L;
    int changed = 0;
    for (GolemHandle golem : golems) {
      MobRef body = golem.entity();
      if (golem.body() != GolemBody.COPPER) {
        continue;
      }
      int stage = Math.max(0, Math.min(TOP_STAGE, body.weatheringStage() + step));
      if (stage == body.weatheringStage()) {
        continue;
      }
      body.setWeathering(stage, true);
      AdaptApi.scheduler().runEntity(body, () -> {
        if (body.isValid() && body.weatheringStage() == stage) {
          body.setWeathering(stage, false);
        }
      }, holdTicks);
      if (LayerPort.current().available()) {
        LayerPort.current().show(body, LayerSpec.of(FRONT).value(stage).tint(Rgb.of(step > 0 ? 0x4FA88A : 0xD8885A))
            .forTicks(FRONT_TICKS));
      }
      cue(body.location().add(0D, 1D, 0D), FxCue.of(BrewingDeclarations.Cues.PATINA_FRONT), FxPriority.TRANSITION, FxKind.AESTHETIC, use.player(),
          (FxEmitter fallback) -> fallback
          .particle(step > 0 ? Particles.WAX_ON : Particles.SCRAPE, 12, 0.4D, 0.5D, 0.4D, 0D, 0D));
      changed++;
    }
    return changed > 0 ? Outcome.INSTANT : Outcome.MISSED;
  }

  @ConfigDescription("Bottled Decay ages your copper golem one patina stage and Bottled Haste scrapes it back one.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "How long the new stage holds before weathering resumes, at levels 1, 2 and 3, in milliseconds.", impact = "Higher values keep the chosen stage longer.")
    long[] holdMillisByLevel = {600_000L, 1_200_000L, 1_800_000L};
  }
}
