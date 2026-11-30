package art.arcane.adapt.content.mutation.pairs.tragoul;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.engine.skill.SkillHost;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.MutationKit;

/** The steps the Marrow Armor, Will of Pain and Soul Siphon ability tests share. */
final class OverflowHealBench {
  private OverflowHealBench() {
  }

  /** Sets {@code skill}'s original or upgrade of {@code type} to {@code level}, as if learned. */
  static <A extends Adaptation<?>> A learn(SignatureBench bench, String skill, Class<A> type, int level) {
    A found = SkillHost.ownedAdaptations(bench.registry.getSkill(skill)).stream().filter(type::isInstance)
        .map(type::cast).findFirst().orElseThrow();
    bench.profile.getData().getSkillLine(skill).setAdaptation(found, level);
    return found;
  }

  static FakeLiving zombie(SignatureBench bench, double x, double z) {
    return MutationKit.zombie(bench.world, x, SignatureBench.Y, z);
  }

  /** A hostile zombie that can hunt the player, tracked by the host. */
  static OverflowHealMob hunter(SignatureBench bench, double x, double z) {
    OverflowHealMob zombie = OverflowHealMob.animal(bench.platform, Id.minecraft("zombie"), x, z);
    zombie.trait(EntityTrait.MONSTER);
    zombie.trait(EntityTrait.ENEMY);
    return zombie;
  }

  /** TNT the bench player lit hits {@code victim}: damage credited to the player that no melee ability splits. */
  static EntityDamageByEntityEvent credited(SignatureBench bench, FakeLiving victim, double damage) {
    FakeLiving tnt = new FakeLiving(Id.minecraft("tnt"), victim.location());
    return bench.adapt.post(new EntityDamageByEntityEvent(victim, tnt, bench.player, DamageCause.ENTITY_EXPLOSION,
        Id.minecraft("explosion"), damage, false, FinalDamage.IDENTITY));
  }

  /** Puts {@code amount} bones in a slot away from the hand, so the hand stays free. */
  static void bones(SignatureBench bench, int amount) {
    bench.player.inventory().setItem(9, AdaptApi.platform().host().items().create(MarrowSpends.BONE, amount));
  }

  /** {@code attacker} strikes the bench player for {@code damage}. */
  static EntityDamageByEntityEvent struck(SignatureBench bench, FakeLiving attacker, double damage) {
    return bench.adapt.post(new EntityDamageByEntityEvent(bench.player, attacker, attacker, DamageCause.ENTITY_ATTACK,
        Id.minecraft("mob_attack"), damage, false, FinalDamage.IDENTITY));
  }
}
