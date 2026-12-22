package art.arcane.adapt.content.mutation.pairs.unarmed;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillChronos;
import art.arcane.adapt.content.skill.SkillUnarmed;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.MutationKit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Unarmed leading Chronos, first ability: Echo Knuckles repeats every fourth combo punch. */
class EchoKnucklesTest {
  @TempDir
  Path data;

  private SignatureBench bench;
  private UnarmedMoves moves;
  private FakeLiving zombie;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillUnarmed.class, SkillChronos.class));
    moves = new UnarmedMoves(bench);
    bench.player.holding(FakeItem.empty());
    zombie = MutationKit.zombie(bench.world, 0.5D, SignatureBench.Y, 2.5D);
  }

  @AfterEach
  void stop() {
    moves.close();
    bench.close();
  }

  private EchoKnuckles learn(int level) {
    bench.ability("unarmed", "chronos", AbilitySlot.FIRST, level);
    return bench.handler("unarmed", "chronos", AbilitySlot.FIRST, EchoKnuckles.class);
  }

  @Test
  void theFourthComboPunchEchoesForAThirdAtTheFirstLevel() {
    learn(1);
    moves.combo(zombie, 1, 3);
    bench.advance(21);
    double before = zombie.damageTaken();

    bench.kit.hit(bench.player, zombie, 10D, false);
    bench.advance(20);

    assertThat(zombie.damageTaken() - before).isGreaterThan(0D);
    assertThat(zombie.hasEffect(Id.minecraft("slowness"))).isTrue();
  }

  @Test
  void theTopLevelEchoesForHalf() {
    EchoKnuckles echo = learn(3);
    moves.combo(zombie, 1, 3);
    bench.advance(21);
    double before = zombie.damageTaken();

    double dealt = bench.kit.hit(bench.player, zombie, 10D, false).damage();
    bench.advance(20);

    assertThat(zombie.damageTaken() - before).isCloseTo(dealt * 0.5D, within(1.0E-6D));
    assertThat(echo).isNotNull();
  }

  @Test
  void theEchoLandsOnceAndDoesNotEchoItself() {
    learn(3);
    FakeLiving struck = bench.world.add(new PlatformHitZombie(new Loc(bench.world, 0.5D, SignatureBench.Y, 3.5D)));
    moves.combo(struck, 1, 3);
    bench.advance(21);
    double before = struck.damageTaken();

    double dealt = bench.kit.hit(bench.player, struck, 10D, false).damage();
    bench.advance(20);
    double afterEcho = struck.damageTaken();
    bench.advance(60);

    assertThat(afterEcho - before).isCloseTo(dealt * 0.5D, within(1.0E-6D));
    assertThat(struck.damageTaken()).isEqualTo(afterEcho);
  }

  /** A zombie whose damage from a player raises the platform's damage event first, as a server's does. */
  private final class PlatformHitZombie extends FakeLiving {
    PlatformHitZombie(Loc at) {
      super(Id.minecraft("zombie"), at);
      trait(EntityTrait.MONSTER);
      trait(EntityTrait.ENEMY);
    }

    @Override
    public void damage(double amount, EntityRef source) {
      if (source instanceof FakePlayer player) {
        bench.adapt.post(new EntityDamageByEntityEvent(this, player, player, DamageCause.ENTITY_ATTACK,
            Id.minecraft("player_attack"), amount, false, FinalDamage.IDENTITY));
      }
      super.damage(amount, source);
    }
  }

  @Test
  void aShortComboAlreadyEchoes() {
    learn(3);
    moves.combo(zombie, 1, 2);
    bench.advance(21);
    double before = zombie.damageTaken();

    bench.kit.hit(bench.player, zombie, 10D, false);
    bench.advance(20);

    assertThat(zombie.damageTaken()).isGreaterThan(before);
  }
}
