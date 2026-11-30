package art.arcane.adapt.content.mutation.pairs.swords;

import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.content.adaptation.sword.upgraded.DuelistsVerdict;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;

/** Shared steps of the duel ability tests. */
final class DuelBenches {
  private DuelBenches() {
  }

  /** Puts a sword in the bench player's hand and gives them Duelist's Verdict at {@code level}. */
  static DuelistsVerdict duelist(SignatureBench bench, int level) {
    bench.player.holding(FakeItem.tool("iron_sword", 250));
    return bench.upgrade("swords", DuelistsVerdict.class, level);
  }

  /** Sets the original adaptation of {@code type} in {@code skill} to {@code level}, as if learned. */
  static <A extends Adaptation<?>> A original(SignatureBench bench, String skill, Class<A> type, int level) {
    A adaptation = bench.registry.getSkill(skill).getAdaptations().stream().filter(type::isInstance).map(type::cast)
        .findFirst().orElseThrow();
    bench.profile.getData().getSkillLine(skill).setAdaptation(adaptation, level);
    return adaptation;
  }

  /** {@code attacker} strikes the bench player in melee for {@code damage}. */
  static EntityDamageByEntityEvent struck(SignatureBench bench, FakeLiving attacker, double damage) {
    return bench.adapt.post(new EntityDamageByEntityEvent(bench.player, attacker, attacker, DamageCause.ENTITY_ATTACK,
        Id.minecraft("mob_attack"), damage, false, FinalDamage.IDENTITY));
  }
}
