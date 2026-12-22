package art.arcane.adapt.content.adaptation.herbalism;

import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.Mastery;
import art.arcane.adapt.api.content.Skill;
import art.arcane.adapt.content.skill.SkillHerbalism;
import art.arcane.adapt.engine.masterwork.Masteries;
import art.arcane.adapt.engine.masterwork.SkillMasterworks;
import art.arcane.adapt.engine.skill.SkillRegistry;
import art.arcane.adapt.engine.world.AdaptPlayer;
import art.arcane.adapt.engine.world.PlayerSkillLine;
import art.arcane.adapt.engine.xp.XP;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.event.block.BlockBreakEvent;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.PlayerItemConsumeEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.testkit.FakeBlockState;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeItemEntity;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.FakeWorld;
import art.arcane.adapt.testkit.TestAdapt;
import art.arcane.adapt.testkit.TestPlatform;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

class HerbalismMasteriesTest {
  private static final Id WHEAT = Id.minecraft("wheat");
  private static final Id SEEDS = Id.minecraft("wheat_seeds");
  private static final Id COCOA = Id.minecraft("cocoa");
  private static final Id JUNGLE_LOG = Id.minecraft("jungle_log");

  @TempDir
  Path data;
  private TestPlatform platform;
  private FakeWorld world;
  private FakePlayer player;
  private TestAdapt adapt;
  private AdaptPlayer profile;
  private Skill<?> herbalism;

  @BeforeEach
  void start() {
    platform = TestPlatform.builder(data).build();
    world = platform.world();
    player = platform.player("Farmer", 0.5D, 61D, 0.5D);
    player.holding(FakeItem.tool("iron_hoe", 250));
    adapt = TestAdapt.start(platform, List.of(SkillHerbalism.class));
    profile = adapt.join(player);
    SkillRegistry registry = adapt.core().getAdaptServer().getSkillRegistry();
    herbalism = registry.getSkill("herbalism");
    PlayerSkillLine line = profile.getData().getSkillLine("herbalism");
    line.setXp(XP.getXpForLevel(20) + 1D);
    line.settleWithoutRewards();
    assertThat(SkillMasterworks.masterwork(profile.getData(), herbalism)).isEqualTo(SkillMasterworks.Result.MASTERWORKED);
    line.giveKnowledge(200L);
  }

  @AfterEach
  void stop() {
    adapt.close();
    assertThat(adapt.handlerFailures()).isEmpty();
  }

  @Test
  void noHerbalismMasteryVoiceIsTheBurp() {
    assertThat(herbalism.getMasteries()).extracting((Mastery mastery) -> mastery.voice().sound())
        .doesNotContain(Id.minecraft("entity.player.burp"))
        .contains(Id.minecraft("block.sweet_berry_bush.pick_berries"));
  }

  @Test
  void herbalismDeclaresThreeMasteriesOverTenAdaptationsAndACapstone() {
    assertThat(herbalism.getMasteries()).extracting((Mastery mastery) -> mastery.id())
        .containsExactly(TendedGround.ID, FieldHand.ID, ForagersTable.ID);
    assertThat(herbalism.getMasteries()).allSatisfy((Mastery mastery) -> {
      assertThat(Masteries.perk(herbalism, mastery)).isNotBlank();
      assertThat(mastery.members()).allMatch((Id member) -> herbalism.getAdaptations().stream()
          .anyMatch((Adaptation<?> adaptation) -> adaptation.getId().equals(member)));
    });
    assertThat(herbalism.getMasteries().stream().mapToInt((Mastery mastery) -> mastery.members().size()).sum())
        .isEqualTo(10);
    assertThat(Masteries.perk(herbalism, Masteries.group(herbalism, TendedGround.ID))).contains("5 blocks");
    assertThat(Masteries.perk(herbalism, Masteries.group(herbalism, FieldHand.ID))).contains("4 blocks");
    assertThat(Masteries.perk(herbalism, Masteries.group(herbalism, ForagersTable.ID))).contains("5 seconds");
    assertThat(Masteries.capstoneText(herbalism)).contains("192", "128", "nether wart", "cocoa");
  }

  @Test
  void tendedGroundGrowsTheCropYouLookAtWhileYouHoldAFlower() {
    buy(TendedGround.ID);
    tightAura();
    player.holding(FakeItem.of("dandelion"));
    lookAhead();
    crop(0, 3, 1);

    adapt.awaitTicks(() -> age(0, 3) > 1, 10_000L);
  }

  @Test
  void withoutTendedGroundTheAuraStaysAroundYou() {
    tightAura();
    player.holding(FakeItem.of("dandelion"));
    lookAhead();
    crop(0, 3, 1);
    crop(0, 0, 1);

    adapt.awaitTicks(() -> age(0, 0) > 1, 10_000L);

    assertThat(age(0, 3)).isEqualTo(1);
  }

  @Test
  void tendedGroundNeedsAFlowerInHand() {
    buy(TendedGround.ID);
    tightAura();
    lookAhead();
    crop(0, 3, 1);
    crop(0, 0, 1);

    adapt.awaitTicks(() -> age(0, 0) > 1, 10_000L);

    assertThat(age(0, 3)).isEqualTo(1);
  }

  @Test
  void fieldHandReadiesSeedSowerAfterAReplantSweep() {
    buy(FieldHand.ID);
    sowerWaiting();

    harvest(0, 2);

    assertThat(age(0, 2)).isZero();
    assertThat(player.hasCooldown(SEEDS)).isFalse();
  }

  @Test
  void aReplantSweepLeavesSeedSowerWaitingWithoutFieldHand() {
    sowerWaiting();

    harvest(0, 2);

    assertThat(age(0, 2)).isZero();
    assertThat(player.hasCooldown(SEEDS)).isTrue();
  }

  @Test
  void fieldHandReachesCompostCascadeFourBlocksFarther() {
    buy(FieldHand.ID);

    assertThat(cascadeBeyondItsRadius()).isLessThan(16);
  }

  @Test
  void compostCascadeLeavesItemsBeyondItsRadiusWithoutFieldHand() {
    assertThat(cascadeBeyondItsRadius()).isEqualTo(16);
  }

  @Test
  void foragersTableNeverLetsHungryShieldSpendFoodEatenPastFull() {
    buy(ForagersTable.ID);
    pantry();
    player.setFoodLevel(20);
    eat("bread");
    player.setSaturation(5F);
    double before = food();

    EntityDamageEvent hit = hurt(4D);

    assertThat(hit.damage()).isLessThan(4D);
    assertThat(before - food()).isCloseTo(4D - hit.damage(), within(1.0E-4D));
  }

  @Test
  void foragersTableHardensYouWhenAMealOverflows() {
    buy(ForagersTable.ID);
    pantry();
    player.setFoodLevel(20);

    eat("bread");

    assertThat(player.effect(Id.minecraft("resistance"))).isNotNull();
    assertThat(player.effect(Id.minecraft("resistance")).durationTicks()).isEqualTo(100);
  }

  @Test
  void foragersTableIgnoresAMealThatFits() {
    buy(ForagersTable.ID);
    pantry();
    player.setFoodLevel(4);

    eat("bread");

    assertThat(player.effect(Id.minecraft("resistance"))).isNull();
  }

  @Test
  void hungryShieldPaysFromHungerWithoutForagersTable() {
    pantry();
    player.setFoodLevel(18);
    eat("bread");
    player.setSaturation(5F);
    double before = food();

    EntityDamageEvent hit = hurt(4D);

    assertThat(before - food()).isCloseTo(4D - hit.damage(), within(1.0E-4D));
    assertThat(hit.damage()).isLessThan(4D);
  }

  @Test
  void theCapstoneNeedsEveryMasteryAndSweepsPastTheMasterworkCap() {
    assertThat(Masteries.buyCapstone(profile.getData(), herbalism)).isEqualTo(Masteries.Purchase.MASTERIES_MISSING);
    player.holding(FakeItem.tool("iron_hoe", 1000));
    world.drops(WHEAT, List.of(new FakeItem(WHEAT, 1), new FakeItem(SEEDS, 1)));
    for (int x = 0; x < 160; x++) {
      crop(x, 0, 7);
    }
    breakCrop(0, 0);
    assertThat(replanted(160)).isEqualTo(129);

    capstone();
    for (int x = 0; x < 160; x++) {
      crop(x, 0, 7);
    }
    breakCrop(0, 0);

    assertThat(replanted(160)).isEqualTo(160);
  }

  @Test
  void theCapstoneSweepsCocoaUpAndAroundItsTrunk() {
    world.drops(COCOA, List.of(new FakeItem(COCOA, 3)));
    world.set(new BlockPos(5, 61, 5), FakeBlockState.of("jungle_log"));
    world.set(new BlockPos(5, 62, 5), FakeBlockState.of("jungle_log"));
    pods();
    breakPod(6, 61, 5);
    assertThat(ripePods()).isEqualTo(3);

    capstone();
    pods();
    breakPod(6, 61, 5);

    assertThat(ripePods()).isZero();
    assertThat(world.blockAt(5, 61, 5).type()).isEqualTo(JUNGLE_LOG);
  }

  @Test
  void anUnmasterworkTakesTheMasteriesAndTheCapstoneBack() {
    PlayerSkillLine line = profile.getData().getSkillLine("herbalism");
    long before = line.getKnowledge();
    capstone();
    assertThat(line.getKnowledge()).isEqualTo(before - 90L);

    assertThat(SkillMasterworks.unmasterwork(profile.getData(), Id.adapt("herbalism"))).isEqualTo(SkillMasterworks.Removal.UNMASTERWORKED);

    assertThat(line.getKnowledge()).isEqualTo(before);
    assertThat(profile.getData().hasMastery(FieldHand.ID)).isFalse();
    assertThat(profile.getData().hasCapstone(Id.adapt("herbalism"))).isFalse();
  }

  private void buy(Id mastery) {
    assertThat(Masteries.buy(profile.getData(), herbalism, Masteries.group(herbalism, mastery))).isEqualTo(Masteries.Purchase.BOUGHT);
  }

  private void capstone() {
    buy(TendedGround.ID);
    buy(FieldHand.ID);
    buy(ForagersTable.ID);
    assertThat(Masteries.buyCapstone(profile.getData(), herbalism)).isEqualTo(Masteries.Purchase.BOUGHT);
  }

  private <A extends Adaptation<?>> A learn(Class<A> type, int level) {
    A adaptation = herbalism.getAdaptations().stream().filter(type::isInstance).map(type::cast).findFirst().orElseThrow();
    profile.getData().getSkillLine("herbalism").setAdaptation(adaptation, level);
    return adaptation;
  }

  /** Growth Aura at level 1 with no radius, so every pulse lands on its centre. */
  private void tightAura() {
    HerbalismGrowthAura aura = learn(HerbalismGrowthAura.class, 1);
    aura.getConfig().radiusFactor = 0D;
    aura.getConfig().surfaceOnly = false;
  }

  /** Looks down the z axis at the block three ahead, at the player's feet level. */
  private void lookAhead() {
    float pitch = (float) Math.toDegrees(Math.atan2(1.12D, 3D));
    player.moveTo(new Loc(world, 0.5D, 61D, 0.5D, 0F, pitch));
  }

  /** A ripe wheat crop to sweep while Seed Sower still waits on wheat seeds. */
  private void sowerWaiting() {
    learn(HerbalismReplant.class, 1);
    learn(HerbalismSeedSower.class, 1);
    world.drops(WHEAT, List.of(new FakeItem(WHEAT, 1), new FakeItem(SEEDS, 1)));
    crop(0, 2, 7);
    player.setCooldown(SEEDS, 40);
  }

  private void harvest(int x, int z) {
    BlockRef crop = block(x, z);
    adapt.post(new PlayerInteractEvent(player, InteractAction.RIGHT_CLICK_BLOCK, Hand.MAIN_HAND,
        player.inventory().mainHand(), crop, BlockFace.UP, crop.center().position(), UseResult.DEFAULT, UseResult.DEFAULT));
  }

  /** Runs Compost Cascade with 16 seeds lying 2 blocks past its masterworked radius; returns the seeds left lying. */
  private int cascadeBeyondItsRadius() {
    HerbalismCompostCascade cascade = learn(HerbalismCompostCascade.class, 1);
    cascade.getConfig().fillChanceBase = 1;
    cascade.getConfig().maxFillChance = 1;
    BlockPos composter = new BlockPos(1, 61, 1);
    world.set(composter, FakeBlockState.of("composter").with("level", "0"));
    double radius = cascade.getRadius(cascade.getActiveLevel(player));
    world.add(new FakeItemEntity(new Loc(world, 1.5D + radius + 2D, 61D, 1.5D), new FakeItem(SEEDS, 16)));
    player.setSneaking(true);
    BlockRef block = world.blockAt(composter.x(), composter.y(), composter.z());
    adapt.post(new PlayerInteractEvent(player, InteractAction.RIGHT_CLICK_BLOCK, Hand.MAIN_HAND,
        player.inventory().mainHand(), block, BlockFace.UP, block.center().position(), UseResult.DEFAULT, UseResult.DEFAULT));
    int lying = 0;
    for (FakeItemEntity item : world.items()) {
      if (item.item().type().equals(SEEDS)) {
        lying += item.item().amount();
      }
    }
    return lying;
  }

  private void pantry() {
    learn(HerbalismHungryHippo.class, 1);
    learn(HerbalismHungryShield.class, 1);
  }

  private void eat(String food) {
    adapt.post(new PlayerItemConsumeEvent(player, FakeItem.of(food), Hand.MAIN_HAND, null));
  }

  private double food() {
    return (double) player.foodLevel() + player.saturation();
  }

  private EntityDamageEvent hurt(double damage) {
    return adapt.post(new EntityDamageEvent(player, DamageCause.CONTACT, Id.minecraft("cactus"), damage, FinalDamage.IDENTITY));
  }

  private int replanted(int width) {
    int count = 0;
    for (int x = 0; x < width; x++) {
      count += age(x, 0) == 0 ? 1 : 0;
    }
    return count;
  }

  /** Four ripe pods on the trunk at 5, 5: two up its east face and one on each of its south and west faces. */
  private void pods() {
    pod(6, 61, 5);
    pod(6, 62, 5);
    pod(5, 61, 6);
    pod(4, 62, 5);
  }

  private void pod(int x, int y, int z) {
    world.set(new BlockPos(x, y, z), FakeBlockState.of("cocoa").with("age", "7"));
  }

  private int ripePods() {
    int ripe = 0;
    for (BlockPos at : List.of(new BlockPos(6, 62, 5), new BlockPos(5, 61, 6), new BlockPos(4, 62, 5))) {
      ripe += world.blockAt(at.x(), at.y(), at.z()).state().age() == 7 ? 1 : 0;
    }
    return ripe;
  }

  private void breakPod(int x, int y, int z) {
    adapt.post(new BlockBreakEvent(player, world.blockAt(x, y, z), true, 0));
  }

  private void breakCrop(int x, int z) {
    adapt.post(new BlockBreakEvent(player, block(x, z), true, 0));
  }

  private BlockRef block(int x, int z) {
    return world.blockAt(x, 61, z);
  }

  private int age(int x, int z) {
    return block(x, z).state().age();
  }

  private void crop(int x, int z, int age) {
    world.set(new BlockPos(x, 61, z), FakeBlockState.of("wheat").with("age", Integer.toString(age)));
  }
}
