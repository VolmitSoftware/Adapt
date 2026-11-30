package art.arcane.adapt.content.mutation.pairs.swords;

import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.SimpleSkill;
import art.arcane.adapt.content.adaptation.sword.upgraded.TempestFlow;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;

import java.nio.file.Path;
import java.util.List;

/** {@link SignatureBench} with a sword in hand and the steps the lunge and cyclone tests share. */
final class LungeBench {
  final SignatureBench bench;

  LungeBench(Path data, List<Class<? extends SimpleSkill<?>>> skills) {
    bench = new SignatureBench(data, skills);
    bench.player.holding(FakeItem.tool("iron_sword", 250));
  }

  void close() {
    bench.close();
  }

  /** Sets the player's level in the adaptation {@code id} of {@code skill}, as if learned. */
  <A extends Adaptation<?>> A learn(String skill, Id id, Class<A> type, int level) {
    A adaptation = type.cast(bench.registry.getAdaptation(id));
    bench.profile.getData().getSkillLine(skill).setAdaptation(adaptation, level);
    return adaptation;
  }

  /** Lays stone at y 60 from {@code -reach} to {@code reach} on x and z. */
  void floor(int reach) {
    for (int x = -reach; x <= reach; x++) {
      for (int z = -reach; z <= reach; z++) {
        bench.world.set(x, 60, z, "stone");
      }
    }
  }

  /** Learns Tempest Flow at level 1 and fills the flow with three plain hits on {@code target}. */
  void fillFlow(FakeLiving target) {
    bench.upgrade("swords", TempestFlow.class, 1);
    for (int hit = 0; hit < 3; hit++) {
      bench.kit.hit(bench.player, target, 1D, false);
    }
  }

  /** A critical sword hit on {@code target}, as a falling swing lands. */
  EntityDamageByEntityEvent crit(FakeLiving target) {
    return bench.kit.hit(bench.player, target, 4D, true);
  }

  /** Reports {@code victim} dead at the player's sword. */
  void kill(LivingRef victim) {
    victim.setHealth(0D);
    bench.adapt.post(new EntityDeathEvent(victim, bench.player, bench.player, bench.player, DamageCause.ENTITY_ATTACK,
        List.of(), 0));
  }
}
