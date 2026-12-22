package art.arcane.adapt.content.adaptation.taming;

import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.Mastery;
import art.arcane.adapt.api.content.Skill;
import art.arcane.adapt.content.skill.SkillTaming;
import art.arcane.adapt.engine.masterwork.Masteries;
import art.arcane.adapt.engine.masterwork.SkillMasterworks;
import art.arcane.adapt.engine.skill.SkillRegistry;
import art.arcane.adapt.engine.world.AdaptPlayer;
import art.arcane.adapt.engine.world.PlayerSkillLine;
import art.arcane.adapt.engine.xp.XP;
import art.arcane.adapt.platform.entity.CopperGolemState;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.ai.MobGoalsRef;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.FakeWorld;
import art.arcane.adapt.testkit.RecordingFx;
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
import static org.assertj.core.api.Assertions.within;

class TamingMasteriesTest {
  private static final Id RESISTANCE = Id.minecraft("resistance");
  private static final Id REGENERATION = Id.minecraft("regeneration");
  private static final Id STRENGTH = Id.minecraft("strength");

  @TempDir
  Path data;
  private TestPlatform platform;
  private FakeWorld world;
  private FakePlayer player;
  private TestAdapt adapt;
  private AdaptPlayer profile;
  private Skill<?> taming;

  @BeforeEach
  void start() {
    platform = TestPlatform.builder(data).build();
    world = platform.world();
    for (int x = -3; x <= 3; x++) {
      for (int z = -3; z <= 3; z++) {
        world.set(x, 60, z, "stone");
      }
    }
    player = platform.player("Packmaster", 0.5D, 61D, 0.5D);
    adapt = TestAdapt.start(platform, List.of(SkillTaming.class));
    profile = adapt.join(player);
    SkillRegistry registry = adapt.core().getAdaptServer().getSkillRegistry();
    taming = registry.getSkill("taming");
    PlayerSkillLine line = profile.getData().getSkillLine("taming");
    line.setXp(XP.getXpForLevel(20) + 1D);
    line.settleWithoutRewards();
    assertThat(SkillMasterworks.masterwork(profile.getData(), taming)).isEqualTo(SkillMasterworks.Result.MASTERWORKED);
    line.giveKnowledge(200L);
  }

  @AfterEach
  void stop() {
    adapt.close();
    assertThat(adapt.handlerFailures()).isEmpty();
  }

  @Test
  void tamingDeclaresThreeMasteriesOverElevenAdaptationsAndACapstone() {
    assertThat(taming.getMasteries()).extracting((Mastery mastery) -> mastery.id())
        .containsExactly(PackStrength.ID, WhistleCall.ID, Oathbound.ID);
    assertThat(taming.getMasteries()).allSatisfy((Mastery mastery) ->
        assertThat(mastery.members()).allMatch((Id member) -> taming.getAdaptations().stream()
            .anyMatch((Adaptation<?> adaptation) -> adaptation.getId().equals(member))));
    assertThat(taming.getMasteries().stream().mapToInt((Mastery mastery) -> mastery.members().size()).sum())
        .isEqualTo(11);
    assertThat(Masteries.perk(taming, Masteries.group(taming, PackStrength.ID)))
        .isEqualTo("The leader aura passes from pet to pet within 8 blocks of each other.");
    assertThat(Masteries.perk(taming, Masteries.group(taming, WhistleCall.ID)))
        .isEqualTo("Beast Recall brings up to 6 pets, each with 5 seconds of Battle Bond buffs.");
    assertThat(Masteries.perk(taming, Masteries.group(taming, Oathbound.ID)))
        .isEqualTo("A pet that takes your share gains Resistance I for 3 seconds.");
    assertThat(Masteries.capstoneText(taming))
        .isEqualTo("When your marked target dies, every pet in the pack heals 4 hearts.");
  }

  @Test
  void packStrengthPassesTheAuraToAPetWithinReachOfAPetInsideIt() {
    buy(PackStrength.ID);
    TamingPackLeaderAura aura = aura();
    PackWolf inside = wolf(3.5D, 0.5D);
    PackWolf linked = wolf(10.5D, 0.5D);
    PackWolf stray = wolf(25.5D, 0.5D);

    pulse(aura);

    assertThat(inside.hasEffect(REGENERATION)).isTrue();
    assertThat(linked.hasEffect(REGENERATION)).isTrue();
    assertThat(stray.hasEffect(REGENERATION)).isFalse();
  }

  @Test
  void packStrengthRunsALeadToThePetItPassesTheAuraTo() {
    buy(PackStrength.ID);
    TamingPackLeaderAura aura = aura();
    wolf(3.5D, 0.5D);
    wolf(10.5D, 0.5D);
    platform.fx().clear();

    pulse(aura);

    assertThat(collarGlints(10.5D)).isPositive();
    assertThat(collarGlints(3.5D)).isZero();
  }

  @Test
  void aRelayStartsOnceAndAgainOnlyAfterTheAuraRanOut() {
    assertThat(PackStrength.freshRelay(null, 1000L, 4000L)).isTrue();
    assertThat(PackStrength.freshRelay(0L, 3000L, 4000L)).isFalse();
    assertThat(PackStrength.freshRelay(0L, 4001L, 4000L)).isTrue();
  }

  @Test
  void theAuraStopsAtItsRadiusWithoutPackStrength() {
    TamingPackLeaderAura aura = aura();
    PackWolf inside = wolf(3.5D, 0.5D);
    PackWolf linked = wolf(10.5D, 0.5D);

    pulse(aura);

    assertThat(inside.hasEffect(REGENERATION)).isTrue();
    assertThat(linked.hasEffect(REGENERATION)).isFalse();
  }

  @Test
  void whistleCallRecallsSixPetsEachWithFiveSecondsOfBattleBond() {
    buy(WhistleCall.ID);
    List<PackWolf> pack = recallPack();

    recall();

    List<PackWolf> recalled = beside(pack);
    assertThat(recalled).hasSize(6);
    assertThat(recalled).allSatisfy((PackWolf wolf) -> {
      EffectInstance strength = wolf.effect(STRENGTH);
      assertThat(strength).isNotNull();
      assertThat(strength.durationTicks()).isEqualTo(100);
    });
  }

  @Test
  void beastRecallBringsOnePetWithNoBuffsWithoutWhistleCall() {
    List<PackWolf> pack = recallPack();

    recall();

    List<PackWolf> recalled = beside(pack);
    assertThat(recalled).hasSize(1);
    assertThat(recalled.get(0).hasEffect(STRENGTH)).isFalse();
  }

  @Test
  void oathboundGivesAPetThatTakesTheShareThreeSecondsOfResistance() {
    buy(Oathbound.ID);
    sharedPain();
    PackWolf sharer = wolf(2.5D, 0.5D);

    assertThat(struck(10D)).isCloseTo(5D, within(1.0E-9D));

    assertThat(sharer.effect(RESISTANCE)).isNotNull();
    assertThat(sharer.effect(RESISTANCE).amplifier()).isZero();
    assertThat(sharer.effect(RESISTANCE).durationTicks()).isEqualTo(60);
  }

  @Test
  void oathboundClosesAGoldCollarOnThePetThatTookTheShare() {
    buy(Oathbound.ID);
    sharedPain();
    wolf(2.5D, 0.5D);
    platform.fx().clear();

    struck(10D);

    assertThat(collarGlints(2.5D)).isPositive();
    assertThat(player.heardSounds()).contains(Id.minecraft("block.tripwire.attach"));
  }

  @Test
  void aPetThatTakesTheShareWearsNoCollarWithoutOathbound() {
    sharedPain();
    wolf(2.5D, 0.5D);
    platform.fx().clear();

    struck(10D);

    assertThat(collarGlints(2.5D)).isZero();
  }

  @Test
  void aPetThatTakesTheShareGainsNoResistanceWithoutOathbound() {
    sharedPain();
    PackWolf sharer = wolf(2.5D, 0.5D);

    assertThat(struck(10D)).isCloseTo(5D, within(1.0E-9D));

    assertThat(sharer.hasEffect(RESISTANCE)).isFalse();
  }

  @Test
  void theCapstoneHealsEveryPetFourHeartsWhenTheMarkedTargetDies() {
    capstone();
    learn(TamingAlphasCommand.class, 1);
    PackWolf near = hurt(wolf(2.5D, 0.5D));
    PackWolf far = hurt(wolf(-12.5D, 0.5D));
    FakeLiving mark = command();

    kill(mark);

    assertThat(near.health()).isEqualTo(18D);
    assertThat(far.health()).isEqualTo(18D);
  }

  @Test
  void aMarkedTargetsDeathHealsNoPetWithoutTheCapstone() {
    buy(PackStrength.ID);
    buy(WhistleCall.ID);
    buy(Oathbound.ID);
    learn(TamingAlphasCommand.class, 1);
    PackWolf near = hurt(wolf(2.5D, 0.5D));
    FakeLiving mark = command();

    kill(mark);

    assertThat(near.health()).isEqualTo(10D);
  }

  @Test
  void theCapstoneHealsNothingWhenAnUnmarkedTargetDies() {
    capstone();
    learn(TamingAlphasCommand.class, 1);
    PackWolf near = hurt(wolf(2.5D, 0.5D));
    command();

    kill(monster(-4.5D, 0.5D));

    assertThat(near.health()).isEqualTo(10D);
  }

  private void buy(Id mastery) {
    assertThat(Masteries.buy(profile.getData(), taming, Masteries.group(taming, mastery))).isEqualTo(Masteries.Purchase.BOUGHT);
  }

  private void capstone() {
    assertThat(Masteries.buyCapstone(profile.getData(), taming)).isEqualTo(Masteries.Purchase.MASTERIES_MISSING);
    buy(PackStrength.ID);
    buy(WhistleCall.ID);
    buy(Oathbound.ID);
    assertThat(Masteries.buyCapstone(profile.getData(), taming)).isEqualTo(Masteries.Purchase.BOUGHT);
  }

  private <A extends Adaptation<?>> A learn(Class<A> type, int level) {
    A adaptation = taming.getAdaptations().stream().filter(type::isInstance).map(type::cast).findFirst().orElseThrow();
    profile.getData().getSkillLine("taming").setAdaptation(adaptation, level);
    return adaptation;
  }

  private TamingPackLeaderAura aura() {
    TamingPackLeaderAura aura = learn(TamingPackLeaderAura.class, 1);
    aura.getConfig().radiusBase = 4D;
    aura.getConfig().radiusFactor = 0D;
    return aura;
  }

  private void pulse(TamingPackLeaderAura aura) {
    aura.onTick();
    platform.scheduler().advance(2);
  }

  private List<PackWolf> recallPack() {
    learn(TamingBeastRecall.class, 1);
    learn(TamingBattleBond.class, 1);
    List<PackWolf> pack = new ArrayList<>();
    for (int i = 0; i < 7; i++) {
      pack.add(wolf(5.5D + i, 0.5D));
    }
    return pack;
  }

  private void recall() {
    player.setSneaking(true);
    FakeItem lead = FakeItem.of("lead");
    player.holding(lead);
    adapt.post(new PlayerInteractEvent(player, InteractAction.RIGHT_CLICK_AIR, Hand.MAIN_HAND, lead, null, null, null, UseResult.DENY, UseResult.DEFAULT));
    platform.scheduler().advance(5);
  }

  private List<PackWolf> beside(List<PackWolf> pack) {
    return pack.stream().filter((PackWolf wolf) -> wolf.location().distanceSquared(player.location()) <= 9D).toList();
  }

  /** Gold glints drawn for viewers without cues round the pet standing at {@code x}. */
  private long collarGlints(double x) {
    return platform.fx().particles().stream().filter((RecordingFx.Particle particle) ->
        particle.spec().type().equals(Id.minecraft("wax_on")) && Math.abs(particle.x() - x) < 1.0D).count();
  }

  private void sharedPain() {
    TamingSharedPain pain = learn(TamingSharedPain.class, 1);
    pain.getConfig().redirectPercentBase = 0.5D;
    pain.getConfig().redirectPercentFactor = 0D;
    pain.getConfig().maxRedirectPercent = 0.5D;
    pain.getConfig().petHealthFloorBase = 1D;
    pain.getConfig().petHealthFloorFactor = 0D;
  }

  private double struck(double damage) {
    return adapt.post(new EntityDamageEvent(player, DamageCause.ENTITY_ATTACK, Id.minecraft("mob_attack"), damage,
        FinalDamage.IDENTITY)).damage();
  }

  private FakeLiving command() {
    FakeLiving mark = monster(4.5D, 2.5D);
    player.setSneaking(true);
    player.holding(FakeItem.of("bone"));
    EntityDamageByEntityEvent hit = adapt.post(new EntityDamageByEntityEvent(mark, player, player, DamageCause.ENTITY_ATTACK,
        Id.minecraft("player_attack"), 1D, false, FinalDamage.IDENTITY));
    assertThat(hit.isCancelled()).isTrue();
    platform.scheduler().advance(1);
    return mark;
  }

  private void kill(FakeLiving victim) {
    victim.setHealth(0D);
    adapt.post(new EntityDeathEvent(victim, player, player, player, DamageCause.ENTITY_ATTACK, List.of(), 0));
    platform.scheduler().advance(3);
  }

  private PackWolf wolf(double x, double z) {
    PackWolf wolf = world.add(new PackWolf(new Loc(world, x, 61D, z)));
    return pet(wolf);
  }

  private <P extends FakeLiving> P pet(P wolf) {
    wolf.trait(EntityTrait.TAMEABLE);
    wolf.setTameOwner(player.uuid());
    wolf.setAttributeBase(Attributes.MAX_HEALTH, 20D);
    wolf.setHealth(20D);
    platform.host().track(wolf);
    return wolf;
  }

  private static PackWolf hurt(PackWolf wolf) {
    wolf.setHealth(10D);
    return wolf;
  }

  private FakeLiving monster(double x, double z) {
    FakeLiving monster = world.add(new FakeLiving(Id.minecraft("zombie"), new Loc(world, x, 61D, z)));
    monster.trait(EntityTrait.MONSTER);
    monster.trait(EntityTrait.ENEMY);
    platform.host().track(monster);
    return monster;
  }

  /** A wolf that follows orders: it holds the target Alpha's Command gives it. */
  private static final class PackWolf extends FakeLiving implements MobRef {
    private LivingRef target;

    private PackWolf(Loc at) {
      super(Id.minecraft("wolf"), at);
    }

    @Override
    public LivingRef target() {
      return target;
    }

    @Override
    public void setTarget(LivingRef target) {
      this.target = target;
    }

    @Override
    public boolean isAware() {
      return true;
    }

    @Override
    public void setAware(boolean aware) {
    }

    @Override
    public boolean pathTo(Loc destination, double speed) {
      return false;
    }

    @Override
    public boolean hasPath() {
      return false;
    }

    @Override
    public void stopPathing() {
    }

    @Override
    public void lookAt(Loc target) {
    }

    @Override
    public boolean rangedAttack(LivingRef target) {
      return false;
    }

    @Override
    public boolean isPlayerCreated() {
      return false;
    }

    @Override
    public void setPlayerCreated(boolean created) {
    }

    @Override
    public int weatheringStage() {
      return 0;
    }

    @Override
    public boolean isWaxed() {
      return false;
    }

    @Override
    public void setWeathering(int stage, boolean waxed) {
    }

    @Override
    public CopperGolemState copperGolemState() {
      return CopperGolemState.IDLE;
    }

    @Override
    public void setCopperGolemState(CopperGolemState state) {
    }

    @Override
    public void setBurnsInDaylight(boolean burns) {
    }

    @Override
    public MobGoalsRef goals() {
      return null;
    }
  }
}
