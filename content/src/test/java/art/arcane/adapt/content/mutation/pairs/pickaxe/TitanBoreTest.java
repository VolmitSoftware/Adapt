package art.arcane.adapt.content.mutation.pairs.pickaxe;

import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.event.AdaptEffectEvent;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.kinetics.KineticsMassShift;
import art.arcane.adapt.content.adaptation.pickaxe.upgraded.Earthshaker;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.PickaxesDeclarations;
import art.arcane.adapt.content.skill.SkillKinetics;
import art.arcane.adapt.content.skill.SkillPickaxes;
import art.arcane.adapt.platform.entity.TeleportCause;
import art.arcane.adapt.platform.event.block.BlockDamageEvent;
import art.arcane.adapt.platform.event.player.PlayerSwapHandItemsEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Pickaxes leading Kinetics, third ability: Mass Shift sizes Earthshaker's bore. */
class TitanBoreTest {
  private static final float LOOK_UP = -45F;
  private static final float LOOK_DOWN = 45F;
  private static final float LEVEL = 0F;

  @TempDir
  Path data;

  private SignatureBench bench;
  private FakeItem pick;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillPickaxes.class, SkillKinetics.class));
    bench.kit.mutate("pickaxe", "kinetics");
    pick = PickaxeKit.pickaxe(bench);
    PickaxeKit.learn(bench, "pickaxe", Earthshaker.class, 1);
    PickaxeKit.learn(bench, "kinetics", KineticsMassShift.class, 1);
    bench.player.setSneaking(true);
    for (int x = -4; x <= 4; x++) {
      for (int y = 56; y <= 64; y++) {
        for (int z = 2; z <= 5; z++) {
          bench.world.set(x, y, z, "stone");
        }
      }
    }
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void titanFormBoresFiveByThreeAtLevelOne() {
    bench.kit.learn("pickaxe", "kinetics", AbilitySlot.THIRD, 1);
    shift(LOOK_UP);

    bore();

    assertThat(gone(-2, 59)).isTrue();
    assertThat(gone(2, 61)).isTrue();
    assertThat(gone(0, 60)).isTrue();
    assertThat(gone(3, 60)).isFalse();
    assertThat(gone(0, 62)).isFalse();
    assertThat(gone(0, 58)).isFalse();
  }

  @Test
  void titanFormBoresFiveByFiveFromLevelTwo() {
    bench.kit.learn("pickaxe", "kinetics", AbilitySlot.THIRD, 2);
    shift(LOOK_UP);

    bore();

    assertThat(gone(-2, 58)).isTrue();
    assertThat(gone(2, 62)).isTrue();
    assertThat(gone(3, 60)).isFalse();
    assertThat(gone(0, 63)).isFalse();
  }

  @Test
  void aLevelChangeWidensTheFace() {
    bench.kit.learn("pickaxe", "kinetics", AbilitySlot.THIRD, 1);
    shift(LOOK_UP);
    bore();
    assertThat(gone(0, 62)).isFalse();
    bench.kit.learn("pickaxe", "kinetics", AbilitySlot.THIRD, 3);

    boreAt(4);

    assertThat(bench.world.blockAt(0, 62, 4).isAir()).isTrue();
  }

  @Test
  void pocketFormDrillsAOneBlockHoleThreeDeep() {
    bench.kit.learn("pickaxe", "kinetics", AbilitySlot.THIRD, 1);
    shift(LOOK_DOWN);

    bore();

    assertThat(bench.world.blockAt(0, 60, 2).isAir()).isTrue();
    assertThat(bench.world.blockAt(0, 60, 3).isAir()).isTrue();
    assertThat(bench.world.blockAt(0, 60, 4).isAir()).isTrue();
    assertThat(bench.world.blockAt(0, 60, 5).isAir()).isFalse();
    assertThat(gone(1, 60)).isFalse();
    assertThat(gone(0, 61)).isFalse();
  }

  @Test
  void normalFormBoresTheUsualThreeByThree() {
    bench.kit.learn("pickaxe", "kinetics", AbilitySlot.THIRD, 3);

    bore();

    assertThat(gone(1, 59)).isTrue();
    assertThat(gone(-1, 61)).isTrue();
    assertThat(gone(2, 60)).isFalse();
    assertThat(gone(0, 62)).isFalse();
    assertThat(bench.world.blockAt(0, 60, 3).isAir()).isFalse();
  }

  @Test
  void withoutTheAbilityATitanStillBoresThreeByThree() {
    shift(LOOK_UP);

    bore();

    assertThat(gone(1, 61)).isTrue();
    assertThat(gone(2, 60)).isFalse();
  }

  @Test
  void aBoreWithoutSneakingStaysASingleBlock() {
    bench.kit.learn("pickaxe", "kinetics", AbilitySlot.THIRD, 3);
    shift(LOOK_UP);
    bench.player.setSneaking(false);

    bore();

    assertThat(gone(1, 60)).isFalse();
  }

  @Test
  void eachBoredBlockCostsDurability() {
    bench.kit.learn("pickaxe", "kinetics", AbilitySlot.THIRD, 1);
    shift(LOOK_UP);
    int before = pick.damage();

    bore();

    assertThat(pick.damage() - before).isGreaterThanOrEqualTo(14);
  }

  @Test
  void pocketFormMinesAOneBlockHighGapFasterPerLevel() {
    bench.kit.learn("pickaxe", "kinetics", AbilitySlot.THIRD, 1);
    shift(LOOK_DOWN);
    bench.world.set(0, 62, 0, "stone");
    double base = bench.player.attributeValue(Attributes.BLOCK_BREAK_SPEED);

    damage(0, 61, 1);
    assertThat(bench.player.attributeValue(Attributes.BLOCK_BREAK_SPEED) - base).isCloseTo(0.5D * base, within(1.0E-6D));

    bench.kit.learn("pickaxe", "kinetics", AbilitySlot.THIRD, 3);
    damage(0, 61, 1);
    bench.advance(1);
    assertThat(bench.player.attributeValue(Attributes.BLOCK_BREAK_SPEED) - base).isGreaterThanOrEqualTo(0.5D * base);
  }

  @Test
  void pocketFormGetsNoSpeedWithHeadroomAndEndsItWhenTheGapOpens() {
    bench.kit.learn("pickaxe", "kinetics", AbilitySlot.THIRD, 2);
    shift(LOOK_DOWN);
    double base = bench.player.attributeValue(Attributes.BLOCK_BREAK_SPEED);

    damage(0, 61, 1);
    assertThat(bench.player.attributeValue(Attributes.BLOCK_BREAK_SPEED)).isEqualTo(base);

    bench.world.set(0, 62, 0, "stone");
    damage(0, 61, 1);
    assertThat(bench.player.attributeValue(Attributes.BLOCK_BREAK_SPEED)).isGreaterThan(base);

    bench.world.set(0, 62, 0, "air");
    damage(0, 61, 1);
    assertThat(bench.player.attributeValue(Attributes.BLOCK_BREAK_SPEED)).isEqualTo(base);
  }

  @Test
  void theBoreSendsItsCueWithTheFormAndTheFaceSize() {
    bench.kit.learn("pickaxe", "kinetics", AbilitySlot.THIRD, 2);
    List<AdaptEffectEvent> cues = PickaxeKit.sent(bench, PickaxesDeclarations.CUE_TITAN_BORE);
    shift(LOOK_UP);
    bore();
    shift(LOOK_DOWN);
    boreAt(4);

    assertThat(cues).hasSize(2);
    assertThat(cues.get(0).args().flag("titan")).isTrue();
    assertThat(cues.get(0).args().integer("width", 0)).isEqualTo(5);
    assertThat(cues.get(0).args().integer("height", 0)).isEqualTo(5);
    assertThat(cues.get(0).args().id("block", null)).isEqualTo(Id.minecraft("stone"));
    assertThat(cues.get(1).args().flag("titan")).isFalse();
    assertThat(cues.get(1).args().integer("width", 0)).isEqualTo(1);
  }

  private void shift(float pitch) {
    look(pitch);
    bench.adapt.post(new PlayerSwapHandItemsEvent(bench.player, bench.player.inventory().offHand(),
        bench.player.inventory().mainHand()));
    bench.advance(1);
    look(LEVEL);
  }

  private void look(float pitch) {
    Loc at = bench.player.location();
    bench.player.teleport(new Loc(bench.world, at.x(), at.y(), at.z(), at.yaw(), pitch), TeleportCause.PLUGIN);
  }

  private boolean gone(int x, int y) {
    return bench.world.blockAt(x, y, 2).isAir();
  }

  private void bore() {
    boreAt(2);
  }

  private void boreAt(int z) {
    BlockRef origin = bench.world.blockAt(0, 60, z);
    bench.breakBlock(origin);
    origin.setType(Id.minecraft("air"), false);
    bench.advance(14);
  }

  private void damage(int x, int y, int z) {
    bench.adapt.post(new BlockDamageEvent(bench.player, bench.world.blockAt(x, y, z), bench.player.inventory().mainHand(), false));
    bench.advance(2);
  }
}
