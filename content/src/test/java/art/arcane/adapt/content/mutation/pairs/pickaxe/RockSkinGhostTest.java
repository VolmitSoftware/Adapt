package art.arcane.adapt.content.mutation.pairs.pickaxe;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.stealth.upgraded.UmbralForm;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillPickaxes;
import art.arcane.adapt.content.skill.SkillStealth;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.value.Id;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Pickaxes leading Stealth, third ability: Rock Skin Ghost soaks the next hit with Stone Skin stacks. */
class RockSkinGhostTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillPickaxes.class, SkillStealth.class));
    bench.kit.mutate("pickaxe", "stealth");
    PickaxeKit.pickaxe(bench);
    PickaxeKit.learn(bench, "stealth", UmbralForm.class, 1);
    PickaxeKit.stoneSkin(bench, 2);
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void theNextHitAfterDiggingIsSoakedOnce() {
    bench.kit.learn("pickaxe", "stealth", AbilitySlot.THIRD, 1);
    bench.breakBlock(bench.world.set(2, 58, 2, "stone").blockAt(2, 58, 2));

    double soaked = hit().damage();
    double next = hit().damage();

    assertThat(soaked).isLessThan(next);
  }

  @Test
  void withoutDiggingNothingIsSoaked() {
    bench.kit.learn("pickaxe", "stealth", AbilitySlot.THIRD, 3);

    assertThat(hit().damage()).isEqualTo(hit().damage());
  }

  private EntityDamageEvent hit() {
    return bench.adapt.post(new EntityDamageEvent(bench.player, DamageCause.ENTITY_ATTACK, Id.minecraft("mob_attack"), 5D,
        FinalDamage.IDENTITY));
  }
}
