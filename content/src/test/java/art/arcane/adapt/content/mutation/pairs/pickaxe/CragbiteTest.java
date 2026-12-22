package art.arcane.adapt.content.mutation.pairs.pickaxe;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.event.AdaptEffectEvent;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.api.protection.Protector;
import art.arcane.adapt.content.adaptation.agility.upgraded.Skyrunner;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.PickaxesDeclarations;
import art.arcane.adapt.content.skill.SkillAgility;
import art.arcane.adapt.content.skill.SkillPickaxes;
import art.arcane.adapt.engine.xp.XpProvenance;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.TeleportCause;
import art.arcane.adapt.platform.event.player.PlayerInput;
import art.arcane.adapt.platform.event.player.PlayerInputEvent;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.protection.ProtectionCheck;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.MockedStatic;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.mockStatic;

/** Pickaxes leading Agility, first ability: Cragbite climbs natural rock as a ladder. */
class CragbiteTest {
  private static final int Y = SignatureBench.Y;

  @TempDir
  Path data;

  private SignatureBench bench;
  private FakeItem pickaxe;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillPickaxes.class, SkillAgility.class));
    bench.kit.mutate("pickaxe", "agility");
    pickaxe = PickaxeKit.pickaxe(bench);
    bench.upgrade("agility", Skyrunner.class, 1);
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  private void learn(int level) {
    bench.kit.learn("pickaxe", "agility", AbilitySlot.FIRST, level);
  }

  /** A natural stone face one block south of the player, from the feet up {@code height} blocks. */
  private void wall(int height) {
    for (int y = Y; y < Y + height; y++) {
      bench.world.set(0, y, 1, "stone");
    }
  }

  private void keys(boolean jump, boolean sneak) {
    bench.player.setSneaking(sneak);
    bench.adapt.post(new PlayerInputEvent(bench.player, new PlayerInput(true, false, false, false, jump, sneak, false)));
  }

  private void move() {
    Loc at = bench.player.location();
    bench.adapt.post(new PlayerMoveEvent(bench.player, at, at.add(0D, 0D, 0.01D)));
  }

  private void climbTo(double y) {
    Loc at = bench.player.location();
    bench.player.teleport(new Loc(bench.world, at.x(), y, at.z()), TeleportCause.PLUGIN);
    bench.advance(2);
  }

  @Test
  void climbsNaturalStoneAtTheLevelOneSpeed() {
    learn(1);
    wall(8);
    keys(true, false);

    move();
    bench.advance(2);

    assertThat(bench.player.velocity().y()).isCloseTo(0.12D, within(1.0E-9));
  }

  @Test
  void aHigherLevelClimbsFaster() {
    learn(3);
    wall(8);
    keys(true, false);

    move();
    bench.advance(2);

    assertThat(bench.player.velocity().y()).isCloseTo(0.20D, within(1.0E-9));
  }

  @Test
  void aPlacedStoneFaceCannotBeClimbed() {
    learn(3);
    wall(8);
    keys(true, false);

    try (MockedStatic<XpProvenance> provenance = mockStatic(XpProvenance.class, CALLS_REAL_METHODS)) {
      provenance.when(() -> XpProvenance.isPlayerPlaced(any(BlockRef.class))).thenReturn(true);
      move();
      bench.advance(2);
    }

    assertThat(bench.player.velocity().y()).isZero();
  }

  @Test
  void sneakingHangsStillWithNoFallDistance() {
    learn(1);
    wall(8);
    bench.player.setOnGround(false);
    bench.player.setFallDistance(6F);
    bench.player.setVelocity(new Vec3(0D, -0.5D, 0D));
    keys(false, true);

    move();
    bench.advance(2);

    assertThat(bench.player.velocity().y()).isZero();
    assertThat(bench.player.fallDistance()).isZero();
  }

  @Test
  void theTopEdgeVaultsOntoTheLedge() {
    learn(1);
    wall(1);
    keys(true, false);
    List<AdaptEffectEvent> cues = PickaxeKit.sent(bench, PickaxesDeclarations.CUE_CRAGBITE);

    move();
    bench.advance(2);

    assertThat(bench.player.velocity().y()).isGreaterThan(0.2D);
    assertThat(bench.player.velocity().z()).isGreaterThan(0D);
    assertThat(cues).anySatisfy((AdaptEffectEvent cue) -> assertThat(cue.args().flag("vault")).isTrue());
  }

  @Test
  void everyFourBlocksClimbedCostOneDurabilityAtLevelOne() {
    learn(1);
    wall(12);
    keys(true, false);
    move();
    bench.advance(2);
    int before = pickaxe.damage();

    climbTo(Y + 2D);
    assertThat(pickaxe.damage()).isEqualTo(before);
    climbTo(Y + 4D);

    assertThat(pickaxe.damage()).isEqualTo(before + 1);
  }

  @Test
  void nothingClimbsWithoutAPickaxeInTheMainHand() {
    learn(3);
    wall(8);
    bench.player.holding(FakeItem.of("stick"));
    keys(true, false);

    move();
    bench.advance(2);

    assertThat(bench.player.velocity().y()).isZero();
  }

  @Test
  void theOverhangCrawlStopsAfterThreeBlocksAtLevelTwo() {
    learn(2);
    wall(2);
    for (int x = -6; x <= 6; x++) {
      bench.world.set(x, Y + 2, 0, "stone");
    }
    keys(true, false);
    move();
    bench.advance(2);
    bench.world.set(0, Y, 1, "air");
    bench.world.set(0, Y + 1, 1, "air");

    bench.advance(2);
    assertThat(bench.player.velocity().y()).isCloseTo(0.02D, within(1.0E-9));

    bench.player.teleport(new Loc(bench.world, 3.0D, Y, 0.5D), TeleportCause.PLUGIN);
    bench.advance(2);
    assertThat(bench.player.velocity().y()).isCloseTo(0.02D, within(1.0E-9));

    bench.player.teleport(new Loc(bench.world, 4.0D, Y, 0.5D), TeleportCause.PLUGIN);
    bench.player.setVelocity(new Vec3(0D, -0.3D, 0D));
    bench.advance(4);
    assertThat(bench.player.velocity().y()).isEqualTo(-0.3D);
  }

  @Test
  void levelOneHasNoOverhangCrawl() {
    learn(1);
    wall(2);
    bench.world.set(0, Y + 2, 0, "stone");
    keys(true, false);
    move();
    bench.advance(2);
    bench.world.set(0, Y, 1, "air");
    bench.world.set(0, Y + 1, 1, "air");
    bench.player.setVelocity(new Vec3(0D, -0.3D, 0D));

    bench.advance(4);

    assertThat(bench.player.velocity().y()).isEqualTo(-0.3D);
  }

  @Test
  void aClaimThePlayerMayNotUseStopsTheClimb() {
    learn(3);
    wall(8);
    keys(true, false);
    Protector deny = new DenySouthOf(0.9D);
    AdaptApi.protection().register(deny);
    try {
      move();
      bench.advance(2);
    } finally {
      AdaptApi.protection().unregister(deny);
    }

    assertThat(bench.player.velocity().y()).isZero();
  }

  /** Refuses interaction south of a line. */
  private record DenySouthOf(double z) implements Protector {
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
      return check != ProtectionCheck.INTERACT || location == null || location.z() <= z;
    }
  }
}
