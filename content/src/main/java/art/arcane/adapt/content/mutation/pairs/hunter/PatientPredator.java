package art.arcane.adapt.content.mutation.pairs.hunter;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.hunter.HunterRamp;
import art.arcane.adapt.content.adaptation.hunter.upgraded.ApexPredator;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.value.Id;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Hunter leading Chronos, first ability: Apex Predator's ramp, which stands in for Predator Focus, no longer resets when
 * you break off or switch targets; each mob keeps its own stacks for a while.
 */
public final class PatientPredator extends PairAbility<PatientPredator.Config> {
  private final Map<UUID, Map<UUID, Kept>> kept = playerState();

  public PatientPredator(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("lantern"));
    requires(ApexPredator.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(byLevel(getConfig().keptMillisByLevel, level), 0), 1);
    statLore(v, byLevel(getConfig().targetsByLevel, level), 2);
  }

  @Handle(priority = EventPriority.NORMAL)
  public void before(EntityDamageByEntityEvent e) {
    if (e.isCancelled() || !HunterRamp.ramps(e)) {
      return;
    }
    Adaptation.AttackContext attack = resolveAttackContext(e);
    if (attack == null || HunterKit.apex(attack.attacker()) == null) {
      return;
    }
    Map<UUID, Kept> memory = kept.get(attack.attacker().uuid());
    if (memory != null && memory.containsKey(attack.target().uuid())) {
      fire(attack.attacker(), null, null, false, attack.target());
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    EntityRef target = context(EntityRef.class);
    PlayerRef player = use.player();
    ApexPredator apex = HunterKit.apex(player);
    Map<UUID, Kept> memory = kept.get(player.uuid());
    Kept stored = memory == null || target == null ? null : memory.get(target.uuid());
    long now = System.currentTimeMillis();
    if (apex == null || stored == null || now - stored.at() > byLevel(getConfig().keptMillisByLevel, use.level())
        || apex.ramps.stacks(player.uuid(), target.uuid(), apex.getDecayMillis(), now) >= stored.stacks()) {
      return Outcome.MISSED;
    }
    apex.ramps.set(player.uuid(), target.uuid(), stored.stacks(), now);
    apex.reticle(player, target, stored.stacks());
    return Outcome.INSTANT;
  }

  @Handle(priority = EventPriority.MONITOR)
  public void after(EntityDamageByEntityEvent e) {
    if (e.isCancelled() || !HunterRamp.ramps(e)) {
      return;
    }
    Adaptation.AttackContext attack = resolveAttackContext(e);
    ApexPredator apex = attack == null ? null : HunterKit.apex(attack.attacker());
    if (apex == null) {
      return;
    }
    PlayerRef player = attack.attacker();
    long now = System.currentTimeMillis();
    int stacks = apex.ramps.stacks(player.uuid(), attack.target().uuid(), apex.getDecayMillis(), now);
    if (stacks <= 0) {
      return;
    }
    Map<UUID, Kept> memory = kept.computeIfAbsent(player.uuid(), (UUID ignored) -> new LinkedHashMap<>());
    synchronized (memory) {
      memory.remove(attack.target().uuid());
      memory.put(attack.target().uuid(), new Kept(stacks, now));
      while (memory.size() > byLevel(getConfig().targetsByLevel, attack.level())) {
        memory.remove(memory.keySet().iterator().next());
      }
    }
  }

  private record Kept(int stacks, long at) {
  }

  @ConfigDescription("Apex Predator's ramp keeps each mob's stacks for a while when you break off or switch targets.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "How long a mob's stacks are kept at levels 1, 2 and 3, in milliseconds.", impact = "Higher values let you back off longer.")
    long[] keptMillisByLevel = {10_000L, 20_000L, 30_000L};
    @ConfigDoc(value = "Mobs whose stacks are kept at once at levels 1, 2 and 3.", impact = "Higher values juggle more targets.")
    int[] targetsByLevel = {2, 3, 4};
  }
}
