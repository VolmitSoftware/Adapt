package art.arcane.adapt.content.mutation.pairs.tragoul;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.ability.AbilityDamage;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.tragoul.TragoulCorpseExplosion;
import art.arcane.adapt.content.adaptation.tragoul.TragoulCues;
import art.arcane.adapt.content.adaptation.tragoul.TragoulNova;
import art.arcane.adapt.content.golem.GolemHandle;
import art.arcane.adapt.content.golem.GolemKillCredit;
import art.arcane.adapt.content.golem.GolemancyRuntime;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.TragOulDeclarations;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.LastDamage;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * TragOul leading Golemancy, second ability: a mob one of your golems kills bursts in your Corpse Explosion, at a share
 * of its damage and its full radius.
 */
public final class GolemNova extends PairAbility<GolemNova.Config> {
  public GolemNova(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("iron_block"));
    requires(TragoulCorpseExplosion.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().shareByLevel, level), 0), 1);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDeathEvent e) {
    LivingRef victim = e.entity();
    if (!GolemKillCredit.isGolemKill(victim)) {
      return;
    }
    PlayerRef owner = golemOwner(victim);
    if (owner != null && getActiveLevel(owner) > 0 && NovaBursts.explosionLevel(owner) > 0
        && !NovaBursts.suppressed(victim)) {
      fire(owner, null, victim.location(), false, victim);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    LivingRef corpse = context(LivingRef.class);
    Loc center = use.at();
    TragoulCorpseExplosion explosion = NovaBursts.explosion();
    PlayerRef owner = use.player();
    int explosionLevel = NovaBursts.explosionLevel(owner);
    if (corpse == null || center == null || explosion == null || explosionLevel <= 0) {
      return Outcome.MISSED;
    }
    double radius = explosion.getRadius(explosionLevel);
    double maxHealth = corpse.attributeValue(Attributes.MAX_HEALTH);
    double damage = byLevel(getConfig().shareByLevel, use.level())
        * explosion.getNovaDamage(explosionLevel, Double.isNaN(maxHealth) ? 20D : maxHealth);
    List<LivingRef> caught = new ArrayList<>();
    for (EntityRef entity : center.world().nearbyEntities(center.position(), radius, radius, radius)) {
      if (caught.size() >= getConfig().maxTargets) {
        break;
      }
      if (entity instanceof LivingRef living && !living.uuid().equals(corpse.uuid()) && !living.isDead()
          && living.has(EntityTrait.ENEMY) && canDamageTarget(owner, living)) {
        caught.add(living);
      }
    }
    if (caught.isEmpty()) {
      return Outcome.MISSED;
    }
    long now = System.currentTimeMillis();
    for (LivingRef living : caught) {
      AdaptApi.scheduler().runEntity(living, () -> {
        if (living.isValid() && !living.isDead()) {
          living.data().set(TragoulNova.NOVA_KEY, now);
          living.setNoDamageTicks(0);
          AbilityDamage.deal(living, damage, owner);
        }
      });
    }
    TragoulCues.shock(center, radius, 0.6D, owner);
    TragoulCues.play(this, center.add(0, 0.5D, 0), TragOulDeclarations.CUE_GOLEM_NOVA,
        FxArgs.builder().number("radius", radius).build(), FxPriority.COMBAT, owner, (FxEmitter fx) -> fx
            .dustBurst(16, radius * 0.4D, 1.2F)
            .sound(Sounds.BLOCK_BONE_BLOCK_BREAK, 0.9F, 0.6F));
    return Outcome.INSTANT;
  }

  private static @Nullable PlayerRef golemOwner(LivingRef victim) {
    LastDamage last = victim.lastDamage();
    EntityRef source = last == null ? null : last.damager();
    if (source instanceof ProjectileRef projectile && projectile.shooter() != null) {
      source = projectile.shooter();
    }
    UUID owner = source == null ? null : GolemancyRuntime.handle(source).map(GolemHandle::owner).orElse(null);
    return owner == null ? null : AdaptApi.platform().host().player(owner);
  }

  @ConfigDescription("Mobs your golems kill burst in your Corpse Explosion at a share of its damage.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Share of your Corpse Explosion damage the burst deals at levels 1, 2 and 3.", impact = "Higher values make golem kills burst harder.")
    double[] shareByLevel = {0.5D, 0.75D, 1D};
    @ConfigDoc(value = "Most mobs one burst hits.", impact = "Lower values cap work in large crowds.")
    int maxTargets = 12;
  }
}
