package art.arcane.adapt.content.mutation.pairs.crafting;

import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.stealth.StealthCore;
import art.arcane.adapt.content.adaptation.stealth.upgraded.UmbralForm;
import art.arcane.adapt.content.item.ItemVariants;
import art.arcane.adapt.content.skill.SkillStealth;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.EquipmentSlot;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.entity.EntityTargetEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.event.player.PlayerToggleSneakEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeMob;
import art.arcane.adapt.testkit.FakePlayer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Crafting leading Stealth, first ability: Felt Lining keeps you unseen to mobs while you walk, sprint and jump. */
class FeltLiningTest {
  private static final int ONLINE = 100;
  private static final Id INVISIBILITY = Id.minecraft("invisibility");
  private static final String[] TYPES = {"leather_helmet", "leather_chestplate", "leather_leggings", "leather_boots"};
  private static final EquipmentSlot[] SLOTS = {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET};

  @TempDir
  Path data;

  private CraftingBench craft;
  private UmbralForm umbral;
  private FeltLining felt;

  @BeforeEach
  void start() {
    craft = new CraftingBench(data, SkillStealth.class, "stealth");
  }

  @AfterEach
  void stop() {
    craft.close();
  }

  @Test
  void aPieceAndTwoWoolCraftIntoALinedPieceThatKeepsItsDamage() {
    setUp(1);

    ItemRef worn = FakeItem.tool("leather_chestplate", 50);
    worn.setDamage(7);

    ItemRef lined = craft.prepare(FakeItem.tool("leather_chestplate", 50), FeltLining.RECIPE, worn, wool(), wool()).result();

    assertThat(lined.type()).isEqualTo(Id.minecraft("leather_chestplate"));
    assertThat(lined.damage()).isEqualTo(7);
    assertThat(lined.data().get(FeltLining.LINED_BY)).isEqualTo(craft.bench.player.uuid());
    assertThat(ItemVariants.FELT_LINING.fits(lined.type())).isTrue();
  }

  @Test
  void aPlayerWithoutTheAbilityGetsNothingFromTheGrid() {
    craft.mutateOnly();

    ItemRef result = craft.prepare(FakeItem.tool("leather_chestplate", 50), FeltLining.RECIPE, FakeItem.tool("leather_chestplate", 50),
        wool(), wool()).result();

    assertThat(result == null || result.isEmpty() || result.data().get(FeltLining.LINED_BY) == null).isTrue();
  }

  @Test
  void aGridWithoutTwoWoolOrWithALinedPieceGivesNothing() {
    setUp(1);
    ItemRef lined = line("leather_chestplate");

    assertThat(craft.prepare(FakeItem.tool("leather_chestplate", 50), FeltLining.RECIPE, FakeItem.tool("leather_chestplate", 50),
        wool()).result().isEmpty()).isTrue();
    assertThat(craft.prepare(lined, FeltLining.RECIPE, lined, wool(), wool()).result().isEmpty()).isTrue();
  }

  @Test
  void aWalkerInFourLinedPiecesStaysUnseenToAMobFacingAway() {
    setUp(1);
    wear(4);
    FakeMob zombie = zombie(6D, 0F);

    pulse();

    assertThat(felt.getActiveLevel(craft.bench.player)).as("felt level").isEqualTo(1);
    assertThat(felt.lined(craft.bench.player)).as("lined").isEqualTo(4);
    assertThat(umbral.getActiveLevel(craft.bench.player)).as("umbral level").isGreaterThan(0);
    assertThat(umbral.cloaked(craft.bench.player)).isTrue();
    assertThat(target(zombie).isCancelled()).isTrue();
  }

  @Test
  void theUnseenStateNeverMakesAWalkerInvisible() {
    setUp(1);
    wear(4);
    zombie(6D, 0F);

    pulse();

    assertThat(umbral.hidden(craft.bench.player)).isFalse();
    assertThat(craft.bench.player.hasEffect(INVISIBILITY)).isFalse();
    craft.bench.player.setSneaking(true);
    craft.bench.adapt.post(new PlayerToggleSneakEvent(craft.bench.player, true));
    pulse();
    assertThat(craft.bench.player.hasEffect(INVISIBILITY)).isTrue();
  }

  @Test
  void aMobFacingYouStillSeesYou() {
    setUp(1);
    wear(4);
    FakeMob zombie = zombie(6D, 180F);

    pulse();

    assertThat(umbral.cloaked(craft.bench.player)).isFalse();
    assertThat(target(zombie).isCancelled()).isFalse();
  }

  @Test
  void theFirstLevelNeedsAllFourPieces() {
    setUp(1);
    wear(3);
    FakeMob zombie = zombie(6D, 0F);

    pulse();

    assertThat(umbral.cloaked(craft.bench.player)).isFalse();
    assertThat(target(zombie).isCancelled()).isFalse();
  }

  @Test
  void sprintingNeedsTheSecondLevelAndThreePieces() {
    setUp(1);
    wear(4);
    zombie(6D, 0F);
    craft.bench.player.setSprinting(true);
    pulse();
    assertThat(umbral.cloaked(craft.bench.player)).as("level 1 sprint").isFalse();
    craft.close();
    start();

    setUp(2);
    wear(3);
    zombie(6D, 0F);
    craft.bench.player.setSprinting(true);
    pulse();
    assertThat(umbral.cloaked(craft.bench.player)).as("level 2 sprint").isTrue();
  }

  @Test
  void jumpingNeedsTheTopLevelAndTwoPieces() {
    setUp(2);
    wear(3);
    zombie(6D, 0F);
    craft.bench.player.setOnGround(false);
    pulse();
    assertThat(umbral.cloaked(craft.bench.player)).as("level 2 jump").isFalse();
    craft.close();
    start();

    setUp(3);
    wear(2);
    zombie(6D, 0F);
    craft.bench.player.setOnGround(false);
    pulse();
    assertThat(umbral.cloaked(craft.bench.player)).as("level 3 jump").isTrue();
  }

  @Test
  void aPlayerFacingYouWithinTwentyFourBlocksEndsTheUnseenState() {
    setUp(1);
    wear(4);
    FakePlayer watcher = craft.bench.platform.player("Watcher", 0.5D, 61D, 10.5D);
    watcher.moveTo(new Loc(craft.bench.world, 0.5D, 61D, 10.5D, 0F, 0F).withRotation(180F, 0F));

    pulse();

    assertThat(umbral.cloaked(craft.bench.player)).isFalse();
  }

  @Test
  void aPlayerLookingAwayDoesNotEndIt() {
    setUp(1);
    wear(4);
    FakePlayer watcher = craft.bench.platform.player("Watcher", 0.5D, 61D, 10.5D);
    watcher.moveTo(new Loc(craft.bench.world, 0.5D, 61D, 10.5D, 0F, 0F).withRotation(0F, 0F));

    pulse();

    assertThat(umbral.cloaked(craft.bench.player)).isTrue();
  }

  @Test
  void takingAHitEndsItForAMoment() {
    setUp(1);
    wear(4);
    zombie(6D, 0F);
    pulse();
    assertThat(umbral.cloaked(craft.bench.player)).isTrue();

    craft.bench.adapt.post(new EntityDamageEvent(craft.bench.player, DamageCause.ENTITY_ATTACK, Id.minecraft("mob_attack"),
        3D, FinalDamage.IDENTITY));
    pulse();

    assertThat(umbral.cloaked(craft.bench.player)).isFalse();
  }

  @Test
  void aMobYouStruckStillTargetsYou() {
    setUp(1);
    wear(4);
    FakeMob zombie = zombie(6D, 0F);
    pulse();

    EntityTargetEvent retaliation = craft.bench.adapt.post(new EntityTargetEvent(zombie, craft.bench.player,
        EntityTargetEvent.Reason.TARGET_ATTACKED_ENTITY));

    assertThat(retaliation.isCancelled()).isFalse();
  }

  @Test
  void thePieceAndPostureCountsScaleByLevel() {
    setUp(1);
    StatLines one = new StatLines();
    StatLines three = new StatLines();
    felt.addSignatureStats(1, one);
    felt.addSignatureStats(3, three);

    assertThat(one.lines().get(0)).contains("4");
    assertThat(three.lines().get(0)).contains("2");
    assertThat(one.lines().get(1)).isNotEqualTo(three.lines().get(1));
  }

  @Test
  void aPassSchedulesOneTaskForTheLearnerAndNoneForTheOtherPlayers() {
    setUp(1);
    List<FakePlayer> others = new ArrayList<>();
    for (int index = 1; index < ONLINE; index++) {
      others.add(craft.bench.platform.player("Other" + index, 0.5D, 61D, 0.5D));
    }
    for (int piece = 0; piece < SLOTS.length; piece++) {
      others.getFirst().inventory().setArmor(SLOTS[piece], line(TYPES[piece]));
    }
    int before = tasks(craft.bench.player);
    int othersBefore = others.stream().mapToInt(this::tasks).sum();

    felt.onTick();

    assertThat(tasks(craft.bench.player) - before).isEqualTo(1);
    assertThat(others.stream().mapToInt(this::tasks).sum()).isEqualTo(othersBefore);
  }

  @Test
  void learningItAgainBringsThePassesAndTheUnseenStateBack() {
    setUp(1);
    wear(4);
    zombie(6D, 0F);
    learn(0);
    assertThat(felt.hasTickDemand()).isFalse();
    felt.onTick();
    assertThat(watched()).isFalse();

    learn(1);
    assertThat(felt.hasTickDemand()).isTrue();
    pulse();

    assertThat(umbral.cloaked(craft.bench.player)).isTrue();
  }

  @Test
  void theWatchOpensOnThePlayersOwnThread() {
    setUp(1);
    wear(4);
    queuePass();
    assertThat(watched()).isFalse();

    craft.bench.advance(1);

    assertThat(watched()).isTrue();
  }

  @Test
  void aPlayerWhoUnlearnsItBeforeTheirTaskRunsIsNotWatched() {
    setUp(1);
    wear(4);
    queuePass();
    learn(0);

    craft.bench.advance(1);

    assertThat(watched()).isFalse();
  }

  @Test
  void aPlayerWhoDiesBeforeTheirTaskRunsIsNotWatched() {
    setUp(1);
    wear(4);
    queuePass();
    craft.bench.player.setHealth(0D);

    craft.bench.advance(1);

    assertThat(watched()).isFalse();
  }

  @Test
  void aPlayerWhoLeavesBeforeTheirTaskRunsIsNotWatched() {
    setUp(1);
    wear(4);
    queuePass();
    craft.bench.player.setOnline(false);

    craft.bench.advance(1);

    assertThat(watched()).isFalse();
  }

  /** Runs a pass whose task for the player waits for the next tick, as on Folia. */
  private void queuePass() {
    craft.bench.platform.scheduler().foreign(craft.bench.player);
    felt.onTick();
  }

  /** Whether Umbral Form knows the player: its own pass schedules a task for those alone. */
  private boolean watched() {
    int before = tasks(craft.bench.player);
    umbral.onTick();
    return tasks(craft.bench.player) > before;
  }

  private int tasks(PlayerRef player) {
    return craft.bench.platform.scheduler().entityTaskDelays(player).size();
  }

  private void learn(int level) {
    craft.bench.kit.learn("crafting", "stealth", AbilitySlot.FIRST, level);
  }

  private void setUp(int level) {
    felt = craft.ability(AbilitySlot.FIRST, level, FeltLining.class);
    umbral = craft.bench.upgrade("stealth", UmbralForm.class, 1);
    craft.learn("stealth", "stealth/silent_step", 1, StealthCore.class);
    craft.bench.player.setOnGround(true);
  }

  private ItemRef line(String type) {
    return craft.prepare(FakeItem.tool(type, 50), FeltLining.RECIPE, FakeItem.tool(type, 50), wool(), wool()).result();
  }

  private void wear(int pieces) {
    for (int piece = 0; piece < pieces; piece++) {
      craft.bench.player.inventory().setArmor(SLOTS[piece], line(TYPES[piece]));
    }
  }

  private static ItemRef wool() {
    return FakeItem.of("white_wool");
  }

  private FakeMob zombie(double z, float yaw) {
    FakeMob mob = FakeMob.at(craft.bench.world, Id.minecraft("zombie"), 0.5D, 61D, z);
    mob.trait(EntityTrait.MONSTER);
    mob.moveTo(new Loc(craft.bench.world, 0.5D, 61D, z, yaw, 0F));
    return mob;
  }

  private EntityTargetEvent target(FakeMob mob) {
    return craft.bench.adapt.post(new EntityTargetEvent(mob, craft.bench.player, EntityTargetEvent.Reason.CLOSEST_PLAYER));
  }

  /** The priming pass, then Umbral Form's pulse, as the ticker runs them. */
  private void pulse() {
    felt.onTick();
    craft.bench.advance(1);
    umbral.onTick();
    craft.bench.advance(1);
  }
}
