package art.arcane.adapt.content.mutation.pairs.seaborne;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.field.FieldPort;
import art.arcane.adapt.api.field.FieldSpec;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.seaborrne.SeaborneHydroJet;
import art.arcane.adapt.content.declare.AdaptIds;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.brewing.Brews;
import art.arcane.adapt.content.skill.SeaborneDeclarations;
import art.arcane.adapt.platform.entity.EffectCategory;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerToggleSneakEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/** Seaborne leading Brewing, third ability: players you Hydro Jet past get a copy of your beneficial effects. */
public final class JetWake extends PairAbility<JetWake.Config> {
  public JetWake(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("splash_potion"));
    requires(SeaborneHydroJet.ID);
    SeaborneKit.onJet(this, this::jet);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(byLevel(getConfig().ticksByLevel, level) * 50L, 0), 1);
    statLore(v, byLevel(getConfig().effectsByLevel, level), 2);
  }

  @Handle(priority = EventPriority.MONITOR, ignoreCancelled = true)
  public void on(PlayerToggleSneakEvent e) {
    if (SeaborneKit.jetted(e)) {
      jet(e.player(), e.player().velocity().normalize());
    }
  }

  private void jet(PlayerRef player, Vec3 heading) {
    if (getActiveLevel(player) <= 0 || shared(player, 1).isEmpty()) {
      return;
    }
    Set<UUID> passed = new HashSet<>();
    if (FieldPort.current().available()) {
      FieldPort.current().attach(player, FieldSpec.builder(AdaptIds.EntityStyles.FIELD, getConfig().reach)
          .shape(FieldSpec.Shape.CYLINDER, 1.5D)
          .lifetimeTicks(getConfig().watchTicks)
          .owner(player)
          .args(FxArgs.builder().id("look", SeaborneDeclarations.Cues.JET_WAKE).build())
          .build());
    }
    SeaborneKit.followJet(player, getConfig().watchTicks, (int tick) -> {
      for (LivingRef nearby : SeaborneKit.around(player, player.location(), getConfig().reach)) {
        if (nearby instanceof PlayerRef ally && passed.add(ally.uuid())) {
          fire(player, ally, ally.location(), false);
        }
      }
      return passed.size() < getConfig().maxAllies;
    });
  }

  @Override
  public Outcome run(BlockUse use) {
    if (!(use.target() instanceof PlayerRef ally)) {
      return Outcome.MISSED;
    }
    int ticks = byLevel(getConfig().ticksByLevel, use.level());
    List<EffectInstance> copies = new ArrayList<>();
    for (EffectInstance effect : shared(use.player(), byLevel(getConfig().effectsByLevel, use.level()))) {
      int duration = effect.isInfinite() ? ticks : Math.min(ticks, effect.durationTicks());
      copies.add(EffectInstance.of(effect.type(), duration, effect.amplifier()));
    }
    if (copies.isEmpty()) {
      return Outcome.MISSED;
    }
    AdaptApi.scheduler().runEntity(ally, () -> {
      for (EffectInstance copy : copies) {
        ally.addEffect(copy);
      }
    });
    cue(ally.location().add(0D, 1D, 0D), new FxCue(SeaborneDeclarations.Cues.WAKE_SHARE, FxArgs.builder().entity("source", use.player().uuid()).build()), FxPriority.GAMEPLAY, FxKind.AESTHETIC, use.player(), (FxEmitter fallback) -> fallback
        .particle(Particles.WITCH, 10, 0D, 0D, 0D, 0.4D, 0D));
    return Outcome.INSTANT;
  }

  private static List<EffectInstance> shared(PlayerRef player, int count) {
    List<EffectInstance> helpful = new ArrayList<>();
    for (EffectInstance effect : Brews.runningBrews(player)) {
      if (AdaptApi.platform().host().registries().effectCategory(effect.type()) == EffectCategory.BENEFICIAL) {
        helpful.add(effect);
      }
    }
    helpful.sort(Comparator.comparingInt((EffectInstance effect) -> effect.isInfinite() ? Integer.MAX_VALUE : effect.durationTicks()).reversed());
    return helpful.size() > count ? helpful.subList(0, count) : helpful;
  }

  @ConfigDescription("Players you Hydro Jet past get a short copy of your beneficial potion effects.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Ticks the copies last at levels 1, 2 and 3.", impact = "Higher values make shared effects last longer.")
    int[] ticksByLevel = {100, 160, 240};
    @ConfigDoc(value = "Effects shared at levels 1, 2 and 3, longest first.", impact = "Higher values share more of your brews.")
    int[] effectsByLevel = {1, 2, 3};
    @ConfigDoc(value = "Distance in blocks at which you pass a player.", impact = "Higher values share with players farther from your path.")
    double reach = 2.5D;
    @ConfigDoc(value = "Ticks after the jet that players can still be passed.", impact = "Higher values cover longer jets.")
    int watchTicks = 12;
    @ConfigDoc(value = "Most players one jet shares with.", impact = "Higher values share with more of a group.")
    int maxAllies = 4;
  }
}
