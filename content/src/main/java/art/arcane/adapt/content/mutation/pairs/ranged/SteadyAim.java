package art.arcane.adapt.content.mutation.pairs.ranged;

import art.arcane.adapt.api.AdaptApi;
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
import art.arcane.adapt.content.adaptation.hunter.HunterRamp;
import art.arcane.adapt.content.adaptation.ranged.RangedPairCues;
import art.arcane.adapt.content.adaptation.ranged.ShotFilter;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.Roots;
import art.arcane.adapt.content.mutation.pairs.TargetRules;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.value.Id;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Ranged leading Hunter, third ability: arrow hits on the same mob build Predator Focus stacks, slower than melee
 * hits, and your melee on that mob picks the stacks up as extra damage when you close in.
 */
public final class SteadyAim extends PairAbility<SteadyAim.Config> {
  private static final long RETICLE_MILLIS = 6000L;
  private final Map<UUID, Focus> focus = playerState();

  public SteadyAim(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("spyglass"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().hitsPerStackByLevel, level), 1);
    statLore(v, byLevel(getConfig().maxStacksByLevel, level), 2);
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageByEntityEvent e) {
    PlayerRef archer = ArrowShots.archer(e, getConfig().projectiles);
    if (archer != null && e.entity() instanceof LivingRef target && getActiveLevel(archer) > 0) {
      fire(archer, target, target.location(), false, e);
      return;
    }
    if (e.isCancelled() || e.cause() != DamageCause.ENTITY_ATTACK || !(e.damager() instanceof PlayerRef player)) {
      return;
    }
    Focus held = focus.get(player.uuid());
    if (held != null && held.target().equals(e.entity().uuid()) && held.stacks() > 0 && getActiveLevel(player) > 0
        && held.until() >= AdaptApi.clock().tick()) {
      focus.remove(player.uuid());
      e.setDamage(e.damage() * (1D + (held.stacks() * getConfig().perStackBonus)));
      cue(e.entity(), new FxCue(RangedPairCues.STEADY_AIM, FxArgs.builder().integer("stacks", held.stacks()).build()), FxPriority.COMBAT, FxKind.AESTHETIC, player,
          (FxEmitter emitter) -> emitter.burst(Particles.CRIT, 4 + held.stacks(), 0.3D));
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    EntityDamageByEntityEvent e = context(EntityDamageByEntityEvent.class);
    if (e == null || use.target() == null) {
      return Outcome.MISSED;
    }
    UUID target = use.target().uuid();
    Focus before = focus.get(use.player().uuid());
    long now = AdaptApi.clock().tick();
    int hits = before != null && before.target().equals(target) && before.until() >= now ? before.hits() + 1 : 1;
    int perStack = Math.max(1, byLevel(getConfig().hitsPerStackByLevel, use.level()));
    int stacks = Math.min(byLevel(getConfig().maxStacksByLevel, use.level()), hits / perStack);
    focus.put(use.player().uuid(), new Focus(target, hits, stacks, now + getConfig().focusTicks));
    HunterRamp.reticle(use.player(), use.target(), stacks, byLevel(getConfig().maxStacksByLevel, use.level()), RETICLE_MILLIS);
    if (stacks <= 0) {
      return Outcome.MISSED;
    }
    if (hits % perStack == 0 && TargetRules.movable(use.player(), use.target())
        && TargetRules.harmable(this, use.player(), use.target())) {
      Roots.apply(this, use.target(), byLevel(getConfig().snareTicksByLevel, use.level()), use.player(), 0D);
      use.target().addEffect(EffectInstance.of(Id.minecraft("glowing"), getConfig().focusTicks, 0));
    }
    e.setDamage(e.damage() * (1D + (stacks * getConfig().perStackBonus)));
    return Outcome.INSTANT;
  }

  private record Focus(UUID target, int hits, int stacks, long until) {
  }

  @ConfigDescription("Consecutive arrows snare and reveal your quarry as you build Predator Focus. Close in and spend the stacks on a melee hit before the trail goes cold.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Ticks before an untouched quarry loses its focus stacks.", impact = "Higher values allow more time between shots.")
    int focusTicks = 120;
    @ConfigDoc(value = "Ticks a monster is snared as a shot builds a focus stack.", impact = "Higher values let a hunter keep the quarry pinned longer.")
    int[] snareTicksByLevel = {20, 28, 36};
    @ConfigDoc(value = ShotFilter.PROJECTILES_DOC, impact = ShotFilter.PROJECTILES_IMPACT)
    List<String> projectiles = new ArrayList<>(ShotFilter.ARROWS_AND_TRIDENTS);
    @ConfigDoc(value = "Arrow hits needed per stack at levels 1, 2 and 3.", impact = "Lower values build stacks faster.")
    int[] hitsPerStackByLevel = {3, 2, 2};
    @ConfigDoc(value = "Most stacks arrows build at levels 1, 2 and 3.", impact = "Higher values ramp further.")
    int[] maxStacksByLevel = {3, 4, 5};
    @ConfigDoc(value = "Extra damage per stack, as Predator Focus adds.", impact = "Higher values make each stack hit harder.")
    double perStackBonus = 0.07D;
  }
}
