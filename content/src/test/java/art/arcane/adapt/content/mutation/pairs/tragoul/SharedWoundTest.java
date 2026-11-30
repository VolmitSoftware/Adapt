package art.arcane.adapt.content.mutation.pairs.tragoul;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.sword.upgraded.Witherblade;
import art.arcane.adapt.content.skill.SkillSwords;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * TragOul leading Swords, third ability: Shared Wound bleeds the mobs that share a hit. Globe of Pain deals a share as
 * a new hit inside the first one, so the tests open the first hit by hand and post the shares inside it. Mobs
 * stand beyond Globe of Pain's own reach so only the posted shares touch them.
 */
class SharedWoundTest {
  @TempDir
  Path data;

  private ThornsHitsBench hits;
  private SharedWound wound;

  @BeforeEach
  void start() {
    hits = new ThornsHitsBench(data, SkillSwords.class, "swords");
    hits.bench.player.inventory().setMainHand(FakeItem.tool("iron_sword", 250));
  }

  @AfterEach
  void stop() {
    hits.close();
  }

  @Test
  void oneSharingMobBleedsAtTheFirstLevel() {
    learn(1);
    FakeLiving first = hits.zombie(-9.5D);
    FakeLiving second = hits.zombie(-10.5D);

    sharedHit(first, second);
    hits.bench.advance(200);

    assertThat(first.damageTaken() + second.damageTaken()).isGreaterThan(0D);
    assertThat(first.damageTaken() == 0D || second.damageTaken() == 0D).isTrue();
    assertThat(hits.cued()).isTrue();
  }

  @Test
  void theTopLevelBleedsEverySharingMob() {
    learn(3);
    FakeLiving first = hits.zombie(-9.5D);
    FakeLiving second = hits.zombie(-10.5D);

    sharedHit(first, second);
    hits.bench.advance(200);

    assertThat(first.damageTaken()).isGreaterThan(0D);
    assertThat(second.damageTaken()).isGreaterThan(0D);
  }

  @Test
  void aHitNobodySharesBleedsNobodyElse() {
    learn(3);
    FakeLiving bystander = hits.zombie(-9.5D);

    sharedHit();
    hits.bench.advance(200);

    assertThat(bystander.damageTaken()).isZero();
  }

  private void learn(int level) {
    hits.learn(AbilitySlot.THIRD, level);
    hits.bench.upgrade("swords", Witherblade.class, 1);
    wound = hits.bench.handler("tragoul", "swords", AbilitySlot.THIRD, SharedWound.class);
    hits.bench.kit.hit(hits.bench.player, hits.zombie(9.5D), 1D, false);
  }

  private void sharedHit(FakeLiving... shares) {
    EntityDamageByEntityEvent first = new EntityDamageByEntityEvent(hits.zombie(2.5D), hits.bench.player,
        hits.bench.player, DamageCause.ENTITY_ATTACK,
        Id.minecraft("player_attack"), 6D, false,
        FinalDamage.IDENTITY);
    wound.opened(first);
    for (FakeLiving share : shares) {
      hits.bench.kit.hit(hits.bench.player, share, 0D, false);
    }
    wound.closed(first);
  }
}
