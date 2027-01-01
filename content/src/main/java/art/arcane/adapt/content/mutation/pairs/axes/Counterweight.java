package art.arcane.adapt.content.mutation.pairs.axes;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.ability.AbilityDamage;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.kinetics.KineticsWindburst;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.AxesDeclarations;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityKnockbackEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Axes leading Kinetics, third ability: with an axe in hand, knockback from anyone else is cut, and each shove resisted
 * stores a charge the next axe hit spends for extra damage and a Windburst push. Knockback you caused yourself (your
 * own hits, projectiles, wind charges and explosions) is never cut and stores nothing.
 */
public final class Counterweight extends PairAbility<Counterweight.Config> {
  private final Map<UUID, Integer> charges = new ConcurrentHashMap<>();
  private final Map<UUID, Blast> blasts = new ConcurrentHashMap<>();

  public Counterweight(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("heavy_core"));
  }

  @Override
  public void unregister() {
    charges.clear();
    blasts.clear();
    super.unregister();
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().resistByLevel, level), 0), 1);
    statLore(v, Format.f(byLevel(getConfig().damagePerChargeByLevel, level), 0), 2);
  }

  /** The charges {@code player} holds right now. */
  public int charges(PlayerRef player) {
    return charges.getOrDefault(player.uuid(), 0);
  }

  /** Remembers who set off an explosion that hurt a player, since the knockback that follows names no source. */
  @Handle(priority = EventPriority.MONITOR)
  public void blasted(EntityDamageByEntityEvent e) {
    if (e.entity() instanceof PlayerRef player
        && (e.cause() == DamageCause.ENTITY_EXPLOSION || e.cause() == DamageCause.BLOCK_EXPLOSION)) {
      blasts.put(player.uuid(), new Blast(own(player, e.damager()) || own(player, e.causingEntity()),
          AdaptApi.clock().millis()));
    }
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityKnockbackEvent e) {
    if (e.isCancelled() || !(e.entity() instanceof PlayerRef player) || getActiveLevel(player) <= 0
        || !AxesKit.countsAsAxe(player, player.inventory().mainHand()) || !foreign(player, e)) {
      return;
    }
    fire(player, null, player.location(), false, e);
  }

  @Override
  public Outcome run(BlockUse use) {
    EntityKnockbackEvent e = context(EntityKnockbackEvent.class);
    if (e == null) {
      return Outcome.MISSED;
    }
    PlayerRef player = use.player();
    double resist = Math.max(0D, Math.min(1D, byLevel(getConfig().resistByLevel, use.level())));
    e.setKnockback(e.knockback().multiply(1D - resist));
    int held = charges.merge(player.uuid(), 1, (Integer a, Integer b) -> Math.min(getConfig().maxCharges, a + b));
    addStat(player, "axes.counterweight.resisted", 1);
    cue(player.location(), new FxCue(AxesDeclarations.CUE_COUNTERWEIGHT_BRACE, FxArgs.builder().integer("charges", held)
            .vector("push", e.knockback()).build()),
        FxPriority.COMBAT, FxKind.AESTHETIC, player, (FxEmitter plain) -> plain
            .ring(Particles.dust(SkillMaterial.AXES_BARK, 0.7F), 0.45D, 4 + held * 2, 0.05D)
            .sound(Id.minecraft("block.wood.hit"), 0.4F, 0.8F));
    return Outcome.QUIET;
  }

  /** The next axe hit spends every charge for extra damage and a Windburst push on the target. */
  @LearnerOnly(Actor.DAMAGER)
  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageByEntityEvent e) {
    if (e.isCancelled() || e.cause() != DamageCause.ENTITY_ATTACK || AbilityDamage.dealing()
        || !(e.damager() instanceof PlayerRef player) || !(e.entity() instanceof LivingRef target)
        || !AxesKit.countsAsAxe(player, player.inventory().mainHand()) || getActiveLevel(player) <= 0
        || !canDamageTarget(player, target)) {
      return;
    }
    Integer held = charges.remove(player.uuid());
    if (held == null || held <= 0) {
      return;
    }
    int level = getActiveLevel(player);
    e.setDamage(e.damage() + held * byLevel(getConfig().damagePerChargeByLevel, level));
    double force = getConfig().pushForce + getConfig().pushForcePerCharge * held;
    AdaptApi.scheduler().runEntity(target, () -> {
      if (target.isValid() && !KineticsWindburst.push(player, target, force)) {
        Vec3 away = target.location().position().subtract(player.location().position());
        Vec3 flat = new Vec3(away.x(), 0D, away.z());
        if (flat.lengthSquared() > 1.0E-6D) {
          target.setVelocity(target.velocity().add(flat.normalize().multiply(force)).add(0D, force * getConfig().lift, 0D));
        }
      }
    }, 1L);
    addStat(player, "axes.counterweight.released", held);
    cue(target, new FxCue(AxesDeclarations.CUE_COUNTERWEIGHT_RELEASE, FxArgs.builder().integer("charges", held)
            .vector("from", player.location().position()).build()),
        FxPriority.COMBAT, FxKind.AESTHETIC, player, (FxEmitter plain) -> plain
            .particle(Particles.GUST, 1, 0D, target.height() * 0.5D, 0D, 0.2D, 0D)
            .particle(Particles.dust(SkillMaterial.KINETICS_IMPACT, 0.7F), 3 + held, 0D, target.height() * 0.5D, 0D, 0.3D, 0D)
            .sound(Sounds.BLOCK_ANVIL_LAND, 0.3F, 1.4F));
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    charges.remove(e.player().uuid());
    blasts.remove(e.player().uuid());
  }

  /** True for knockback someone else caused; false for your own and for knockback whose cause cannot be told. */
  private boolean foreign(PlayerRef player, EntityKnockbackEvent e) {
    EntityRef attacker = e.attacker();
    EntityRef source = e.source();
    if (own(player, attacker) || own(player, source)) {
      return false;
    }
    if (attacker != null || source != null) {
      return true;
    }
    if (e.cause() != EntityKnockbackEvent.Cause.EXPLOSION) {
      return false;
    }
    Blast blast = blasts.remove(player.uuid());
    return blast != null && !blast.own() && AdaptApi.clock().millis() - blast.at() <= getConfig().blastWindowMillis;
  }

  private static boolean own(PlayerRef player, @Nullable EntityRef entity) {
    if (entity == null) {
      return false;
    }
    if (entity.uuid().equals(player.uuid())) {
      return true;
    }
    return entity instanceof ProjectileRef projectile && player.uuid().equals(projectile.shooterId());
  }

  /** An explosion that hurt the player: whether they set it off, and when. */
  private record Blast(boolean own, long at) {
  }

  @ConfigDescription("With an axe in hand, knockback from others is cut and each shove charges your next axe hit.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Share of knockback resisted at levels 1, 2 and 3.", impact = "Higher values plant you harder.")
    double[] resistByLevel = {0.5D, 0.75D, 1.0D};
    @ConfigDoc(value = "Damage each stored charge adds to the next axe hit, at levels 1, 2 and 3.", impact = "Higher values make the return hit bigger.")
    double[] damagePerChargeByLevel = {2D, 3D, 4D};
    @ConfigDoc(value = "Most charges held at once.", impact = "Higher values let more shoves stack into one hit.")
    int maxCharges = 3;
    @ConfigDoc(value = "Windburst push strength of a release with one charge.", impact = "Higher values throw the target farther.")
    double pushForce = 0.6D;
    @ConfigDoc(value = "Push strength added per charge spent.", impact = "Higher values reward full charges.")
    double pushForcePerCharge = 0.2D;
    @ConfigDoc(value = "Upward part of the fallback push, as a share of its strength.", impact = "Higher values lift the target more.")
    double lift = 0.3D;
    @ConfigDoc(value = "Milliseconds an explosion's damage is matched to the knockback that follows it.", impact = "Higher values match slower platforms.")
    long blastWindowMillis = 100L;
  }
}
