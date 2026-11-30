package art.arcane.adapt.content.mutation.pairs.swords;

import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.SimpleSkill;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.api.mutation.Signature;
import art.arcane.adapt.content.adaptation.sword.SwordsRiposteWindow;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillSwords;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.MutationKit;

import java.nio.file.Path;
import java.util.List;

/** {@link SignatureBench} with the steps the Swords riposte ability tests share. */
final class RiposteBench {
  final SignatureBench bench;
  final FakeLiving zombie;
  private final String partner;
  private final AbilitySlot slot;
  private boolean mutated;

  RiposteBench(Path data, Class<? extends SimpleSkill<?>> partnerSkill, String partner, AbilitySlot slot) {
    bench = new SignatureBench(data, List.<Class<? extends SimpleSkill<?>>>of(SkillSwords.class, partnerSkill));
    this.partner = partner;
    this.slot = slot;
    bench.player.holding(FakeItem.tool("iron_sword", 250));
    zombie = MutationKit.zombie(bench.world, 0.5D, 61D, 2.5D);
  }

  void close() {
    bench.close();
  }

  /** Learns the ability at {@code level}, 0 leaving it unlearned, mutating the pair the first time. */
  void ability(int level) {
    if (!mutated) {
      bench.kit.mutate("swords", partner);
      mutated = true;
    }
    bench.kit.learn("swords", partner, slot, level);
  }

  /** The ability's handler, checked to be a {@code type}. */
  <S extends Signature<?>> S handler(Class<S> type) {
    return bench.handler("swords", partner, slot, type);
  }

  /** Sets the player's level in the adaptation {@code id} of {@code skill}, as if learned. */
  <A extends Adaptation<?>> A learn(String skill, Id id, Class<A> type, int level) {
    A adaptation = type.cast(bench.registry.getAdaptation(id));
    bench.profile.getData().getSkillLine(skill).setAdaptation(adaptation, level);
    return adaptation;
  }

  /** Learns Riposte Window at level 1. */
  void riposteWindow() {
    learn("swords", SwordsRiposteWindow.ID, SwordsRiposteWindow.class, 1);
  }

  /** Learns Riposte Window and arms it with a shield block against the zombie. */
  void armByBlock() {
    riposteWindow();
    bench.player.inventory().setOffHand(FakeItem.of("shield"));
    bench.player.setBlocking(true);
    struckBy(zombie, 2D);
    bench.player.setBlocking(false);
  }

  /** {@code attacker} hits the player in melee. */
  EntityDamageByEntityEvent struckBy(LivingRef attacker, double damage) {
    return bench.adapt.post(new EntityDamageByEntityEvent(bench.player, attacker, attacker, DamageCause.ENTITY_ATTACK,
        Id.minecraft("mob_attack"), damage, false, FinalDamage.IDENTITY));
  }

  /** The player's sword hit on {@code target}. */
  EntityDamageByEntityEvent hit(FakeLiving target, double damage) {
    return bench.kit.hit(bench.player, target, damage, false);
  }

  /** Reports {@code victim} dead at the player's hand. */
  void kill(LivingRef victim) {
    bench.adapt.post(new EntityDeathEvent(victim, bench.player, bench.player, bench.player, DamageCause.ENTITY_ATTACK,
        List.of(), 0));
  }

  /** A stone floor under the box from {@code -radius} to {@code radius} around the origin. */
  void floor(int radius) {
    for (int x = -radius; x <= radius; x++) {
      for (int z = -radius; z <= radius; z++) {
        bench.world.set(x, 60, z, "stone");
      }
    }
  }
}
