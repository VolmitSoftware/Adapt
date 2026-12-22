package art.arcane.adapt.content.mutation.pairs.blocking;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.viewer.LayerSpec;
import art.arcane.adapt.content.adaptation.blocking.BlockingMirror;
import art.arcane.adapt.content.adaptation.blocking.GuardFx;
import art.arcane.adapt.content.adaptation.ranged.RangedProjectiles;
import art.arcane.adapt.content.adaptation.ranged.ShotFilter;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.BlockingDeclarations;
import art.arcane.adapt.platform.entity.ArrowPickup;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityShootBowEvent;
import art.arcane.adapt.platform.event.player.PlayerDeathEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Blocking leading Ranged, third ability: arrows your shield blocks stay caught in it, tipped effects kept, and your
 * next full bow draw looses them all with your own arrow in a fan. Held arrows are not items: they fly with pickup off.
 */
public final class BorrowedQuiver extends ShieldAbility<BorrowedQuiver.Config> {
  private static final Id ARROW = RangedProjectiles.ARROW;
  private static final int STAGE_CATCH = 0;
  private static final int STAGE_VOLLEY = 1;
  private final Map<UUID, List<Held>> held = playerState();

  public BorrowedQuiver(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("spectral_arrow"), Hook.BLOCK);
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().capByLevel, level), 1);
    statLore(v, Format.f(getConfig().fanDegrees, 0), 2);
    statLore(v, Format.duration(getConfig().expireMillis, 0), 3);
  }

  /** How many arrows the player's shield holds right now, expired ones dropped first. */
  int held(PlayerRef p) {
    return purge(p).size();
  }

  @Override
  protected void onBlocked(PlayerRef defender, @Nullable LivingRef attacker, EntityDamageByEntityEvent hit) {
    if (attacker != null && hit.damager() instanceof ProjectileRef shot && !BlockingMirror.reflected(shot)
        && ShotFilter.projectile(getConfig().projectiles, shot) && CaughtArrows.catchable(shot)) {
      fire(defender, attacker, null, Mutations.farmed(defender, attacker), shot);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef p = use.player();
    ProjectileRef shot = context(ProjectileRef.class);
    EntityShootBowEvent bow = context(EntityShootBowEvent.class);
    if (shot != null) {
      return catchArrow(p, shot, use.level());
    }
    return bow == null ? Outcome.MISSED : volley(p, bow);
  }

  private Outcome catchArrow(PlayerRef p, ProjectileRef shot, int level) {
    List<Held> arrows = purge(p);
    if (!shot.isValid() || arrows.size() >= byLevel(getConfig().capByLevel, level)) {
      return Outcome.MISSED;
    }
    ItemRef item = CaughtArrows.item(shot);
    shot.remove();
    synchronized (arrows) {
      arrows.add(new Held(item, AdaptApi.clock().millis()));
    }
    held.put(p.uuid(), arrows);
    long expire = getConfig().expireMillis;
    int count = arrows.size();
    GuardFx.layer(p, LayerSpec.of(BlockingDeclarations.LAYER_STUCK_ARROW).item(item).value(count).forTicks((int) (expire / 50L) + 1));
    AdaptApi.scheduler().runEntity(p, () -> held(p), (expire / 50L) + 2L);
    addStat(p, "blocking.borrowed-quiver.arrows-caught", 1);
    cue(p, STAGE_CATCH, count);
    return Outcome.QUIET;
  }

  private Outcome volley(PlayerRef p, EntityShootBowEvent e) {
    ProjectileRef arrow = (ProjectileRef) e.projectile();
    List<Held> arrows = purge(p);
    if (arrows.isEmpty()) {
      return Outcome.MISSED;
    }
    List<Held> release;
    synchronized (arrows) {
      release = new ArrayList<>(arrows);
      arrows.clear();
    }
    held.remove(p.uuid());
    GuardFx.hide(p, BlockingDeclarations.LAYER_STUCK_ARROW);
    Vec3 velocity = arrow.velocity();
    double damage = arrow.damage();
    boolean critical = arrow.isCritical();
    double step = Math.toRadians(getConfig().fanDegrees / 2D) / Math.ceil(release.size() / 2D);
    for (int i = 0; i < release.size(); i++) {
      double yaw = step * ((i / 2) + 1) * (i % 2 == 0 ? 1D : -1D);
      Vec3 split = rotateYaw(velocity, yaw);
      ItemRef carried = release.get(i).item();
      p.launchProjectile(ARROW, (ProjectileRef launched) -> {
        launched.setVelocity(split);
        launched.setDamage(damage);
        launched.setCritical(critical);
        launched.setPickupRule(ArrowPickup.DISALLOWED);
        launched.setItem(carried);
        RangedProjectiles.markCopy(launched);
      });
    }
    addStat(p, "blocking.borrowed-quiver.arrows-loosed", release.size());
    cue(p, STAGE_VOLLEY, release.size());
    return Outcome.QUIET;
  }

  @Handle(priority = EventPriority.MONITOR)
  public void loosed(EntityShootBowEvent e) {
    if (e.isCancelled() || !(e.shooter() instanceof PlayerRef p) || !(e.projectile() instanceof ProjectileRef arrow)
        || e.force() < getConfig().fullDrawForce || getActiveLevel(p) <= 0 || RangedProjectiles.isCopy(arrow)
        || !ShotFilter.launcher(getConfig().launchers, e.bow()) || !ShotFilter.projectile(getConfig().projectiles, arrow)
        || held(p) <= 0) {
      return;
    }
    fire(p, null, p.location(), false, e);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void died(PlayerDeathEvent e) {
    held.remove(e.player().uuid());
    GuardFx.hide(e.player(), BlockingDeclarations.LAYER_STUCK_ARROW);
  }

  private List<Held> purge(PlayerRef p) {
    List<Held> arrows = held.computeIfAbsent(p.uuid(), (UUID id) -> new ArrayList<>());
    long cutoff = AdaptApi.clock().millis() - getConfig().expireMillis;
    synchronized (arrows) {
      arrows.removeIf((Held h) -> h.at() <= cutoff);
    }
    if (arrows.isEmpty()) {
      held.remove(p.uuid());
      GuardFx.hide(p, BlockingDeclarations.LAYER_STUCK_ARROW);
    }
    return arrows;
  }

  private void cue(PlayerRef p, int stage, int count) {
    GuardFx.cue(this, p, BlockingDeclarations.CUE_BORROWED_QUIVER, FxArgs.builder().integer("stage", stage)
            .integer("arrows", count).number("fan", getConfig().fanDegrees).vector("direction", GuardFx.level(p)).build(),
        FxPriority.COMBAT, FxKind.AESTHETIC, p, (FxEmitter fallback) -> {
          Vec3 rim = GuardedSip.rimOffset(p);
          if (stage == STAGE_VOLLEY) {
            fallback.particle(Particles.CRIT, 6 + count, rim.x(), rim.y(), rim.z(), 0.3D, 0.1D)
                .sound(Sounds.ENTITY_ARROW_SHOOT, 0.8F, 1.0F).sound(Sounds.ENTITY_ARROW_SHOOT, 0.6F, 1.4F);
          } else {
            fallback.particle(Particles.CRIT, 3, rim.x(), rim.y(), rim.z(), 0.15D, 0.03D).sound(Sounds.ENTITY_ARROW_HIT, 0.6F, 1.3F);
          }
        });
  }

  private static Vec3 rotateYaw(Vec3 v, double radians) {
    double cos = Math.cos(radians);
    double sin = Math.sin(radians);
    return new Vec3((v.x() * cos) - (v.z() * sin), v.y(), (v.x() * sin) + (v.z() * cos));
  }

  private record Held(ItemRef item, long at) {
  }

  @ConfigDescription("Arrows your shield blocks stay caught in it, and your next full draw looses them all in a fan.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Blocked arrows the shield holds at levels 1, 2 and 3.", impact = "Higher values store a bigger volley.")
    int[] capByLevel = {6, 9, 12};
    @ConfigDoc(value = "Width of the fan the held arrows and your own leave in, in degrees.", impact = "Higher values spread the volley wider.")
    double fanDegrees = 20D;
    @ConfigDoc(value = "Milliseconds a held arrow stays in the shield unused.", impact = "Higher values keep the volley ready longer.")
    long expireMillis = 30_000L;
    @ConfigDoc(value = "Bow force from which a draw counts as full.", impact = "Lower values release the volley on shorter draws.")
    float fullDrawForce = 0.95F;
    @ConfigDoc(value = ShotFilter.LAUNCHERS_DOC, impact = ShotFilter.LAUNCHERS_IMPACT)
    List<String> launchers = new ArrayList<>(ShotFilter.BOW);
    @ConfigDoc(value = ShotFilter.PROJECTILES_DOC, impact = ShotFilter.PROJECTILES_IMPACT)
    List<String> projectiles = new ArrayList<>(ShotFilter.ARROWS);
  }
}
