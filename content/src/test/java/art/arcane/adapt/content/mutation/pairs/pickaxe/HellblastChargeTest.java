package art.arcane.adapt.content.mutation.pairs.pickaxe;

import art.arcane.adapt.api.event.AdaptEffectEvent;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.nether.upgraded.Hellwalker;
import art.arcane.adapt.content.adaptation.pickaxe.upgraded.Earthshaker;
import art.arcane.adapt.content.adaptation.pickaxe.upgraded.ProspectorsCharge;
import art.arcane.adapt.content.mutation.pairs.unarmed.PlacedBlocks;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.PickaxesDeclarations;
import art.arcane.adapt.content.skill.SkillNether;
import art.arcane.adapt.content.skill.SkillPickaxes;
import art.arcane.adapt.engine.xp.XpProvenance;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.lang.reflect.Method;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Pickaxes leading Nether, second ability: Hellblast Charge blows nether stone wider and leaves outlined debris. */
class HellblastChargeTest {
  private static final Id DEBRIS = Id.minecraft("ancient_debris");
  private static final int CX = 0;
  private static final int CY = 50;
  private static final int CZ = 12;
  private static final int MAX_WAIT = 400;
  private static final int SETTLE = 60;

  @TempDir
  Path data;

  private SignatureBench bench;
  private PickaxeDisplays displays;
  private final List<ProspectorsCharge.Detonation> heard = new ArrayList<>();
  private Subscription listening = Subscription.NONE;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillPickaxes.class, SkillNether.class));
    bench.kit.mutate("pickaxe", "nether");
    PickaxeKit.pickaxe(bench);
    PickaxeKit.learn(bench, "pickaxe", Earthshaker.class, 1);
    displays = PickaxeDisplays.install();
    for (int x = -9; x <= 9; x++) {
      for (int y = -9; y <= 9; y++) {
        for (int z = -9; z <= 9; z++) {
          bench.world.set(CX + x, CY + y, CZ + z, "netherrack");
        }
      }
    }
    listening = ProspectorsCharge.onDetonated(heard::add);
  }

  @AfterEach
  void stop() {
    listening.cancel();
    bench.close();
  }

  @Test
  void aChargeOnNetherrackOpensASphereTwoBlocksWider() {
    bench.kit.learn("pickaxe", "nether", AbilitySlot.SECOND, 1);

    blast();

    assertThat(block(0, 0, 0).isAir()).isTrue();
    assertThat(block(4, 0, 0).isAir()).isTrue();
    assertThat(block(0, -4, 0).isAir()).isTrue();
    assertThat(block(5, 0, 0).isAir()).isFalse();
    assertThat(block(4, 4, 0).isAir()).isFalse();
  }

  @Test
  void ancientDebrisInsideTheSphereStandsUntouched() {
    bench.kit.learn("pickaxe", "nether", AbilitySlot.SECOND, 1);
    bench.world.set(CX + 1, CY, CZ, "ancient_debris").set(CX, CY + 2, CZ + 1, "ancient_debris");

    blast();

    assertThat(block(1, 0, 0).type()).isEqualTo(DEBRIS);
    assertThat(block(0, 2, 1).type()).isEqualTo(DEBRIS);
    assertThat(block(1, 1, 0).isAir()).isTrue();
  }

  @Test
  void netherGoldAndQuartzOreAreBroken() {
    bench.kit.learn("pickaxe", "nether", AbilitySlot.SECOND, 1);
    bench.world.set(CX + 2, CY, CZ, "nether_gold_ore").set(CX, CY, CZ + 2, "nether_quartz_ore");

    blast();

    assertThat(block(2, 0, 0).isAir()).isTrue();
    assertThat(block(0, 0, 2).isAir()).isTrue();
  }

  @Test
  void everyDebrisWithinTheSpherePlusThreeBlocksIsOutlinedForTheOwner() {
    bench.kit.learn("pickaxe", "nether", AbilitySlot.SECOND, 1);
    bench.world.set(CX + 1, CY, CZ, "ancient_debris").set(CX + 6, CY, CZ, "ancient_debris")
        .set(CX + 8, CY, CZ, "ancient_debris");

    blast();

    List<String> keys = displays.keys(channel());
    assertThat(keys).contains(key(1, 0, 0), key(6, 0, 0));
    assertThat(keys).doesNotContain(key(8, 0, 0));
    assertThat(displays.shown.getFirst().durationTicks()).isEqualTo(400);
  }

  @Test
  void theFuseGetsShorterPerLevel() {
    int first = fuseTicks(1);
    int second = fuseTicks(2);
    int third = fuseTicks(3);

    assertThat(first).isBetween(60, 64);
    assertThat(second).isBetween(40, 44);
    assertThat(third).isBetween(20, 24);
  }

  @Test
  void aChargeCanBePressedInLavaOnlyFromLevelThreeWithHellwalker() throws Exception {
    bench.kit.learn("pickaxe", "nether", AbilitySlot.SECOND, 2);
    PickaxeKit.learn(bench, "nether", Hellwalker.class, 1);
    assertThat(pressInLava()).isFalse();

    bench.kit.learn("pickaxe", "nether", AbilitySlot.SECOND, 3);
    assertThat(pressInLava()).isTrue();
  }

  @Test
  void withoutHellwalkerALevelThreeChargeStaysOutOfLava() throws Exception {
    bench.kit.learn("pickaxe", "nether", AbilitySlot.SECOND, 3);

    assertThat(pressInLava()).isFalse();
  }

  @Test
  void aChargeOnNetherrackDoesNothingWithoutTheAbility() {
    assertThat(ProspectorsCharge.current().detonate(bench.player, block(0, 0, 0), 0, bench.player.inventory().mainHand()))
        .isFalse();
  }

  @Test
  void aPlainStoneChargeIsLeftAlone() {
    bench.kit.learn("pickaxe", "nether", AbilitySlot.SECOND, 3);
    for (int x = -9; x <= 9; x++) {
      for (int y = -9; y <= 9; y++) {
        for (int z = -9; z <= 9; z++) {
          bench.world.set(CX + x, CY + y, CZ + z, "stone");
        }
      }
    }

    blast();

    assertThat(block(4, 0, 0).isAir()).isFalse();
    assertThat(displays.shown).isEmpty();
  }

  @Test
  void aPlacedNetherrackTakesNoCharge() {
    bench.kit.learn("pickaxe", "nether", AbilitySlot.SECOND, 1);
    PlacedBlocks placed = PlacedBlocks.install();
    try {
      XpProvenance.recordPlacement(block(0, 0, 0), null);

      assertThat(ProspectorsCharge.current().detonate(bench.player, block(0, 0, 0), 0, bench.player.inventory().mainHand()))
          .isFalse();
    } finally {
      placed.uninstall();
    }
  }

  @Test
  void theBlastSendsItsCueWithTheWiderRadiusAndTheOutlineCount() {
    bench.kit.learn("pickaxe", "nether", AbilitySlot.SECOND, 1);
    List<AdaptEffectEvent> cues = PickaxeKit.sent(bench, PickaxesDeclarations.CUE_HELLBLAST_CHARGE);
    bench.world.set(CX + 1, CY, CZ, "ancient_debris");

    ProspectorsCharge.Detonation detonation = blast();

    assertThat(cues).hasSize(1);
    assertThat(cues.getFirst().args().number("radius", 0D)).isEqualTo(detonation.radius() + 2D);
    assertThat(cues.getFirst().args().integer("debris", -1)).isEqualTo(1);
  }

  private String channel() {
    return bench.handler("pickaxe", "nether", AbilitySlot.SECOND, HellblastCharge.class).getId().toString();
  }

  private static String key(int dx, int dy, int dz) {
    return "ore-" + (CX + dx) + ":" + (CY + dy) + ":" + (CZ + dz);
  }

  private BlockRef block(int dx, int dy, int dz) {
    return bench.world.blockAt(CX + dx, CY + dy, CZ + dz);
  }

  private ProspectorsCharge.Detonation blast() {
    assertThat(ProspectorsCharge.current().detonate(bench.player, block(0, 0, 0), 0, bench.player.inventory().mainHand()))
        .isTrue();
    for (int tick = 0; tick < MAX_WAIT && heard.isEmpty(); tick++) {
      bench.advance(1);
    }
    assertThat(heard).hasSize(1);
    bench.advance(SETTLE);
    return heard.getFirst();
  }

  private int fuseTicks(int level) {
    heard.clear();
    bench.kit.learn("pickaxe", "nether", AbilitySlot.SECOND, level);
    BlockRef wall = block(0, 0, 0);
    assertThat(ProspectorsCharge.current().detonate(bench.player, wall, 0, bench.player.inventory().mainHand())).isTrue();
    int ticks = 0;
    while (ticks < MAX_WAIT && heard.isEmpty()) {
      bench.advance(1);
      ticks++;
    }
    bench.advance(SETTLE);
    for (int x = -9; x <= 9; x++) {
      for (int y = -9; y <= 9; y++) {
        for (int z = -9; z <= 9; z++) {
          bench.world.set(CX + x, CY + y, CZ + z, "netherrack");
        }
      }
    }
    return ticks;
  }

  private boolean pressInLava() throws Exception {
    Method method = ProspectorsCharge.class.getDeclaredMethod("pressInLava", PlayerRef.class);
    method.setAccessible(true);
    return (boolean) method.invoke(null, bench.player);
  }
}
