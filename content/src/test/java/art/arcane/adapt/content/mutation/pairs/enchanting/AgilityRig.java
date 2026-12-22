package art.arcane.adapt.content.mutation.pairs.enchanting;

import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.engine.skill.SkillHost;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeItem;

/** The Agility parent moves the Enchanting and Agility ability tests make: learning a parent, leaving the ground, dashing. */
final class AgilityRig {
  private AgilityRig() {
  }

  /** Learns the adaptation or upgrade of {@code type} in Agility at {@code level}. */
  static <A extends Adaptation<?>> A learn(SignatureBench bench, Class<A> type, int level) {
    for (Adaptation<?> adaptation : SkillHost.ownedAdaptations(bench.registry.getSkill("agility"))) {
      if (type.isInstance(adaptation)) {
        bench.profile.getData().getSkillLine("agility").setAdaptation(adaptation, level);
        return type.cast(adaptation);
      }
    }
    throw new AssertionError("No adaptation " + type.getSimpleName() + " in agility");
  }

  /** A sprint jump: on the ground, then off it, as Air Dash and Skyrunner need before a dash. */
  static void sprintJump(SignatureBench bench) {
    bench.player.setSprinting(true);
    bench.player.setOnGround(true);
    move(bench);
    bench.player.setOnGround(false);
    move(bench);
  }

  /** Off the ground for {@code ticks} ticks, with a move posted before and after. */
  static void airborne(SignatureBench bench, int ticks) {
    bench.player.setOnGround(true);
    move(bench);
    bench.player.setOnGround(false);
    move(bench);
    bench.advance(ticks);
    move(bench);
  }

  static PlayerMoveEvent move(SignatureBench bench) {
    Loc at = bench.player.location();
    return bench.adapt.post(new PlayerMoveEvent(bench.player, at, at));
  }

  /** The left click in the air that throws a dash. */
  static PlayerInteractEvent leftClickAir(SignatureBench bench) {
    return bench.adapt.post(new PlayerInteractEvent(bench.player, InteractAction.LEFT_CLICK_AIR, Hand.MAIN_HAND,
        FakeItem.empty(), null, null, null, UseResult.DENY, UseResult.DEFAULT));
  }
}
