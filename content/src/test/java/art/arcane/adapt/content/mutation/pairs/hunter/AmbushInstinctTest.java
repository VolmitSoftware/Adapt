package art.arcane.adapt.content.mutation.pairs.hunter;

import art.arcane.adapt.AdaptPorts;
import art.arcane.adapt.api.internal.DeclaredContent;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.skill.SkillStealth;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityTargetEvent;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Hunter leading Stealth, first ability: Ambush Instinct shakes off hunting mobs after Vanishing Step. */
class AmbushInstinctTest {
  @TempDir
  Path data;

  private HunterBench hunter;

  @BeforeEach
  void start() {
    hunter = new HunterBench(data, "stealth", SkillStealth.class);
  }

  @AfterEach
  void stop() {
    hunter.close();
  }

  @Test
  void aHitThatTurnsYouInvisibleMakesHuntersDropYou() {
    hunter.learn(AbilitySlot.FIRST, 1);
    HunterMob zombie = hunter.zombie(0.5D, 4.5D);
    zombie.setTarget(hunter.bench.player);

    hunter.struck(DamageCause.ENTITY_ATTACK, "mob_attack", 2D);
    hunter.bench.advance(1);

    assertThat(hunter.bench.player.hasEffect(HunterKit.INVISIBILITY)).isTrue();
    assertThat(zombie.target()).isNull();
  }

  @Test
  void onTheRegisteredPathTheVeilMakesHuntersDropYou() {
    AdaptPorts.install(DeclaredContent.class, new DeclaredContent() {
      @Override
      public boolean registered() {
        return true;
      }
    });
    try {
      hunter.learn(AbilitySlot.FIRST, 1);
      HunterMob zombie = hunter.zombie(0.5D, 4.5D);
      zombie.setTarget(hunter.bench.player);

      hunter.struck(DamageCause.ENTITY_ATTACK, "mob_attack", 2D);
      hunter.bench.advance(1);

      assertThat(hunter.bench.player.hasEffect(HunterKit.INVISIBILITY)).isFalse();
      assertThat(zombie.target()).isNull();
    } finally {
      AdaptPorts.uninstall(DeclaredContent.class);
    }
  }

  @Test
  void newMobsCannotPickYouUpForAMoment() {
    hunter.learn(AbilitySlot.FIRST, 3);
    hunter.struck(DamageCause.ENTITY_ATTACK, "mob_attack", 2D);

    EntityTargetEvent target = hunter.bench.adapt.post(new EntityTargetEvent(hunter.zombie(0.5D, 6.5D),
        hunter.bench.player, EntityTargetEvent.Reason.CLOSEST_PLAYER));

    assertThat(target.isCancelled()).isTrue();
  }

  @Test
  void alreadyInvisibleYouStayHuntable() {
    hunter.learn(AbilitySlot.FIRST, 3);
    hunter.bench.player.addEffect(EffectInstance.of(HunterKit.INVISIBILITY, 400, 0));
    HunterMob zombie = hunter.zombie(0.5D, 4.5D);
    zombie.setTarget(hunter.bench.player);

    hunter.struck(DamageCause.ENTITY_ATTACK, "mob_attack", 2D);
    hunter.bench.advance(1);

    assertThat(zombie.target()).isEqualTo(hunter.bench.player);
  }
}
