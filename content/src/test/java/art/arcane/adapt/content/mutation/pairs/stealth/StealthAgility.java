package art.arcane.adapt.content.mutation.pairs.stealth;

import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.agility.upgraded.Skyrunner;
import art.arcane.adapt.content.adaptation.stealth.upgraded.DeathMark;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.event.player.PlayerToggleSneakEvent;
import art.arcane.adapt.platform.value.Loc;

/** Shared steps for the Stealth leading Agility tests: learning the parents, latching, letting go and flying. */
final class StealthAgility {
  private StealthAgility() {
  }

  /** Learns the three abilities at {@code level}, Death Mark at {@code mark} and Skyrunner at 1. */
  static Skyrunner learn(SignatureBench bench, int level, int mark) {
    bench.ability("stealth", "agility", AbilitySlot.FIRST, level);
    bench.kit.learn("stealth", "agility", AbilitySlot.SECOND, level);
    bench.kit.learn("stealth", "agility", AbilitySlot.THIRD, level);
    bench.upgrade("stealth", DeathMark.class, mark);
    return bench.upgrade("agility", Skyrunner.class, 1);
  }

  /** Posts a move to where the bench player stands. */
  static void move(SignatureBench bench) {
    Loc at = bench.player.location();
    bench.adapt.post(new PlayerMoveEvent(bench.player, at, at));
  }

  /** A sprint jump beside a stone wall, then a sneak in the air: Skyrunner's wall latch. */
  static void latch(SignatureBench bench) {
    bench.world.set(1, SignatureBench.Y, 0, "stone");
    bench.player.setSprinting(true);
    bench.player.setOnGround(true);
    move(bench);
    bench.player.setOnGround(false);
    move(bench);
    bench.player.setSneaking(true);
    bench.adapt.post(new PlayerToggleSneakEvent(bench.player, true));
  }

  /** Faces west, where the dive targets stand. */
  static void faceWest(SignatureBench bench) {
    bench.player.moveTo(bench.player.location().withRotation(90F, 0F));
  }

  /** Lets go of the sneak, which is Skyrunner's wall jump. */
  static void jump(SignatureBench bench) {
    bench.player.setSneaking(false);
    bench.adapt.post(new PlayerToggleSneakEvent(bench.player, false));
    bench.advance(1);
  }

  /** Runs {@code ticks} ticks, moving the player by the velocity each one set. */
  static void fly(SignatureBench bench, int ticks) {
    for (int tick = 0; tick < ticks; tick++) {
      bench.advance(1);
      bench.player.moveTo(bench.player.location().add(bench.player.velocity()));
    }
  }

  /** A mob {@code west} blocks west of the bench player, with {@code health} health. */
  static StealthPairMob mobWest(SignatureBench bench, double west, double health, String type) {
    StealthPairMob mob = StealthPairMob.at(bench.world, 0.5D - west, SignatureBench.Y, 0.5D, type);
    mob.setAttributeBase(Attributes.MAX_HEALTH, health);
    mob.setHealth(health);
    return mob;
  }
}
