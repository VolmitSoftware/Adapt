package art.arcane.adapt.content.mutation.pairs.discovery;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.player.PlayerProfile;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.viewer.LayerPort;
import art.arcane.adapt.api.viewer.LayerSpec;
import art.arcane.adapt.content.adaptation.discovery.SpeciesNotes;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.DiscoveryDeclarations;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.value.Id;

import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Discovery leading Unarmed, second ability: your first bare hand hit on a creature of a species you have never killed
 * finds its weak point, and Pressure Point lands two steps at once: stronger and longer slowness and weakness.
 */
public final class WeakPoint extends PairAbility<WeakPoint.Config> {
  private static final Id SLOWNESS = Id.minecraft("slowness");
  private static final Id WEAKNESS = Id.minecraft("weakness");

  private final Map<UUID, Set<UUID>> struck = playerState();

  public WeakPoint(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("bone"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, "+" + Format.duration(extraTicks(level) * 50D, 0), 1);
  }

  @LearnerOnly(Actor.DAMAGER)
  @Handle(priority = EventPriority.MONITOR, ignoreCancelled = true)
  public void on(EntityDamageByEntityEvent e) {
    if (!(e.damager() instanceof PlayerRef player) || !(e.entity() instanceof LivingRef victim) || victim instanceof PlayerRef
        || !player.inventory().mainHand().isEmpty() || getActiveLevel(player) <= 0 || !canDamageTarget(player, victim)) {
      return;
    }
    PlayerProfile data = getPlayer(player);
    if (player.isSneaking() || data != null && SpeciesNotes.bankedBonus(data, victim.type(), Double.MAX_VALUE) <= 0D) {
      fire(player, victim, null, false);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    LivingRef victim = use.target();
    Set<UUID> seen = struck.computeIfAbsent(use.player().uuid(), (UUID id) -> ConcurrentHashMap.newKeySet());
    if (victim == null || !seen.add(victim.uuid())) {
      return Outcome.MISSED;
    }
    if (seen.size() > getConfig().rememberedCreatures) {
      seen.clear();
      seen.add(victim.uuid());
    }
    int ticks = getConfig().baseTicks + extraTicks(use.level());
    victim.addEffect(EffectInstance.of(SLOWNESS, ticks, 1));
    victim.addEffect(EffectInstance.of(WEAKNESS, ticks, 1));
    LayerPort.current().show(victim, LayerSpec.of(DiscoveryDeclarations.LAYER_WEAK_POINT).forTicks(ticks));
    return Outcome.lasting(victim, ticks);
  }

  @Override
  public void unregister() {
    struck.clear();
    super.unregister();
  }

  int extraTicks(int level) {
    return Math.max(0, byLevel(getConfig().extraTicksByLevel, level));
  }

  @ConfigDescription("Punch an unfamiliar creature to inflict Slowness II and Weakness II. Sneak and punch to expose a familiar one. Once per creature.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Slowness and weakness length before the level's extra, in ticks.", impact = "Higher values hold the creature longer.")
    int baseTicks = 60;
    @ConfigDoc(value = "Extra length at levels 1, 2 and 3, in ticks.", impact = "Higher values hold the creature longer.")
    int[] extraTicksByLevel = {40, 80, 120};
    @ConfigDoc(value = "Creatures remembered as already struck before the memory resets.", impact = "Lower values bound the memory.")
    int rememberedCreatures = 512;
  }
}
