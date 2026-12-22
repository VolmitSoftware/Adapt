package art.arcane.adapt.content.mutation.pairs.ranged;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxAnchors;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.mutation.Signature;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.ranged.ProjectileMemo;
import art.arcane.adapt.content.adaptation.ranged.RangedFidelity;
import art.arcane.adapt.content.adaptation.ranged.ShotFilter;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityShootBowEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;

import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * Ranged leading Axes, second ability: an arrow that hits a creature from at least half a draw splits through the
 * creatures packed around it, and a full draw that kills cleaves once more from the dead.
 */
public final class CleavingShot extends PairAbility<CleavingShot.Config> {
  private static final ProjectileMemo<Float> DRAW = ProjectileMemo.create();
  private static final ThreadLocal<Boolean> CLEAVING = ThreadLocal.withInitial(() -> false);

  public CleavingShot(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("diamond_axe"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().targetsByLevel, level), 1);
    statLore(v, Format.pc(byLevel(getConfig().shareByLevel, level), 0), 2);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityShootBowEvent e) {
    PlayerRef player = ArrowShots.archer(e, getConfig().launchers, getConfig().projectiles);
    if (player != null && e.force() >= getConfig().minDraw && getActiveLevel(player) > 0) {
      DRAW.set(ArrowShots.arrow(e), e.force());
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDamageByEntityEvent e) {
    if (CLEAVING.get() || e.isCancelled() || !DRAW.has(e.damager())) {
      return;
    }
    PlayerRef player = ArrowShots.archer(e, getConfig().projectiles);
    if (player == null || !(e.entity() instanceof LivingRef target) || getActiveLevel(player) <= 0) {
      return;
    }
    float force = DRAW.get(e.damager());
    DRAW.remove(e.damager());
    fire(player, target, target.location(), false, new Hit(e, force));
  }

  @Override
  public Outcome run(BlockUse use) {
    Hit hit = context(Hit.class);
    if (hit == null || !(use.target() instanceof LivingRef target)) {
      return Outcome.MISSED;
    }
    PlayerRef player = use.player();
    double share = hit.event().damage() * byLevel(getConfig().shareByLevel, use.level());
    int cap = byLevel(getConfig().targetsByLevel, use.level());
    boolean killed = target.isDead() || target.health() - hit.event().finalDamage() <= 0D;
    Set<UUID> struck = new HashSet<>();
    struck.add(target.uuid());
    struck.add(player.uuid());
    CLEAVING.set(true);
    try {
      List<LivingRef> first = cleave(player, target, target.location(), struck, cap, share, use.level());
      if (hit.force() >= ArrowShots.FULL_DRAW && killed) {
        Loc from = first.stream().filter((LivingRef victim) -> victim.isDead() || victim.health() <= 0D).findFirst()
            .map(LivingRef::location).orElse(target.location());
        cleave(player, target, from, struck, cap, share, use.level());
      }
      if (struck.size() <= 2) {
        return Outcome.MISSED;
      }
    } finally {
      CLEAVING.set(false);
    }
    Loc contact = FxAnchors.contact(target, player.location());
    cue(contact, new FxCue(RangedFidelity.CUE_CLEAVING_SHOT, FxArgs.builder().vector("from", player.location().position()).build()),
        FxPriority.COMBAT, FxKind.AESTHETIC, player, (FxEmitter emitter) -> emitter
            .particle(Particles.SWEEP_ATTACK, 1, 0D, 0D, 0D, 0.1D, 0D)
            .sound(Sounds.ENTITY_PLAYER_ATTACK_SWEEP, 0.6F, 1.4F));
    return Outcome.QUIET;
  }

  /** Hits up to {@code cap} creatures near {@code origin} for {@code damage}; the ones hit, nearest first. */
  private List<LivingRef> cleave(PlayerRef player, LivingRef target, Loc origin, Set<UUID> struck, int cap, double damage, int level) {
    double reach = getConfig().radius;
    Vec3 center = origin.position();
    List<LivingRef> found = new ArrayList<>();
    for (EntityRef entity : target.world().nearbyEntities(center, reach, reach, reach)) {
      if (entity instanceof LivingRef near && !struck.contains(near.uuid()) && !near.isDead()
          && near.location().position().distanceSquared(center) <= reach * reach && cleavable(player, near, center)) {
        found.add(near);
      }
    }
    found.sort(Comparator.comparingDouble((LivingRef near) -> near.location().position().distanceSquared(center)));
    List<LivingRef> hit = new ArrayList<>();
    SplittingArrows shred = splitting(player);
    for (LivingRef near : found.subList(0, Math.min(found.size(), cap))) {
      struck.add(near.uuid());
      if (shred != null) {
        shred.shred(player, near, shred.getActiveLevel(player));
      }
      near.damage(damage, player);
      hit.add(near);
      cue(near, new FxCue(RangedFidelity.CUE_CLEAVING_SHOT, FxArgs.builder().flag("victim", true).build()), FxPriority.COMBAT, FxKind.AESTHETIC, player,
          (FxEmitter emitter) -> emitter.dustBurst(SkillMaterial.AXES_BARK, 3, 0.25D, 0.7F));
    }
    return hit;
  }

  private boolean cleavable(PlayerRef player, LivingRef near, Vec3 center) {
    if (near.uuid().equals(player.uuid()) || OwnedGolems.ownedBy(near, player.uuid()) || !canDamageTarget(player, near)) {
      return false;
    }
    if (near instanceof PlayerRef defender && defender.isBlocking()) {
      Vec3 toward = center.subtract(defender.location().position()).withY(0D);
      return defender.location().direction().withY(0D).dot(toward) <= 0D;
    }
    return true;
  }

  private @Nullable SplittingArrows splitting(PlayerRef player) {
    SplittingArrows sibling = PairAbility.owned(Signature.id(new MutationSlot(getSlot().pair(), AbilitySlot.FIRST)), SplittingArrows.class);
    return sibling != null && sibling.getActiveLevel(player) > 0 ? sibling : null;
  }

  private record Hit(EntityDamageByEntityEvent event, float force) {
  }

  @ConfigDescription("An arrow hit from at least half a draw cleaves into the creatures around the target and shreds their armor.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = ShotFilter.LAUNCHERS_DOC, impact = ShotFilter.LAUNCHERS_IMPACT)
    List<String> launchers = new ArrayList<>(ShotFilter.BOW);
    @ConfigDoc(value = ShotFilter.PROJECTILES_DOC, impact = ShotFilter.PROJECTILES_IMPACT)
    List<String> projectiles = new ArrayList<>(ShotFilter.ARROWS_AND_TRIDENTS);
    @ConfigDoc(value = "Draw, from 0 to 1, an arrow needs to cleave.", impact = "Higher values ask for a longer draw.")
    float minDraw = 0.5F;
    @ConfigDoc(value = "Creatures around the target one cleave hits at levels 1, 2 and 3.", impact = "Higher values clear bigger crowds.")
    int[] targetsByLevel = {2, 3, 5};
    @ConfigDoc(value = "Share of the arrow's damage each cleaved creature takes at levels 1, 2 and 3.", impact = "Higher values cleave harder.")
    double[] shareByLevel = {0.4D, 0.6D, 0.8D};
    @ConfigDoc(value = "Blocks around the target the cleave reaches.", impact = "Higher values reach farther into a crowd.")
    double radius = 3D;
  }
}
