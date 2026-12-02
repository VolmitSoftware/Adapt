package art.arcane.adapt.content.mutation.pairs.pickaxe;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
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
import art.arcane.adapt.api.viewer.HudWidgets;
import art.arcane.adapt.api.viewer.ScreenPort;
import art.arcane.adapt.content.adaptation.pickaxe.PickaxeVein;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.PickaxesDeclarations;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockBreakEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Pickaxes leading Brewing, first ability: each ore a Veinminer chain breaks adds time to the helpful potion effects on
 * you, never past the length each effect had when it was first seen.
 */
public final class BottledVein extends PairAbility<BottledVein.Config> {
  private static final int RING_TICKS = 30;
  static final Set<Id> HELPFUL = Set.of(
      Id.minecraft("speed"), Id.minecraft("haste"), Id.minecraft("strength"), Id.minecraft("jump_boost"),
      Id.minecraft("regeneration"), Id.minecraft("resistance"), Id.minecraft("fire_resistance"),
      Id.minecraft("water_breathing"), Id.minecraft("invisibility"), Id.minecraft("night_vision"),
      Id.minecraft("health_boost"), Id.minecraft("absorption"), Id.minecraft("saturation"), Id.minecraft("luck"),
      Id.minecraft("slow_falling"), Id.minecraft("conduit_power"), Id.minecraft("dolphins_grace"));
  private final Map<UUID, Map<Id, Integer>> lengths = new ConcurrentHashMap<>();

  public BottledVein(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("potion"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(byLevel(getConfig().ticksPerOreByLevel, level) * 50L, 0), 1);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(BlockBreakEvent e) {
    if (e.protectionProbe()) {
      return;
    }
    PlayerRef player = e.player();
    if (!PickaxeSignals.veinBreak(e) || !PickaxeVein.isOre(e.block().type()) || getActiveLevel(player) <= 0) {
      return;
    }
    fire(player, null, e.block().center(), false);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    lengths.remove(e.player().uuid());
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    int extra = byLevel(getConfig().ticksPerOreByLevel, use.level());
    Map<Id, Integer> first = lengths.computeIfAbsent(player.uuid(), (UUID id) -> new ConcurrentHashMap<>());
    first.keySet().removeIf((Id type) -> !player.hasEffect(type));
    List<EffectInstance> extended = new ArrayList<>(4);
    for (EffectInstance effect : player.effects()) {
      if (!HELPFUL.contains(effect.type()) || effect.isInfinite() || effect.ambient()) {
        continue;
      }
      int cap = first.merge(effect.type(), effect.durationTicks(), Math::max);
      int next = Math.min(cap, effect.durationTicks() + extra);
      if (next > effect.durationTicks()) {
        extended.add(EffectInstance.of(effect.type(), next, effect.amplifier())
            .withParticles(effect.particles()).withIcon(effect.icon()));
      }
    }
    for (EffectInstance effect : extended) {
      player.addEffect(effect);
    }
    if (extended.isEmpty()) {
      return Outcome.MISSED;
    }
    Loc ore = use.at() == null ? player.location().add(0, 1, 0) : use.at();
    cue(ore, new FxCue(PickaxesDeclarations.CUE_MOTE, FxArgs.builder().entity("target", player.uuid()).build()),
        FxPriority.AMBIENT, FxKind.AESTHETIC, player,
        (FxEmitter fallback) -> {
        });
    ScreenPort screen = ScreenPort.current();
    if (screen.renders(player)) {
      for (EffectInstance effect : extended) {
        screen.hud(player, HudWidgets.EFFECT_RING, FxArgs.builder().id(HudWidgets.EFFECT, effect.type())
            .flag(HudWidgets.PULSE, true).integer(HudWidgets.TICKS, RING_TICKS).text(HudWidgets.KEY, effect.type().toString()).build());
      }
    } else {
      fx(player.location().add(0, 1, 0), FxPriority.AMBIENT, FxKind.AESTHETIC, player)
          .particle(Particles.WITCH, 3, 0, 0.3D, 0, 0.3D, 0.01D);
    }
    return Outcome.INSTANT;
  }

  @ConfigDescription("Ores a Veinminer chain breaks lengthen the helpful potion effects on you.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Ticks added to each helpful effect per ore at levels 1, 2 and 3.", impact = "Higher values keep potions up longer while veinmining.")
    int[] ticksPerOreByLevel = {20, 40, 60};
  }
}
