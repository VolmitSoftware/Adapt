package art.arcane.adapt.content.mutation.pairs.architect;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.ability.AbilityDamage;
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
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.ArchitectDeclarations;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.ProjectileHitEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.value.Id;
import org.jetbrains.annotations.Nullable;

/**
 * Architect leading Tragoul, third ability: a Brickbat block that hits a creature splinters, and part of the hit is
 * shared with the hostiles around it, as Globe of Pain shares a strike.
 */
public final class SplinteringBrick extends PairAbility<SplinteringBrick.Config> {
  private static final Id FRAGMENT = Id.minecraft("cobblestone");
  private final BrickbatHits hits = new BrickbatHits();

  public SplinteringBrick(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("bone"));
    BrickbatHits.onModded(Id.adapt("architect/splintering_brick"), this::seen);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().mobsByLevel, level), 1);
    statLore(v, Format.f(byLevel(getConfig().damageByLevel, level), 1), 2);
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(ProjectileHitEvent e) {
    seen(BrickbatHits.of(e));
  }

  private void seen(@Nullable BrickbatHits.Throw hit) {
    if (hit != null && hit.target() != null && getActiveLevel(hit.thrower()) > 0) {
      hits.expect(hit);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDamageByEntityEvent e) {
    BrickbatHits.Throw hit = hits.landing(e);
    if (hit != null && !e.isCancelled()) {
      fire(hit.thrower(), hit.target(), hit.impact(), false, e);
    }
  }

  @Handle
  public void on(PlayerQuitEvent e) {
    hits.forget(e.player().uuid());
  }

  @Override
  public Outcome run(BlockUse use) {
    EntityDamageByEntityEvent e = context(EntityDamageByEntityEvent.class);
    if (e == null || use.target() == null) {
      return Outcome.MISSED;
    }
    PlayerRef owner = use.player();
    EntityRef struck = use.target();
    double share = (e.damage() * getConfig().sharedRatio) + byLevel(getConfig().damageByLevel, use.level());
    int left = byLevel(getConfig().mobsByLevel, use.level());
    double radius = getConfig().radius;
    for (EntityRef entity : struck.nearbyEntities(radius, radius, radius)) {
      if (left <= 0) {
        break;
      }
      if (!(entity instanceof LivingRef mob) || mob.uuid().equals(struck.uuid()) || !mob.has(EntityTrait.ENEMY)
          || mob.isDead() || !canDamageTarget(owner, mob)) {
        continue;
      }
      left--;
      if (Shards.fly(owner, struck.location().add(0D, struck.height() * 0.5D, 0D), mob, FRAGMENT, (LivingRef hit) -> {
        if (hit.uuid().equals(mob.uuid())) {
          AbilityDamage.deal(mob, share, owner);
          cue(mob.location().add(0D, 1D, 0D), FxCue.of(ArchitectDeclarations.Cues.STONE_CHIP), FxPriority.COMBAT,
              FxKind.AESTHETIC, owner, (FxEmitter fallback) -> {
              });
        }
      })) {
        continue;
      }
      AdaptApi.scheduler().runEntity(mob, () -> AbilityDamage.deal(mob, share, owner));
      cue(mob.location().add(0D, 1D, 0D), FxCue.of(ArchitectDeclarations.Cues.STONE_CHIP), FxPriority.COMBAT, FxKind.AESTHETIC, owner,
          (FxEmitter fallback) -> fallback.burst(Particles.CRIT, 4, 0.3D));
    }
    return left < byLevel(getConfig().mobsByLevel, use.level()) ? Outcome.INSTANT : Outcome.MISSED;
  }

  @ConfigDescription("A Brickbat hit splinters and shares damage with nearby hostiles.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Most nearby hostiles sharing the hit at levels 1, 2 and 3.", impact = "Higher values spread the hit wider.")
    int[] mobsByLevel = {2, 3, 4};
    @ConfigDoc(value = "Damage added to each shared splinter at levels 1, 2 and 3.", impact = "Higher values make splinters hurt more.")
    double[] damageByLevel = {1D, 1.5D, 2D};
    @ConfigDoc(value = "Share of the brick's own hit each splinter carries.", impact = "Higher values share more of the hit.")
    double sharedRatio = 0.3D;
    @ConfigDoc(value = "Blocks around the struck creature splinters reach.", impact = "Higher values reach more spread out mobs.")
    double radius = 4D;
  }
}
