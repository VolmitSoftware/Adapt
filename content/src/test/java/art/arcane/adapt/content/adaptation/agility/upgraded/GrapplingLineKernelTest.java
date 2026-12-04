package art.arcane.adapt.content.adaptation.agility.upgraded;

import art.arcane.adapt.AdaptPorts;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.item.CustomItem;
import art.arcane.adapt.api.text.Text;
import art.arcane.adapt.api.motion.MotionListener;
import art.arcane.adapt.api.motion.MotionPort;
import art.arcane.adapt.api.motion.MotionResult;
import art.arcane.adapt.api.motion.MotionState;
import art.arcane.adapt.api.motion.MotionTuning;
import art.arcane.adapt.content.adaptation.agility.motion.AgilityKernels;
import art.arcane.adapt.content.adaptation.agility.motion.AgilityMotionIds;
import art.arcane.adapt.content.adaptation.agility.motion.MotionGrant;
import art.arcane.adapt.content.skill.SkillAgility;
import art.arcane.adapt.content.skill.SkillStealth;
import art.arcane.adapt.engine.mutation.SkillMutations;
import art.arcane.adapt.engine.skill.SkillHost;
import art.arcane.adapt.engine.skill.SkillRegistry;
import art.arcane.adapt.engine.world.AdaptPlayer;
import art.arcane.adapt.engine.world.PlayerSkillLine;
import art.arcane.adapt.engine.xp.XP;
import art.arcane.adapt.platform.data.DataKey;
import art.arcane.adapt.platform.entity.EquipmentSlot;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.TestAdapt;
import art.arcane.adapt.testkit.TestPlatform;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** The modded grapple kernel bites client-side; the server still refuses a bite Bukkit's hook would refuse. */
class GrapplingLineKernelTest {
  private static final int DURABILITY = 64;
  private static final Vec3 ANCHOR = new Vec3(0.5D, 65.5D, 10D);

  @TempDir
  Path data;

  private TestPlatform platform;
  private FakePlayer player;
  private TestAdapt adapt;
  private AdaptPlayer profile;
  private SkillRegistry registry;
  private Skyrunner skyrunner;
  private GrapplingLine line;
  private MotionListener acts;
  private final List<Integer> entered = new ArrayList<>();

  @BeforeEach
  void start() {
    AdaptPorts.install(MotionPort.class, new MotionPort() {
      @Override
      public boolean available() {
        return true;
      }

      @Override
      public void grant(PlayerRef player, Id kernel, MotionTuning tuning) {
      }

      @Override
      public boolean enter(PlayerRef player, Id kernel, int phase, Vec3 memory) {
        if (kernel.equals(AgilityMotionIds.KERNEL_GRAPPLE)) {
          entered.add(phase);
        }
        return true;
      }

      @Override
      public Subscription onAct(Id kernel, MotionListener listener) {
        if (kernel.equals(AgilityMotionIds.KERNEL_GRAPPLE)) {
          acts = listener;
        }
        return Subscription.NONE;
      }
    });
    platform = TestPlatform.builder(data).build();
    player = platform.player("Swinger", 0.5D, 64D, 0.5D);
    adapt = TestAdapt.start(platform, List.of(SkillAgility.class, SkillStealth.class));
    profile = adapt.join(player);
    registry = adapt.core().getAdaptServer().getSkillRegistry();
    skyrunner = SkillHost.of(registry.getSkill("agility")).getUpgrades().stream().filter(Skyrunner.class::isInstance)
        .map(Skyrunner.class::cast).findFirst().orElseThrow();
    line = (GrapplingLine) skyrunner.getTools().getFirst();
    player.setOnGround(true);
    platform.world().set(0, 65, 10, "stone");
    mutate();
    adapt.awaitTicks(() -> acts != null && MotionGrant.of(AgilityMotionIds.KERNEL_GRAPPLE).granted(player.uuid()), 5_000L);
  }

  @AfterEach
  void stop() {
    adapt.close();
    AdaptPorts.uninstall(MotionPort.class);
    assertThat(adapt.handlerFailures()).isEmpty();
  }

  @Test
  void aBiteWithTheLineInHandCostsDurability() {
    holdLine();

    bite();

    assertThat(wear()).isEqualTo(1);
    assertThat(entered).isEmpty();
  }

  @Test
  void aBiteWithAnotherItemInHandIsRefusedAndCostsNothing() {
    FakeItem sword = FakeItem.tool("diamond_sword", DURABILITY);
    player.holding(sword);
    player.setEquipment(EquipmentSlot.MAIN_HAND, sword);

    bite();

    assertThat(wear()).isZero();
    assertThat(entered).containsExactly(AgilityKernels.IDLE);
  }

  @Test
  void aBiteIntoAProtectedBlockIsRefusedAndCostsNothing() {
    holdLine();
    platform.protection().deny(true);

    bite();

    assertThat(wear()).isZero();
    assertThat(entered).containsExactly(AgilityKernels.IDLE);
    assertThat(player.actionBars()).anySatisfy((String bar) -> assertThat(bar).contains("Protected"));
  }

  private void bite() {
    assertThat(acts).isNotNull();
    MotionState swinging = MotionState.IDLE.withCharges(1).enter(AgilityKernels.SWINGING, ANCHOR);
    acts.acted(player, MotionResult.act(swinging, Vec3.ZERO).spending(1)
        .withCue(new FxCue(AgilityMotionIds.CUE_GRAPPLE_FIRE, FxArgs.builder().vector("anchor", ANCHOR).build())));
  }

  private void holdLine() {
    FakeItem rod = FakeItem.tool("fishing_rod", DURABILITY);
    DataKey<CustomItem.Plain> stored = DataKey.of(line.item().id(), line.item().codec());
    rod.data().set(stored, line.create(CustomItem.Plain.INSTANCE).data().get(stored));
    player.holding(rod);
    player.setEquipment(EquipmentSlot.MAIN_HAND, rod);
  }

  @Test
  void theClickToReelLineIsNotShownWhereTheKernelSwings() {
    String usage = Text.key("adapt.tool.agility.grappling_line.usage").resolve();

    assertThat(String.join("\n", line.create(CustomItem.Plain.INSTANCE).lore())).doesNotContain(usage);
  }

  @Test
  void theHoldToSwingLineIsShownWhereTheKernelSwings() {
    String usage = Text.key("adapt.tool.agility.grappling_line.usage_held").resolve();

    assertThat(String.join("\n", line.create(CustomItem.Plain.INSTANCE).lore())).contains(usage);
  }

  private int wear() {
    return player.equipment(EquipmentSlot.MAIN_HAND).damage();
  }

  private void mutate() {
    profile.getData().setMasterXp(1_000_000D);
    for (String skill : List.of("agility", "stealth")) {
      PlayerSkillLine skillLine = profile.getData().getSkillLine(skill);
      skillLine.setXp(XP.getXpForLevel(20) + 1D);
      skillLine.settleWithoutRewards();
    }
    assertThat(SkillMutations.mutate(profile.getData(), registry.getSkill("agility"), registry.getSkill("stealth"), "Swinger"))
        .isEqualTo(SkillMutations.Result.MUTATED);
    profile.getData().getSkillLine("agility").setAdaptation(skyrunner, 1);
  }
}
