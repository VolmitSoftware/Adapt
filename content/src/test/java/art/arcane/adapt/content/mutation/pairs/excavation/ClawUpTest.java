package art.arcane.adapt.content.mutation.pairs.excavation;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.platform.protection.ProtectionCheck;
import art.arcane.adapt.api.protection.Protector;
import art.arcane.adapt.content.mutation.pairs.unarmed.PlacedBlocks;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillAgility;
import art.arcane.adapt.content.skill.SkillExcavation;
import art.arcane.adapt.engine.xp.XpProvenance;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.player.PlayerInput;
import art.arcane.adapt.platform.event.player.PlayerInputEvent;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.event.player.PlayerToggleSneakEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/** Excavation leading Agility, first ability: Claw Up climbs natural faces while jump is held with a shovel. */
class ClawUpTest {
  private static final Id LEVITATION = Id.minecraft("levitation");
  private static final Id SLOW_FALLING = Id.minecraft("slow_falling");

  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillExcavation.class, SkillAgility.class));
    bench.player.holding(Ground.shovel());
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  private void learn(int level) {
    Ground.setUp(bench, "agility", AbilitySlot.FIRST, level, Map.of());
  }

  /** A two-high face of {@code type} right in front of the player, who faces south. */
  private void wall(String type) {
    bench.world.set(0, SignatureBench.Y, 1, type);
    bench.world.set(0, SignatureBench.Y + 1, 1, type);
  }

  private void jump(boolean held) {
    bench.adapt.post(new PlayerInputEvent(bench.player, new PlayerInput(false, false, false, false, held, false, false)));
  }

  private void move() {
    Loc at = bench.player.location();
    bench.adapt.post(new PlayerMoveEvent(bench.player, at, at));
  }

  private int lift() {
    EffectInstance levitation = bench.player.effect(LEVITATION);
    return levitation == null ? -1 : levitation.amplifier();
  }

  private boolean clinging() {
    EffectInstance levitation = bench.player.effect(LEVITATION);
    boolean hover = levitation != null && levitation.amplifier() == 255 && bench.player.effect(SLOW_FALLING) != null;
    boolean weightless = bench.player.hasAttribute(Attributes.GRAVITY)
        && bench.player.attributeValue(Attributes.GRAVITY) == 0D;
    return hover || weightless;
  }

  @Test
  void climbsASandFaceAtTheSoftSpeedAndAStoneFaceAtTheHardSpeed() {
    learn(1);
    wall("sand");

    jump(true);
    assertThat(lift()).isEqualTo(3);

    wall("stone");
    move();
    assertThat(lift()).isEqualTo(2);
  }

  @Test
  void aHigherLevelClimbsFaster() {
    learn(3);
    wall("sand");
    jump(true);
    assertThat(lift()).isEqualTo(6);

    wall("deepslate");
    move();
    assertThat(lift()).isEqualTo(4);
  }

  @Test
  void doesNotClimbAPlacedCobblestoneWall() {
    learn(3);
    wall("cobblestone");
    PlacedBlocks store = PlacedBlocks.install();
    try {
      XpProvenance.recordPlacement(bench.world.blockAt(0, SignatureBench.Y, 1), bench.player);
      XpProvenance.recordPlacement(bench.world.blockAt(0, SignatureBench.Y + 1, 1), bench.player);
      jump(true);
      assertThat(lift()).isEqualTo(-1);
    } finally {
      store.uninstall();
    }
  }

  @Test
  void doesNotClimbAPlacedStoneFace() {
    learn(3);
    wall("stone");
    PlacedBlocks store = PlacedBlocks.install();
    try {
      XpProvenance.recordPlacement(bench.world.blockAt(0, SignatureBench.Y + 1, 1), bench.player);
      jump(true);
      assertThat(lift()).isEqualTo(-1);
    } finally {
      store.uninstall();
    }
  }

  @Test
  void noClimbWithoutAShovel() {
    learn(3);
    bench.player.holding(FakeItem.tool("iron_pickaxe", 250));
    wall("dirt");

    jump(true);

    assertThat(lift()).isEqualTo(-1);
  }

  @Test
  void fallDistanceStaysZeroWhileClimbing() {
    learn(1);
    wall("dirt");
    bench.player.setFallDistance(6F);

    jump(true);
    assertThat(bench.player.fallDistance()).isZero();

    bench.player.setFallDistance(3F);
    move();
    assertThat(bench.player.fallDistance()).isZero();
  }

  @Test
  void vanillaClientPathAddsLevitationOnStartAndRemovesItTheTickInputStops() {
    learn(2);
    wall("gravel");

    jump(true);
    assertThat(lift()).isEqualTo(4);

    jump(false);
    assertThat(lift()).isEqualTo(-1);
  }

  @Test
  void beforeTheInputPacketTheLookUpGestureClimbs() {
    learn(1);
    wall("clay");

    bench.player.moveTo(bench.player.location().withRotation(0F, -10F));
    move();
    assertThat(lift()).isEqualTo(-1);

    bench.player.moveTo(bench.player.location().withRotation(0F, -50F));
    move();
    assertThat(lift()).isEqualTo(3);
  }

  @Test
  void clingOnlyFromLevelTwo() {
    learn(1);
    wall("dirt");
    bench.player.setOnGround(false);
    jump(true);
    bench.player.setSneaking(true);
    bench.adapt.post(new PlayerToggleSneakEvent(bench.player, true));
    assertThat(clinging()).isFalse();
    assertThat(lift()).isEqualTo(-1);
  }

  @Test
  void levelTwoClingsWhileSneaking() {
    learn(2);
    wall("dirt");
    bench.player.setOnGround(false);
    jump(true);
    bench.player.setSneaking(true);
    bench.adapt.post(new PlayerToggleSneakEvent(bench.player, true));

    assertThat(clinging()).isTrue();

    bench.player.setSneaking(false);
    bench.adapt.post(new PlayerToggleSneakEvent(bench.player, false));
    assertThat(clinging()).isFalse();
    assertThat(lift()).isEqualTo(4);
  }

  @Test
  void levelThreeMantlesOverTheTopEdge() {
    learn(3);
    wall("dirt");
    jump(true);
    assertThat(lift()).isEqualTo(6);

    bench.world.set(0, SignatureBench.Y + 1, 1, "air");
    move();

    assertThat(lift()).isEqualTo(-1);
    assertThat(bench.player.velocity().y()).isPositive();
    assertThat(bench.player.velocity().z()).isPositive();
  }

  @Test
  void belowLevelThreeTheTopEdgeEndsTheClimbWithoutAMantle() {
    learn(2);
    wall("dirt");
    jump(true);

    bench.world.set(0, SignatureBench.Y + 1, 1, "air");
    move();

    assertThat(bench.player.velocity().z()).isZero();
  }

  @Test
  void levelThreeDigsASoftOverhangIntoTheInventory() {
    learn(3);
    wall("dirt");
    bench.world.set(0, SignatureBench.Y + 2, 0, "sand");

    jump(true);
    bench.advance(5);

    assertThat(bench.world.blockAt(0, SignatureBench.Y + 2, 0).isAir()).isTrue();
    assertThat(bench.count(Id.minecraft("sand"))).isEqualTo(1);
  }

  @Test
  void belowLevelThreeAnOverhangIsLeft() {
    learn(2);
    wall("dirt");
    bench.world.set(0, SignatureBench.Y + 2, 0, "sand");

    jump(true);
    bench.advance(5);

    assertThat(bench.world.blockAt(0, SignatureBench.Y + 2, 0).type()).isEqualTo(Id.minecraft("sand"));
  }

  @Test
  void aFaceInsideAClaimThePlayerCannotBuildInIsRefused() {
    learn(3);
    wall("stone");
    Protector claim = new Claim();
    AdaptApi.protection().register(claim);
    try {
      jump(true);
      assertThat(lift()).isEqualTo(-1);
    } finally {
      AdaptApi.protection().unregister(claim);
    }
  }

  /** Refuses every block break in the world, as a claim the player cannot build in does. */
  private record Claim() implements Protector {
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
      return check != ProtectionCheck.BLOCK_BREAK;
    }
  }
}
