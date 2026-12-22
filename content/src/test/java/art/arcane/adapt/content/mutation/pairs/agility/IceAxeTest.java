package art.arcane.adapt.content.mutation.pairs.agility;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.event.AdaptEffectEvent;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.api.protection.Protector;
import art.arcane.adapt.content.adaptation.agility.upgraded.Skyrunner;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillAgility;
import art.arcane.adapt.content.skill.SkillPickaxes;
import art.arcane.adapt.engine.xp.XpProvenance;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.player.PlayerToggleSneakEvent;
import art.arcane.adapt.platform.protection.ProtectionCheck;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.MockedStatic;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.mockStatic;

/** Agility leading Pickaxe, second ability: Ice Axe climbs and slides a natural stone wall without slipping. */
class IceAxeTest {
  private static final int Y = SignatureBench.Y;
  private static final Id CUE = Id.adapt("agility/ice_axe");

  @TempDir
  Path data;

  private SignatureBench bench;
  private FakeItem pickaxe;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillAgility.class, SkillPickaxes.class));
    pickaxe = FakeItem.tool("iron_pickaxe", 250);
    bench.player.holding(pickaxe);
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void lookingUpClimbsTheWall() {
    learn(1);
    latch("stone");

    look(-45F);

    assertThat(AgilityMoves.latched(bench.player)).isTrue();
    assertThat(bench.player.velocity().y()).isCloseTo(0.25D, within(1.0E-9D));
  }

  @Test
  void theTopLevelClimbsFaster() {
    learn(3);
    latch("stone");

    look(-45F);

    assertThat(bench.player.velocity().y()).isCloseTo(0.35D, within(1.0E-9D));
  }

  @Test
  void lookingDownSlidesAtTheSlideSpeed() {
    learn(1);
    latch("stone");

    look(45F);

    assertThat(bench.player.velocity().y()).isCloseTo(-0.25D, within(1.0E-9D));
  }

  @Test
  void lookingLevelHangsStill() {
    learn(1);
    latch("stone");

    look(0F);

    assertThat(bench.player.velocity().y()).isZero();
  }

  @Test
  void climbingSpendsNoAirCharge() {
    learn(1);
    int charges = latch("stone");

    look(-45F);

    assertThat(AgilityMoves.airCharges(bench.player)).isEqualTo(charges);
  }

  @Test
  void aPlacedStoneBrickWallDoesNotHold() {
    learn(1);
    latch("stone_bricks");

    look(-45F);

    assertThat(bench.player.velocity().y()).isNotCloseTo(0.25D, within(1.0E-9D));
  }

  @Test
  void aPlayerPlacedStoneWallDoesNotHold() {
    learn(1);
    try (MockedStatic<XpProvenance> provenance = mockStatic(XpProvenance.class, CALLS_REAL_METHODS)) {
      provenance.when(() -> XpProvenance.isPlayerPlaced(any(BlockRef.class))).thenReturn(true);
      latch("stone");

      look(-45F);
    }

    assertThat(bench.player.velocity().y()).isNotCloseTo(0.25D, within(1.0E-9D));
  }

  @Test
  void aClaimedWallDoesNotHold() {
    learn(1);
    Protector deny = new DenyInteract();
    AdaptApi.protection().register(deny);
    try {
      latch("stone");

      look(-45F);
    } finally {
      AdaptApi.protection().unregister(deny);
    }

    assertThat(bench.player.velocity().y()).isNotCloseTo(0.25D, within(1.0E-9D));
  }

  @Test
  void withoutAPickaxeTheLatchIsPlain() {
    learn(1);
    bench.player.holding(FakeItem.empty());
    latch("stone");

    look(-45F);

    assertThat(bench.player.velocity().y()).isNotCloseTo(0.25D, within(1.0E-9D));
  }

  @Test
  void everyFourthBlockOfHeightWearsThePickaxeByOne() {
    learn(1);
    latch("stone");
    look(-45F);

    for (int block = 1; block <= 4; block++) {
      Loc at = bench.player.location();
      bench.player.moveTo(at.withY(at.y() + 1D));
      AgilityParents.move(bench);
    }

    assertThat(pickaxe.damage()).isEqualTo(1);
  }

  @Test
  void eachBlockClimbedSendsABiteCue() {
    learn(1);
    List<AdaptEffectEvent> sent = new ArrayList<>();
    bench.adapt.bus().register(new Object(), AdaptEffectEvent.class, (AdaptEffectEvent event) -> {
      if (CUE.equals(event.cue())) {
        sent.add(event);
      }
    });
    latch("stone");
    look(-45F);

    Loc at = bench.player.location();
    bench.player.moveTo(at.withY(at.y() + 1D));
    AgilityParents.move(bench);

    assertThat(sent).hasSize(1);
    assertThat(sent.get(0).args().id("block", null)).isEqualTo(Id.minecraft("stone"));
  }

  /** Latches the player on a wall of {@code block} at x 1 and returns the air charges left. */
  private int latch(String block) {
    for (int y = Y - 1; y <= Y + 4; y++) {
      bench.world.set(1, y, 0, block);
    }
    AgilityParents.sprintJump(bench);
    bench.player.setSneaking(true);
    bench.adapt.post(new PlayerToggleSneakEvent(bench.player, true));
    return AgilityMoves.airCharges(bench.player);
  }

  private void look(float pitch) {
    Loc at = bench.player.location();
    bench.player.moveTo(at.withRotation(at.yaw(), pitch));
    AgilityParents.move(bench);
  }

  private void learn(int level) {
    bench.ability("agility", "pickaxe", AbilitySlot.SECOND, level);
    AgilityParents.learn(bench, "agility", Skyrunner.class, 1);
  }

  private record DenyInteract() implements Protector {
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
      return check != ProtectionCheck.INTERACT;
    }
  }
}
