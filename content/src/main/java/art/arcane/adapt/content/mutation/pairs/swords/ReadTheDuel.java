package art.arcane.adapt.content.mutation.pairs.swords;

import art.arcane.adapt.content.adaptation.sword.SwordsDuelistsFocus;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.content.fx.GearRigs;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.chronos.ChronosDejaVu;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.value.Id;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.content.skill.SwordsDeclarations;

/**
 * Swords leading Chronos, third ability: in a duel, with Deja Vu, you remember your foe's attacks for twice Deja
 * Vu's time, and each repeat of the same attack from that foe hurts less than the last.
 */
public final class ReadTheDuel extends PairAbility<ReadTheDuel.Config> {
  private final Map<UUID, Memory> memory = new ConcurrentHashMap<>();

  public ReadTheDuel(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("repeater"));
    requires(ChronosDejaVu.ID, SwordsDuelistsFocus.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(getConfig().memoryMillis, 0), 1);
    statLore(v, Format.pc(byLevel(getConfig().weakerPerRepeatByLevel, level), 0), 2);
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageByEntityEvent e) {
    if (e.isCancelled() || !(e.entity() instanceof PlayerRef victim) || getActiveLevel(victim) <= 0
        || SwordsKit.level(victim, ChronosDejaVu.ID) <= 0) {
      return;
    }
    LivingRef attacker = DuelHelpers.attacker(e);
    LivingRef foe = attacker == null ? null : DuelHelpers.duelFoe(victim);
    if (foe == null || !foe.uuid().equals(attacker.uuid())) {
      return;
    }
    long now = System.currentTimeMillis();
    Memory previous = memory.get(victim.uuid());
    boolean repeat = previous != null && previous.attacker().equals(attacker.uuid()) && previous.cause() == e.cause()
        && now - previous.at() <= getConfig().memoryMillis;
    int repeats = repeat ? Math.min(getConfig().maxRepeats, previous.repeats() + 1) : 0;
    memory.put(victim.uuid(), new Memory(attacker.uuid(), e.cause(), repeats, now));
    if (repeats > 0) {
      fire(victim, null, victim.location(), false, e);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    memory.remove(e.player().uuid());
  }

  @Override
  public Outcome run(BlockUse use) {
    EntityDamageByEntityEvent e = context(EntityDamageByEntityEvent.class);
    Memory remembered = memory.get(use.player().uuid());
    if (e == null || remembered == null || remembered.repeats() <= 0 || e.damage() <= 0D) {
      return Outcome.MISSED;
    }
    double weaker = Math.min(1D, byLevel(getConfig().weakerPerRepeatByLevel, use.level()) * remembered.repeats());
    e.setDamage(e.damage() * (1D - weaker));
    PlayerRef player = use.player();
    cue(player.location().add(0, 1, 0), new FxCue(SwordsDeclarations.CUE_READ_THE_DUEL, FxArgs.builder()
        .vector("foe", e.damager().location().add(0, 1, 0).position()).build()), FxPriority.COMBAT, FxKind.AESTHETIC, player, (FxEmitter fx) -> GearRigs.slash(this, e.damager().location().add(0, 1, 0), Vec3.UP,
        player.location().position().subtract(e.damager().location().position()), 0.9D, 110D, 80D, GearRigs.VOID, 7, FxKind.AESTHETIC, player,
        GearRigs.FALLBACK));
    return Outcome.INSTANT;
  }

  private record Memory(UUID attacker, DamageCause cause, int repeats, long at) {
  }

  @ConfigDescription("In a duel each repeat of the same attack from your foe hurts less than the last.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "How long a foe's attack is remembered, in milliseconds; twice Deja Vu's own memory.", impact = "Higher values let slower repeats count.")
    long memoryMillis = 16_000L;
    @ConfigDoc(value = "How much weaker each repeat of the same attack is, at levels 1, 2 and 3.", impact = "Higher values blunt repeated attacks faster.")
    double[] weakerPerRepeatByLevel = {0.10D, 0.15D, 0.20D};
    @ConfigDoc(value = "Most repeats that add up; later repeats stay at this many.", impact = "Higher values let a long duel blunt one attack further.")
    int maxRepeats = 3;
  }
}
