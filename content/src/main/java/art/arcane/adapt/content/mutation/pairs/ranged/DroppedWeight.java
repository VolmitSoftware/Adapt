package art.arcane.adapt.content.mutation.pairs.ranged;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.attribute.AdaptAttributeService;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.world.ShockPort;
import art.arcane.adapt.api.world.ShockSpec;
import art.arcane.adapt.content.adaptation.ranged.ProjectileMemo;
import art.arcane.adapt.content.adaptation.ranged.RangedFloaters;
import art.arcane.adapt.content.adaptation.ranged.ShotFilter;
import art.arcane.adapt.content.mutation.pairs.Momentum;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.Roots;
import art.arcane.adapt.content.mutation.pairs.TargetRules;
import art.arcane.adapt.platform.entity.AttributeOperation;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.entity.EntityShootBowEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Ranged leading Kinetics, third ability: a creature your arrow lifts with Floaters lands hard, its fall damage
 * growing and its armor cracking as Breachwright cracks it.
 */
public final class DroppedWeight extends PairAbility<DroppedWeight.Config> {
  private static final Id LEVITATION = Id.minecraft("levitation");
  private static final ProjectileMemo<Vec3> DRAW = ProjectileMemo.create();
  private static final int TARGET_LIMIT = 256;
  private final Map<UUID, Lifted> lifted = new ConcurrentHashMap<>();

  public DroppedWeight(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("iron_block"));
    requires(RangedFloaters.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().fallMultiplierByLevel, level), 2), 1);
    statLore(v, Format.f(byLevel(getConfig().armorStrippedByLevel, level), 0), 2);
  }

  @Handle(priority = EventPriority.MONITOR, ignoreCancelled = true)
  public void draw(EntityShootBowEvent e) {
    PlayerRef player = ArrowShots.archer(e, getConfig().launchers, getConfig().projectiles);
    if (player != null && ArrowShots.fullDraw(e) && getActiveLevel(player) > 0) {
      DRAW.set(ArrowShots.arrow(e), ArrowShots.arrow(e).velocity());
    }
  }

  @Handle(priority = EventPriority.HIGH, ignoreCancelled = true)
  public void lift(EntityDamageByEntityEvent e) {
    PlayerRef player = ArrowShots.archer(e, getConfig().projectiles);
    if (player == null || !(e.entity() instanceof LivingRef target) || target.hasEffect(LEVITATION) || getActiveLevel(player) <= 0) {
      return;
    }
    Vec3 flight = DRAW.get(e.damager());
    if (flight != null && TargetRules.harmable(this, player, target) && TargetRules.movable(player, target)) {
      if (Momentum.backed(target, flight)) {
        fire(player, target, target.location(), false, e);
      } else {
        Momentum.drive(this, player, target, flight, byLevel(getConfig().pushByLevel, getActiveLevel(player)), 0.2D);
      }
    }
    AdaptApi.scheduler().runEntity(target, () -> {
      if (target.isValid() && target.hasEffect(LEVITATION)) {
        WebLift.free(target);
        if (lifted.size() > TARGET_LIMIT) {
          long now = AdaptApi.clock().tick();
          lifted.values().removeIf((Lifted mark) -> mark.untilTick() < now);
        }
        lifted.put(target.uuid(), new Lifted(player.uuid(), AdaptApi.clock().tick() + getConfig().landingTicks));
      }
    }, WebLift.CAGE_SPUN_TICKS);
  }

  @Handle(priority = EventPriority.HIGH)
  public void land(EntityDamageEvent e) {
    if (e.isCancelled() || e.cause() != DamageCause.FALL || !(e.entity() instanceof LivingRef target)) {
      return;
    }
    Lifted mark = lifted.remove(target.uuid());
    PlayerRef player = mark == null || AdaptApi.clock().tick() > mark.untilTick() ? null : AdaptApi.platform().host().player(mark.owner());
    if (player == null || !player.isOnline() || getActiveLevel(player) <= 0) {
      return;
    }
    fire(player, target, target.location(), false, e);
  }

  @Override
  public Outcome run(BlockUse use) {
    EntityDamageEvent e = context(EntityDamageEvent.class);
    if (e == null || !(e.entity() instanceof LivingRef target)) {
      return Outcome.MISSED;
    }
    if (e.cause() == DamageCause.PROJECTILE) {
      e.setDamage(e.damage() + byLevel(getConfig().crushDamageByLevel, use.level()));
      Roots.daze(this, target, getConfig().dazeTicks, use.player());
    } else {
      e.setDamage(e.damage() * byLevel(getConfig().fallMultiplierByLevel, use.level()));
    }
    AdaptAttributeService.get().applyTimed(target, getId().toString(), "cracked", Attributes.ARMOR,
        -byLevel(getConfig().armorStrippedByLevel, use.level()), AttributeOperation.ADD_VALUE, getConfig().crackTicks);
    if (!ShockPort.current().available() || !ShockPort.current().shock(target.location(),
        new ShockSpec(2.5D, Math.min(3D, e.damage() / 4D), 8, use.player()))) {
      fx(target, FxPriority.COMBAT, FxKind.AESTHETIC, use.player()).burst(Particles.CRIT, 10, 0.5D);
    }
    return Outcome.INSTANT;
  }

  private record Lifted(UUID owner, long untilTick) {
  }

  @ConfigDescription("A full draw drives creatures back. Pin one against a wall to daze it and crack its armor. Creatures lifted by Floaters also hit the ground harder and lose armor.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Launchers whose full draw drives creatures back.", impact = "Add compatible bows to enable impact.")
    List<String> launchers = new ArrayList<>(ShotFilter.BOW);
    @ConfigDoc(value = "Horizontal force of a full draw at each level.", impact = "Higher values drive creatures back farther.")
    double[] pushByLevel = {0.75D, 1D, 1.25D};
    @ConfigDoc(value = "Extra damage when the target has its back against a solid wall.", impact = "Higher values reward pinning a creature against a wall.")
    double[] crushDamageByLevel = {4D, 6D, 8D};
    @ConfigDoc(value = "How long a wall impact dazes a mob in ticks.", impact = "Higher values delay recovery longer.")
    int dazeTicks = 30;
    @ConfigDoc(value = ShotFilter.PROJECTILES_DOC, impact = ShotFilter.PROJECTILES_IMPACT)
    List<String> projectiles = new ArrayList<>(ShotFilter.ARROWS_AND_TRIDENTS);
    @ConfigDoc(value = "How many times its fall damage a lifted creature takes at levels 1, 2 and 3.", impact = "Higher values make the landing hurt more.")
    double[] fallMultiplierByLevel = {1.5D, 1.75D, 2D};
    @ConfigDoc(value = "Armor points the landing strips at levels 1, 2 and 3.", impact = "Higher values leave it softer for follow-up hits.")
    double[] armorStrippedByLevel = {2D, 3D, 4D};
    @ConfigDoc(value = "Ticks the armor stays cracked.", impact = "Higher values keep the armor down longer.")
    int crackTicks = 100;
    @ConfigDoc(value = "Ticks after the lift in which a landing still counts.", impact = "Higher values count later landings.")
    int landingTicks = 400;
  }
}
