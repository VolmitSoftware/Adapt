package art.arcane.adapt.content.mutation.pairs.swords;

import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.content.adaptation.sword.upgraded.DuelistsVerdict;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeItemEntity;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.MutationKit;

import java.util.ArrayList;

/** Sword kills on a {@link SignatureBench}, for the swords kill abilities' tests. */
final class Kills {
  private Kills() {
  }

  /** Puts an iron sword in the bench player's hand and returns it. */
  static FakeItem sword(SignatureBench bench) {
    FakeItem sword = FakeItem.tool("iron_sword", 250);
    bench.player.holding(sword);
    return sword;
  }

  /** Learns the original {@code id} of {@code skill} at {@code level}. */
  static <A extends Adaptation<?>> A original(SignatureBench bench, String skill, Id id, Class<A> type, int level) {
    A adaptation = PairAbility.owned(id, type);
    bench.profile.getData().getSkillLine(skill).setAdaptation(adaptation, level);
    return adaptation;
  }

  static FakeLiving zombie(SignatureBench bench, double x, double z) {
    return healthy(MutationKit.zombie(bench.world, x, SignatureBench.Y, z));
  }

  /** Gives {@code living} a 20 point health ceiling, as a zombie has. */
  static FakeLiving healthy(FakeLiving living) {
    living.setAttributeBase(Attributes.MAX_HEALTH, 20D);
    return living;
  }

  /** The bench player kills {@code victim} with their own hit. */
  static EntityDeathEvent kill(SignatureBench bench, FakeLiving victim) {
    victim.setHealth(0D);
    return bench.adapt.post(new EntityDeathEvent(victim, bench.player, bench.player, bench.player,
        DamageCause.ENTITY_ATTACK, new ArrayList<ItemRef>(), 0));
  }

  /** Gives the player Executioner's Edge through Duelist's Verdict, then lands a finishing hit and the kill. */
  static EntityDeathEvent execute(SignatureBench bench, FakeLiving victim) {
    victim.setHealth(4D);
    bench.kit.hit(bench.player, victim, 6D, false);
    return kill(bench, victim);
  }

  static void verdict(SignatureBench bench) {
    bench.upgrade("swords", DuelistsVerdict.class, 1);
  }

  /** Items of {@code type} the bench world holds on the ground. */
  static int dropped(SignatureBench bench, Id type) {
    return bench.world.items().stream().filter((FakeItemEntity item) -> item.isValid()
        && item.item().type().equals(type)).mapToInt((FakeItemEntity item) -> item.item().amount()).sum();
  }
}
