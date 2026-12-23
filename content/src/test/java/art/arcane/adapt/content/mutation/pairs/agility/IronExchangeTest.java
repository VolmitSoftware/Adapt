package art.arcane.adapt.content.mutation.pairs.agility;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.api.protection.Protector;
import art.arcane.adapt.content.adaptation.agility.upgraded.Untouchable;
import art.arcane.adapt.content.golem.GolemCoreType;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillAgility;
import art.arcane.adapt.content.skill.SkillGolemancy;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.protection.ProtectionCheck;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Agility leading Golemancy, second ability: Iron Exchange swaps you with your nearest combat golem after a hit. */
class IronExchangeTest {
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
  void aRecoveryJumpAfterAHitSwapsYouWithTheGolem() {
    learn(1);
    AgilityMob zombie = AgilityMob.at(bench, "zombie", 0.5D, 3.5D);
    try (AgilityGolems golems = new AgilityGolems(bench)) {
      AgilityMob golem = golems.golem(8.5D, 0.5D, GolemCoreType.GUARDIAN);
      AgilityParents.struck(bench, zombie);

      AgilityParents.jump(bench);

      assertThat(bench.player.location().x()).isCloseTo(8.5D, within(1.0D));
      assertThat(golem.location().x()).isCloseTo(0.5D, within(1.0D));
      assertThat(bench.ready(handler())).isFalse();
    }
  }

  @Test
  void theSwapKeepsWhereYouLook() {
    learn(1);
    AgilityMob zombie = AgilityMob.at(bench, "zombie", 0.5D, 3.5D);
    bench.player.moveTo(bench.player.location().withRotation(120F, 12F));
    try (AgilityGolems golems = new AgilityGolems(bench)) {
      AgilityMob golem = golems.golem(8.5D, 0.5D, GolemCoreType.GUARDIAN);
      golem.moveTo(golem.location().withRotation(-60F, -8F));
      AgilityParents.struck(bench, zombie);

      AgilityParents.jump(bench);

      assertThat(bench.player.location().x()).isCloseTo(8.5D, within(1.0D));
      assertThat(bench.player.location().yaw()).isEqualTo(120F);
      assertThat(bench.player.location().pitch()).isEqualTo(12F);
    }
  }

  @Test
  void mobsAfterYouTurnOnTheGolem() {
    learn(1);
    AgilityMob first = AgilityMob.at(bench, "zombie", 0.5D, 3.5D);
    AgilityMob second = AgilityMob.at(bench, "zombie", 2.5D, 2.5D);
    AgilityMob distant = AgilityMob.at(bench, "zombie", 0.5D, 20.5D);
    AgilityMob idle = AgilityMob.at(bench, "zombie", 1.5D, 1.5D);
    first.setTarget(bench.player);
    second.setTarget(bench.player);
    distant.setTarget(bench.player);
    try (AgilityGolems golems = new AgilityGolems(bench)) {
      AgilityMob golem = golems.golem(8.5D, 0.5D, GolemCoreType.GUARDIAN);
      AgilityParents.struck(bench, first);

      AgilityParents.jump(bench);

      assertThat(first.target()).isEqualTo(golem);
      assertThat(second.target()).isEqualTo(golem);
      assertThat(distant.target()).isEqualTo(bench.player);
      assertThat(idle.target()).isNull();
    }
  }

  @Test
  void theGolemTakesHalfDamageForFourSecondsAfterTheSwap() {
    learn(1);
    AgilityMob zombie = AgilityMob.at(bench, "zombie", 0.5D, 3.5D);
    try (AgilityGolems golems = new AgilityGolems(bench)) {
      AgilityMob golem = golems.golem(8.5D, 0.5D, GolemCoreType.GUARDIAN);
      assertThat(hit(golem).damage()).isCloseTo(10D, within(1.0E-9D));
      AgilityParents.struck(bench, zombie);
      AgilityParents.jump(bench);

      assertThat(hit(golem).damage()).isCloseTo(5D, within(1.0E-9D));
      bench.advance(81);
      assertThat(hit(golem).damage()).isCloseTo(10D, within(1.0E-9D));
    }
  }

  @Test
  void aHigherLevelReachesAFartherGolem() {
    learn(1);
    AgilityMob zombie = AgilityMob.at(bench, "zombie", 0.5D, 3.5D);
    try (AgilityGolems golems = new AgilityGolems(bench)) {
      AgilityMob golem = golems.golem(20.5D, 0.5D, GolemCoreType.GUARDIAN);
      AgilityParents.struck(bench, zombie);
      AgilityParents.jump(bench);

      assertThat(golem.location().x()).isCloseTo(20.5D, within(1.0E-6D));
    }
    bench.close();
    start();
    learn(2);
    zombie = AgilityMob.at(bench, "zombie", 0.5D, 3.5D);
    try (AgilityGolems golems = new AgilityGolems(bench)) {
      AgilityMob golem = golems.golem(20.5D, 0.5D, GolemCoreType.GUARDIAN);
      AgilityParents.struck(bench, zombie);
      AgilityParents.jump(bench);

      assertThat(golem.location().x()).isCloseTo(0.5D, within(1.0D));
    }
  }

  @Test
  void noGolemNoSwapAndTheAbilityStaysReady() {
    learn(3);
    AgilityMob zombie = AgilityMob.at(bench, "zombie", 0.5D, 3.5D);
    try (AgilityGolems golems = new AgilityGolems(bench)) {
      golems.stranger(2.5D, 0.5D);
      AgilityParents.struck(bench, zombie);

      AgilityParents.jump(bench);

      assertThat(bench.player.location().x()).isCloseTo(0.5D, within(1.0D));
      assertThat(bench.ready(handler())).isTrue();
    }
  }

  @Test
  void aSwapIntoARefusedRegionMovesNobody() {
    learn(1);
    AgilityMob zombie = AgilityMob.at(bench, "zombie", 0.5D, 3.5D);
    Protector deny = new DenyEastOf(5D);
    AdaptApi.protection().register(deny);
    try (AgilityGolems golems = new AgilityGolems(bench)) {
      AgilityMob golem = golems.golem(8.5D, 0.5D, GolemCoreType.GUARDIAN);
      AgilityParents.struck(bench, zombie);

      AgilityParents.jump(bench);

      assertThat(golem.location().x()).isCloseTo(8.5D, within(1.0E-6D));
      assertThat(bench.player.location().x()).isCloseTo(0.5D, within(1.0D));
      assertThat(bench.ready(handler())).isTrue();
    } finally {
      AdaptApi.protection().unregister(deny);
    }
  }

  @Test
  void theNearestOfYourOwnGolemsIsTheOneYouSwapWith() {
    learn(3);
    AgilityMob zombie = AgilityMob.at(bench, "zombie", 0.5D, 3.5D);
    try (AgilityGolems golems = new AgilityGolems(bench)) {
      golems.stranger(4.5D, 0.5D);
      AgilityMob far = golems.golem(12.5D, 0.5D, GolemCoreType.GUARDIAN);
      AgilityMob near = golems.golem(7.5D, 0.5D, GolemCoreType.GUARDIAN);
      AgilityParents.struck(bench, zombie);

      AgilityParents.jump(bench);

      assertThat(near.location().x()).isCloseTo(0.5D, within(1.0D));
      assertThat(far.location().x()).isCloseTo(12.5D, within(1.0E-6D));
    }
  }

  private EntityDamageEvent hit(AgilityMob golem) {
    return bench.adapt.post(new EntityDamageEvent(golem, DamageCause.ENTITY_ATTACK, Id.minecraft("mob_attack"), 10D,
        FinalDamage.IDENTITY));
  }

  private IronExchange handler() {
    return bench.handler("agility", "golemancy", AbilitySlot.SECOND, IronExchange.class);
  }

  private void learn(int level) {
    bench.ability("agility", "golemancy", AbilitySlot.SECOND, level);
    AgilityParents.learn(bench, "agility", Untouchable.class, 1);
  }

  /** Refuses region checks east of a line. */
  private record DenyEastOf(double x) implements Protector {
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
      return check != ProtectionCheck.REGION || location == null || location.x() <= x;
    }
  }
}
