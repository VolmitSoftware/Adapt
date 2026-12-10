package art.arcane.adapt.content.adaptation.sword;

import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.Mastery;
import art.arcane.adapt.api.content.Skill;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.client.protocol.ClientProtocol;
import art.arcane.adapt.client.protocol.ServerFrame;
import art.arcane.adapt.client.server.hud.AbilityGlyphs;
import art.arcane.adapt.client.server.hud.ClientHud;
import art.arcane.adapt.client.server.hud.RecordingHudLink;
import art.arcane.adapt.client.view.CatalogViews;
import art.arcane.adapt.client.view.MasterworkGains;
import art.arcane.adapt.content.skill.SkillSwords;
import art.arcane.adapt.engine.masterwork.Masteries;
import art.arcane.adapt.engine.masterwork.SkillMasterworks;
import art.arcane.adapt.engine.skill.SkillHost;
import art.arcane.adapt.engine.skill.SkillRegistry;
import art.arcane.adapt.engine.world.AdaptDebugMode;
import art.arcane.adapt.engine.world.AdaptPlayer;
import art.arcane.adapt.engine.world.PlayerData;
import art.arcane.adapt.engine.world.PlayerSkillLine;
import art.arcane.adapt.engine.xp.XP;
import art.arcane.adapt.platform.entity.AttributeMod;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.event.player.PlayerAnimationEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.FakeProjectile;
import art.arcane.adapt.testkit.FakeWorld;
import art.arcane.adapt.testkit.TestAdapt;
import art.arcane.adapt.testkit.TestPlatform;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

class SwordsMasteriesTest {
  private static final Id POISON = Id.minecraft("poison");

  @TempDir
  Path data;
  private TestPlatform platform;
  private FakeWorld world;
  private FakePlayer player;
  private TestAdapt adapt;
  private AdaptPlayer profile;
  private Skill<?> swords;

  @BeforeEach
  void start() {
    platform = TestPlatform.builder(data).build();
    world = platform.world();
    player = platform.player("Duelist", 0.5D, 61D, 0.5D);
    player.holding(FakeItem.tool("iron_sword", 250));
    adapt = TestAdapt.start(platform, List.of(SkillSwords.class));
    profile = adapt.join(player);
    SkillRegistry registry = adapt.core().getAdaptServer().getSkillRegistry();
    swords = registry.getSkill("swords");
    PlayerSkillLine line = profile.getData().getSkillLine("swords");
    line.setXp(XP.getXpForLevel(20) + 1D);
    line.settleWithoutRewards();
    assertThat(SkillMasterworks.masterwork(profile.getData(), swords)).isEqualTo(SkillMasterworks.Result.MASTERWORKED);
    line.giveKnowledge(200L);
  }

  @AfterEach
  void stop() {
    adapt.close();
    assertThat(adapt.handlerFailures()).isEmpty();
  }

  @Test
  void swordsDeclaresThreeMasteriesOverElevenAdaptationsAndACapstone() {
    assertThat(swords.getMasteries()).extracting((Mastery mastery) -> mastery.id())
        .containsExactly(VenomedEdge.ID, Bladedance.ID, SingleCombat.ID);
    assertThat(swords.getMasteries()).allSatisfy((Mastery mastery) -> {
      assertThat(Masteries.perk(swords, mastery)).isNotBlank();
      assertThat(mastery.members()).allMatch((Id member) -> swords.getAdaptations().stream()
          .anyMatch((Adaptation<?> adaptation) -> adaptation.getId().equals(member)));
    });
    assertThat(swords.getMasteries().stream().mapToInt((Mastery mastery) -> mastery.members().size()).sum())
        .isEqualTo(11);
    assertThat(Masteries.capstoneText(swords)).contains("0.35s", "arrows");
    assertThat(SkillHost.of(swords).masterworkPerk()).contains("within 0.25s", "2s cooldown");
  }

  @Test
  void theCapstoneGoesByPerfectParryRatherThanThePerkName() {
    MasterworkGains.Capstone capstone = new MasterworkGains.Capstone(CatalogViews.plain(Masteries.capstoneText(swords)),
        MasterworkGains.State.MASTERIES, Masteries.capstoneCost());

    String perk = SkillHost.of(swords).masterworkPerk();
    String perkName = perk.substring(0, perk.indexOf(':'));

    assertThat(capstone.name()).isEqualTo("Perfect Parry").isNotEqualTo(perkName);
  }

  @Test
  void venomedEdgeSlowsAPoisonedBleedingTargetThatStandsStill() {
    buy(VenomedEdge.ID);
    wounds();
    FakeLiving target = creeper(2.5D, 0.5D);

    hit(target, 2D);
    hit(target, 2D);

    assertThat(target.modifiers(Attributes.MOVEMENT_SPEED)).isNotEmpty();
  }

  @Test
  void aStandingTargetIsNotSlowedWithoutVenomedEdge() {
    wounds();
    FakeLiving target = creeper(2.5D, 0.5D);

    hit(target, 2D);
    hit(target, 2D);

    assertThat(target.modifiers(Attributes.MOVEMENT_SPEED)).isEmpty();
  }

  @Test
  void venomedEdgeLeavesATargetThatOnlyBleedsAlone() {
    buy(VenomedEdge.ID);
    learn(SwordsBloodyBlade.class, 1);
    learn(SwordsHamstring.class, 1);
    FakeLiving target = creeper(2.5D, 0.5D);

    hit(target, 2D);
    hit(target, 2D);

    assertThat(target.modifiers(Attributes.MOVEMENT_SPEED)).isEmpty();
  }

  @Test
  void venomedEdgeLeavesATargetThatIsOnlyPoisonedAlone() {
    buy(VenomedEdge.ID);
    learn(SwordsPoisonedBlade.class, 2);
    learn(SwordsHamstring.class, 1);
    FakeLiving target = creeper(2.5D, 0.5D);

    hit(target, 2D);
    hit(target, 2D);

    assertThat(target.hasEffect(POISON)).isTrue();
    assertThat(target.modifiers(Attributes.MOVEMENT_SPEED)).isEmpty();
  }

  @Test
  void bladedanceGivesALungeHitTwoStacks() {
    buy(Bladedance.ID);
    learn(SwordsBladeFlow.class, 5);
    learn(SwordsLungeStrike.class, 1);
    player.setSprinting(true);

    hit(creeper(2.5D, 0.5D), 2D);

    assertThat(stacks()).isEqualTo(2);
  }

  @Test
  void aLungeHitGivesOneStackWithoutBladedance() {
    learn(SwordsBladeFlow.class, 5);
    learn(SwordsLungeStrike.class, 1);
    player.setSprinting(true);

    hit(creeper(2.5D, 0.5D), 2D);

    assertThat(stacks()).isEqualTo(1);
  }

  @Test
  void aMasterworkedCycloneWearsTheSwordTheAttackSwingsInPlace() {
    platform.items().durability("iron_sword", 250);
    learn(SwordsCrimsonCyclone.class, 1);
    player.setSneaking(true);
    ItemRef swung = player.inventory().mainHand();

    adapt.post(new EntityDamageByEntityEvent(creeper(2.5D, 0.5D), player, player, DamageCause.ENTITY_ATTACK,
        Id.minecraft("player_attack"), 2D, true, FinalDamage.IDENTITY));

    assertThat(player.foodLevel()).isLessThan(20);
    assertThat(player.inventory().mainHand()).isSameAs(swung);
    assertThat(swung.damage()).isPositive();
  }

  @Test
  void aMasterworkedMaxLevelCycloneCostsWhatThePlainMaxLevelCostsAndNoLess() {
    platform.items().durability("iron_sword", 250);
    SwordsCrimsonCyclone cyclone = find(SwordsCrimsonCyclone.class);
    learn(SwordsCrimsonCyclone.class, cyclone.getMaxLevel());
    player.setSneaking(true);
    ItemRef swung = player.inventory().mainHand();

    adapt.post(new EntityDamageByEntityEvent(creeper(2.5D, 0.5D), player, player, DamageCause.ENTITY_ATTACK,
        Id.minecraft("player_attack"), 2D, true, FinalDamage.IDENTITY));

    assertThat(swung.damage()).isEqualTo(2);
    assertThat(player.foodLevel()).isEqualTo(19);
  }

  @Test
  void bladedanceGivesACycloneHitTwoStacks() {
    buy(Bladedance.ID);
    learn(SwordsBladeFlow.class, 5);
    learn(SwordsCrimsonCyclone.class, 1);
    player.setSneaking(true);

    adapt.post(new EntityDamageByEntityEvent(creeper(2.5D, 0.5D), player, player, DamageCause.ENTITY_ATTACK,
        Id.minecraft("player_attack"), 2D, true, FinalDamage.IDENTITY));

    assertThat(stacks()).isEqualTo(2);
  }

  @Test
  void bladedanceLosesOneStackToAHitWhereTheMasterworkAloneLosesHalf() {
    learn(SwordsBladeFlow.class, 5);
    FakeLiving target = creeper(2.5D, 0.5D);
    for (int i = 0; i < 4; i++) {
      hit(target, 2D);
    }
    hurt();
    assertThat(stacks()).isEqualTo(2);

    buy(Bladedance.ID);
    hit(target, 2D);
    hit(target, 2D);
    hurt();

    assertThat(stacks()).isEqualTo(3);
  }

  @Test
  void singleCombatGivesARiposteTheExecutionBonusAtFullHealthOneOnOne() {
    SwordsRiposteWindow riposte = learn(SwordsRiposteWindow.class, 1);
    SwordsExecutionersEdge edge = learn(SwordsExecutionersEdge.class, 1);
    learn(SwordsDuelistsFocus.class, 1);
    double plain = riposte(riposte, creeper(2.5D, 0.5D));

    buy(SingleCombat.ID);
    double joint = riposte(riposte, creeper(2.5D, 0.5D));

    assertThat(joint).isCloseTo(plain * (1D + edge.getBonusDamage(2)), within(1.0E-9D));
  }

  @Test
  void singleCombatAddsNothingToARiposteAgainstACrowd() {
    SwordsRiposteWindow riposte = learn(SwordsRiposteWindow.class, 1);
    learn(SwordsExecutionersEdge.class, 1);
    learn(SwordsDuelistsFocus.class, 1);
    platform.player("Second", 0.5D, 61D, 3.5D);
    double plain = riposte(riposte, creeper(2.5D, 0.5D));

    buy(SingleCombat.ID);

    assertThat(riposte(riposte, creeper(2.5D, 0.5D))).isCloseTo(plain, within(1.0E-9D));
  }

  @Test
  void singleCombatAddsNothingToARiposteOnATargetTheEdgeAlreadyExecutes() {
    SwordsRiposteWindow riposte = learn(SwordsRiposteWindow.class, 1);
    learn(SwordsExecutionersEdge.class, 1);
    learn(SwordsDuelistsFocus.class, 1);
    double healthy = riposte(riposte, creeper(2.5D, 0.5D));
    double plain = riposte(riposte, wounded(2.5D, 0.5D));
    assertThat(plain).isGreaterThan(healthy);

    buy(SingleCombat.ID);

    assertThat(riposte(riposte, wounded(2.5D, 0.5D))).isCloseTo(plain, within(1.0E-9D));
  }

  @Test
  void singleCombatLeavesAStrikeThatIsNoRiposteAlone() {
    learn(SwordsRiposteWindow.class, 1);
    learn(SwordsExecutionersEdge.class, 1);
    learn(SwordsDuelistsFocus.class, 1);
    double plain = hit(creeper(2.5D, 0.5D), 10D).damage();

    buy(SingleCombat.ID);

    assertThat(hit(creeper(2.5D, 0.5D), 10D).damage()).isCloseTo(plain, within(1.0E-9D));
  }

  @Test
  void theCapstoneNeedsEveryMasteryAndKnocksAnArrowOutOfTheAir() {
    assertThat(Masteries.buyCapstone(profile.getData(), swords)).isEqualTo(Masteries.Purchase.MASTERIES_MISSING);
    swing();
    assertThat(shot().isCancelled()).isFalse();

    capstone();
    swing();

    assertThat(shot().isCancelled()).isTrue();
  }

  @Test
  void theCapstoneParriesASwingOlderThanTheMasterworkWindow() throws InterruptedException {
    capstone();
    long swung = System.currentTimeMillis();
    swing();
    Thread.sleep(280L);
    FakeLiving attacker = creeper(1.5D, 0.5D);
    EntityDamageByEntityEvent struck = adapt.post(new EntityDamageByEntityEvent(player, attacker, attacker, DamageCause.ENTITY_ATTACK,
        Id.minecraft("mob_attack"), 4D, false, FinalDamage.IDENTITY));
    Assumptions.assumeTrue(System.currentTimeMillis() - swung < 340L);

    assertThat(struck.isCancelled()).isTrue();
  }

  @Test
  void theCapstoneLeavesAThrownTridentAlone() {
    capstone();
    swing();

    assertThat(shot(Id.minecraft("trident")).isCancelled()).isFalse();
  }

  @Test
  void theCapstoneKnocksNoArrowAsideWithoutASwing() {
    capstone();

    assertThat(shot().isCancelled()).isFalse();
  }

  @Test
  void theCapstoneWindowStillClosesAfterItsWidth() throws InterruptedException {
    capstone();
    swing();

    Thread.sleep(400L);

    assertThat(struck().isCancelled()).isFalse();
  }

  @Test
  void aParriedArrowStartsTheParryCooldown() {
    capstone();
    swing();
    assertThat(shot().isCancelled()).isTrue();

    swing();

    assertThat(struck().isCancelled()).isFalse();
  }

  @Test
  void aParriedArrowArmsRiposteWindow() {
    SwordsRiposteWindow riposte = learn(SwordsRiposteWindow.class, 1);
    capstone();
    swing();

    shot();

    assertThat(riposte.riposteUntil.get(player.uuid())).isGreaterThan(System.currentTimeMillis());
  }

  @Test
  void theCapstoneIsRefusedShortOfThirtyKnowledgeThenBoughtOnceForThirty() {
    PlayerSkillLine line = profile.getData().getSkillLine("swords");
    line.setKnowledge(89L);
    buy(VenomedEdge.ID);
    buy(Bladedance.ID);
    buy(SingleCombat.ID);
    assertThat(line.getKnowledge()).isEqualTo(29L);
    assertThat(Masteries.buyCapstone(profile.getData(), swords)).isEqualTo(Masteries.Purchase.KNOWLEDGE_MISSING);

    line.setKnowledge(30L);
    assertThat(Masteries.buyCapstone(profile.getData(), swords)).isEqualTo(Masteries.Purchase.BOUGHT);

    assertThat(line.getKnowledge()).isZero();
    assertThat(profile.getData().hasCapstone(Id.adapt("swords"))).isTrue();
    assertThat(Masteries.buyCapstone(profile.getData(), swords)).isEqualTo(Masteries.Purchase.ALREADY_BOUGHT);
  }

  @Test
  void aMasteryIsRefusedShortOfTwentyKnowledgeThenBoughtOnceForTwenty() {
    PlayerSkillLine line = profile.getData().getSkillLine("swords");
    Mastery venomed = Masteries.group(swords, VenomedEdge.ID);
    line.setKnowledge(19L);
    assertThat(Masteries.buy(profile.getData(), swords, venomed)).isEqualTo(Masteries.Purchase.KNOWLEDGE_MISSING);
    assertThat(profile.getData().hasMastery(VenomedEdge.ID)).isFalse();

    line.setKnowledge(20L);
    assertThat(Masteries.buy(profile.getData(), swords, venomed)).isEqualTo(Masteries.Purchase.BOUGHT);

    assertThat(line.getKnowledge()).isZero();
    line.setKnowledge(20L);
    assertThat(Masteries.buy(profile.getData(), swords, venomed)).isEqualTo(Masteries.Purchase.ALREADY_BOUGHT);
    assertThat(line.getKnowledge()).isEqualTo(20L);
  }

  @Test
  void aMasteryTheSkillDoesNotDeclareIsUnavailable() {
    Mastery venomed = Masteries.group(swords, VenomedEdge.ID);
    Mastery foreign = new Mastery(Id.adapt("axes/forest_lord"), venomed.label(), venomed.members(), venomed.carriers(), venomed.voice(), false);
    long knowledge = profile.getData().getSkillLine("swords").getKnowledge();

    assertThat(Masteries.buy(profile.getData(), swords, foreign)).isEqualTo(Masteries.Purchase.UNAVAILABLE);
    assertThat(Masteries.buy(profile.getData(), swords, null)).isEqualTo(Masteries.Purchase.UNAVAILABLE);
    assertThat(profile.getData().getSkillLine("swords").getKnowledge()).isEqualTo(knowledge);
  }

  @Test
  void neitherAMasteryNorTheCapstoneIsSoldWithoutTheMasterwork() {
    assertThat(SkillMasterworks.unmasterwork(profile.getData(), Id.adapt("swords"))).isEqualTo(SkillMasterworks.Removal.UNMASTERWORKED);
    long knowledge = profile.getData().getSkillLine("swords").getKnowledge();

    assertThat(Masteries.buy(profile.getData(), swords, Masteries.group(swords, VenomedEdge.ID)))
        .isEqualTo(Masteries.Purchase.NOT_MASTERWORKED);
    assertThat(Masteries.buyCapstone(profile.getData(), swords)).isEqualTo(Masteries.Purchase.NOT_MASTERWORKED);
    assertThat(profile.getData().getSkillLine("swords").getKnowledge()).isEqualTo(knowledge);
  }

  @Test
  void debugModeBuysTheMasteriesAndCapstoneFreeAndTheirUndoReturnsNothing() {
    PlayerSkillLine line = profile.getData().getSkillLine("swords");
    line.setKnowledge(0L);
    AdaptDebugMode.setActive(player.uuid(), true);
    try {
      capstone();
      assertThat(line.getKnowledge()).isZero();

      assertThat(SkillMasterworks.unmasterwork(profile.getData(), Id.adapt("swords"))).isEqualTo(SkillMasterworks.Removal.UNMASTERWORKED);
    } finally {
      AdaptDebugMode.setActive(player.uuid(), false);
    }

    assertThat(line.getKnowledge()).isZero();
    assertThat(profile.getData().getMasteries()).isEmpty();
  }

  @Test
  void aBoughtMasteryHoldsItsLearnedMembersInOnePowerSlotUntilTheMasterworkIsUndone() {
    PlayerData data = profile.getData();
    wounds();
    assertThat(data.getUsedPower()).isEqualTo(3);

    buy(VenomedEdge.ID);
    assertThat(data.getUsedPower()).isEqualTo(1);

    assertThat(SkillMasterworks.unmasterwork(data, Id.adapt("swords"))).isEqualTo(SkillMasterworks.Removal.UNMASTERWORKED);
    assertThat(data.getUsedPower()).isEqualTo(3);
  }

  @Test
  void aSecondMemberOfABoughtMasteryTakesNoSlotAndOnlyTheLastOneDroppedFreesIt() {
    PlayerData data = profile.getData();
    buy(VenomedEdge.ID);
    Adaptation<?> poisoned = learn(SwordsPoisonedBlade.class, 2);
    SwordsHamstring hamstring = find(SwordsHamstring.class);
    assertThat(Masteries.powerCost(data, hamstring, 1, 0)).isZero();
    learn(SwordsHamstring.class, 1);

    assertThat(Masteries.powerCost(data, poisoned, 0, 2)).isZero();

    learn(SwordsHamstring.class, 0);
    assertThat(Masteries.powerCost(data, poisoned, 0, 2)).isEqualTo(-1);
  }

  @Test
  void anUnmasterworkTakesTheMasteriesAndTheCapstoneBackAndReturnsTheirKnowledge() {
    PlayerSkillLine line = profile.getData().getSkillLine("swords");
    long before = line.getKnowledge();
    capstone();
    assertThat(line.getKnowledge()).isEqualTo(before - 90L);

    assertThat(SkillMasterworks.unmasterwork(profile.getData(), Id.adapt("swords"))).isEqualTo(SkillMasterworks.Removal.UNMASTERWORKED);

    assertThat(line.getKnowledge()).isEqualTo(before);
    assertThat(profile.getData().hasMastery(Bladedance.ID)).isFalse();
    assertThat(profile.getData().hasCapstone(Id.adapt("swords"))).isFalse();
  }

  @Test
  void anUnmasterworkClearsThePerkGlyphsFromTheHudAndAReconnectShowsNoneOfThem() {
    AbilityGlyphs.forgetAll();
    RecordingHudLink link = new RecordingHudLink();
    ClientHud.install(link);
    try {
      link.grant(player.uuid(), ClientProtocol.HUD);
      assertThat(HudStatus.perkCooldown(player.uuid(), swords, System.currentTimeMillis(), 60_000L)).isTrue();
      String purpose = link.frames().stream().filter((ServerFrame frame) -> frame instanceof ServerFrame.HudStatus)
          .map((ServerFrame frame) -> ((ServerFrame.HudStatus) frame).purpose()).findFirst().orElseThrow();

      assertThat(SkillMasterworks.unmasterwork(profile.getData(), Id.adapt("swords"))).isEqualTo(SkillMasterworks.Removal.UNMASTERWORKED);
      assertThat(link.frames()).contains(new ServerFrame.HudClear(purpose));

      int sent = link.frames().size();
      AbilityGlyphs.replay(player.uuid());
      assertThat(link.frames().subList(sent, link.frames().size()))
          .noneMatch((ServerFrame frame) -> frame instanceof ServerFrame.HudStatus);
    } finally {
      ClientHud.uninstall();
    }
  }

  private void buy(Id mastery) {
    assertThat(Masteries.buy(profile.getData(), swords, Masteries.group(swords, mastery))).isEqualTo(Masteries.Purchase.BOUGHT);
  }

  private void capstone() {
    buy(VenomedEdge.ID);
    buy(Bladedance.ID);
    buy(SingleCombat.ID);
    assertThat(Masteries.buyCapstone(profile.getData(), swords)).isEqualTo(Masteries.Purchase.BOUGHT);
  }

  private void wounds() {
    learn(SwordsPoisonedBlade.class, 2);
    learn(SwordsBloodyBlade.class, 1);
    learn(SwordsHamstring.class, 1);
  }

  private <A extends Adaptation<?>> A learn(Class<A> type, int level) {
    A adaptation = find(type);
    profile.getData().getSkillLine("swords").setAdaptation(adaptation, level);
    return adaptation;
  }

  private <A extends Adaptation<?>> A find(Class<A> type) {
    return swords.getAdaptations().stream().filter(type::isInstance).map(type::cast).findFirst().orElseThrow();
  }

  private int stacks() {
    return (int) Math.round(player.modifiers(Attributes.ATTACK_SPEED).stream().mapToDouble(AttributeMod::amount).sum()
        / SwordFlow.ATTACK_SPEED_PER_STACK);
  }

  private double riposte(SwordsRiposteWindow riposte, FakeLiving target) {
    riposte.riposteUntil.put(player.uuid(), System.currentTimeMillis() + 5000L);
    return hit(target, 10D).damage();
  }

  private void hurt() {
    adapt.post(new EntityDamageEvent(player, DamageCause.FALL, Id.minecraft("fall"), 1D, FinalDamage.IDENTITY));
  }

  private FakeLiving creeper(double x, double z) {
    FakeLiving creeper = world.add(new FakeLiving(Id.minecraft("creeper"), new Loc(world, x, 61D, z)));
    creeper.trait(EntityTrait.MONSTER);
    creeper.trait(EntityTrait.ENEMY);
    return creeper;
  }

  private FakeLiving wounded(double x, double z) {
    FakeLiving creeper = creeper(x, z);
    creeper.setAttributeBase(Attributes.MAX_HEALTH, 20D);
    creeper.setHealth(2D);
    return creeper;
  }

  private EntityDamageByEntityEvent hit(FakeLiving target, double damage) {
    return adapt.post(new EntityDamageByEntityEvent(target, player, player, DamageCause.ENTITY_ATTACK,
        Id.minecraft("player_attack"), damage, false, FinalDamage.IDENTITY));
  }

  private void swing() {
    adapt.post(new PlayerAnimationEvent(player, PlayerAnimationEvent.Animation.ARM_SWING));
  }

  private EntityDamageByEntityEvent struck() {
    FakeLiving attacker = creeper(1.5D, 0.5D);
    return adapt.post(new EntityDamageByEntityEvent(player, attacker, attacker, DamageCause.ENTITY_ATTACK,
        Id.minecraft("mob_attack"), 4D, false, FinalDamage.IDENTITY));
  }

  private EntityDamageByEntityEvent shot() {
    return shot(Id.minecraft("arrow"));
  }

  private EntityDamageByEntityEvent shot(Id type) {
    FakeLiving skeleton = creeper(8.5D, 0.5D);
    FakeProjectile arrow = world.add(new FakeProjectile(type, new Loc(world, 1.5D, 62D, 0.5D)));
    return adapt.post(new EntityDamageByEntityEvent(player, arrow, skeleton, DamageCause.PROJECTILE, type, 4D,
        false, FinalDamage.IDENTITY));
  }
}
