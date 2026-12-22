package art.arcane.adapt.content.mutation.pairs.stealth;

import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.stealth.upgraded.DeathMark;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillHerbalism;
import art.arcane.adapt.content.skill.SkillStealth;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.platform.value.Loc;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Stealth leading Herbalism, third ability: Reaping turns an unseen hoe hit into a sword blow and a sweep. */
class ReapingTest {
  private static final int Y = SignatureBench.Y;

  @TempDir
  Path data;

  private SignatureBench bench;
  private DeathMark mark;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillStealth.class, SkillHerbalism.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  private void learn(int level) {
    bench.ability("stealth", "herbalism", AbilitySlot.THIRD, level);
    mark = bench.upgrade("stealth", DeathMark.class, 1);
    hold("netherite_hoe");
    PairTests.unseen(bench);
  }

  private void hold(String hoe) {
    bench.player.holding(bench.platform.host().items().create(Id.minecraft(hoe)));
  }

  private StealthPairMob mob(double x, double health) {
    StealthPairMob mob = StealthPairMob.at(bench.world, x, Y, 0.5D);
    mob.setAttributeBase(Attributes.MAX_HEALTH, health);
    mob.setHealth(health);
    return mob;
  }

  private double blow(StealthPairMob mob) {
    return bench.kit.hit(bench.player, mob, 1D, false).damage();
  }

  /** How many of the creatures after the first, the victim, are dead. */
  private long reaped(List<StealthPairMob> mobs) {
    return mobs.stream().skip(1).filter((StealthPairMob mob) -> mob.isDead() || mob.health() <= 0D).count();
  }

  /** What an unseen hit multiplies a blow by before it lands, as every weapon gets. */
  private double backstab() {
    return StealthKit.core().backstabMultiplier(bench.player);
  }

  /** The struck mob first, then {@code others} more standing within three blocks of it. */
  private List<StealthPairMob> group(int others) {
    List<StealthPairMob> mobs = new java.util.ArrayList<>();
    mobs.add(mob(2.5D, 20D));
    for (int index = 0; index < others; index++) {
      mobs.add(mob(3.5D + index * 0.5D, 20D));
    }
    return mobs;
  }

  @Test
  void anUnseenHoeHitDealsTheSameTierSwordDamage() {
    learn(1);

    assertThat(blow(mob(2.5D, 100D))).as("netherite").isEqualTo(8D * backstab());
    hold("iron_hoe");
    assertThat(blow(mob(2.5D, 100D))).as("iron").isEqualTo(6D * backstab());
    hold("wooden_hoe");
    assertThat(blow(mob(2.5D, 100D))).as("wooden").isEqualTo(4D * backstab());
  }

  @Test
  void theHoesOwnSharpnessIsAddedToTheSwordDamage() {
    learn(1);
    FakeItem hoe = (FakeItem) bench.platform.host().items().create(Id.minecraft("diamond_hoe"));
    bench.player.holding(hoe.enchant("sharpness", 3));

    assertThat(blow(mob(2.5D, 100D))).isEqualTo((7D + 0.5D + 0.5D * 3D) * backstab());
  }

  @Test
  void aCreatureThatSeesYouTakesTheHoesOwnDamage() {
    learn(1);
    bench.player.removeEffect(Id.minecraft("invisibility"));
    StealthPairMob mob = mob(2.5D, 100D);
    mob.moveTo(mob.location().withRotation(90F, 0F));
    StealthKit.core().markSeen(bench.player, mob);

    assertThat(blow(mob)).isEqualTo(1D);
  }

  private void assertTakes(int level) {
    learn(level);
    List<StealthPairMob> mobs = group(4);

    blow(mobs.get(0));

    assertThat(reaped(mobs)).as("level " + level + " reaps that many neighbours").isEqualTo((long) level);
  }

  @Test
  void anExecutionReapsOneNeighbourAtTheFirstLevel() {
    assertTakes(1);
  }

  @Test
  void anExecutionReapsTwoNeighboursAtTheSecondLevel() {
    assertTakes(2);
  }

  @Test
  void anExecutionReapsThreeNeighboursAtTheThirdLevel() {
    assertTakes(3);
  }

  @Test
  void aCreatureFartherThanThreeBlocksIsNotReaped() {
    learn(3);
    StealthPairMob victim = mob(2.5D, 20D);
    StealthPairMob far = mob(7.5D, 20D);

    blow(victim);

    assertThat(far.health()).isEqualTo(20D);
  }

  @Test
  void reapedKillsDoNotRestartDeathMarksCooldown() {
    learn(3);
    List<StealthPairMob> mobs = group(2);

    blow(mobs.get(0));

    assertThat(reaped(mobs)).isEqualTo(2L);
    assertThat(mark.spendExecution(bench.player, mobs.get(0), false, false)).as("one cooldown, started once").isFalse();
  }

  @Test
  void aCreatureThatSeesYouIsNotReaped() {
    learn(2);
    List<StealthPairMob> mobs = group(2);
    StealthKit.core().markSeen(bench.player, mobs.get(1));

    blow(mobs.get(0));

    assertThat(mobs.get(1).health()).isEqualTo(20D);
    assertThat(mobs.get(2).health()).isLessThanOrEqualTo(0D);
  }

  @Test
  void aNamedCreatureAndAPlayerBesideTheVictimAreNeverReaped() {
    learn(3);
    StealthPairMob victim = mob(2.5D, 20D);
    StealthPairMob named = mob(3.5D, 20D);
    named.setCustomName("Rex", true);
    FakePlayer bystander = new FakePlayer("Bystander", new Loc(bench.world, 3D, Y, 1.5D));
    double bystanderHealth = bystander.health();

    blow(victim);

    assertThat(named.health()).isEqualTo(20D);
    assertThat(bystander.health()).isEqualTo(bystanderHealth);
  }

  @Test
  void aSwingThatIsNotAnExecutionReapsNothing() {
    learn(3);
    StealthPairMob big = mob(2.5D, 100D);
    StealthPairMob near = mob(3.5D, 20D);

    blow(big);

    assertThat(near.health()).isEqualTo(20D);
  }

  @Test
  void aSwingWithoutAHoeReapsNothing() {
    learn(3);
    bench.player.holding(bench.platform.host().items().create(Id.minecraft("iron_sword")));
    List<StealthPairMob> mobs = group(1);

    blow(mobs.get(0));

    assertThat(mobs.get(1).health()).isEqualTo(20D);
  }

  @Test
  void reapedKillsPayNoExperience() {
    learn(3);
    double start = xp();
    blow(group(0).get(0));
    double lone = xp() - start;
    mark.resetCooldown(bench.player);
    double before = xp();
    List<StealthPairMob> mobs = group(2);

    blow(mobs.get(0));

    assertThat(reaped(mobs)).isEqualTo(2L);
    assertThat(xp() - before).as("the reaped kills pay what one execution pays").isEqualTo(lone);
  }

  private double xp() {
    return bench.profile.getData().getSkillLine("stealth").getXp();
  }

  @Test
  void theReachAndTheCountsAreConfigured() {
    learn(1);
    Reaping reaping = bench.handler("stealth", "herbalism", AbilitySlot.THIRD, Reaping.class);

    assertThat(reaping.getConfig().reapCountByLevel).containsExactly(1, 2, 3);
    assertThat(reaping.getConfig().reapRadius).isEqualTo(3D);
  }
}
