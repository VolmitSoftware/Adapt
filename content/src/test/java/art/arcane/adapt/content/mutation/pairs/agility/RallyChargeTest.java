package art.arcane.adapt.content.mutation.pairs.agility;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.api.protection.Protector;
import art.arcane.adapt.content.adaptation.agility.upgraded.Skyrunner;
import art.arcane.adapt.content.golem.GolemCoreType;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillAgility;
import art.arcane.adapt.content.skill.SkillGolemancy;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.protection.ProtectionCheck;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.testkit.FakePlayer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

/** Agility leading Golemancy, first ability: Rally Charge sends every combat golem onto the creature you dash at. */
class RallyChargeTest {
  private static final Id SLOWNESS = Id.minecraft("slowness");

  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillAgility.class, SkillGolemancy.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aDashAtACreatureSendsEveryGolemOntoItAtLevelOne() {
    learn(1);
    AgilityMob pillager = creature(10D);
    try (AgilityGolems golems = new AgilityGolems(bench)) {
      AgilityMob near = golems.golem(ahead(-2D).x(), ahead(-2D).z(), GolemCoreType.GUARDIAN);
      AgilityMob far = golems.golem(ahead(-9D).x(), ahead(-9D).z(), GolemCoreType.GUARDIAN);

      dash();

      assertThat(near.velocity().y()).isPositive();
      assertThat(far.velocity().y()).isPositive();
      assertThat(near.velocity().dot(toward(near, pillager))).isPositive();
      verify(golems.brain(near)).command(eq(pillager), anyLong());
      verify(golems.brain(far)).command(eq(pillager), anyLong());
      assertThat(bench.ready(handler())).isFalse();
    }
  }

  @Test
  void aHigherLevelReachesAFarCreatureAndTheirGolems() {
    learn(1);
    AgilityMob distant = creature(30D);
    try (AgilityGolems golems = new AgilityGolems(bench)) {
      AgilityMob golem = golems.golem(ahead(-2D).x(), ahead(-2D).z(), GolemCoreType.GUARDIAN);

      dash();

      assertThat(golem.velocity().y()).isZero();
      assertThat(distant.target()).isNull();
    }
    bench.close();
    start();
    learn(2);
    AgilityMob again = creature(30D);
    try (AgilityGolems golems = new AgilityGolems(bench)) {
      AgilityMob golem = golems.golem(ahead(-2D).x(), ahead(-2D).z(), GolemCoreType.GUARDIAN);

      dash();

      assertThat(golem.velocity().y()).isPositive();
      verify(golems.brain(golem)).command(eq(again), anyLong());
    }
  }

  @Test
  void yourGolemsHitTheMarkAQuarterHarderUntilItEnds() {
    learn(1);
    AgilityMob pillager = creature(10D);
    try (AgilityGolems golems = new AgilityGolems(bench)) {
      AgilityMob golem = golems.golem(ahead(-2D).x(), ahead(-2D).z(), GolemCoreType.GUARDIAN);
      assertThat(strike(golem, pillager).damage()).isCloseTo(10D, within(1.0E-9D));

      dash();

      assertThat(strike(golem, pillager).damage()).isCloseTo(12.5D, within(1.0E-9D));
      assertThat(strike(golem, creature(14D)).damage()).isCloseTo(10D, within(1.0E-9D));
      bench.advance(121);
      assertThat(strike(golem, pillager).damage()).isCloseTo(10D, within(1.0E-9D));
    }
  }

  @Test
  void theSlamStunsNearbyMobsButOnlyThrowsPlayers() {
    learn(1);
    creature(10D);
    try (AgilityGolems golems = new AgilityGolems(bench)) {
      Vec3 at = ahead(-2D);
      golems.golem(at.x(), at.z(), GolemCoreType.GUARDIAN);
      AgilityMob bystander = AgilityMob.at(bench, "zombie", ahead(-3.5D).x(), ahead(-3.5D).z());
      FakePlayer rival = bench.platform.player("Rival", at.x() + 1D, SignatureBench.Y, at.z());
      bench.adapt.join(rival);

      dash();
      bench.advance(85);

      assertThat(bystander.hasEffect(SLOWNESS)).isTrue();
      assertThat(bystander.velocity().y()).isPositive();
      assertThat(rival.velocity().y()).isPositive();
      assertThat(rival.hasEffect(SLOWNESS)).isFalse();
    }
  }

  @Test
  void aGolemNeverLandsWhereItsOwnerMayNotGo() {
    learn(3);
    AgilityMob pillager = creature(10D);
    Protector deny = new DenyBeyond(bench.player.location(), 6D);
    AdaptApi.protection().register(deny);
    try (AgilityGolems golems = new AgilityGolems(bench)) {
      AgilityMob golem = golems.golem(ahead(-2D).x(), ahead(-2D).z(), GolemCoreType.GUARDIAN);

      dash();

      assertThat(golem.velocity().y()).isZero();
      verify(golems.brain(golem), never()).command(any(), anyLong());
      assertThat(bench.ready(handler())).isTrue();
    } finally {
      AdaptApi.protection().unregister(deny);
    }
  }

  @Test
  void onlyYourOwnCombatGolemsAnswer() {
    learn(1);
    creature(10D);
    try (AgilityGolems golems = new AgilityGolems(bench)) {
      AgilityMob stranger = golems.stranger(ahead(-2D).x(), ahead(-2D).z());
      AgilityMob digger = golems.golem(ahead(-3D).x(), ahead(-3D).z(), GolemCoreType.GUARDIAN);

      dash();

      assertThat(stranger.velocity().y()).isZero();
      assertThat(digger.velocity().y()).isPositive();
    }
  }

  @Test
  void withoutAGolemTheDashMarksNothingAndKeepsTheAbilityReady() {
    learn(1);
    creature(10D);
    try (AgilityGolems golems = new AgilityGolems(bench)) {
      dash();

      assertThat(bench.ready(handler())).isTrue();
    }
  }

  @Test
  void aDashNotAimedAtAnyoneAndYourOwnGolemAreLeftAlone() {
    learn(1);
    AgilityMob aside = AgilityMob.at(bench, "zombie", ahead(0D).x() + 10D * ahead(0D).z() + 3D, ahead(0D).z() - 10D * ahead(0D).x() + 3D);
    try (AgilityGolems golems = new AgilityGolems(bench)) {
      AgilityMob golem = golems.golem(ahead(-2D).x(), ahead(-2D).z(), GolemCoreType.GUARDIAN);
      AgilityMob own = golems.golem(ahead(10D).x(), ahead(10D).z(), GolemCoreType.GUARDIAN);

      dash();

      assertThat(golem.velocity().y()).isZero();
      assertThat(own.velocity().y()).isZero();
      assertThat(aside.velocity().y()).isZero();
    }
  }

  /** A zombie {@code blocks} ahead of the bench player along its look, on the floor. */
  private AgilityMob creature(double blocks) {
    return AgilityMob.at(bench, "zombie", ahead(blocks).x(), ahead(blocks).z());
  }

  /** The point {@code blocks} along the player's flat look. */
  private Vec3 ahead(double blocks) {
    Loc at = bench.player.location();
    Vec3 look = at.direction().withY(0D).normalize();
    return new Vec3(at.x() + look.x() * blocks, at.y(), at.z() + look.z() * blocks);
  }

  private static Vec3 toward(AgilityMob from, AgilityMob to) {
    return to.location().position().subtract(from.location().position()).withY(0D);
  }

  private void dash() {
    AgilityParents.sprintJump(bench);
    AgilityParents.leftClickAir(bench);
    bench.advance(1);
  }

  private EntityDamageByEntityEvent strike(AgilityMob golem, EntityRef victim) {
    return bench.adapt.post(new EntityDamageByEntityEvent(victim, golem, golem, DamageCause.ENTITY_ATTACK,
        Id.minecraft("mob_attack"), 10D, false, FinalDamage.IDENTITY));
  }

  private RallyCharge handler() {
    return bench.handler("agility", "golemancy", AbilitySlot.FIRST, RallyCharge.class);
  }

  private void learn(int level) {
    bench.ability("agility", "golemancy", AbilitySlot.FIRST, level);
    AgilityParents.learn(bench, "agility", Skyrunner.class, 1);
  }

  /** Refuses region checks farther than {@code radius} from a centre. */
  private record DenyBeyond(Loc centre, double radius) implements Protector {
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
      return check != ProtectionCheck.REGION || location == null || location.distanceSquared(centre) <= radius * radius;
    }
  }
}
