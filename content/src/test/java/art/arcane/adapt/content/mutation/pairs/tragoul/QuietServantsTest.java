package art.arcane.adapt.content.mutation.pairs.tragoul;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.stealth.StealthAssassinate;
import art.arcane.adapt.content.adaptation.tragoul.ServantTestRaise;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillStealth;
import art.arcane.adapt.content.skill.SkillTragOul;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** TragOul leading Stealth, second ability: Quiet Servants are silent and ambush unaware mobs. */
class QuietServantsTest {
  private EntityDamageByEntityEvent hit;

  @TempDir
  Path data;

  private SignatureBench bench;
  private ServantBench servants;

  @AfterEach
  void stop() {
    bench.close();
  }

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillTragOul.class, SkillStealth.class));
    servants = new ServantBench(bench);
  }

  @Test
  void aSilentServantsFirstHitOnAnUnawareMobCarriesPartOfAssassinate() {
    bench.ability("tragoul", "stealth", AbilitySlot.SECOND, 1);
    assertThat(bench.handler("tragoul", "stealth", AbilitySlot.SECOND, QuietServants.class)).isNotNull();
    ServantTestRaise.ServantTestMob servant = servants.raise();
    ServantTestRaise.ServantTestMob victim = zombie();
    double multiplier = PairAbility.owned(StealthAssassinate.ID, StealthAssassinate.class).getMultiplier(1);

    strike(servant, victim, 10D);
    assertThat(servant.isSilent()).isTrue();
    assertThat(hit.damage()).isCloseTo(10D * (1D + ((multiplier - 1D) * 0.3D)), within(1.0E-9D));
    strike(servant, victim, 10D);
    assertThat(hit.damage()).isCloseTo(10D, within(1.0E-9D));
  }

  @Test
  void aMobAlreadyFightingTheServantTakesAPlainHit() {
    bench.ability("tragoul", "stealth", AbilitySlot.SECOND, 3);
    ServantTestRaise.ServantTestMob servant = servants.raise();
    ServantTestRaise.ServantTestMob victim = zombie();
    victim.setTarget(servant);

    strike(servant, victim, 10D);

    assertThat(hit.damage()).isCloseTo(10D, within(1.0E-9D));
  }

  private ServantTestRaise.ServantTestMob zombie() {
    ServantTestRaise.ServantTestMob zombie = bench.world.add(new ServantTestRaise.ServantTestMob(Id.minecraft("zombie"),
        new Loc(bench.world, 2.5D, SignatureBench.Y, 0.5D)));
    zombie.trait(EntityTrait.ENEMY);
    zombie.setHealth(20D);
    return zombie;
  }

  private void strike(ServantTestRaise.ServantTestMob servant, LivingRef victim, double damage) {
    hit = bench.adapt.post(new EntityDamageByEntityEvent(victim, servant, servant, DamageCause.ENTITY_ATTACK,
        Id.minecraft("mob_attack"), damage, false, FinalDamage.IDENTITY));
  }
}
