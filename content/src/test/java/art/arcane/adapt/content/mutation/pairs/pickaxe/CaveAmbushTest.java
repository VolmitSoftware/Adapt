package art.arcane.adapt.content.mutation.pairs.pickaxe;

import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.stealth.upgraded.DeathMark;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillPickaxes;
import art.arcane.adapt.content.skill.SkillStealth;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Pickaxes leading Stealth, second ability: Cave Ambush turns an unnoticed pickaxe hit into an assassination. */
class CaveAmbushTest {
  @TempDir
  Path data;

  private SignatureBench bench;
  private PickaxeMob zombie;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillPickaxes.class, SkillStealth.class));
    bench.kit.mutate("pickaxe", "stealth");
    PickaxeKit.pickaxe(bench);
    PickaxeKit.learn(bench, "stealth", DeathMark.class, 1);
    bench.player.setSneaking(true);
    zombie = bench.world.add(new PickaxeMob(Id.minecraft("zombie"), new Loc(bench.world, 0.5D, 61D, 1.5D)));
    zombie.trait(EntityTrait.MONSTER);
    zombie.setAttributeBase(Attributes.MAX_HEALTH, 200D);
    zombie.setHealth(200D);
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void anUnnoticedHitLandsHarderThanANoticedOne() {
    bench.kit.learn("pickaxe", "stealth", AbilitySlot.SECOND, 1);
    PickaxeMob watcher = mob(-1.5D);
    watcher.setTarget(bench.player);

    double noticed = bench.kit.hit(bench.player, watcher, 10D, false).damage();
    double unnoticed = bench.kit.hit(bench.player, zombie, 10D, false).damage();

    assertThat(unnoticed).isGreaterThan(noticed);
  }

  @Test
  void withoutTheAbilityBothHitsMatch() {
    PickaxeMob watcher = mob(-1.5D);
    watcher.setTarget(bench.player);

    double noticed = bench.kit.hit(bench.player, watcher, 10D, false).damage();

    assertThat(bench.kit.hit(bench.player, zombie, 10D, false).damage()).isEqualTo(noticed);
  }

  private PickaxeMob mob(double x) {
    PickaxeMob mob = bench.world.add(new PickaxeMob(Id.minecraft("zombie"), new Loc(bench.world, x, 61D, 1.5D)));
    mob.trait(EntityTrait.MONSTER);
    mob.setAttributeBase(Attributes.MAX_HEALTH, 200D);
    mob.setHealth(200D);
    return mob;
  }
}
