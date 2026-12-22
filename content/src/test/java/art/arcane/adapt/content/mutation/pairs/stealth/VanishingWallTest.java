package art.arcane.adapt.content.mutation.pairs.stealth;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.api.protection.Protector;
import art.arcane.adapt.content.adaptation.stealth.upgraded.UmbralForm;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillArchitect;
import art.arcane.adapt.content.skill.SkillStealth;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.player.PlayerSwapHandItemsEvent;
import art.arcane.adapt.platform.protection.ProtectionCheck;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockRef;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Stealth leading Architect, third ability: Vanishing Wall raises cover that breaks the sight lines through it. */
class VanishingWallTest {
  private static final Id GLASS = Id.minecraft("tinted_glass");
  private static final int REACH = 6;

  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillStealth.class, SkillArchitect.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void theWallStandsFiveByThreeSquareToYourView() {
    bench.ability("stealth", "architect", AbilitySlot.THIRD, 1);
    assertThat(bench.handler("stealth", "architect", AbilitySlot.THIRD, VanishingWall.class)).isNotNull();
    face(0F);

    assertThat(press().isCancelled()).isTrue();
    bench.advance(3);

    List<BlockRef> wall = glass();
    assertThat(wall).hasSize(15);
    for (BlockRef block : wall) {
      assertThat(block.z()).isEqualTo(2);
      assertThat(block.x()).isBetween(-2, 2);
      assertThat(block.y()).isBetween(SignatureBench.Y, SignatureBench.Y + 2);
    }
  }

  @Test
  void turningTurnsTheWall() {
    bench.ability("stealth", "architect", AbilitySlot.THIRD, 1);
    face(-90F);

    press();
    bench.advance(3);

    List<BlockRef> wall = glass();
    assertThat(wall).hasSize(15);
    for (BlockRef block : wall) {
      assertThat(block.x()).isEqualTo(2);
    }
  }

  @Test
  void mobsWhoseSightCrossesTheWallDropYou() {
    bench.ability("stealth", "architect", AbilitySlot.THIRD, 1);
    face(0F);
    StealthPairMob behind = StealthPairMob.at(bench.world, 0.5D, SignatureBench.Y, 8.5D);
    behind.setTarget(bench.player);

    press();
    bench.advance(5);

    assertThat(behind.target()).isNull();
  }

  @Test
  void mobsWithAClearSightLineKeepYou() {
    bench.ability("stealth", "architect", AbilitySlot.THIRD, 3);
    face(0F);
    StealthPairMob beside = StealthPairMob.at(bench.world, 8.5D, SignatureBench.Y, 0.5D);
    beside.setTarget(bench.player);

    press();
    bench.advance(5);

    assertThat(beside.target()).isSameAs(bench.player);
  }

  @Test
  void sneakingWithUmbralFormVeilsYouAtOnce() {
    bench.ability("stealth", "architect", AbilitySlot.THIRD, 1);
    bench.upgrade("stealth", UmbralForm.class, 1);
    face(0F);
    assertThat(PairTests.veiled(bench)).isFalse();

    press();

    assertThat(PairTests.veiled(bench)).isTrue();
  }

  @Test
  void theWallRespectsClaimsAndRestoresAfterItsTime() {
    bench.ability("stealth", "architect", AbilitySlot.THIRD, 1);
    face(0F);
    Protector claim = new ClaimEast(0D);
    AdaptApi.protection().register(claim);
    try {
      press();
      bench.advance(3);
    } finally {
      AdaptApi.protection().unregister(claim);
    }

    List<BlockRef> wall = glass();
    assertThat(wall).hasSize(9);
    for (BlockRef block : wall) {
      assertThat(block.x()).isLessThanOrEqualTo(0);
    }
    bench.advance(120);
    assertThat(glass()).isEmpty();
  }

  @Test
  void theCooldownStopsASecondWall() {
    bench.ability("stealth", "architect", AbilitySlot.THIRD, 2);
    VanishingWall wall = bench.handler("stealth", "architect", AbilitySlot.THIRD, VanishingWall.class);
    face(0F);
    press();
    bench.advance(3);
    assertThat(bench.ready(wall)).isFalse();
    bench.advance(200);
    assertThat(glass()).isEmpty();

    assertThat(press().isCancelled()).isFalse();
    bench.advance(3);
    assertThat(glass()).isEmpty();
  }

  @Test
  void aStandingDecoyKeepsThePress() {
    bench.ability("stealth", "architect", AbilitySlot.THIRD, 1);
    face(0F);
    PairTests.decoy(bench);

    press();
    bench.advance(3);

    assertThat(glass()).isEmpty();
  }

  private void face(float yaw) {
    bench.player.moveTo(new Loc(bench.world, 0.5D, SignatureBench.Y, 0.5D).withRotation(yaw, 0F));
  }

  private PlayerSwapHandItemsEvent press() {
    bench.player.setSneaking(true);
    return bench.adapt.post(new PlayerSwapHandItemsEvent(bench.player, bench.player.inventory().mainHand(),
        bench.player.inventory().offHand()));
  }

  private List<BlockRef> glass() {
    List<BlockRef> found = new ArrayList<>();
    for (int x = -REACH; x <= REACH; x++) {
      for (int y = -1; y <= 4; y++) {
        for (int z = -REACH; z <= REACH; z++) {
          BlockRef block = bench.world.blockAt(x, SignatureBench.Y + y, z);
          if (GLASS.equals(block.type())) {
            found.add(block);
          }
        }
      }
    }
    return found;
  }

  /** A claim that refuses building east of {@code x}. */
  private record ClaimEast(double x) implements Protector {
    @Override
    public String name() {
      return "claims";
    }

    @Override
    public boolean enabledByDefault() {
      return true;
    }

    @Override
    public boolean allows(ProtectionCheck check, PlayerRef player, Loc location, @Nullable EntityRef victim,
                          @Nullable Id adaptation) {
      return check != ProtectionCheck.BLOCK_PLACE || location == null || location.x() <= x;
    }
  }
}
