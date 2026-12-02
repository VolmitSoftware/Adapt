package art.arcane.adapt.content.mutation.pairs.blocking;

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
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.viewer.LayerSpec;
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
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Blocking leading Ranged, first ability: arrows your shield blocks can go into your inventory with their tipped
 * effects kept, and the next arrow you fire soon after a block flies as a full-draw critical hit.
 */
public final class CaughtVolley extends ShieldAbility<CaughtVolley.Config> {
  private final Map<UUID, Long> primed = playerState();

  public CaughtVolley(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("tipped_arrow"), Hook.BLOCK);
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().keepChanceByLevel, level), 0), 1);
    statLore(v, Format.duration(byLevel(getConfig().critWindowMillisByLevel, level), 0), 2);
  }

  @Override
  protected void onBlocked(PlayerRef defender, @Nullable LivingRef attacker, EntityDamageByEntityEvent hit) {
    if (hit.damager() instanceof ProjectileRef shot && ShotFilter.projectile(getConfig().projectiles, shot)) {
      long window = byLevel(getConfig().critWindowMillisByLevel, getActiveLevel(defender));
      primed.put(defender.uuid(), System.currentTimeMillis() + window);
      GuardFx.layer(defender, LayerSpec.of(BlockingDeclarations.LAYER_CHARGED).forTicks((int) (window / 50L)));
      if (catchable(shot)
          && ThreadLocalRandom.current().nextDouble() < byLevel(getConfig().keepChanceByLevel, getActiveLevel(defender))) {
        fire(defender, attacker, null, Mutations.farmed(defender, attacker), shot);
      }
    }
  }

  /**
   * Whether a blocked shot may become an item: never a trident, which stays its thrower's, nor a player's arrow that
   * could not be picked up (Infinity or creative).
   */
  private static boolean catchable(ProjectileRef shot) {
    return !RangedProjectiles.TRIDENT.equals(shot.type())
        && (!(shot.shooter() instanceof PlayerRef) || shot.pickupRule() == ArrowPickup.ALLOWED);
  }

  @Override
  public Outcome run(BlockUse use) {
    ProjectileRef shot = context(ProjectileRef.class);
    if (shot == null || !shot.isValid()) {
      return Outcome.MISSED;
    }
    ItemRef caught = CaughtArrows.item(shot);
    Loc at = shot.location();
    shot.remove();
    CaughtArrows.give(use.player(), caught, at);
    return Outcome.INSTANT;
  }

  @Handle(priority = EventPriority.MONITOR)
  public void shot(EntityShootBowEvent e) {
    if (!(e.shooter() instanceof PlayerRef p) || !(e.projectile() instanceof ProjectileRef arrow)
        || !ShotFilter.launcher(getConfig().launchers, e.bow())) {
      return;
    }
    Long until = primed.remove(p.uuid());
    GuardFx.hide(p, BlockingDeclarations.LAYER_CHARGED);
    if (until != null && System.currentTimeMillis() <= until && getActiveLevel(p) > 0 && usable()) {
      arrow.setCritical(true);
      cue(p.eyeLocation(), new FxCue(BlockingDeclarations.CUE_VOLLEY_CRIT, FxArgs.builder().vector("direction", p.eyeLocation().direction()).build()), FxPriority.COMBAT, FxKind.AESTHETIC, p, (FxEmitter fallback) -> fallback.burst(Particles.CRIT, 6, 0.2D));
    }
  }

  @ConfigDescription("Blocked arrows can be kept with their tips, and your next shot soon after flies as a critical hit.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Chance a blocked arrow is kept at levels 1, 2 and 3.", impact = "Higher values keep more arrows.")
    double[] keepChanceByLevel = {1D / 3D, 0.5D, 1D};
    @ConfigDoc(value = "Time after a blocked arrow your next shot is a critical hit, at levels 1, 2 and 3, in milliseconds.", impact = "Higher values give more time to answer.")
    long[] critWindowMillisByLevel = {2_000L, 3_000L, 4_000L};
    @ConfigDoc(value = ShotFilter.LAUNCHERS_DOC, impact = ShotFilter.LAUNCHERS_IMPACT)
    List<String> launchers = new ArrayList<>(ShotFilter.ANY);
    @ConfigDoc(value = ShotFilter.PROJECTILES_DOC, impact = ShotFilter.PROJECTILES_IMPACT)
    List<String> projectiles = new ArrayList<>(List.of("minecraft:arrow"));
  }
}
