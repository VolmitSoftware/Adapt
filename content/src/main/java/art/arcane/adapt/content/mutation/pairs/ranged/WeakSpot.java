package art.arcane.adapt.content.mutation.pairs.ranged;

import art.arcane.adapt.api.content.ReceiveCancelledEvents;
import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.attribute.Attributes;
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
import art.arcane.adapt.content.adaptation.ranged.RangedFidelity;
import art.arcane.adapt.content.adaptation.ranged.RangedPairCues;
import art.arcane.adapt.content.adaptation.ranged.ShotFilter;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.world.RayHit;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Ranged leading Discovery, second ability: a creature you look over while drawing your bow, as Insight reads one, is
 * marked for a while, and your arrows strike it where its armor is thin, ignoring part of that armor.
 */
public final class WeakSpot extends PairAbility<WeakSpot.Config> {
  private static final int MARK_LIMIT = 256;
  private final Map<Look, Long> inspected = new ConcurrentHashMap<>();

  public WeakSpot(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("map"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().armorIgnoredByLevel, level), 0), 1);
    statLore(v, Format.duration(getConfig().markTicks * 50D, 1), 2);
  }

  @ReceiveCancelledEvents
  @LearnerOnly(Actor.PLAYER)
  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerInteractEvent e) {
    PlayerRef player = e.player();
    if (!e.startsItemUse() || !ShotFilter.launcher(getConfig().launchers, e.item()) || getActiveLevel(player) <= 0) {
      return;
    }
    Loc eye = player.eyeLocation();
    RayHit look = eye.world().rayTraceEntityHit(eye.position(), eye.direction(), getConfig().lookRange, 0.3D,
        (EntityRef entity) -> entity instanceof LivingRef && !entity.uuid().equals(player.uuid()));
    EntityRef seen = look == null ? null : look.entity();
    if (seen != null) {
      long now = AdaptApi.clock().tick();
      if (inspected.size() > MARK_LIMIT) {
        inspected.values().removeIf((Long until) -> until < now);
      }
      inspected.put(new Look(player.uuid(), seen.uuid()), now + getConfig().markTicks);
      RangedFidelity.outline(player, "weak-" + seen.uuid(), seen, new Rgb(255, 240, 150), getConfig().markTicks);
    }
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageByEntityEvent e) {
    PlayerRef player = ArrowShots.archer(e, getConfig().projectiles);
    if (player == null || !(e.entity() instanceof LivingRef target) || getActiveLevel(player) <= 0) {
      return;
    }
    Long until = inspected.get(new Look(player.uuid(), target.uuid()));
    if (until == null || AdaptApi.clock().tick() > until) {
      return;
    }
    fire(player, target, target.location(), false, e);
  }

  @Override
  public Outcome run(BlockUse use) {
    EntityDamageByEntityEvent e = context(EntityDamageByEntityEvent.class);
    if (e == null || !(use.target() instanceof LivingRef target)) {
      return Outcome.MISSED;
    }
    double armor = target.attributeValue(Attributes.ARMOR);
    double toughness = target.attributeValue(Attributes.ARMOR_TOUGHNESS);
    if (!(armor > 0D)) {
      return Outcome.MISSED;
    }
    double damage = e.damage();
    double kept = kept(damage, armor, toughness);
    double thinned = kept(damage, armor * (1D - byLevel(getConfig().armorIgnoredByLevel, use.level())), toughness);
    if (kept <= 0D || thinned <= kept) {
      return Outcome.MISSED;
    }
    e.setDamage(damage * (thinned / kept));
    cue(target, FxCue.of(RangedPairCues.WEAK_SPOT), FxPriority.COMBAT, FxKind.AESTHETIC, use.player(),
        (FxEmitter emitter) -> emitter.burst(Particles.CRIT, 6, 0.3D));
    return Outcome.INSTANT;
  }

  /** The share of {@code damage} that vanilla armor lets through. */
  static double kept(double damage, double armor, double toughness) {
    double safeToughness = Double.isFinite(toughness) ? Math.max(0D, toughness) : 0D;
    double effective = Math.min(20D, Math.max(armor / 5D, armor - (damage / (2D + (safeToughness / 4D)))));
    return 1D - (effective / 25D);
  }

  private record Look(UUID player, UUID target) {
  }

  @ConfigDescription("Arrows strike creatures you looked over through their thinnest armor, ignoring part of it.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = ShotFilter.LAUNCHERS_DOC, impact = ShotFilter.LAUNCHERS_IMPACT)
    List<String> launchers = new ArrayList<>(ShotFilter.BOW);
    @ConfigDoc(value = ShotFilter.PROJECTILES_DOC, impact = ShotFilter.PROJECTILES_IMPACT)
    List<String> projectiles = new ArrayList<>(ShotFilter.ARROWS_AND_TRIDENTS);
    @ConfigDoc(value = "Share of the target's armor arrows ignore at levels 1, 2 and 3.", impact = "Higher values hit armored targets harder.")
    double[] armorIgnoredByLevel = {0.2D, 0.35D, 0.5D};
    @ConfigDoc(value = "Ticks a looked-over creature stays marked.", impact = "Higher values keep the weak spot known longer.")
    int markTicks = 600;
    @ConfigDoc(value = "Blocks a drawn bow reads a creature from.", impact = "Higher values look creatures over from farther away.")
    double lookRange = 48D;
  }
}
