package art.arcane.adapt.content.mutation.pairs.ranged;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.ranged.RangedFidelity;
import art.arcane.adapt.content.adaptation.ranged.RangedPairCues;
import art.arcane.adapt.content.adaptation.ranged.RangedSnares;
import art.arcane.adapt.content.adaptation.ranged.ShotFilter;
import art.arcane.adapt.content.adaptation.stealth.LoseTarget;
import art.arcane.adapt.content.fx.GearRigs;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.TargetRules;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityTargetEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Vec3;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Ranged leading Stealth, third ability: when a mob spots you, as Silent Step's detection notices, your next arrow at
 * it soon after carries Pinning Shot at full strength.
 */
public final class SpottedPin extends PairAbility<SpottedPin.Config> {
  private static final int SPOTTER_LIMIT = 256;
  private final Map<Spotter, Long> spotters = new ConcurrentHashMap<>();

  public SpottedPin(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("ender_eye"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(byLevel(getConfig().windowTicksByLevel, level) * 50D, 1), 1);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void spotted(EntityTargetEvent e) {
    if (e.isCancelled() || !(e.target() instanceof PlayerRef player) || getActiveLevel(player) <= 0) {
      return;
    }
    long now = AdaptApi.clock().tick();
    if (spotters.size() > SPOTTER_LIMIT) {
      spotters.values().removeIf((Long at) -> now - at > 200L);
    }
    spotters.put(new Spotter(player.uuid(), e.entity().uuid()), now);
    RangedFidelity.outline(player, "spotted-" + e.entity().uuid(), e.entity(), new Rgb(230, 230, 80),
        byLevel(getConfig().windowTicksByLevel, getActiveLevel(player)));
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDamageByEntityEvent e) {
    PlayerRef player = ArrowShots.archer(e, getConfig().projectiles);
    if (player == null || !(e.entity() instanceof LivingRef target) || getActiveLevel(player) <= 0) {
      return;
    }
    Long at = spotters.get(new Spotter(player.uuid(), target.uuid()));
    if (at == null || AdaptApi.clock().tick() - at > byLevel(getConfig().windowTicksByLevel, getActiveLevel(player))) {
      return;
    }
    fire(player, target, target.location(), false);
  }

  @Override
  public Outcome run(BlockUse use) {
    if (!(use.target() instanceof LivingRef target) || !canDamageTarget(use.player(), target)) {
      return Outcome.MISSED;
    }
    spotters.remove(new Spotter(use.player().uuid(), target.uuid()));
    RangedSnares.pin(this, target, getConfig().pinAmplifier, getConfig().pinTicks);
    RangedSnares.dampen(target, getConfig().horizontalVelocityFactor);
    use.player().addEffect(EffectInstance.of(Id.minecraft("invisibility"), byLevel(getConfig().vanishTicksByLevel, use.level()), 0)
        .withParticles(false));
    for (LivingRef pursuer : TargetRules.hostiles(this, use.player(), use.player().location(), getConfig().escapeRadius,
        getConfig().maxPursuers)) {
      if (pursuer instanceof MobRef mob && mob.target() != null && mob.target().uuid().equals(use.player().uuid())) {
        LoseTarget.drop(mob);
      }
    }
    cue(target, FxCue.of(RangedPairCues.SPOTTED_PIN), FxPriority.COMBAT, FxKind.AESTHETIC, use.player(),
        (FxEmitter emitter) -> GearRigs.halo(this, target.location().add(0D, 0.2D, 0D), Vec3.UP, 0.9D, 0.45D,
            GearRigs.IRON, 10, FxKind.AESTHETIC, use.player(), GearRigs.FALLBACK));
    return Outcome.INSTANT;
  }

  private record Spotter(UUID player, UUID mob) {
  }

  @ConfigDescription("Shoot the monster that spotted you to pin it, vanish from view and shake off nearby pursuers.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "How long the archer vanishes after pinning a spotter.", impact = "Higher values give more time to reposition.")
    int[] vanishTicksByLevel = {40, 60, 80};
    @ConfigDoc(value = "Range at which visible pursuers lose your trail.", impact = "Higher values shake off more distant pursuers.")
    double escapeRadius = 12D;
    @ConfigDoc(value = "Most pursuers checked by a single escape.", impact = "Higher values help in larger crowds.")
    int maxPursuers = 12;
    @ConfigDoc(value = ShotFilter.PROJECTILES_DOC, impact = ShotFilter.PROJECTILES_IMPACT)
    List<String> projectiles = new ArrayList<>(ShotFilter.ARROWS_AND_TRIDENTS);
    @ConfigDoc(value = "Ticks after being spotted in which the arrow pins, at levels 1, 2 and 3.", impact = "Higher values give more time to answer.")
    int[] windowTicksByLevel = {40, 60, 80};
    @ConfigDoc(value = "Slowness tier of the pin, Pinning Shot's full strength.", impact = "Higher values hold the mob more firmly.")
    int pinAmplifier = 3;
    @ConfigDoc(value = "Ticks the pin lasts, Pinning Shot's full length.", impact = "Higher values hold the mob longer.")
    int pinTicks = 120;
    @ConfigDoc(value = "Share of its sideways speed the pinned mob keeps.", impact = "Lower values stop it harder.")
    double horizontalVelocityFactor = 0.15D;

    public Config() {
      cooldownMillisByLevel = new long[]{15_000L, 12_000L, 9_000L};
    }
  }
}
