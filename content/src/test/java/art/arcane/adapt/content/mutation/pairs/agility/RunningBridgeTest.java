package art.arcane.adapt.content.mutation.pairs.agility;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.api.protection.Protector;
import art.arcane.adapt.content.adaptation.agility.upgraded.Slipstream;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillAgility;
import art.arcane.adapt.content.skill.SkillArchitect;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.player.PlayerJumpEvent;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.protection.ProtectionCheck;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Agility leading Architect, first ability: Running Bridge lays a path ahead of a sprint off an edge. */
class RunningBridgeTest {
  private static final Id GLASS = Id.minecraft("tinted_glass");
  private static final Id STONE = Id.minecraft("stone");
  private static final int DECK = SignatureBench.Y - 1;

  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillAgility.class, SkillArchitect.class));
    bench.world.set(0, DECK, 0, "dirt");
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void glassModeLaysTintedGlassThatCracksAwayAndLeavesNoItem() {
    learn(1);
    assertThat(bench.handler("agility", "architect", AbilitySlot.FIRST, RunningBridge.class)).isNotNull();
    floor(DECK - 20);

    run(4, 1D, 0F);

    BlockRef first = bench.world.blockAt(0, DECK, -1);
    assertThat(first.type()).isEqualTo(GLASS);
    bench.advance(121);
    assertThat(first.isAir()).isTrue();
    assertThat(bench.count(GLASS)).isZero();
    assertThat(bench.world.items()).isEmpty();
  }

  @Test
  void permanentModeSpendsOneBlockPerStepAndRefillsTheOffHandFromTheInventory() {
    learn(1);
    bench.player.inventory().setOffHand(new FakeItem(STONE, 2));
    bench.player.inventory().setItem(9, new FakeItem(STONE, 10));

    run(6, 1D, 0F);

    int laid = bench.placed(STONE, line(-12, -1));
    assertThat(laid).isGreaterThanOrEqualTo(6);
    assertThat(bench.count(STONE)).isEqualTo(12 - laid);
    assertThat(bench.player.inventory().offHand().type()).isEqualTo(STONE);
    bench.advance(400);
    assertThat(bench.placed(STONE, line(-12, -1))).isEqualTo(laid);
  }

  @Test
  void theBridgeStopsAtAClaimEdgeBeforeTheRunnerReachesIt() {
    learn(3);
    bench.player.inventory().setOffHand(new FakeItem(STONE, 64));
    BlockRef claimed = bench.world.blockAt(0, DECK, -5);
    Protector claim = refusing(claimed);
    AdaptApi.protection().register(claim);
    try {
      double base = bench.player.attributeValue(Attributes.STEP_HEIGHT);
      Loc at = run(3, 1D, 0F);
      assertThat(at.blockZ()).isEqualTo(-3);
      assertThat(bench.player.attributeValue(Attributes.STEP_HEIGHT)).isCloseTo(base + 0.5D, within(1.0E-6D));

      at = step(at, 1D, 0F);

      assertThat(at.blockZ()).isGreaterThan(-5);
      assertThat(claimed.isAir()).isTrue();
      assertThat(bench.player.attributeValue(Attributes.STEP_HEIGHT)).isCloseTo(base, within(1.0E-6D));
      step(at, 1D, 0F);
      assertThat(bench.placed(STONE, line(-12, -5))).isZero();
    } finally {
      AdaptApi.protection().unregister(claim);
    }
  }

  @Test
  void lookingUpBuildsAStairOneBlockUpEveryTwoStepsWalkedAtRaisedStepHeight() {
    learn(3);
    bench.player.inventory().setOffHand(new FakeItem(STONE, 64));
    double base = bench.player.attributeValue(Attributes.STEP_HEIGHT);

    run(6, 1D, -30F);

    assertThat(bench.player.attributeValue(Attributes.STEP_HEIGHT)).isCloseTo(base + 0.5D, within(1.0E-6D));
    int last = DECK;
    for (int z = -1; z >= -6; z--) {
      int top = topAt(z);
      assertThat(top - last).as("rise at z %d", z).isBetween(0, 1);
      last = top;
    }
    assertThat(last).isGreaterThanOrEqualTo(DECK + 2);
  }

  @Test
  void leadBlocksStandUnderTheFeetAheadAtA150MillisecondPingAtTopSpeed() {
    learn(1);
    AgilityParents.topSpeed(bench);
    bench.player.pingMillis(150);
    bench.player.inventory().setOffHand(new FakeItem(STONE, 64));
    Loc at = bench.player.location();
    bench.player.setOnGround(true);
    boolean started = false;
    for (int tick = 0; tick < 20; tick++) {
      at = step(at, 0.28D, 0F);
      started |= at.blockZ() < 0;
      if (started) {
        assertThat(bench.world.blockAt(0, DECK, at.blockZ() - 1).type()).as("tick %d", tick).isEqualTo(STONE);
      }
    }
    assertThat(started).isTrue();
  }

  @Test
  void glassModeRefusesWhereNothingSolidLiesWithin24BlocksBelow() {
    learn(3);
    floor(DECK - 30);

    run(4, 1D, 0F);

    assertThat(bench.placed(GLASS, line(-6, -1))).isZero();
  }

  @Test
  void glassLengthCapScalesWithLevel() {
    learn(1);
    floor(DECK - 20);
    run(30, 1D, 0F);
    assertThat(bench.placed(GLASS, line(-40, -1))).isEqualTo(12);

    bench.advance(420);
    resetRunner();
    bench.kit.learn("agility", "architect", AbilitySlot.FIRST, 3);
    run(30, 1D, 0F);
    assertThat(bench.placed(GLASS, line(-40, -1))).isEqualTo(24);
  }

  @Test
  void permanentLengthCapEndsTheBridgeAt16BlocksAtLevelOne() {
    learn(1);
    bench.player.inventory().setOffHand(new FakeItem(STONE, 64));

    run(30, 1D, 0F);

    assertThat(bench.placed(STONE, line(-40, -1))).isEqualTo(16);
  }

  @Test
  void glassWaitsOutItsCooldownAfterARunEnds() {
    learn(1);
    floor(DECK - 20);
    Loc at = run(3, 1D, 0F);
    bench.adapt.post(new PlayerJumpEvent(bench.player, at, at));
    bench.advance(121);
    resetRunner();

    run(3, 1D, 0F);

    assertThat(bench.placed(GLASS, line(-6, -1))).isZero();
  }

  @Test
  void aJumpEndsTheBridgeAndRemovesTheStepHeight() {
    learn(1);
    bench.player.inventory().setOffHand(new FakeItem(STONE, 64));
    double base = bench.player.attributeValue(Attributes.STEP_HEIGHT);
    Loc at = run(3, 1D, 0F);
    assertThat(bench.player.attributeValue(Attributes.STEP_HEIGHT)).isGreaterThan(base);

    bench.adapt.post(new PlayerJumpEvent(bench.player, at, at));

    assertThat(bench.player.attributeValue(Attributes.STEP_HEIGHT)).isCloseTo(base, within(1.0E-6D));
    int laid = bench.placed(STONE, line(-12, -1));
    step(at, 1D, 0F);
    assertThat(bench.placed(STONE, line(-12, -1))).isEqualTo(laid);
  }

  /** Sprints from the edge block towards negative z for {@code steps} moves of {@code length} blocks. */
  private Loc run(int steps, double length, float pitch) {
    Loc at = bench.player.location();
    bench.player.setSprinting(true);
    bench.player.setOnGround(true);
    for (int i = 0; i < steps; i++) {
      at = step(at, length, pitch);
    }
    return at;
  }

  private Loc step(Loc from, double length, float pitch) {
    Loc ahead = new Loc(bench.world, from.x(), from.y(), from.z() - length, 180F, pitch);
    int top = topAt(ahead.blockZ());
    Loc to = top > DECK - 2 ? ahead.withY(Math.max(from.y(), top + 1D)) : ahead;
    bench.player.moveTo(to);
    bench.adapt.post(new PlayerMoveEvent(bench.player, from, to));
    return to;
  }

  private void resetRunner() {
    bench.player.moveTo(new Loc(bench.world, 0.5D, SignatureBench.Y, 0.5D, 180F, 0F));
    bench.player.setOnGround(true);
    bench.player.setSprinting(false);
    AgilityParents.move(bench);
  }

  private int topAt(int z) {
    for (int y = DECK + 8; y > DECK - 4; y--) {
      if (!bench.world.blockAt(0, y, z).isAir()) {
        return y;
      }
    }
    return Integer.MIN_VALUE;
  }

  private void floor(int y) {
    for (int z = -45; z <= 1; z++) {
      for (int x = -2; x <= 2; x++) {
        bench.world.set(x, y, z, "stone");
      }
    }
  }

  private List<BlockRef> line(int fromZ, int toZ) {
    List<BlockRef> cells = new ArrayList<>();
    for (int z = fromZ; z <= toZ; z++) {
      for (int y = DECK - 2; y <= DECK + 8; y++) {
        cells.add(bench.world.blockAt(0, y, z));
      }
    }
    return cells;
  }

  private static Protector refusing(BlockRef at) {
    return new Protector() {
      @Override
      public String name() {
        return "claims";
      }

      @Override
      public boolean enabledByDefault() {
        return true;
      }

      @Override
      public boolean allows(ProtectionCheck check, PlayerRef player, Loc location, EntityRef victim, Id adaptation) {
        return check != ProtectionCheck.BLOCK_PLACE || location.blockX() != at.x() || location.blockY() != at.y()
            || location.blockZ() != at.z();
      }
    };
  }

  private void learn(int level) {
    bench.ability("agility", "architect", AbilitySlot.FIRST, level);
    AgilityParents.learn(bench, "agility", Slipstream.class, 1);
  }
}
